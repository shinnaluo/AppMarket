package com.app.market

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.os.Build
import com.app.market.data.platform.DebugLogging
import com.app.market.data.platform.clearResilientDns
import com.app.market.data.platform.ThemePlatformPreferenceContract
import com.app.market.di.dataModules
import com.app.market.di.uiPlatformModule
import com.app.market.di.viewModelModule
import com.app.market.domain.repository.DownloadRepository
import com.app.market.install.InstallNotificationCoordinator
import com.app.market.install.InstallPackageChangedReceiver
import com.app.market.install.androidInstallPlatformModule
import com.app.market.platform.setupImageLoader
import io.ktor.client.HttpClient
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import org.koin.core.context.startKoin
import org.koin.dsl.module
import org.lsposed.hiddenapibypass.HiddenApiBypass

class MarketApplication : Application(), KoinComponent {
    companion object {
        /** 崩溃文本上限：够放下完整 Java 栈，又不会把文件写到几 MB。 */
        private const val CRASH_TEXT_LIMIT = 12_000

        private fun setEnableOnBackInvokedCallback(appInfo: ApplicationInfo, enabled: Boolean) {
            runCatching {
                val method = ApplicationInfo::class.java.getDeclaredMethod(
                    "setEnableOnBackInvokedCallback",
                    Boolean::class.javaPrimitiveType,
                )
                method.isAccessible = true
                method.invoke(appInfo, enabled)
            }
        }
    }

    private val downloads: DownloadRepository by inject()
    private val notifications: InstallNotificationCoordinator by inject()
    private val httpClient: HttpClient by inject()
    private val packageChangedReceiver = InstallPackageChangedReceiver()

    override fun onCreate() {
        super.onCreate()
        // `:crash` 进程只负责显示崩溃堆栈，把 Koin、下载图、通知这些全跳过去：
        // 主进程已经崩了，这里再跑一遍初始化只会二次崩，报告页都来不及画
        if (!isMainProcess()) return
        com.app.market.data.platform.RunLogFile.init(filesDir)
        DebugLogging.enabled = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            HiddenApiBypass.addHiddenApiExemptions("")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val predictiveBackEnabled = getSharedPreferences(
                ThemePlatformPreferenceContract.PREFERENCES_NAME,
                Context.MODE_PRIVATE,
            ).getBoolean(ThemePlatformPreferenceContract.PREDICTIVE_BACK_KEY, false)
            setEnableOnBackInvokedCallback(applicationInfo, predictiveBackEnabled)
        }
        // 换网后旧 DNS 缓存里的地址基本连不通：直接作废，让下一次 GitHub 请求重新解析
        runCatching {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
            cm?.registerDefaultNetworkCallback(object : android.net.ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: android.net.Network) {
                    clearResilientDns()
                }
            })
        }
        val applicationModule = module {
            single<Context> { this@MarketApplication.applicationContext }
        }
        com.app.market.platform.LaunchAppIntent.factory = { ctx ->
            Intent(ctx, MainActivity::class.java)
        }
        installCrashRecorder()
        startKoin {
            modules(
                applicationModule,
                androidInstallPlatformModule,
                *dataModules.toTypedArray(),
                uiPlatformModule,
                viewModelModule,
            )
        }
        setupImageLoader(httpClient)
        registerPackageChangedReceiver()
        // Eagerly construct the download graph so persisted task and update-history
        // reconciliation also run when the user has not opened a download screen.
        // 这两步只是「预热」，失败不该让整个应用起不来。
        runCatching { downloads }
        // Eagerly start the notification coordinator so it observes install progress
        // from process start, independent of any UI or the foreground service.
        runCatching { notifications }
    }

    /** 记下上一次未捕获异常的堆栈，设置页「上次崩溃」读它。 */
    private fun installCrashRecorder() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val text = buildString {
                    append("时间：")
                    append(java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date()))
                    append("\n版本：")
                    append(appVersionName())
                    append(" (")
                    append(Build.VERSION.SDK_INT)
                    append(")")
                    append("\n机型：")
                    append("${Build.MANUFACTURER} ${Build.MODEL}")
                    append("\n线程：")
                    append(thread.name)
                    append("\n")
                    // 以前只留 3500 字，栈一长后面的帧就被切掉，反解到一半没法看；放到 12000
                    append(throwable.stackTraceToString().take(CRASH_TEXT_LIMIT))
                }
                java.io.File(filesDir, "crash-last.txt").writeText(text)
            }
            // 先把报告页拉起来再让进程死：报告页在 `:crash` 独立进程，主进程被回收也不影响它
            runCatching {
                startActivity(
                    Intent(this, CrashReportActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
                )
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    /** 当前是不是主进程；`:crash` 之类的辅助进程不需要完整初始化。 */
    private fun isMainProcess(): Boolean = runCatching {
        val current = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Application.getProcessName()
        } else {
            // API 26/27 没有 Application.getProcessName()，以前这里直接 return true，
            // 结果 `:crash` 进程也会跑 Koin、图片加载、通知协调器，报告页经常二次崩掉看不见
            slashProcProcessName()
        }
        current == null || current == packageName
    }.getOrDefault(true)

    /** 读 /proc/self/cmdline 拿当前进程名，API 26/27 上替代 Application.getProcessName()。 */
    private fun slashProcProcessName(): String? = runCatching {
        java.io.File("/proc/self/cmdline").readText().trim('\u0000', '\n', ' ')
            .takeIf { it.isNotEmpty() }
    }.getOrNull()

    private fun appVersionName(): String = runCatching {
        packageManager.getPackageInfo(packageName, 0).versionName
    }.getOrNull() ?: "?"

    private fun registerPackageChangedReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_FULLY_REMOVED)
            addDataScheme("package")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(packageChangedReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(packageChangedReceiver, filter)
        }
    }
}
