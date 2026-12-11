package com.app.market.domain.repository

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

    /** 触发该 fork 的打包工作流，并把最近一次运行状态写回列表。 */
    suspend fun triggerPackage(fork: GithubFork): Result<Unit>

    suspend fun refreshPackage(fork: GithubFork): Result<GithubFork>

    /** 把上游合并进 fork（落后且没有本地提交时才有意义）。 */
    suspend fun fastForward(fork: GithubFork): Result<Unit>
}
