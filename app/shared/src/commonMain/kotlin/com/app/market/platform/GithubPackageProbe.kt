package com.app.market.platform

import com.app.market.domain.model.github.GithubMirror
import com.app.market.domain.repository.GithubUpdateRepository

/**
 * 「验证 APK」：下最新 Release 里的 apk，读出真实包名。
 *
 * 导入星标时手上只有 owner/repo，没有包名；而按包名判断更新是整套检测的前提。这里复用
 * 检测链路的口径（直连 / 镜像 / 令牌），能 Range 就只取清单，取不到再整包下。
 */
class GithubPackageProbe(
    private val uiPlatform: UiPlatform,
    private val repo: GithubUpdateRepository,
) {
    suspend fun probe(owner: String, repoName: String): Result<String> = runCatching {
        val asset = repo.latestApkAsset(owner, repoName).getOrThrow()
            ?: error("no release apk")
        require(asset.size <= MAX_BYTES) { "apk too large" }
        val token = repo.token.value
        val viaApi = token.isNotBlank() && asset.id > 0
        val raw = if (viaApi) {
            "https://api.github.com/repos/$owner/$repoName/releases/assets/${asset.id}"
        } else {
            asset.url
        }
        val headers = if (viaApi) {
            mapOf(
                "Accept" to "application/octet-stream",
                "Authorization" to "Bearer $token",
                "X-GitHub-Api-Version" to "2022-11-28",
            )
        } else {
            emptyMap()
        }
        val url = GithubMirror.route(raw, if (viaApi) "" else repo.mirrorPrefix.value)
        val info = uiPlatform.inspectApk(url, headers) ?: error("cannot read manifest")
        info.packageName.ifBlank { error("cannot read package name") }
    }

    private companion object {
        const val MAX_BYTES = 80L * 1024 * 1024
    }
}