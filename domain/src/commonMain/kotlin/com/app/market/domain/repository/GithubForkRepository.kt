package com.app.market.domain.repository

import com.app.market.domain.model.github.GithubArtifact
import com.app.market.domain.model.github.GithubFork
import kotlinx.coroutines.flow.StateFlow

/** Fork 项目跟进：列出 token 用户名下的 fork，并和上游比较提交差。 */
interface GithubForkRepository {
    val token: StateFlow<String>
    suspend fun setToken(value: String)
    suspend fun forks(onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }): Result<List<GithubFork>>

    /** 上一次 fork 对比结果：切页先铺出来。 */
    suspend fun cachedForks(): List<GithubFork>

    suspend fun saveCachedForks(forks: List<GithubFork>)

    /** 上一次对比完成的时间（毫秒），0 表示还没比过。 */
    suspend fun lastCheckedAt(): Long

    /** 只重算单个 fork 与上游的提交差（失败条目单条重试用）。 */
    suspend fun compareOne(fork: GithubFork): Result<GithubFork>

    /**
     * 按仓库类型派发打包工作流，并记下「这次派发」对应的运行。
     *
     * 返回值里带着 packRequestedAt / packRunId：后续只按这个 run id 轮询，
     * 不会把仓库里别的 Actions 运行（push 触发的 CI 等）当成打包结果。
     */
    suspend fun triggerPackage(fork: GithubFork): Result<GithubFork>

    /** 只查本 App 派发的那次运行；没派发过就直接返回原样。 */
    suspend fun refreshPackage(fork: GithubFork): Result<GithubFork>

    /** 该次运行上传的产物列表（只读，不解析压缩包）。 */
    suspend fun packArtifacts(fork: GithubFork): Result<List<GithubArtifact>>

    /** 把上游合并进 fork（落后且没有本地提交时才有意义）。 */
    suspend fun fastForward(fork: GithubFork): Result<Unit>

    /**
     * 忽略跟进的项目（`owner/repo`）：不再参与对比，也不在默认列表里出现。
     *
     * 忽略只影响这个 App 的跟进，不动 GitHub 上的仓库。
     */
    val ignoredForks: StateFlow<Set<String>>

    suspend fun ignoreFork(fullName: String)

    suspend fun restoreForkIgnore(fullName: String)
}
