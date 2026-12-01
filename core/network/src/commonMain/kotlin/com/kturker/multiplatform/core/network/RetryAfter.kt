package com.kturker.multiplatform.core.network

import co.touchlab.kermit.Logger
import com.kturker.multiplatform.core.domain.DataError
import com.kturker.multiplatform.core.domain.RestResult
import io.ktor.http.HttpStatusCode
import io.ktor.http.fromHttpToGmtDate
import io.ktor.util.date.GMTDate
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

// BaseRepository.request waits and asks once more when a 429 says to come back this soon; a longer wait goes to the
// screen as DataError.Http(429, retryAfterSeconds = …), so the user is not left looking at a spinner
internal const val MAX_RETRY_AFTER_SECONDS = 5L

private const val MILLIS_PER_SECOND = 1_000L

private val log = Logger.withTag("Network")

/**
 * A `Retry-After` value in seconds: delay-seconds (`120`) or an HTTP date (`Wed, 21 Oct 2026 07:28:00 GMT`, counted
 * from [now]; a date in the past is 0). Null without a header or for a value that is neither.
 */
internal fun retryAfterSeconds(
    value: String?,
    now: GMTDate = GMTDate()
): Long? {
    val text = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (text.all(Char::isDigit)) return text.toLongOrNull()
    val date = runCatching { text.fromHttpToGmtDate() }.getOrNull() ?: return null
    return ((date.timestamp - now.timestamp) / MILLIS_PER_SECOND).coerceAtLeast(0)
}

/** How long to wait before the one retry of a rate-limited request; null when it is not retried. */
@PublishedApi
internal fun rateLimitRetryDelay(result: RestResult<*>): Duration? {
    val error = (result as? RestResult.Error)?.error as? DataError.Http ?: return null
    if (error.code != HttpStatusCode.TooManyRequests.value) return null
    val seconds = error.retryAfterSeconds?.takeIf { it <= MAX_RETRY_AFTER_SECONDS } ?: return null
    log.i { "Rate limited: retrying once in ${seconds}s" }
    return seconds.seconds
}
