package com.app.market.platform

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.app.market.domain.repository.GithubForkRepository
import com.app.market.domain.repository.GithubUpdateRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 后台定时检查：用系统闹钟（AlarmManager）排，不引入 WorkManager。
 *
 * 之前用 WorkManager 版本会导致启动即闪退（它自带 startup/room 初始化，和
 * Compose Multiplatform 的 androidx 依赖叠在一起不稳），所以换成系统闹钟 +
 * BroadcastReceiver 的方案：开机后由 BOOT_COMPLETED 重新排一次。
 */
/** 单次后台检测的硬上限，超时即放锁。 */
private const val WATCHDOG_MS = 6L * 60L * 1000L

object GithubCheckAlarm {
    private const val PREFS = "github_check"
    private const val KEY_HOURS = "hours"
    private const val REQUEST_CODE = 4210
    const val ACTION_CHECK = "com.app.market.action.CHECK_GITHUB"
    fun schedule(context: Context, hours: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_HOURS, hours).apply()
        if (hours <= 0) {
            cancel(context)
            return
        }
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        val interval = hours * 60L * 60L * 1000L
        runCatching {
            manager.setInexactRepeating(
                AlarmManager.RTC_WAKEUP,
                System.currentTimeMillis() + interval,
                interval,
                pending(context),
            )
        }
    }

    fun cancel(context: Context) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        runCatching { manager.cancel(pending(context)) }
    }

    /** 开机后重新排：系统闹钟不会跨重启保留。 */
    fun rescheduleFromPrefs(context: Context) {
        val hours = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_HOURS, 0)
        if (hours > 0) schedule(context, hours)
    }

    private fun pending(context: Context): PendingIntent {
        val intent = Intent(context, GithubCheckReceiver::class.java).setAction(ACTION_CHECK)
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

/** 闹钟到点 / 开机：跑一次检查，结果用通知呈现。 */
class GithubCheckReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            -> {
                GithubCheckAlarm.rescheduleFromPrefs(context)
            }
            GithubCheckAlarm.ACTION_CHECK -> {
                val appContext = context.applicationContext
                val pending = goAsync()
                // 拿一把带超时的部分唤醒锁：接收器只保证被拉起，屏幕一灭网络仍会被挂起，
                // 检测会停在半路（G-Update 的 CheckService 里对这一点有同样处理）。
                val power = appContext.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
                val lock = runCatching {
                    power?.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "AppMarket:check")
                        ?.apply { setReferenceCounted(false); acquire(WATCHDOG_MS) }
                }.getOrNull()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        runCheck(appContext)
                    } catch (_: Throwable) {
                        // 后台任务失败不该影响系统，静默收尾
                    } finally {
                        runCatching { if (lock?.isHeld == true) lock.release() }
                        pending.finish()
                    }
                }
            }
        }
    }

    private suspend fun runCheck(context: Context) {
        NotificationChannels.ensure(context)
        val repo = org.koin.core.context.GlobalContext.get().get<GithubUpdateRepository>()
        val trackedCount = runCatching { repo.tracked.value.size }.getOrDefault(0)
        CheckProgressNotifier.progress(
            context,
            "GitHub 检测中",
            "后台检测，共 $trackedCount 项",
            0,
            trackedCount,
        )
        val items = repo.checkAll()
        repo.markChecked()
        val updates = items.filter { it.hasUpdate }.map { it.app.label.ifBlank { it.app.repo } }
        val forks = runCatching {
            org.koin.core.context.GlobalContext.get().get<GithubForkRepository>()
                .forks().getOrDefault(emptyList())
                .filter { it.canFastForward }
                .map { "${it.owner}/${it.repo}" }
        }.getOrDefault(emptyList())
        if (updates.isEmpty() && forks.isEmpty()) {
            CheckProgressNotifier.result(context, "GitHub 检测完成", "全部 ${items.size} 都已最新", 6)
        } else {
            CheckProgressNotifier.result(
                context,
                "GitHub 检测完成",
                buildString {
                    append("全部 ${items.size}")
                    if (updates.isNotEmpty()) append(" · ${updates.size} 个可更新")
                    if (forks.isNotEmpty()) append(" · ${forks.size} 个 fork 可快进")
                },
                8,
            )
        }
    }

    companion object {
        const val EXTRA_OPEN_GITHUB = "com.app.market.extra.OPEN_GITHUB"
        const val NOTIFICATION_ID = 4201
        const val ACTION_DISMISS = "com.app.market.action.DISMISS_GITHUB_NOTIFY"
    }
}

/** 通知上的「关闭」按钮：直接撤掉这条通知。 */
class GithubNotifyActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == GithubCheckReceiver.ACTION_DISMISS) {
            runCatching {
                NotificationManagerCompat.from(context).cancel(GithubCheckReceiver.NOTIFICATION_ID)
            }
        }
    }
}

/** 通知渠道：更新提醒（低打扰，不响铃）。 */
object NotificationChannels {
    const val UPDATES = "github_updates"

    fun ensure(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(UPDATES) != null) return
        val channel = NotificationChannel(
            UPDATES,
            "GitHub 更新提醒",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "后台检查到已跟踪仓库有新版本、或 fork 可快进时提醒"
            setShowBadge(true)
        }
        manager.createNotificationChannel(channel)
    }
}

/** 通知点击要拉起主界面；shared 不认识 MainActivity，由 app 模块注入工厂。 */
object LaunchAppIntent {
    var factory: ((Context) -> Intent)? = null

    fun create(context: Context): Intent =
        factory?.invoke(context) ?: Intent().setPackage(context.packageName)
}
