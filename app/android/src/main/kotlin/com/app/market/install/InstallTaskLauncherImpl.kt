package com.app.market.install

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import com.app.market.data.install.BackgroundLaunchBlockedException
import com.app.market.data.install.platform.InstallTaskLauncher

internal class InstallTaskLauncherImpl(
    private val context: Context,
) : InstallTaskLauncher {
    override fun start(taskId: String) {
        val intent = Intent(context, InstallForegroundService::class.java)
            .setAction(InstallForegroundService.ACTION_PROCESS)
            .putExtra(InstallForegroundService.EXTRA_TASK_ID, taskId)
        try {
            context.startForegroundService(intent)
        } catch (error: IllegalStateException) {
            if (!isBackgroundLaunchBlocked(error)) throw error
            // Android 12+ 禁止后台启动前台服务（国产 ROM 更严格）。这不是失败：
            // 任务数据仍在，用户回到前台就能继续，所以发一条"待继续"通知并让任务转入暂停。
            notifyBlocked()
            throw BackgroundLaunchBlockedException(
                "System blocked starting the transfer in background",
                error,
            )
        }
    }

    // 不直接引用 ForegroundServiceStartNotAllowedException，避免旧系统上的类加载问题
    private fun isBackgroundLaunchBlocked(error: IllegalStateException): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                error.javaClass.simpleName == "ForegroundServiceStartNotAllowedException"

    private fun notifyBlocked() {
        runCatching {
            NotificationManagerCompat.from(context)
                .notify(BLOCKED_NOTIFICATION_ID, InstallNotifications.backgroundBlocked(context))
        }
    }

    private companion object {
        const val BLOCKED_NOTIFICATION_ID = 4102
    }
}
