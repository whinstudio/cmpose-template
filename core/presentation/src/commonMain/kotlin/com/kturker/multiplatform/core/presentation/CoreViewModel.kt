package com.kturker.multiplatform.core.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kturker.multiplatform.core.domain.ConnectivityMonitor
import com.kturker.multiplatform.core.domain.DataError
import com.kturker.multiplatform.core.domain.RestResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import org.koin.core.component.KoinComponent

abstract class CoreViewModel :
    ViewModel(),
    KoinComponent {

    // Failures arrive as RestResult.Error: the use case's buildDefaultFlow catches them, and lets a
    // cancellation through, so a cancelled request never shows as an error
    fun <T : Any> safeFlowApiCall(call: () -> Flow<RestResult<T>>): Flow<RestResult<T>> =
        call.invoke()

    /**
     * Back online after a connection error: runs [retry] each time the connection comes back while [error] (the
     * screen's current error) is DataError.Network. An HTTP or parsing error is not retried: it would fail again.
     * Call it once, from init; it stops with the ViewModel.
     */
    protected fun retryOnReconnect(
        connectivityMonitor: ConnectivityMonitor,
        error: () -> DataError?,
        retry: () -> Unit
    ) {
        connectivityMonitor.reconnections()
            .onEach { if (error() == DataError.Network) retry() }
            .launchIn(viewModelScope)
    }
}
