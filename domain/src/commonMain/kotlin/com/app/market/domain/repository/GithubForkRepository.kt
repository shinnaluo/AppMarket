package com.app.market.domain.repository

import com.app.market.domain.model.github.GithubFork
import kotlinx.coroutines.flow.StateFlow

/** Fork 项目跟进：列出 token 用户名下的 fork，并和上游比较提交差。 */
interface GithubForkRepository {
    val token: StateFlow<String>
    suspend fun setToken(value: String)
    suspend fun forks(): Result<List<GithubFork>>
}
