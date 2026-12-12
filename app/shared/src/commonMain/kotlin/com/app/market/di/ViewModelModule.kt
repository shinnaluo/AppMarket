package com.app.market.di

import com.app.market.viewmodel.AppDetailViewModel
import com.app.market.viewmodel.DeviceProfileViewModel
import com.app.market.viewmodel.DownloadingAppsViewModel
import com.app.market.viewmodel.HistoricalVersionsViewModel
import com.app.market.viewmodel.IgnoredAppsViewModel
import com.app.market.viewmodel.InstallerSettingsViewModel
import com.app.market.viewmodel.ManualUpdateViewModel
import com.app.market.viewmodel.SavedPackagesViewModel
import com.app.market.viewmodel.ConfigBackupViewModel
import com.app.market.viewmodel.GithubDiscoverViewModel
import com.app.market.viewmodel.GithubForkViewModel
import com.app.market.viewmodel.GithubImportViewModel
import com.app.market.viewmodel.GithubUpdatesViewModel
import com.app.market.viewmodel.SearchViewModel
import com.app.market.viewmodel.ThemeSettingsViewModel
import com.app.market.viewmodel.TodayViewModel
import com.app.market.viewmodel.UpdateHistoryViewModel
import com.app.market.viewmodel.UpdatesViewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

val viewModelModule = module {
    // 「验证 APK」共用一个探测实现：导入页和发现页的「加入跟踪」走的都是它
    single { com.app.market.platform.GithubPackageProbe(get(), get()) }
    viewModelOf(::UpdatesViewModel)
    viewModelOf(::ThemeSettingsViewModel)
    viewModelOf(::UpdateHistoryViewModel)
    viewModelOf(::SearchViewModel)
    viewModelOf(::GithubUpdatesViewModel)
    viewModelOf(::GithubForkViewModel)
    viewModelOf(::GithubDiscoverViewModel)
    viewModelOf(::GithubImportViewModel)
    viewModelOf(::ConfigBackupViewModel)
    viewModelOf(::SavedPackagesViewModel)
    viewModelOf(::DownloadingAppsViewModel)
    viewModelOf(::ManualUpdateViewModel)
    viewModelOf(::InstallerSettingsViewModel)
    viewModelOf(::IgnoredAppsViewModel)
    viewModelOf(::HistoricalVersionsViewModel)
    viewModelOf(::DeviceProfileViewModel)
    viewModelOf(::AppDetailViewModel)
    viewModelOf(::TodayViewModel)
}
