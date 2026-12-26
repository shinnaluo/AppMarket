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
        // 一次检测 = 一个会话。多个检测可能同时在跑（比如「应用更新」与「Fork 跟进」），
        // 只有全部会话都结束，服务才真正退出；否则先结束的那个会把还在跑的另一个一起停掉，
        // 进程瞬间退回 cached，DNS 又开始解析失败——正是「切后台就红一片」的复现路径。
        // 会话登记只在 companion 的 start()/stop() 里维护，这里不再重复加：startForegroundService
        // 到本回调投递之间存在竞态，若 stop() 已先把会话摘掉，这里再补加一次会留下无人再撤的
        // 幽灵会话，服务只能等 8 分钟看门狗才能退。
        val session = intent?.getStringExtra(EXTRA_SESSION)?.takeIf { it.isNotBlank() }
        // 前台服务这条是「合规产物」，别再显示一次进度数字：
        // 它只在启动时写一次文案，之后不跟随进度，通知栏就会挂着一条永远停在 0/25 的
        // 「Fork 检测中」，跟真正在走的那条并排，看着像两轮检测卡在一起。
        // 标题用应用名、内容用检测名，语义固定，也跟进度那条区分开。
        val sessionTitle = intent?.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "GitHub" }
        val appLabel = runCatching {
            packageManager.getApplicationLabel(applicationInfo).toString()
        }.getOrDefault("AppMarket")
        val notification = CheckProgressNotifier.busy(
            this,
            appLabel,
            sessionTitle,
            session?.let(com.app.market.ui.navigation.SoftwareTabRequest::forSession),
        )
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
        // 合规通知跟着服务一起消失
        CheckProgressNotifier.cancelBusy(this)
        // 服务退出说明这一轮检测彻底结束了。正常流程里结果卡刚贴出来（resultShown），
        // 这里不动它；只有看门狗超时、进程被系统回收这类「没走到结果上报」的情况，
        // 才会留一条 ongoing 的进度通知，系统不允许用户划掉，只能在这里收掉。
        CheckProgressNotifier.cancelIfNoResult(this)
        synchronized(sessions) { sessions.clear() }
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
        private const val EXTRA_SESSION = "session"

        /** 对齐 G-Update 的 8 分钟看门狗。 */
        private const val WATCHDOG_MS = 8L * 60L * 1000L

        /** 正在跑的检测会话（更新页 / Fork 页 / 定时检查各算一个）。 */
        private val sessions = mutableSetOf<String>()

        /** 开始/更新一轮检测：应用在前台时由用户操作触发，符合前台服务的启动限制。 */
        fun start(context: Context, session: String, title: String, text: String) {
            synchronized(sessions) { sessions += session }
            val started = runCatching {
                val intent = Intent(context, CheckForegroundService::class.java)
                    .putExtra(EXTRA_SESSION, session)
                    .putExtra(EXTRA_TITLE, title)
                    .putExtra(EXTRA_TEXT, text)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }.isSuccess
            // 起不来（比如后台被系统拦住）就把这条会话摘掉：留着会成为幽灵会话，
            // 之后别的检测结束时 isRunningExcept 永远为真，进度通知撤不掉、服务也停不了。
            if (!started) synchronized(sessions) { sessions -= session }
        }

        /** 结束一个会话：还有别的检测在跑就不停服务，只是把这一路摘掉。 */
        fun stop(context: Context, session: String) {
            val idle = synchronized(sessions) {
                sessions -= session
                sessions.isEmpty()
            }
            if (idle) runCatching { context.stopService(Intent(context, CheckForegroundService::class.java)) }
        }

        /** 除了 [session] 之外还有没有别的检测在跑：用来决定要不要撤掉进度通知。 */
        fun isRunningExcept(session: String): Boolean = synchronized(sessions) { sessions.any { it != session } }
    }
}