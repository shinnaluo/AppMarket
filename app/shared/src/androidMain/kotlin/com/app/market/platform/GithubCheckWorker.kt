package com.app.market.platform

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.app.market.platform.LaunchAppIntent
import com.app.market.domain.repository.GithubUpdateRepository
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import java.util.concurrent.TimeUnit

/**
 * 后台定时检查 GitHub 软件更新。
 *
 * 对应 G-Update 的 CheckService：每隔若干小时静默跑一次所有已跟踪仓库，
 * 发现有新版本就发一条可点击的通知，点开直接进「软件 · GitHub 软件更新」。
 */
class GithubCheckWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params), KoinComponent {

    override suspend fun doWork(): Result = runCatching {
        val repo = get<GithubUpdateRepository>()
        val items = repo.checkAll()
        repo.markChecked()
        val updates = items.filter { it.hasUpdate }
        if (updates.isNotEmpty()) {
            notify(updates.map { it.app.label.ifBlank { it.app.repo } })
        }
        Result.success()
    }.getOrElse { Result.success() } // 失败也当成功，别让系统指数退避到很久以后

    private fun notify(names: List<String>) {
        val context = applicationContext
        NotificationChannels.ensure(context)
        val intent = LaunchAppIntent.create(context).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_GITHUB, true)
        }
        val pending = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val summary = if (names.size <= 3) {
            names.joinToString("、")
        } else {
            names.take(3).joinToString("、") + " 等 ${names.size} 个"
        }
        val notification = NotificationCompat.Builder(context, NotificationChannels.UPDATES)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("${names.size} 个仓库有新版本")
            .setContentText(summary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(summary))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val EXTRA_OPEN_GITHUB = "com.app.market.extra.OPEN_GITHUB"
        private const val NOTIFICATION_ID = 4201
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
            manager.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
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
            description = "后台检查到已跟踪仓库有新版本时提醒"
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
