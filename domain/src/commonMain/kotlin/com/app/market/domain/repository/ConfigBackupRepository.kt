package com.app.market.domain.repository

/** 导入结果，用于给用户一句明确的反馈。 */
data class BackupImportResult(
    val tracked: Int = 0,
    val skipped: Int = 0,
    val settings: Int = 0,
    val token: Boolean = false,
)

/**
 * 配置备份，格式对齐 G-Update 的 gupdate.backup/v1 + gupdate.github.tracked/v4，
 * 两边的文件可以互相导入（AppMarket 只认 github_repository 条目）。
 */
interface ConfigBackupRepository {
    /** @param includeToken 是否把 GitHub 令牌一起写进文件（明文，谨慎）。 */
    suspend fun export(includeToken: Boolean): String

    suspend fun import(raw: String): BackupImportResult
}
