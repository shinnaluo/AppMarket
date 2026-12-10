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

class InstallForegroundService : Service(), KoinComponent {
    private val processor: InstallTaskProcessor by inject()
    private val notifications: InstallNotificationCoordinator by inject()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = ConcurrentHashMap<String, Job>()
    private val jobLock = Any()
    private var latestStartId = 0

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
                val stopId = synchronized(jobLock) {
                    jobs.remove(taskId, runningJob)
                    latestStartId.takeIf { jobs.isEmpty() }
                }
                if (stopId != null && stopSelfResult(stopId)) {
                    stopForegroundAndNotify()
                }
            }
        }
        val shouldStart = synchronized(jobLock) {
            val inserted = jobs.putIfAbsent(taskId, candidate) == null
            latestStartId = startId
            inserted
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
            wifiLock = wifi
                .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, LOCK_TAG)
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
