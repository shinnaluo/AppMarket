package com.app.market.data.install

import android.content.Context
import com.app.market.data.install.network.ArtifactSourceReader
import com.app.market.data.install.storage.ArtifactStagingStore
import com.app.market.domain.model.install.InstallRequest
import com.app.market.domain.model.install.InstallSource
import java.io.File

/** 把请求的全部远端 artifact 断点续传暂存到本地，返回与 artifacts 对齐的暂存文件（本地源为 null）。 */
internal class PackageStagingDownloader(
    private val context: Context,
    private val sourceReader: ArtifactSourceReader,
    private val staging: ArtifactStagingStore,
) {
    private val preflight = ApkPreflightCheck(context)

    /**
     * [extraCopies] 是暂存之外、除安装会话那份以外还要同时占盘的完整副本数
     * （标准安装开着「保存到下载目录」时为 1）。第三方安装器只有一份拷贝，传默认 0。
     */
    suspend fun stage(
        request: InstallRequest,
        extraCopies: Int = 0,
        onProgress: suspend (completed: Long, total: Long) -> Unit,
    ): List<File?> {
        val remoteBytes = request.artifacts.filter { it.source !is InstallSource.Local }.sumOf { it.size }
        staging.ensureSpaceFor(request.id, remoteBytes, copies = 2 + extraCopies)
        // 分母按 artifact 维护而非一次算死：增量降级为全量时对应项会从补丁大小切到整包大小
        val totals = LongArray(request.artifacts.size) { request.artifacts[it].transferSize }
        val transferred = LongArray(request.artifacts.size)
        var lastProgressMarker = -1L
        val staged = request.artifacts.mapIndexed { index, artifact ->
            if (artifact.source is InstallSource.Local) return@mapIndexed null
            val target = staging.artifactFile(request.id, index, artifact.name)
            sourceReader.stage(artifact, target, staging.patchFile(request.id, index)) { bytes, artifactTotal ->
                transferred[index] = bytes
                totals[index] = artifactTotal
                val completed = transferred.sum()
                val total = if (totals.all { it > 0L }) totals.sum() else -1L
                val marker = if (total > 0L) {
                    (completed.coerceAtMost(total) * 100L) / total
                } else {
                    completed / PROGRESS_STEP_BYTES
                }
                if (marker != lastProgressMarker) {
                    lastProgressMarker = marker
                    onProgress(completed, total)
                }
            }
            target
        }
        // 有些 Release 只发 zip（里面才是 apk）：这里就地解开，
        // 后面的校验 / 安装会话 / 保存副本都直接拿到真 APK，用户不用自己解压再装
        val resolved = staged.map { file ->
            file?.let(::unwrapZipIfNeeded)
        }
        // 暂存完整后立刻做安装前校验：包名 / 签名 / minSdk 任一不对就在这里失败，
        // 既不会落到公共下载目录，也不会进入安装会话
        preflight.verify(request, resolved)
        return resolved
    }

    /**
     * 暂存文件是 zip 且里面有 apk 时，解出来顶替它；解不出就保留原文件，
     * 让安装前校验给出「不是有效的安装包」的失败，而不是悄悄吞掉。
     */
    private fun unwrapZipIfNeeded(file: File): File {
        if (!file.isFile || !ZipApkExtractor.looksLikeZip(file)) return file
        val name = file.name
        val apkName = when {
            name.endsWith(".zip", ignoreCase = true) -> name.dropLast(4) + ".apk"
            else -> "$name.apk"
        }
        if (!apkName.endsWith(".apk", ignoreCase = true)) return file
        val target = File(file.parentFile, apkName)
        if (!ZipApkExtractor.extractFirstApk(file, target)) {
            target.delete()
            return file
        }
        file.delete()
        return target
    }

    fun clear(taskId: String) = staging.clear(taskId)

    private companion object {
        const val PROGRESS_STEP_BYTES = 1024L * 1024L
    }
}
