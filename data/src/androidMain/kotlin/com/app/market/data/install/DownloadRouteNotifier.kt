package com.app.market.data.install

import com.app.market.domain.model.install.RouteSwitch
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** 换线事件的中转站：下载执行层发，界面层层收。 */
internal class DownloadRouteNotifier {
    private val mutable = MutableSharedFlow<RouteSwitch>(extraBufferCapacity = 8)
    val events: SharedFlow<RouteSwitch> = mutable.asSharedFlow()

    fun emit(event: RouteSwitch) {
        mutable.tryEmit(event)
    }
}
