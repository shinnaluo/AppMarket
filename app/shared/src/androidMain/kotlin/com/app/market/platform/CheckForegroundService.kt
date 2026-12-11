package com.app.market.platform

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager

/**
 * 检测期间的前台服务：只为「别被系统掐网」而存在。
 *
 * 之前检测跑在 ViewModel 的协程里，用户把应用切到后台 / 息屏，系统会把进程当普通后台应用限网，
 * 一次 DNS 解析失败就被写成「网络不可达」，整页 fork 全红——而且真实原因看起来像网络坏了。
 * 挂一个 dataSync 前台服务 + 部分唤醒锁，进程保持前台优先级，切后台也能继续把这一轮跑完。
 *
 * 不自己发通知内容：和 CheckProgressNotifier 共用同一条通知（同一个 id），
 * 进度回调刷新的是同一条，收尾时系统把它交给结果通知。
 */
class CheckForegroundService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private val handler = Handler(Looper.getMainLooper())
    private val watchdog = Runnable { stopSelf() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val title = intent?.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "GitHub" }
        val text = intent?.getStringExtra(EXTRA_TEXT).orEmpty()
        runCatching {
            // Android 12+ 必须在 5 秒内把通知挂上去，失败就退化成普通后台任务，不影响功能
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    CheckProgressNotifier.NOTIFICATION_ID,
                    CheckProgressNotifier.foreground(this, title, text),
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
            } else {
                startForeground(
                    CheckProgressNotifier.NOTIFICATION_ID,
                    CheckProgressNotifier.foreground(this, title, text),
                )
            }
        }
        acquireLock()
        // 兜底：万一上层没调 stop（进程被杀、异常中断），最多 6 分钟自己收
        handler.removeCallbacks(watchdog)
        handler.postDelayed(watchdog, WATCHDOG_MS)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(watchdog)
        releaseLock()
        // DETACH：把通知留给收尾的结果通知，别跟着服务一起消失
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_DETACH)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(false)
            }
        }
        super.onDestroy()
    }

    private fun acquireLock() {
        if (wakeLock?.isHeld == true) return
        runCatching {
            val power = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AppMarket:check-fgs").apply {
                setReferenceCounted(false)
                acquire(WATCHDOG_MS)
            }
        }
    }

    private fun releaseLock() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wakeLock = null
    }

    companion object {
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_TEXT = "text"
        private const val WATCHDOG_MS = 6L * 60L * 1000L

        /** 开始/更新一轮检测：应用在前台时由用户操作触发，符合前台服务的启动限制。 */
        fun start(context: Context, title: String, text: String) {
            runCatching {
                val intent = Intent(context, CheckForegroundService::class.java)
                    .putExtra(EXTRA_TITLE, title)
                    .putExtra(EXTRA_TEXT, text)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, CheckForegroundService::class.java)) }
        }
    }
}