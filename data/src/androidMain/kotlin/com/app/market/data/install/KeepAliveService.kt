package com.app.market.data.install

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import java.util.concurrent.atomic.AtomicInteger

/**
 * 让进程在「下载 / 批量检测」期间不被系统冻结。
 *
 * 起因：应用一切到后台就被判定为 cached，小米的冻结机制会挂起进程，自家的 socket 全部停住，
 * 表现就是「退到后台下载不动、检测卡住」。系统允许的唯一声明方式是前台服务：任务开始起、
 * 结束立刻停，只在真正干活的这几分钟占着，不常驻。
 */
class KeepAliveService : Service() {

    private var lock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val label = intent?.getStringExtra(EXTRA_LABEL).orEmpty().ifBlank { "正在后台处理" }
        val detail = intent?.getStringExtra(EXTRA_DETAIL).orEmpty()
        try {
            val notification = build(label, detail)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (error: Throwable) {
            // 通知权限被拒、或后台限制不允许，都不能把任务本身带崩
            stopSelf()
            return START_NOT_STICKY
        }
        holdWakeLock()
        return START_NOT_STICKY
    }

    private fun build(label: String, detail: String): Notification {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            manager.getNotificationChannel(CHANNEL_ID) == null
        ) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "后台任务", NotificationManager.IMPORTANCE_LOW).apply {
                    setShowBadge(false)
                    enableVibration(false)
                },
            )
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle(label)
            .setContentText(detail.ifBlank { "任务进行中，退出应用也会继续" })
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    /** 前台服务挡得住进程冻结，但屏幕一灭网络仍可能被挂起，所以同时拿一把带超时的部分唤醒锁。 */
    private fun holdWakeLock() {
        try {
            if (lock?.isHeld == true) return
            val power = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            lock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AppMarket:keepalive").apply {
                setReferenceCounted(false)
                acquire(TIMEOUT_MS + 60_000L)
            }
        } catch (_: Throwable) {
        }
    }

    override fun onDestroy() {
        try {
            if (lock?.isHeld == true) lock?.release()
        } catch (_: Throwable) {
        }
        lock = null
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "app_background_work"
        private const val NOTIFICATION_ID = 4402
        private const val EXTRA_LABEL = "label"
        private const val EXTRA_DETAIL = "detail"
        private const val TIMEOUT_MS = 60L * 60L * 1000L
        private val holders = AtomicInteger()

        fun begin(context: Context?, label: String, detail: String = "") {
            if (context == null) return
            holders.incrementAndGet()
            val intent = Intent(context, KeepAliveService::class.java)
                .putExtra(EXTRA_LABEL, label)
                .putExtra(EXTRA_DETAIL, detail)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: Throwable) {
                holders.decrementAndGet()
            }
        }

        fun end(context: Context?) {
            if (context == null) return
            if (holders.decrementAndGet() > 0) return
            holders.set(0)
            try {
                context.stopService(Intent(context, KeepAliveService::class.java))
            } catch (_: Throwable) {
            }
        }
    }
}
