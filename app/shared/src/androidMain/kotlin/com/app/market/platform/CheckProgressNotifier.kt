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
    /** 前台服务也用这一条通知，进度刷新直接覆盖它，不会多出第二条常驻通知。 */
    const val NOTIFICATION_ID = 4231
    private const val SEGMENT = 100

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    /**
     * 是否升级成超级岛（Live Update）。跟着设置页的「小米超级岛优化」开关走：
     * 开关关着时只发普通低优先级通知，不申请晋升、不带短关键文本。
     */
    @Volatile
    private var liveUpdateEnabled = true

    fun setLiveUpdateEnabled(enabled: Boolean) {
        liveUpdateEnabled = enabled
    }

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

    /** 每开始/结束一轮就 +1：延迟收起时只撤自己那一轮，别把新一轮检测的通知撤掉。 */
    private var generation = 0

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "GitHub 检测进度", NotificationManager.IMPORTANCE_LOW).apply {
                description = "检查已跟踪仓库 / fork 时的进度"
                setShowBadge(false)
            },
        )
    }

    fun progress(context: Context, title: String, text: String, done: Int, total: Int) {
        if (!toggle(context, KEY_NOTIFY_PROGRESS)) return
        ensureChannel(context)
        generation++
        val builder = base(context)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setProgress(if (total > 0) total else 0, done, total <= 0)
        if (liveUpdateEnabled && Build.VERSION.SDK_INT >= 36) {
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
    fun result(context: Context, title: String, text: String, autoHideSeconds: Int) {
        // 进度通知关掉时，结果也别单独冒出来打扰
        if (!toggle(context, KEY_NOTIFY_RESULT) || !toggle(context, KEY_NOTIFY_PROGRESS)) return
        ensureChannel(context)
        val builder = base(context)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setProgress(0, 0, false)
        if (liveUpdateEnabled && Build.VERSION.SDK_INT >= 36) {
            val style = NotificationCompat.ProgressStyle()
                .setProgressSegments(listOf(NotificationCompat.ProgressStyle.Segment(SEGMENT)))
                .setProgress(SEGMENT)
                .setStyledByProgress(false)
            builder.setStyle(style)
                .setShortCriticalText("完成")
                .setRequestPromotedOngoing(true)
        }
        post(context, builder.build())
        val token = generation
        mainHandler.postDelayed({
            if (token == generation) cancel(context)
        }, autoHideSeconds.coerceAtLeast(1) * 1000L)
    }

    fun cancel(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID) }
    }

    /**
     * 前台服务启动时占位的通知。
     *
     * 切后台 / 息屏后系统会把普通后台进程的网络掐掉（DNS 直接解析失败），
     * 把检测期间的进程提到前台才能稳定联网。这条通知和进度通知共用同一个 id，
     * 进度刷新会原地覆盖它，用户看到的一条始终是检测进度。
     */
    fun foreground(context: Context, title: String, text: String): android.app.Notification {
        ensureChannel(context)
        return base(context)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setProgress(0, 0, true)
            .build()
    }

    private fun base(context: Context): NotificationCompat.Builder =
        NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setLargeIcon(appIcon(context))
            .setOnlyAlertOnce(true)
            .setContentIntent(
                android.app.PendingIntent.getActivity(
                    context,
                    0,
                    LaunchAppIntent.create(context).apply {
                        flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or
                            android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP
                        putExtra(GithubCheckReceiver.EXTRA_OPEN_GITHUB, true)
                    },
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
                ),
            )

    /** 通知右侧的大图标用应用自己的图标，超级岛胶囊里也能看到自家爪印。 */
    private fun appIcon(context: Context): Bitmap? = runCatching {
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