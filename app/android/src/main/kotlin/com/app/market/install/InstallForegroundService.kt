package com.app.market.install

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import com.app.market.data.install.platform.InstallTaskProcessor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.concurrent.ConcurrentHashMap

/**
 * 下载与安装期间唯一的前台服务：一条通知渠道、一个通知 ID、一套唤醒锁。
 *
 * 2.7.0 之前下载阶段由 data 模块的 KeepAliveService 单独占一条通知，与安装阶段的这条
 * 并存，通知栏里会同时挂着两条进度。现在两者合成一个服务，按「还有没有在跑的 job」
 * 决定起停：第一个任务把服务拉起来，最后一个任务结束才停，中间多个任务共用同一条通知，
 * 且停只能用 stopSelfResult，免得把期间新到的任务一起停掉。
 */
class InstallForegroundService : Service(), KoinComponent {
    private val processor: InstallTaskProcessor by inject()
    private val notifications: InstallNotificationCoordinator by inject()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = ConcurrentHashMap<String, Job>()
    private val jobLock = Any()

    // 下载/安装期间持有唤醒锁与 WLAN 锁：否则息屏或切后台后 CPU 进入休眠、
    // WLAN 进入省电模式，TCP 连接会静默停摆，看起来就像"被冻结"。
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onCreate() {
        super.onCreate()
        acquireTransferLocks()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // 先进入前台再校验，避免 startForegroundService 后不调 startForeground 触发 ANR 崩溃
        startForegroundCompat()
        notifications.onForegroundChanged(true)
        val taskId = intent?.getStringExtra(EXTRA_TASK_ID) ?: run {
            stopForegroundAndNotify()
            stopSelfResult(startId)
            return START_NOT_STICKY
        }
        val candidate = scope.launch(start = CoroutineStart.LAZY) {
            val runningJob = currentCoroutineContext().job
            try {
                try {
                    processor.process(taskId)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Throwable) {
                    runCatching { processor.onUnhandledFailure(taskId, error) }
                }
            } finally {
                // 先摘掉自己再看还有没有别的任务：两个条件缺一不可。
                // 只按任务数会漏掉「上一个刚收尾、新一条 startService 刚到」的空档；
                // 只按 startId 又会停掉「自己是最新那条、但更早的任务还在跑」的情况。
                val idle = synchronized(jobLock) {
                    jobs.remove(taskId, runningJob)
                    jobs.isEmpty()
                }
                // stopSelfResult 在期间有更新 startId 时返回 false：保持前台，留给那条自己收尾。
                // 原来无条件 stopSelf() 会把刚接手的新任务一起停掉，onDestroy 的 scope.cancel()
                // 再让它的记录停在 QUEUED / DOWNLOADING，表现为「刚点下载就变成已暂停」。
                if (idle && stopSelfResult(startId)) stopForegroundAndNotify()
            }
        }
        val shouldStart = synchronized(jobLock) {
            if (jobs.putIfAbsent(taskId, candidate) == null) {
                true
            } else {
                false
            }
        }
        if (shouldStart) {
            candidate.start()
        } else {
            candidate.cancel()
        }
        // 进程被系统回收后重投最后一个 intent，未完成任务可续；其余任务由任务库在下次启动时恢复
        return START_REDELIVER_INTENT
    }

    private fun startForegroundCompat() {
        val notification = notifications.foregroundNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Android 14+ 必须显式声明类型，dataSync 与清单里的声明保持一致
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun acquireTransferLocks() {
        runCatching {
            val power = getSystemService(PowerManager::class.java)
            wakeLock = power
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, LOCK_TAG)
                .apply {
                    setReferenceCounted(false)
                    acquire()
                }
        }
        runCatching {
            val wifi = applicationContext.getSystemService(WifiManager::class.java)
            // HIGH_PERF 在 API 29 起标记废弃，改用低延迟模式；26–28 仍只有旧值可用
            @Suppress("DEPRECATION")
            val mode = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            wifiLock = wifi
                .createWifiLock(mode, LOCK_TAG)
                .apply {
                    setReferenceCounted(false)
                    acquire()
                }
        }
    }

    private fun releaseTransferLocks() {
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
        runCatching { wifiLock?.takeIf { it.isHeld }?.release() }
        wakeLock = null
        wifiLock = null
    }

    private fun stopForegroundAndNotify() {
        // 让协调器接手后台兜底（终态 / 等待确认通知），并撤下前台进度条
        notifications.onForegroundChanged(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    override fun onDestroy() {
        notifications.onForegroundChanged(false)
        releaseTransferLocks()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_PROCESS = "com.app.market.action.PROCESS_INSTALL_TASK"
        const val EXTRA_TASK_ID = "install_task_id"
        private const val LOCK_TAG = "AppMarket:transfer"
        private val NOTIFICATION_ID = InstallNotifications.ONGOING_ID
    }
}
