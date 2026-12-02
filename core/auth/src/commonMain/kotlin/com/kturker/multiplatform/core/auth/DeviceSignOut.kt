package com.kturker.multiplatform.core.auth

import co.touchlab.kermit.Logger
import com.kturker.multiplatform.core.domain.LocalDataCleaner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

private val log = Logger.withTag("Auth")

/**
 * A sign-out that leaves nothing of the user on the device: every [LocalDataCleaner] bound in Koin (the database's
 * tables, the image cache), the platform's Google sign-in, then the Firebase session. The local data goes first:
 * should the app stop half way, the user is still signed in with less data, never signed out with their data left
 * for the next sign-in. A failing step does not stop the others (only the Firebase sign-out's failure reaches the
 * caller), and leaving the screen that started it does not stop it.
 */
internal class DeviceSignOut(private val social: SocialSignIn, private val cleaners: List<LocalDataCleaner>) {
    suspend fun signOut(firebaseSignOut: suspend () -> Unit) = withContext(NonCancellable) {
        cleaners.forEach { cleaner -> attempt("Local data not cleared") { cleaner.clear() } }
        attempt("Google sign-out failed") { social.signOut() }
        firebaseSignOut()
    }

    // Logs the failure's type only: the message may name the user
    @Suppress("TooGenericExceptionCaught")
    private suspend fun attempt(
        failure: String,
        step: suspend () -> Unit
    ) {
        try {
            step()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log.w { "$failure: ${e::class.simpleName}" }
        }
    }
}
