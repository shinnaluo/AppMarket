package com.app.market.domain.repository

import com.app.market.domain.model.market.AppSource
import com.app.market.domain.model.market.MarketAppInfo
import com.app.market.domain.model.preference.HomePage
import com.app.market.domain.model.update.IgnoredUpdate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Update-screen preferences, ignore lists, and the cached last result. */
interface UpdatePreferencesRepository {
    val initialized: StateFlow<Boolean>
    val showSystemUpdates: StateFlow<Boolean>
    val removeSearchAds: StateFlow<Boolean>
    val filterQuickGames: StateFlow<Boolean>
    val filterReservationApps: StateFlow<Boolean>
    val showAppComments: StateFlow<Boolean>
    val showSameDeveloper: StateFlow<Boolean>
    val showPromotions: StateFlow<Boolean>
    val stripAppNameSubtitle: StateFlow<Boolean>
    val homePage: StateFlow<HomePage>
    val searchSources: StateFlow<Set<AppSource>>
    /** 搜索来源排序（含搜索框右侧来源选择器的顺序）。 */
    val searchSourceOrder: StateFlow<List<AppSource>>
        get() = MutableStateFlow(AppSource.defaultSearchOrder())
    val todaySource: StateFlow<AppSource>
    val updateSource: StateFlow<AppSource>
    /** 是否发检测进度通知 / 检测结果通知。 */
    val notifyCheckProgress: StateFlow<Boolean>
        get() = MutableStateFlow(true)
    val notifyCheckResult: StateFlow<Boolean>
        get() = MutableStateFlow(true)
    suspend fun setNotifyCheckProgress(value: Boolean) = Unit
    suspend fun setNotifyCheckResult(value: Boolean) = Unit

    /** 界面语言标签（zh / en）；空串表示跟随系统。 */
    val appLanguage: StateFlow<String>
        get() = MutableStateFlow("")
    val permanentIgnores: StateFlow<List<IgnoredUpdate>>
    val onceIgnores: StateFlow<List<IgnoredUpdate>>
    suspend fun setAppLanguage(tag: String) = Unit
    suspend fun setShowSystemUpdates(value: Boolean)
    suspend fun setRemoveSearchAds(value: Boolean)
    suspend fun setFilterQuickGames(value: Boolean)
    suspend fun setFilterReservationApps(value: Boolean)
    suspend fun setShowAppComments(value: Boolean)
    suspend fun setShowSameDeveloper(value: Boolean)
    suspend fun setShowPromotions(value: Boolean)
    suspend fun setStripAppNameSubtitle(value: Boolean)
    suspend fun setHomePage(value: HomePage)
    suspend fun setSearchSources(value: Set<AppSource>)
    suspend fun setSearchSourceOrder(value: List<AppSource>) = Unit

    /** 首次启动按系统厂商写默认顺序；已有用户排序时不动。 */
    suspend fun seedSearchSourceOrder(vendor: AppSource?) = Unit
    suspend fun setTodaySource(value: AppSource)
    suspend fun setUpdateSource(value: AppSource)
    fun isIgnored(app: MarketAppInfo): Boolean
    suspend fun ignoreOnce(app: MarketAppInfo)
    suspend fun ignorePermanently(app: MarketAppInfo)
    /** 从备份恢复忽略清单（与现有条目按包名合并）。 */
    suspend fun restoreIgnores(permanent: List<IgnoredUpdate>, once: List<IgnoredUpdate>) = Unit
    suspend fun removePermanent(packageName: String)
    suspend fun removeOnce(packageName: String)
    suspend fun currentRemoveSearchAds(): Boolean
    suspend fun currentFilterQuickGames(): Boolean
    suspend fun currentFilterReservationApps(): Boolean
    suspend fun loadCachedUpdates(): List<MarketAppInfo>
    suspend fun saveCachedUpdates(updates: List<MarketAppInfo>)
}
