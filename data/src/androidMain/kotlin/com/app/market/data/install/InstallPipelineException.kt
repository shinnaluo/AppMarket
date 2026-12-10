package com.app.market.data.install

import com.app.market.domain.model.install.InstallFailureCode

internal class InstallPipelineException(
    val code: InstallFailureCode,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * 应用处于后台时被系统拒绝启动前台服务（Android 12+ 后台启动限制，国产 ROM 更严格）。
 *
 * 这不是真正的失败：任务数据仍在，用户把应用拉回前台就能继续。调用方应把任务置为暂停而不是失败。
 */
class BackgroundLaunchBlockedException(
    message: String,
    cause: Throwable? = null,
) : IllegalStateException(message, cause)

internal fun Throwable.toInstallFailure(): InstallPipelineException =
    generateSequence(this as Throwable?) { it.cause }
        .filterIsInstance<InstallPipelineException>()
        .firstOrNull()
        ?: toDirectInstallFailure()

private fun Throwable.toDirectInstallFailure(): InstallPipelineException = when (this) {
    is InstallPipelineException -> this
    is kotlinx.coroutines.CancellationException -> InstallPipelineException(
        InstallFailureCode.CANCELLED,
        message ?: "Installation cancelled",
        this,
    )

    is java.net.SocketTimeoutException,
    is java.net.UnknownHostException,
    is java.net.ConnectException -> InstallPipelineException(
        InstallFailureCode.NETWORK,
        message ?: "Network request failed",
        this,
    )

    is java.io.IOException -> InstallPipelineException(
        InstallFailureCode.STORAGE,
        message ?: "I/O operation failed",
        this,
    )

    else -> InstallPipelineException(
        InstallFailureCode.UNKNOWN,
        message ?: this::class.simpleName.orEmpty(),
        this,
    )
}
