package com.app.market.platform

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/**
 * GitHub 检测时的进度通知。
 *
 * 用途和 G-Update 的检测通知一致：点「检查更新」后立刻在状态栏挂一条常驻进度，
 * 检测过程中不断更新 x/N，结束后同一 id 换成结果（3 秒自动消失）。
 * Android 16 / HyperOS 3 以上走 Live Update（分段进度 + 短关键文本 + 申请晋升），
 * 系统支持时会以胶囊 / 超级岛的形式显示，不支持的机型退化成普通进度通知。
 */
internal object CheckProgressNotifier {
    private const val CHANNEL_ID = "github_check"
    private const val NOTIFICATION_ID = 4231
    private const val SEGMENT = 100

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
        ensureChannel(context)
        val builder = base(context)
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

    fun result(context: Context, title: String, text: String, autoHideSeconds: Int) {
        ensureChannel(context)
        val notification = base(context)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(false)
            .setAutoCancel(true)
            .setTimeoutAfter(autoHideSeconds.coerceAtLeast(1) * 1000L)
            .build()
        post(context, notification)
    }

    fun cancel(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID) }
    }

    private fun base(context: Context): NotificationCompat.Builder =
        NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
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

    private fun post(context: Context, notification: android.app.Notification) {
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification) }
    }
}