package com.app.market.domain.repository

import com.app.market.domain.model.update.UpdateHistoryEntry
import kotlinx.coroutines.flow.StateFlow

/** Local installation/update history. */
interface UpdateHistoryRepository {
    val entries: StateFlow<List<UpdateHistoryEntry>>
    suspend fun markPending(entry: UpdateHistoryEntry)
    suspend fun commitPending(packageName: String)
    suspend fun removePending(packageName: String)
    suspend fun pendingEntries(): List<UpdateHistoryEntry>
    suspend fun clear()

    /** 从备份恢复更新历史（合并去重，按时间倒序）。 */
    suspend fun restore(entries: List<UpdateHistoryEntry>) = Unit
}
