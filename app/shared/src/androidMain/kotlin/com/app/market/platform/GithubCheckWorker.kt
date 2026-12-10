package com.app.market.platform

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.app.market.domain.repository.GithubForkRepository
import com.app.market.domain.repository.GithubUpdateRepository
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import java.util.concurrent.TimeUnit

/**
 * 后台定时检查 GitHub 软件更新与 fork 同步。
 *
 * 对齐 G-Update 的 CheckService + GUpdateNotify / ForkNotify：
 * 先发一条低打扰的「检测中」进度通知，跑完把结果改写成可展开的清单，
 * 每条更新一行，并带「打开」「关闭」两个动作。
 */
class GithubCheckWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params), KoinComponent {

    override suspend fun doWork(): Result = runCatching {
        val context = applicationContext
        NotificationChannels.ensure(context)
        val repo = get<GithubUpdateRepository>()
        showProgress(context, "GitHub 后台检测中…")
        val items = repo.checkAll()
        repo.markChecked()
        val updates = items.filter { it.hasUpdate }.map { it.app.label.ifBlank { it.app.repo } }

        val forked = runCatching {
            val forks = get<GithubForkRepository>()
            forks.forks().getOrDefault(emptyList()).filter { it.canFastForward }
        }.getOrDefault(emptyList())

        if (updates.isEmpty() && forked.isEmpty()) {
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        } else {
            notifyResult(context, updates, forked.map { "${it.owner}/${it.repo}" })
        }
        Result.success()
    }.getOrElse {
        NotificationManagerCompat.from(applicationContext).cancel(NOTIFICATION_ID)
        Result.success()
    }

    private fun builder(context: Context): NotificationCompat.Builder =
        NotificationCompat.Builder(context, NotificationChannels.UPDATES)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)

    private fun showProgress(context: Context, text: String) {
        runCatching {
            NotificationManagerCompat.from(context).notify(
                NOTIFICATION_ID,
                builder(context)
                    .setContentTitle("GitHub 后台检测")
                    .setContentText(text)
                    .setOngoing(true)
                    .setContentIntent(openIntent(context))
                    .build(),
            )
        }
    }

    private fun notifyResult(
        context: Context,
        updates: List<String>,
        forks: List<String>,
    ) {
        val lines = buildList {
            if (updates.isNotEmpty()) {
                add("软件更新 ${updates.size} 个")
                updates.take(6).forEach { add("· $it") }
            }
            if (forks.isNotEmpty()) {
                add("fork 可快进 ${forks.size} 个")
                forks.take(6).forEach { add("· $it") }
            }
        }
        val title = when {
            updates.isNotEmpty() && forks.isNotEmpty() -> "${updates.size} 个更新 · ${forks.size} 个 fork 可快进"
            updates.isNotEmpty() -> "${updates.size} 个仓库有新版本"
            else -> "${forks.size} 个 fork 可快进"
        }
        val text = lines.firstOrNull() ?: ""
        val notification = builder(context)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(
                NotificationCompat.InboxStyle().also { style ->
                    lines.take(9).forEach(style::addLine)
                },
            )
            .setContentIntent(openIntent(context))
            .addAction(0, "打开", openIntent(context))
            .addAction(0, "关闭", dismissIntent(context))
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification) }
    }

    private fun openIntent(context: Context): PendingIntent {
        val intent = LaunchAppIntent.create(context).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_GITHUB, true)
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun dismissIntent(context: Context): PendingIntent {
        val intent = Intent(context, GithubNotifyActionReceiver::class.java).setAction(ACTION_DISMISS)
        return PendingIntent.getBroadcast(
            context,
            1,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val EXTRA_OPEN_GITHUB = "com.app.market.extra.OPEN_GITHUB"
        const val NOTIFICATION_ID = 4201
        const val ACTION_DISMISS = "com.app.market.action.DISMISS_GITHUB_NOTIFY"
        private const val WORK_NAME = "github-update-check"

        /** hours <= 0 取消；否则按间隔排一条周期任务，已有任务直接替换 */
        fun schedule(context: Context, hours: Int) {
            val manager = WorkManager.getInstance(context)
            if (hours <= 0) {
                manager.cancelUniqueWork(WORK_NAME)
                return
            }
            val request = PeriodicWorkRequestBuilder<GithubCheckWorker>(hours.toLong(), TimeUnit.HOURS)
                .setInitialDelay(hours.toLong(), TimeUnit.HOURS)
                .build()
            manager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }
    }
}

/** 通知上的「关闭」按钮：直接撤掉这条通知，不拉起界面。 */
class GithubNotifyActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == GithubCheckWorker.ACTION_DISMISS) {
            runCatching {
                NotificationManagerCompat.from(context).cancel(GithubCheckWorker.NOTIFICATION_ID)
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

/**
 * 通知点击要拉起主界面，但 shared 模块不认识 MainActivity（它在 app 模块里），
 * 由 app 模块在启动时注入一个工厂。
 */
object LaunchAppIntent {
    var factory: ((Context) -> Intent)? = null

    fun create(context: Context): Intent =
        factory?.invoke(context) ?: Intent().setPackage(context.packageName)
}
