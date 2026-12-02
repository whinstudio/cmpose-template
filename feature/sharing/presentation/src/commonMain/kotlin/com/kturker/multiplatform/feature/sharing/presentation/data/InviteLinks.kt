package com.kturker.multiplatform.feature.sharing.presentation.data

import com.kturker.multiplatform.core.navigation.APP_LINK_HOST
import com.kturker.multiplatform.core.navigation.DEEP_LINK_SCHEME

/** The deep link path an invite opens: `<scheme>://invite/<token>` (SharingDeepLink). */
internal const val INVITE_PATH = "invite"

/**
 * The link an owner shares; the app opens it on the invite's preview. With [appLinkHost] set it is the https App
 * Link / Universal Link `https://<appLinkHost>/invite/<token>`; with it empty, the `<scheme>://invite/<token>` link.
 */
fun inviteUrl(
    scheme: String,
    token: String,
    appLinkHost: String = ""
) = if (appLinkHost.isNotEmpty()) {
    "https://$appLinkHost/$INVITE_PATH/$token"
} else {
    "$scheme://$INVITE_PATH/$token"
}

/** Builds the invite links the members screen shares: from DeepLinkConfig.kt in the app, set by hand in tests. */
class InviteLinks(private val scheme: String = DEEP_LINK_SCHEME, private val appLinkHost: String = APP_LINK_HOST) {
    fun of(token: String): String =
        inviteUrl(scheme = scheme, token = token, appLinkHost = appLinkHost)
}

/**
 * Whether [token] can be an invite token: the server issues base64url ones (letters, digits, `-` and `_`). Anything
 * else, an empty token or one with a `/` in it, never reaches the server (which gets the token in the request body).
 */
internal fun isInviteToken(token: String): Boolean =
    token.isNotEmpty() && token.all { it.isBase64Url() }

private fun Char.isBase64Url(): Boolean =
    this in 'A'..'Z' || this in 'a'..'z' || this in '0'..'9' || this == '-' || this == '_'
