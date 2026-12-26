package com.app.market.platform

import android.app.NotificationChannel
import android.app.NotificationManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.util.concurrent.atomic.AtomicInteger

/**
 * GitHub 检测时的进度通知，样式对齐 G-Update：
 *
 * 检测期间一条常驻通知（标题 + 「共 N 项」+ 进度），Android 16 / HyperOS 3 以上
 * 走 Live Update：分段进度 + 短关键文本（x/y）+ 申请晋升，系统支持时显示成胶囊 / 超级岛。
 * 检测结束后同一个 id 换成结果（「检测完成 · N 个可更新」），仍然以超级岛呈现，
 * 几秒后自动收起；不再另发一条带「打开 / 关闭」按钮的卡片。
 */
object CheckProgressNotifier {
    private const val CHANNEL_ID = "github_check"
    private const val NOTIFICATION_ID = 4231

    /**
     * 前台服务的「合规通知」单独一条渠道一条 id，和进度/结果（超级岛那条）分开。
     *
     * 对齐 G-Update：前台服务通知只是系统要求，低优先级、无声、无角标，
     * 混进进度那条会让超级岛/结果卡多出一次闪烁，用户关掉进度通知时也会连带出问题。
     */
    private const val BUSY_CHANNEL_ID = "github_check_busy"
    private const val BUSY_NOTIFICATION_ID = 4230
    private const val SEGMENT = 100
    private const val PROGRESS_MIN_INTERVAL_MS = 300L

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    /**
     * 设置页的「检测进度通知」「检测结果通知」。
     *
     * 开关落在本地 SharedPreferences 里而不是内存字段：后台定时检测是另一个进程冷启动的，
     * 那会儿读不到设置页的异步偏好，只能读这份同步镜像。关掉只是不发通知，检测本身照常跑。
     */
    private const val TOGGLE_PREFS = "github_check"
    private const val KEY_NOTIFY_PROGRESS = "notify_progress"
    private const val KEY_NOTIFY_RESULT = "notify_result"

    fun setToggles(context: Context, progress: Boolean, result: Boolean) {
        runCatching {
            context.getSharedPreferences(TOGGLE_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_NOTIFY_PROGRESS, progress)
                .putBoolean(KEY_NOTIFY_RESULT, result)
                .apply()
        }
    }

    private fun toggle(context: Context, key: String): Boolean = runCatching {
        context.getSharedPreferences(TOGGLE_PREFS, Context.MODE_PRIVATE).getBoolean(key, true)
    }.getOrDefault(true)

    /**
     * 每开始/结束一轮就 +1：延迟收起时只撤自己那一轮，别把新一轮检测的通知撤掉。
     *
     * 必须是原子计数器，光挂 @Volatile 不够：`progress()` / `result()` 由 12 路并发检测协程
     * 在 IO 线程上同时调用，而 `int++` 是「读-改-写」，两路同时进来会算出同一个值，
     * 于是两条通知共用一个令牌 —— 前一轮的定时器会把后一轮刚贴出来的通知撤掉，
     * 用户那边同样表现为「进度条闪一下就没了」。原子自增保证令牌严格递增、不会撞号。
     */
    private val generation = AtomicInteger(0)

    /** 上一条进度通知的指纹：同一进度重复上报时直接丢掉，少一次系统重绘。 */
    private var lastProgressKey: String? = null

    /**
     * 结果卡的兜底收起任务。
     *
     * `result()` 自己的定时器带 generation 令牌：只要 6 秒内有新一轮进度/结果贴上来，
     * 旧令牌作废、什么都不撤——这本来是为了「别把新一轮的通知撤掉」，可结果卡的
     * `setOngoing(true)` 又让用户划不掉。于是「Fork 检测完成后紧跟一轮复查」这种常见
     * 时序下，那条「检测完成」会永久挂在通知栏里（用户报的就是这个）。
     * 这里给每一张结果卡再挂一条不认令牌、只认「当前仍是结果卡」的兜底收起。
     */
    private var pendingFallback: Runnable? = null

    /** 最近一次贴出来的是不是结果卡：前台服务被看门狗掐掉时，据此决定要不要顺手清掉通知。 */
    @Volatile
    private var resultShown = false

    /** 进度通知的最小间隔：12 路并发检测会一秒内推好几次，系统侧每次都重绘超级岛。 */
    private var lastProgressAt = 0L

    /**
     * 渠道名不再写死中文：英文系统下通知设置里冒出一句中文很突兀。
     *
     * 这里每次调用都重新 create 一次（同一 id）：系统会更新渠道名称与说明，
     * 但不会重置用户自己调过的开关，所以老用户改名后设置不丢。
     */
    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.localized("GitHub 检测进度", "GitHub check progress"),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = context.localized(
                    "检查已跟踪仓库 / fork 时的进度",
                    "Progress while checking tracked repositories and forks",
                )
                setShowBadge(false)
            },
        )
    }

    fun progress(context: Context, title: String, text: String, done: Int, total: Int, tab: Int? = null) {
        if (!toggle(context, KEY_NOTIFY_PROGRESS)) return
        val key = "$title|$text|$done|$total"
        val now = android.os.SystemClock.elapsedRealtime()
        // 去重指纹和节流时间戳同样是多线程共用的：不加锁时两路并发会同时通过检查各贴一条，
        // 或者把 lastProgressAt 改成对方更早的读数让节流失效。这一小段放在锁里，
        // 顺带让「贴进度」与「贴结果」的令牌自增严格串行。
        synchronized(this) {
            if (key == lastProgressKey) return
            if (done < total && now - lastProgressAt < PROGRESS_MIN_INTERVAL_MS) return
            lastProgressKey = key
            lastProgressAt = now
            generation.incrementAndGet()
        }
        ensureChannel(context)
        resultShown = false
        // 新一轮检测已经把结果卡顶掉了，旧卡的兜底收起不该再动手
        cancelFallback()
        val builder = base(context, tab)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setProgress(if (total > 0) total else 0, done, total <= 0)
        if (Build.VERSION.SDK_INT >= 36) {
            val style = NotificationCompat.ProgressStyle()
                .setProgressSegments(listOf(NotificationCompat.ProgressStyle.Segment(SEGMENT)))
                .setStyledByProgress(true)
            if (total > 0) {
                style.setProgress((done * SEGMENT) / total.coerceAtLeast(1))
            } else {
                style.setProgressIndeterminate(true)
            }
            builder.setStyle(style)
                .setShortCriticalText(if (total > 0) "$done/$total" else text.take(4))
                .setRequestPromotedOngoing(true)
        }
        post(context, builder.build())
    }

    /**
     * 检测结束：保持同一条超级岛，换成结果文案，[autoHideSeconds] 秒后自动撤掉。
     * 用 ongoing + 主动 cancel，避免系统给结果卡加上「打开 / 关闭」两个按钮。
     */
    fun result(
        context: Context,
        title: String,
        text: String,
        autoHideSeconds: Int,
        tab: Int? = null,
        criticalText: String = "",
    ): Boolean {
        // 只看「检测结果通知」这一个开关：设置页给的是两个独立开关，
        // 之前把结果绑在进度开关上，用户单开结果、关掉进度就什么也收不到。
        // 返回 false 让调用方知道没发出去，好把 ongoing 的进度条撤掉。
        if (!toggle(context, KEY_NOTIFY_RESULT)) return false
        // 结果卡也占一个 generation：两轮检测前后脚结束时，前一条的自动收起定时器
        // 不该把后一条刚贴出来的结果卡提前撤掉（以前两条共用一个 token 就会这样）
        val token = synchronized(this) {
            lastProgressKey = null
            generation.incrementAndGet()
        }
        resultShown = true
        ensureChannel(context)
        val builder = base(context, tab)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setProgress(0, 0, false)
        if (Build.VERSION.SDK_INT >= 36) {
            val style = NotificationCompat.ProgressStyle()
                .setProgressSegments(listOf(NotificationCompat.ProgressStyle.Segment(SEGMENT)))
                .setProgress(SEGMENT)
                .setStyledByProgress(false)
            builder.setStyle(style)
                .setShortCriticalText(criticalText.take(4).ifBlank { "完成" })
                .setRequestPromotedOngoing(true)
        }
        post(context, builder.build())
        mainHandler.postDelayed({
            if (token == generation.get()) cancel(context)
        }, autoHideSeconds.coerceAtLeast(1) * 1000L)
        // 上面那条定时器会被后续任何一次上报作废；兜底这条只认「当前还是结果卡」，
        // 保证结果卡最多多留几秒，不会永久挂在通知栏
        scheduleFallback(context, autoHideSeconds)
        return true
    }

    /**
     * 给结果卡挂一条兜底收起：比自动收起晚几秒，期间只要贴了新的进度/结果就自行作废。
     *
     * 只撤「仍然是结果卡」的通知，正在跑的进度卡一律不碰。
     */
    fun scheduleFallback(context: Context, autoHideSeconds: Int) {
        cancelFallback()
        val appContext = context.applicationContext
        val task = Runnable {
            pendingFallback = null
            if (resultShown) cancel(appContext)
        }
        pendingFallback = task
        mainHandler.postDelayed(task, (autoHideSeconds.coerceAtLeast(1) + 3) * 1000L)
    }

    /** 撤掉待执行的兜底收起（新一轮上报/主动清进度时调用）。 */
    fun cancelFallback() {
        pendingFallback?.let {
            mainHandler.removeCallbacks(it)
            pendingFallback = null
        }
    }

    /** 服务彻底退出时的兜底：卡在 25/25 的那条 ongoing 通知不该留在通知栏里。 */
    fun cancelIfNoResult(context: Context) {
        if (!resultShown) cancel(context)
    }

    fun cancel(context: Context) {
        lastProgressKey = null
        // 通知已经撤了，兜底收起没有意义，别留一个空跑的任务
        cancelFallback()
        runCatching { NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID) }
    }

    fun ensureBusyChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                BUSY_CHANNEL_ID,
                context.localized("检测中的前台服务", "Check running in background"),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = context.localized(
                    "切后台继续检测所需的最低优先级通知",
                    "Low-priority notification that keeps checks running in the background",
                )
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            },
        )
    }

    /** 渠道名这类系统 UI 文案不走 compose 资源，按当前系统语言就地取一版。 */
    private fun Context.localized(zh: String, en: String): String =
        if (resources.configuration.locales[0].language.startsWith("zh")) zh else en

    /**
     * 前台服务必须挂一条通知，这里只做「合规产物」：低优先级、无声、无角标。
     * 真正的进度还是走 [progress] 那条（超级岛）。
     */
    fun busy(context: Context, title: String, text: String, tab: Int? = null): android.app.Notification {
        ensureBusyChannel(context)
        return NotificationCompat.Builder(context, BUSY_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(contentIntent(context, tab))
            .build()
    }

    /** 检测结束：把前台服务那条合规通知一并撤掉，不留残迹。 */
    fun cancelBusy(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(BUSY_NOTIFICATION_ID) }
    }

    internal fun busyNotificationId(): Int = BUSY_NOTIFICATION_ID

    private fun base(context: Context, tab: Int? = null): NotificationCompat.Builder =
        NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setLargeIcon(appIcon(context))
            .setOnlyAlertOnce(true)
            .setContentIntent(contentIntent(context, tab))

    /**
     * 点通知要落到对应的子页：以前点「Fork 检测完成」只会打开首页默认的「应用更新」，
     * 用户还得自己再切一次，等于白点。这里把目标子页塞进 Intent，
     * 由 MainActivity 解析后投给 [com.app.market.ui.navigation.SoftwareTabRequest]。
     */
    private fun contentIntent(context: Context, tab: Int?) = android.app.PendingIntent.getActivity(
        context,
        0,
        LaunchAppIntent.create(context).apply {
            flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or
                android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (tab != null) putExtra(com.app.market.ui.navigation.SoftwareTabRequest.EXTRA_TAB, tab)
        },
        android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
    )

    /** 通知右侧的大图标用应用自己的图标，超级岛胶囊里也能看到自家爪印。 */
    @Volatile
    private var appIconCache: Bitmap? = null

    private fun appIcon(context: Context): Bitmap? {
        // 一轮检测要发几十条进度，位图只画一次，别每次重新分配
        appIconCache?.let { return it }
        val built = buildAppIcon(context)
        appIconCache = built
        return built
    }

    private fun buildAppIcon(context: Context): Bitmap? = runCatching {
        val drawable = context.packageManager.getApplicationIcon(context.packageName)
        val size = (context.resources.displayMetrics.density * 96).toInt().coerceAtLeast(96)
        Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { bitmap ->
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, size, size)
            drawable.draw(canvas)
        }
    }.getOrNull()

    private fun post(context: Context, notification: android.app.Notification) {
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification) }
    }
}