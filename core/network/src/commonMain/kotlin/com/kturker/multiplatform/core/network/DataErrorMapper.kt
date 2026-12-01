package com.kturker.multiplatform.core.network

import com.kturker.multiplatform.core.domain.DataError
import io.ktor.client.call.NoTransformationFoundException
import io.ktor.client.plugins.ResponseException
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.serialization.ContentConvertException
import kotlinx.io.IOException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.coroutines.cancellation.CancellationException

/**
 * The reason behind a failed request. With expectSuccess a status outside 2xx is a ResponseException;
 * Ktor's timeouts (HttpRequestTimeoutException, ConnectTimeoutException, SocketTimeoutException) and
 * the engines' connection errors are IOExceptions. Callers rethrow CancellationException first.
 */
fun Throwable.toDataError(): DataError = when (this) {
    is ResponseException -> httpError()
    is IOException -> DataError.Network
    is NoTransformationFoundException, is ContentConvertException -> DataError.Serialization
    is SerializationException -> DataError.Serialization
    else -> DataError.Unknown(cause = this)
}

private fun ResponseException.httpError(): DataError.Http = DataError.Http(
    code = response.status.value,
    retryAfterSeconds = retryAfterSeconds(response.headers[HttpHeaders.RetryAfter])
)

/**
 * [toDataError] plus the backend's error code: a [ResponseException]'s body `{"error":{"code":…}}` fills
 * [DataError.Http.apiCode]. Read as a plain JsonObject, so this module needs no core:api types.
 */
internal suspend fun Throwable.toDataErrorWithApiCode(): DataError {
    val error = toDataError()
    if (this !is ResponseException || error !is DataError.Http) return error
    return error.copy(apiCode = response.apiErrorCode())
}

// The backend's `{"error":{"code":…}}`; null for any body that is not that shape (an HTML proxy page, another host's
// JSON, no body). The client keeps a response's body, so it can be read more than once (Auth's check, then here).
internal suspend fun HttpResponse.apiErrorCode(): String? = try {
    val body = Json.parseToJsonElement(bodyAsText()) as? JsonObject
    val code = (body?.get("error") as? JsonObject)?.get("code") as? JsonPrimitive
    code?.takeIf { it.isString }?.content
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}
