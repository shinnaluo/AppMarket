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
 * 检测期间的前台服务：只为「别被系统冻结 / 掐网」而存在。
 *
 * 做法对齐 G-Update 的 CheckService：
 * - 检测一开始就 startForegroundService，进程离开 cached 状态，切后台、锁屏都不会被 freezer 挂起；
 * - 通知走独立的低优先级渠道（无声、无角标），只是系统要求的合规产物，进度仍由超级岛那条负责；
 * - 8 分钟看门狗，万一某次检测卡死，服务自己退出，不会一直挂着占 CPU；
 * - 检测结束立刻 stopService，应用回到普通后台，该冻结就冻结。
 *
 * 之前检测只跑在 ViewModel 的协程里，切后台后进程被当普通后台应用处理，
 * DNS 解析直接失败（No address associated with hostname），整页 fork 全红。
 */
class CheckForegroundService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private val handler = Handler(Looper.getMainLooper())
    private val watchdog = Runnable { stopSelf() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val title = intent?.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "GitHub" }
        val text = intent?.getStringExtra(EXTRA_TEXT).orEmpty()
        val notification = CheckProgressNotifier.busy(this, title, text)
        runCatching {
            // Android 12+ 必须在 5 秒内把通知挂上去
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    CheckProgressNotifier.busyNotificationId(),
                    notification,
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
            } else {
                startForeground(CheckProgressNotifier.busyNotificationId(), notification)
            }
        }
        acquireLock()
        handler.removeCallbacks(watchdog)
        handler.postDelayed(watchdog, WATCHDOG_MS)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(watchdog)
        releaseLock()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        }
        // 合规通知跟着服务一起消失，进度/结果那条不受影响
        CheckProgressNotifier.cancelBusy(this)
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

        /** 对齐 G-Update 的 8 分钟看门狗。 */
        private const val WATCHDOG_MS = 8L * 60L * 1000L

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