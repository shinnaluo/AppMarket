package com.app.market.platform

import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import com.app.market.domain.model.market.AppSource
import com.app.market.ui.component.HintBus
import com.app.market.ui.component.HintHostAttached
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import com.app.market.ui.navigation.SoftwareTabRequest

class AndroidUiPlatform(
    private val context: Context,
    private val permissions: AndroidPermissionCoordinator,
) : UiPlatform {
    override val packageInstallationSupported: Boolean = true

    override val supportedAbis: List<String> get() = Build.SUPPORTED_ABIS?.toList().orEmpty()


    override val appPackageName: String get() = context.packageName

    /**
     * 把 Release 里的 APK 下到缓存目录，用 PackageManager 读它的包名和 versionCode。
     * 这是 G-Update 那套「按包名判断更新」的核心：不看 tag 怎么写，只看装的包和发的包是不是同一个、
     * 版本号是不是更大。
     */
    override suspend fun inspectApk(url: String, headers: Map<String, String>): ApkManifestInfo? =
        withContext(Dispatchers.IO) {
            // 清理上一轮异常退出/老版本留在这个目录里的整包：Range 主路径与整包兜底都要走到，
            // 否则只在兜底分支里 prune 时，主路径长期成功的设备上残留 APK 会一直留过 TTL。
            runCatching { pruneInspectCache(inspectCacheDir()) }
            ApkRemoteManifest.read(url, headers)?.takeIf { it.packageName.isNotEmpty() }
                ?: inspectApkByDownload(url, headers)
        }

    /** 兜底：Range 走不通（服务端不支持、zip 结构异常）时把整包下来读清单。 */
    private suspend fun inspectApkByDownload(url: String, headers: Map<String, String>): ApkManifestInfo? =
        withContext(Dispatchers.IO) {
            runCatching {
                val dir = inspectCacheDir()
                // 以前这里按 URL 缓存整包且从不删，两个后果：
                // 1. 每检查一次就在 cache 里留一个完整 APK，只能等系统清缓存；
                // 2. `releases/latest/download/xxx.apk` 这类地址跨版本不变，第二次直接读旧包，
                //    读到的 versionCode 是上一版的，于是一直判「已是最新」。现在读完即删。
                pruneInspectCache(dir)
                val file = File(dir, "inspect-${System.nanoTime()}.apk")
                try {
                    if (!fetchToFile(url, headers, file)) return@runCatching null
                    val info = context.packageManager.getPackageArchiveInfo(
                        file.absolutePath,
                        PackageManager.GET_ACTIVITIES,
                    ) ?: return@runCatching null
                    val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        info.longVersionCode
                    } else {
                        @Suppress("DEPRECATION")
                        info.versionCode.toLong()
                    }
                    ApkManifestInfo(
                        packageName = info.packageName.orEmpty(),
                        versionCode = code,
                        versionName = info.versionName.orEmpty(),
                    )
                } finally {
                    runCatching { file.delete() }
                }
            }.getOrNull()
        }

    /**
     * 手动跟 302 把整包写进 [target]。
     *
     * GitHub 资产会跳到自带签名的对象存储地址，`instanceFollowRedirects = true` 会把
     * Authorization 一起带到新域名上，S3 直接回 400/403——下载链路早就改成手动跟跳并丢鉴权头，
     * 检查链路这里以前漏了，表现就是「配了令牌反而读不到版本号」。
     */
    private fun fetchToFile(url: String, headers: Map<String, String>, target: File): Boolean {
        var current = URL(url)
        var currentHeaders = headers
        repeat(6) {
            val connection = current.openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15_000
            connection.readTimeout = 60_000
            currentHeaders.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            try {
                val code = connection.responseCode
                if (code in 300..399) {
                    val location = connection.getHeaderField("Location")
                    if (location.isNullOrBlank()) return false
                    val next = URL(current, location)
                    if (next.host != current.host) {
                        currentHeaders = currentHeaders.filterKeys {
                            it.equals("Accept", true) || it.equals("X-GitHub-Api-Version", true)
                        }
                    }
                    current = next
                    return@repeat
                }
                if (code !in 200..299) return false
                connection.inputStream.use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
                return target.length() > 0L
            } finally {
                connection.disconnect()
            }
        }
        return false
    }

    private fun inspectCacheDir(): File =
        File(context.cacheDir, "gh-apk-inspect").apply { mkdirs() }

    /** 老版本按 URL 留在这个目录里的整包，升级后清一遍；顺带清掉超过一小时的残留。 */
    private fun pruneInspectCache(dir: File) {
        val cutoff = System.currentTimeMillis() - INSPECT_CACHE_TTL_MS
        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.lastModified() < cutoff) runCatching { file.delete() }
        }
    }


    override fun showCheckProgress(title: String, text: String, done: Int, total: Int, session: String) {
        // 检测一开始就把进程提到前台：用户随时可能切出去或锁屏，
        // 普通后台进程会被系统限网，DNS 一失败整页都是「网络不可达」
        if (done <= 0) CheckForegroundService.start(context, session, title, text)
        runCatching { CheckProgressNotifier.progress(context, title, text, done, total, SoftwareTabRequest.forSession(session)) }
    }

    override fun showCheckResult(
        title: String,
        text: String,
        autoHideSeconds: Int,
        session: String,
        criticalText: String,
    ) {
        CheckForegroundService.stop(context, session)
        val othersRunning = CheckForegroundService.isRunningExcept(session)
        // 先把这一轮的进度卡撤掉，再把结果卡贴上去。
        // 以前只在「结果通知没发出来」时才撤进度卡，于是结果卡其实是靠覆盖同一条 id 顶掉进度卡的；
        // 只要这中间夹进任何一次新一轮上报，进度卡就会以 ongoing 的形态留在通知栏里划不掉。
        if (!othersRunning) runCatching { CheckProgressNotifier.cancel(context) }
        val posted = runCatching {
            CheckProgressNotifier.result(
                context, title, text, autoHideSeconds,
                SoftwareTabRequest.forSession(session), criticalText,
            )
        }.getOrDefault(false)
        // 结果卡的自动收起带 generation 令牌，后面来一次上报就作废；result() 内部已挂兜底收起，
        // 保证「检测完成」不会永久挂着。
        // 用户关掉了「检测结果通知」时，上面这条不会再发出来，进度那条也已撤掉，收尾干净
        if (!posted && !othersRunning) runCatching { CheckProgressNotifier.cancel(context) }
    }

    override fun clearCheckProgress(session: String) {
        CheckForegroundService.stop(context, session)
        // 另一边还在检测就别撤进度通知，否则两个页面会互相把对方的提示抹掉
        if (!CheckForegroundService.isRunningExcept(session)) {
            runCatching { CheckProgressNotifier.cancel(context) }
        }
    }

    override suspend fun readLastCrash(): String? = withContext(Dispatchers.IO) {
        runCatching {
            val file = java.io.File(context.filesDir, "crash-last.txt")
            // 文件本身在写入时就限了 12k，这里不再二次截断，否则设置页看到的栈比实际短一截
            if (!file.exists()) null else file.readText()
        }.getOrNull()
    }

    override suspend fun clearLastCrash() {
        withContext(Dispatchers.IO) {
            runCatching { java.io.File(context.filesDir, "crash-last.txt").delete() }
        }
    }

    override suspend fun recentRunLog(lines: Int): String = withContext(Dispatchers.IO) {
        runCatching {
            val file = java.io.File(context.filesDir, "run.log")
            if (!file.exists()) "" else file.readLines(Charsets.UTF_8).takeLast(lines).joinToString("\n")
        }.getOrDefault("")
    }

    override suspend fun clearRunLog() {
        withContext(Dispatchers.IO) {
            runCatching { java.io.File(context.filesDir, "run.log").delete() }
        }
    }

    override val isMeteredNetwork: Boolean
        get() = runCatching {
            val manager = context.getSystemService(android.net.ConnectivityManager::class.java) ?: return@runCatching false
            val network = manager.activeNetwork ?: return@runCatching false
            val caps = manager.getNetworkCapabilities(network) ?: return@runCatching false
            !caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        }.getOrDefault(false)

    override val appVersionName: String
        get() = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
        }.getOrDefault("")

    /** 华为/荣耀、OPPO/realme/一加、vivo/iQOO 同厂归一。 */
    override val vendorMarketSource: AppSource? by lazy {
        val brand = (Build.BRAND + " " + Build.MANUFACTURER).lowercase()
        when {
            listOf("xiaomi", "redmi", "poco").any(brand::contains) -> AppSource.XIAOMI
            brand.contains("honor") -> AppSource.HONOR
            brand.contains("huawei") -> AppSource.HUAWEI
            listOf("oppo", "realme", "oneplus").any(brand::contains) -> AppSource.OPPO
            listOf("vivo", "iqoo").any(brand::contains) -> AppSource.VIVO
            brand.contains("samsung") -> AppSource.SAMSUNG
            else -> null
        }
    }

    override fun showToast(message: String) {
        // 统一走应用内提示条（HintHost 在 App 根部渲染）：19 处 showToast 一次收口，
        // 不再一半是系统 Toast、一半是浮层/对话框。没有宿主时退回系统 Toast 兜底。
        if (HintHostAttached.attached) {
            HintBus.show(message)
        } else if (Looper.myLooper() == Looper.getMainLooper()) {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        } else {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun copyToClipboard(text: String) {
        val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
            as? android.content.ClipboardManager ?: return
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("AppMarket", text))
    }

    override fun openUrl(url: String): Boolean {
        if (url.isBlank()) return false
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    override fun downloadExternally(
        url: String,
        fileName: String,
        mimeType: String,
        title: String,
        headers: Map<String, String>,
        viaBrowser: Boolean,
    ): Boolean {
        if (url.isBlank()) return false
        if (viaBrowser) return openUrl(url)
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as? android.app.DownloadManager
            ?: return false
        val safeName = fileName.ifBlank { "download.apk" }.replace(Regex("[\\\\/:*?\"<>|]"), "_")
        return runCatching {
            val request = android.app.DownloadManager.Request(Uri.parse(url))
                .setTitle(title.ifBlank { safeName })
                .setDescription(safeName)
                .setMimeType(mimeType)
                .setNotificationVisibility(
                    android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                )
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(true)
            headers.forEach { (name, value) -> request.addRequestHeader(name, value) }
            // Q 起可以直接写公共 Download 目录；再早的版本没有存储权限时落到应用专属目录
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, safeName)
            } else {
                request.setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, safeName)
            }
            manager.enqueue(request)
            true
        }.getOrDefault(false)
    }

    override val fullScreenIntentConfigurable: Boolean
        get() = Build.VERSION.SDK_INT >= 34

    override fun isFullScreenIntentAllowed(): Boolean =
        if (Build.VERSION.SDK_INT >= 34) {
            runCatching { androidx.core.app.NotificationManagerCompat.from(context).canUseFullScreenIntent() }
                .getOrDefault(false)
        } else {
            true
        }

    override fun openFullScreenIntentSettings(): Boolean {
        if (Build.VERSION.SDK_INT < 34) return false
        val intent = Intent(
            Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
            Uri.parse("package:" + context.packageName),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    override fun openAppSettings(): Boolean {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    override fun openUnknownSourcesSettings(): Boolean {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.fromParts("package", context.packageName, null),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(intent) }.isSuccess) return true

        // Some vendor ROMs do not expose the per-app unknown-sources activity.
        // Keep the permission dialog useful by falling back to this app's settings.
        return openAppSettings()
    }

    override fun openInOtherAppStore(packageName: String): Boolean {
        if (packageName.isBlank()) return false
        val marketIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("market://details?id=${Uri.encode(packageName)}"),
        )
        val targets = queryIntentActivities(marketIntent)
            .asSequence()
            .filter { it.activityInfo.packageName != context.packageName }
            .distinctBy { it.activityInfo.packageName to it.activityInfo.name }
            .map { target ->
                Intent(marketIntent)
                    .setComponent(ComponentName(target.activityInfo.packageName, target.activityInfo.name))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            .toList()
        if (targets.isEmpty()) return false

        val launchIntent = if (targets.size == 1) {
            targets.single()
        } else {
            Intent.createChooser(targets.first(), null)
                .putExtra(Intent.EXTRA_INITIAL_INTENTS, targets.drop(1).toTypedArray())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(launchIntent) }.isSuccess
    }

    override fun requestInstalledAppsPermission(onResult: (Boolean) -> Unit): Boolean =
        permissions.requestInstalledApps(onResult)

    override val backgroundDownloadProtectionSupported: Boolean = true

    override fun isBackgroundDownloadProtected(): Boolean {
        val power = context.getSystemService(PowerManager::class.java) ?: return true
        return runCatching { power.isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(true)
    }

    override fun requestBackgroundDownloadProtection(): Boolean {
        // 小米系（HyperOS / MIUI）的"省电策略""自启动""后台弹出界面"只在自家权限编辑页里，
        // 通用免电池优化页改不了这几项，所以优先直达。
        if (isXiaomiFamily()) {
            val vendorPage = Intent("miui.intent.action.APP_PERM_EDITOR")
                .putExtra("extra_pkgname", context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(vendorPage) }.isSuccess) return true
        }
        val request = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
            .setData(Uri.fromParts("package", context.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(request) }.isSuccess) return true

        // 部分 ROM 不认包级申请入口，退回白名单列表让用户自己勾
        val list = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(list) }.isSuccess) return true
        return openAppSettings()
    }

    private fun isXiaomiFamily(): Boolean {
        val brand = (Build.BRAND + " " + Build.MANUFACTURER).lowercase()
        return listOf("xiaomi", "redmi", "poco").any { brand.contains(it) }
    }

    override fun requestPostNotificationsPermission(onResult: () -> Unit): Boolean =
        permissions.requestNotifications(onResult)

    override val backupFileSupported: Boolean = true

    override suspend fun exportBackupFile(fileName: String, content: String): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                val bytes = content.toByteArray()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                        put(MediaStore.Downloads.MIME_TYPE, "application/json")
                        put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/AppMarket")
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    }
                    val resolver = context.contentResolver
                    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: error("无法创建备份文件")
                    try {
                        resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("无法写入备份文件")
                        values.clear()
                        values.put(MediaStore.Downloads.IS_PENDING, 0)
                        resolver.update(uri, values, null, null)
                    } catch (error: Throwable) {
                        runCatching { resolver.delete(uri, null, null) }
                        throw error
                    }
                    "下载/AppMarket/$fileName"
                } else {
                    val dir = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                        "AppMarket",
                    )
                    dir.mkdirs()
                    File(dir, fileName).writeBytes(bytes)
                    "下载/AppMarket/$fileName"
                }
            }.getOrNull()
        }

    override suspend fun readLatestBackupFile(): Pair<String, String>? = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val projection = arrayOf(
                    MediaStore.Downloads._ID,
                    MediaStore.Downloads.DISPLAY_NAME,
                )
                // G-Update 导出的是 gupdate-backup-*.json / gupdate-tracks-*.json，
                // 所以这里不按文件名前缀筛，只挑最近的 json 再按内容里的 gupdate. 标识判断。
                resolver.query(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    projection,
                    "${MediaStore.Downloads.DISPLAY_NAME} LIKE ?",
                    arrayOf("%.json"),
                    "${MediaStore.Downloads.DATE_ADDED} DESC",
                )?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val name = cursor.getString(1) ?: continue
                        val id = cursor.getLong(0)
                        val uri = android.content.ContentUris.withAppendedId(
                            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                            id,
                        )
                        val text = resolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                            ?: continue
                        if (text.contains("gupdate.")) return@use name to text
                    }
                    null
                }
            } else {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "AppMarket",
                )
                dir.listFiles { file -> file.isFile && file.name.endsWith(".json", ignoreCase = true) }
                    ?.sortedByDescending { it.lastModified() }
                    ?.firstNotNullOfOrNull { file ->
                        val text = file.readText()
                        if (text.contains("gupdate.")) file.name to text else null
                    }
            }
        }.getOrNull()
    }

    override suspend fun saveImageToPictures(url: String, fileName: String): ImageSaveResult =
        withContext(Dispatchers.IO) {
            runCatching { saveImage(url, fileName) }.getOrDefault(ImageSaveResult.Failed)
        }

    private fun saveImage(url: String, fileName: String): ImageSaveResult {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
        }
        try {
            connection.inputStream.use { input ->
                val mime = connection.contentType?.substringBefore(";")?.takeIf { it.startsWith("image/") } ?: "image/jpeg"
                val extension = imageExtension(url, mime)
                val displayName = "${sanitizeFileName(fileName)}.$extension"
                val resolver = context.contentResolver
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                        put(MediaStore.Images.Media.MIME_TYPE, mime)
                        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Market")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                        ?: error("Unable to create image file")
                    try {
                        resolver.openOutputStream(uri)?.use { output -> input.copyTo(output) }
                            ?: error("Unable to write image file")
                        values.clear()
                        values.put(MediaStore.Images.Media.IS_PENDING, 0)
                        resolver.update(uri, values, null, null)
                    } catch (error: Throwable) {
                        runCatching { resolver.delete(uri, null, null) }
                        throw error
                    }
                } else {
                    val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Market")
                    dir.mkdirs()
                    File(dir, displayName).outputStream().use { output -> input.copyTo(output) }
                }
            }
        } finally {
            connection.disconnect()
        }
        return ImageSaveResult.Saved
    }

    private fun sanitizeFileName(value: String): String =
        value.ifBlank { "image" }.replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_").trim('_').ifBlank { "image" }

    private fun imageExtension(url: String, mime: String): String {
        val fromUrl = url.substringBefore("?").substringAfterLast('.', "").lowercase()
        if (fromUrl in setOf("jpg", "jpeg", "png", "webp", "gif")) return if (fromUrl == "jpeg") "jpg" else fromUrl
        return when (mime) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/gif" -> "gif"
            else -> "jpg"
        }
    }

    private fun queryIntentActivities(intent: Intent): List<ResolveInfo> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.queryIntentActivities(
                intent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }

    private companion object {
        /** 检查缓存目录里超过这个时间的残留整包直接删掉。 */
        const val INSPECT_CACHE_TTL_MS = 60L * 60 * 1000
    }
}
