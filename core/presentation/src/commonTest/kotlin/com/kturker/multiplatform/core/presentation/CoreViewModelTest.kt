package com.kturker.multiplatform.core.presentation

import androidx.lifecycle.viewModelScope
import com.kturker.multiplatform.core.domain.ConnectivityMonitor
import com.kturker.multiplatform.core.domain.DataError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

// viewModelScope runs on Dispatchers.Main, which the tests swap for an eager test dispatcher.
@OptIn(ExperimentalCoroutinesApi::class)
class CoreViewModelTest {

    private val monitor = FakeConnectivityMonitor(online = false)
    private val viewModels = mutableListOf<RetryingViewModel>()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() = runTest {
        viewModels.forEach { it.viewModelScope.coroutineContext.job.cancelAndJoin() }
        Dispatchers.resetMain()
    }

    private fun createViewModel(error: DataError?) = RetryingViewModel(monitor, error).also { viewModels += it }

    @Test
    fun aConnectionErrorIsRetriedEachTimeTheConnectionComesBack() {
        val viewModel = createViewModel(error = DataError.Network)

        monitor.online.value = true
        monitor.online.value = false
        monitor.online.value = true

        assertEquals(2, viewModel.retries)
    }

    @Test
    fun anHttpErrorIsNotRetried() {
        val viewModel = createViewModel(error = DataError.Http(code = 500))

        monitor.online.value = true

        assertEquals(0, viewModel.retries)
    }

    @Test
    fun nothingIsRetriedWithoutAnError() {
        val viewModel = createViewModel(error = null)

        monitor.online.value = true

        assertEquals(0, viewModel.retries)
    }

    // The error is read when the connection comes back, not when the helper starts
    @Test
    fun theCurrentErrorDecides() {
        val viewModel = createViewModel(error = null)

        viewModel.error = DataError.Network
        monitor.online.value = true

        assertEquals(1, viewModel.retries)
    }

    @Test
    fun startingOnlineIsNoReconnection() {
        val online = FakeConnectivityMonitor(online = true)
        val viewModel = RetryingViewModel(online, DataError.Network).also { viewModels += it }

        assertEquals(0, viewModel.retries)
    }
}

private class RetryingViewModel(monitor: ConnectivityMonitor, var error: DataError?) : CoreViewModel() {
    var retries = 0

    init {
        retryOnReconnect(monitor, error = { error }, retry = { retries++ })
    }
}

private class FakeConnectivityMonitor(online: Boolean) : ConnectivityMonitor {
    val online = MutableStateFlow(online)
    override val isOnline: StateFlow<Boolean> = this.online
}
