package com.kturker.multiplatform.core.network

import com.kturker.multiplatform.core.domain.RestResult
import io.ktor.client.statement.HttpResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

open class BaseRepository {
    // CancellationException is rethrown: the caller was cancelled (the screen was left, a newer
    // search started) and has to stop here instead of receiving an error result. A failed status keeps the
    // backend's error code from the body (DataError.Http.apiCode) and its Retry-After (retryAfterSeconds).
    // 429 Too Many Requests: when Retry-After asks for at most MAX_RETRY_AFTER_SECONDS, the call is made once
    // more after that wait; otherwise, or when the retry fails too, the screen gets the error.
    suspend inline fun <reified T : Any> request(
        crossinline call: suspend () -> HttpResponse
    ): RestResult<T> {
        val first = attempt<T>(call)
        val wait = rateLimitRetryDelay(first) ?: return first
        delay(wait)
        return attempt(call)
    }

    @PublishedApi
    internal suspend inline fun <reified T : Any> attempt(
        crossinline call: suspend () -> HttpResponse
    ): RestResult<T> = withContext(context = Dispatchers.IO) {
        try {
            call.invoke().asRestResult()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            RestResult.Error(e.toLoggedDataError())
        }
    }
}
