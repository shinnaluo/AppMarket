package com.app.market.domain.repository

import com.app.market.domain.model.market.AppSource
import com.app.market.domain.model.profile.MarketProfile
import com.app.market.domain.model.profile.OppoRequestContext
import com.app.market.domain.model.profile.OppoStoreRegion
import com.app.market.domain.model.profile.ProfileSource
import com.app.market.domain.model.profile.ProfileTemplate
import com.app.market.domain.model.profile.SamsungRequestContext
import com.app.market.domain.model.profile.SamsungStoreRegion

/** Persistent device profile used by market requests. */
interface ProfileRepository {
    suspend fun load(appSource: AppSource = AppSource.XIAOMI): MarketProfile
    suspend fun save(profile: MarketProfile)
    suspend fun save(profile: MarketProfile, overridden: Set<String>, appSource: AppSource = AppSource.XIAOMI)
    suspend fun currentSource(appSource: AppSource = AppSource.XIAOMI): ProfileSource
    suspend fun setSource(source: ProfileSource, appSource: AppSource = AppSource.XIAOMI)
    suspend fun currentOppoStoreRegion(): OppoStoreRegion
    suspend fun setOppoStoreRegion(region: OppoStoreRegion)
    suspend fun currentSamsungStoreRegion(): SamsungStoreRegion
    suspend fun setSamsungStoreRegion(region: SamsungStoreRegion)
    suspend fun oppoRequestContext(region: OppoStoreRegion): OppoRequestContext
    suspend fun saveOppoRequestContext(region: OppoStoreRegion, context: OppoRequestContext)
    suspend fun samsungRequestContext(region: SamsungStoreRegion): SamsungRequestContext
    suspend fun saveSamsungRequestContext(region: SamsungStoreRegion, context: SamsungRequestContext)
    suspend fun currentTemplateName(appSource: AppSource = AppSource.XIAOMI): String?
    suspend fun setCurrentTemplateName(name: String?, appSource: AppSource = AppSource.XIAOMI)
    suspend fun templates(): List<ProfileTemplate>
    suspend fun saveTemplate(name: String, profile: MarketProfile, appSource: AppSource = AppSource.XIAOMI)
    suspend fun applyTemplate(name: String, appSource: AppSource = AppSource.XIAOMI): Boolean
    suspend fun deleteTemplate(name: String): Boolean
    fun canUseDevice(appSource: AppSource = AppSource.XIAOMI): Boolean
    suspend fun resetField(name: String, appSource: AppSource = AppSource.XIAOMI)
    suspend fun resetAll(appSource: AppSource = AppSource.XIAOMI)
    suspend fun isOverridden(name: String, appSource: AppSource = AppSource.XIAOMI): Boolean

    /**
     * 备份恢复用：把某个应用源的实例 ID 按原值写回。
     *
     * 与 [save] 的区别是不动覆盖清单——实例 ID 通常是自动生成的 UUID，
     * 写回时若顺手标成「用户覆盖」，设备档案页会多出一堆本来没有的手改标记。
     * 只接受 36 位标准 UUID，其它值直接忽略。
     */
    suspend fun restoreInstanceId(instanceId: String, appSource: AppSource = AppSource.XIAOMI)
    suspend fun syncFromServerIfDue()
}
