package com.kturker.multiplatform.core.auth

import com.kturker.multiplatform.core.domain.LocalDataCleaner
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class DeviceSignOutTest {

    private val log = mutableListOf<String>()

    private inner class RecordingSocialSignIn(private val signOutError: Exception? = null) : SocialSignIn {
        override suspend fun google(): SocialToken = SocialToken.Cancelled
        override suspend fun apple(): SocialToken = SocialToken.Cancelled
        override suspend fun appleForCurrentUser(): SocialToken = SocialToken.Cancelled
        override suspend fun revokeApple(token: String): Boolean = false
        override suspend fun signOut() {
            log += "google"
            signOutError?.let { throw it }
        }
    }

    private fun cleaner(name: String) = LocalDataCleaner { log += name }

    // The local data goes first: should the app stop half way, the user is still signed in with less data, never
    // signed out with the data left for the next sign-in
    @Test
    fun clearsTheLocalDataThenSignsOutOfGoogleAndFirebase() = runTest {
        val signOut = DeviceSignOut(RecordingSocialSignIn(), listOf(cleaner("room"), cleaner("images")))

        signOut.signOut { log += "firebase" }

        assertEquals(listOf("room", "images", "google", "firebase"), log)
    }

    @Test
    fun aFailingStepDoesNotStopTheOthers() = runTest {
        val failing = LocalDataCleaner {
            log += "room"
            throw IllegalStateException("database is closed")
        }
        val signOut = DeviceSignOut(
            RecordingSocialSignIn(signOutError = IllegalStateException("no Play services")),
            listOf(failing, cleaner("images"))
        )

        signOut.signOut { log += "firebase" }

        assertEquals(listOf("room", "images", "google", "firebase"), log)
    }

    // A sign-out started from a screen goes on when the screen (its ViewModel's scope) goes away
    @Test
    fun aCancelledCallerStillSignsOut() = runTest {
        val cleaning = CompletableDeferred<Unit>()
        val slow = LocalDataCleaner {
            log += "room"
            cleaning.await()
        }
        val signOut = DeviceSignOut(RecordingSocialSignIn(), listOf(slow))

        val job = launch { signOut.signOut { log += "firebase" } }
        testScheduler.runCurrent()
        job.cancel()
        cleaning.complete(Unit)
        job.join()

        assertEquals(listOf("room", "google", "firebase"), log)
    }

    @Test
    fun aFirebaseFailureStillReachesTheCallerAfterTheCleaning() = runTest {
        val signOut = DeviceSignOut(RecordingSocialSignIn(), listOf(cleaner("room")))

        assertFailsWith<IllegalStateException> { signOut.signOut { error("Firebase refused") } }

        assertEquals(listOf("room", "google"), log)
    }

    @Test
    fun withoutCleanersItStillSignsOut() = runTest {
        DeviceSignOut(RecordingSocialSignIn(), emptyList()).signOut { log += "firebase" }

        assertEquals(listOf("google", "firebase"), log)
    }
}
