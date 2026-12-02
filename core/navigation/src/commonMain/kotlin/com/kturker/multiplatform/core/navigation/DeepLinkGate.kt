package com.kturker.multiplatform.core.navigation

/**
 * Keeps a link's screen until the app may open it (the backend's sign-in gate binds one: a link opened before the
 * sign-in opens after it). Without a binding, DeepLinkHandler opens every link at once.
 */
interface DeepLinkGate {
    /** True: [destination] is kept, and the gate opens it later; false: it opens now. */
    fun hold(destination: NavigationCommand.Destination): Boolean
}
