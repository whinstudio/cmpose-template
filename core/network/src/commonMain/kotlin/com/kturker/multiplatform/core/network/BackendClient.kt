package com.kturker.multiplatform.core.network

import co.touchlab.kermit.Logger
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.plugins.auth.Auth
import io.ktor.client.plugins.auth.authProvider
import io.ktor.client.plugins.auth.providers.BearerAuthProvider
import io.ktor.client.plugins.auth.providers.BearerTokens
import io.ktor.client.plugins.auth.providers.bearer
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.statement.request
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

/** Koin name of the backend's [HttpClient]; the unnamed one stays the public API's client (NetworkModule). */
const val BACKEND_CLIENT = "backend"

/** The app's `MAJOR.MINOR.PATCH`; the backend answers 426 `CLIENT_UPGRADE_REQUIRED` below its minimum version. */
const val CLIENT_VERSION_HEADER = "X-Client-Version"

private const val TIME_OUT = 45_000L

// The backend's 401 code for a token from before the account was deleted (core:api ErrorCodes.ACCOUNT_DELETED)
private const val ACCOUNT_DELETED = "ACCOUNT_DELETED"

// The server's format: three numbers without leading zeros. It answers 400 to any other value, while a request
// without the header passes, so a version outside this form is not sent at all.
private val VERSION_FORMAT = Regex("""^(0|[1-9]\d{0,8})\.(0|[1-9]\d{0,8})\.(0|[1-9]\d{0,8})$""")

private val log = Logger.withTag("Network")

/**
 * Builds the backend client: base URL, JSON, timeouts, logging, the signed-in user's bearer token and the app's
 * version ([clientVersion], sent as [CLIENT_VERSION_HEADER] only when it is `MAJOR.MINOR.PATCH`; otherwise a warning
 * is logged once and no header goes out). The backend's 426 calls [onUpgradeRequired] (the forced-update screen) and
 * still fails the request. Its 401 `ACCOUNT_DELETED` (a token from before the account's deletion) calls
 * [onAccountDeleted], which ends the session, whichever call got it, and still fails the request. In debug builds a
 * [localServerStatus] tracks whether the backend answers. Provided under [BACKEND_CLIENT] (core:auth), so it never
 * replaces the app's unnamed HttpClient.
 */
fun buildBackendClient(
    engine: HttpClientEngine,
    baseUrl: String,
    tokens: TokenSource,
    isDebug: Boolean,
    clientVersion: String,
    onUpgradeRequired: () -> Unit,
    localServerStatus: LocalServerStatus? = null,
    onAccountDeleted: () -> Unit = {}
): HttpClient {
    val api = Url(baseUrl)
    val versionHeader = clientVersion.takeIf { VERSION_FORMAT.matches(it) }
    if (versionHeader == null) {
        log.w { "App version \"$clientVersion\" is not MAJOR.MINOR.PATCH: $CLIENT_VERSION_HEADER is not sent" }
    }

    // The token goes only to the backend (same host and port): this client also loads Coil's images from any host
    fun Url.isApi(): Boolean = host == api.host && port == api.port

    return HttpClient(engine) {
        expectSuccess = true

        defaultRequest {
            url(baseUrl)
        }

        // First, so it wraps HttpTimeout and Auth: it sees the timeout's exception and the response after a 401 retry
        if (isDebug && localServerStatus != null) installLocalServerWatch(localServerStatus) { it.isApi() }

        install(HttpTimeout) {
            requestTimeoutMillis = TIME_OUT
        }

        install(ContentNegotiation) {
            json(
                Json {
                    ignoreUnknownKeys = true
                    isLenient = true
                }
            )
        }

        // Every backend request carries the ID token; a 401 refreshes it once and retries, a second 401 surfaces.
        // Another host's 401 is a plain error: Auth would otherwise retry it with the token attached. A 401
        // ACCOUNT_DELETED surfaces at once: the token predates the account's deletion, and a refreshed one does too
        // (same sign-in), so the screens end the session like any 401 (sign out, sign in again).
        install(Auth) {
            reAuthorizeOnResponse { response ->
                response.status == HttpStatusCode.Unauthorized &&
                    response.request.url.isApi() &&
                    response.apiErrorCode() != ACCOUNT_DELETED
            }
            bearer {
                loadTokens { tokens.token(forceRefresh = false)?.let { BearerTokens(it, null) } }
                refreshTokens { tokens.token(forceRefresh = true)?.let { BearerTokens(it, null) } }
                sendWithoutRequest { request -> request.url.build().isApi() }
            }
        }

        // Like the token, the version goes to the backend only. The backend's 426 (CLIENT_UPGRADE_REQUIRED) means
        // the app is below the server's minimum version; another host's 426 says nothing about this app. Seen on
        // receipt, before expectSuccess turns the status into a ClientRequestException.
        install(
            createClientPlugin("ClientVersion") {
                onRequest { request, _ ->
                    if (versionHeader != null && request.url.build().isApi()) {
                        request.headers.append(CLIENT_VERSION_HEADER, versionHeader)
                    }
                }
                onResponse { response ->
                    if (response.status == HttpStatusCode.UpgradeRequired && response.request.url.isApi()) {
                        onUpgradeRequired()
                    }
                }
            }
        )

        installAccountDeletedHook(isApi = { it.isApi() }, onAccountDeleted = onAccountDeleted)

        installRequestLogging(isDebug = isDebug)

        // Debug builds only, like the request log: the monitor records each call (Authorization header masked)
        if (isDebug) installNetworkMonitor()
    }
}

// The backend's 401 ACCOUNT_DELETED ends the session in one place, so a call no screen shows (the launch's spaces
// refresh, a background sync) signs the user out too. Auth does not retry it (buildBackendClient).
private fun HttpClientConfig<*>.installAccountDeletedHook(
    isApi: (Url) -> Boolean,
    onAccountDeleted: () -> Unit
) {
    install(
        createClientPlugin("AccountDeleted") {
            onResponse { response ->
                val deleted = response.status == HttpStatusCode.Unauthorized &&
                    isApi(response.request.url) &&
                    response.apiErrorCode() == ACCOUNT_DELETED
                if (deleted) onAccountDeleted()
            }
        }
    )
}

/** Drops the cached bearer token; call on sign-out and account deletion. */
fun HttpClient.forgetToken() {
    authProvider<BearerAuthProvider>()?.clearToken()
}
