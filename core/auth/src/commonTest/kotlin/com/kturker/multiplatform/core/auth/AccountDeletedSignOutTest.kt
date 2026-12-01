package com.kturker.multiplatform.core.auth

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AccountDeletedSignOutTest {

    private val scope = TestScope()
    private val log = mutableListOf<String>()
    private val tokens = SessionTokens { log += "forgetToken" }

    @Test
    fun aDeletedAccountEndsTheSessionAndDropsTheToken() {
        val auth = RecordingAuthService(AuthState.SignedIn("u1", "me@example.com"), log)

        AccountDeletedSignOut(auth, AccountDeletionInProgress(), scope).signOut(tokens)
        scope.advanceUntilIdle()

        assertEquals(listOf("signOut:SESSION_ENDED", "forgetToken"), log)
        assertTrue(auth.takeSessionEndedNotice())
    }

    // The app is deleting the account itself: the answer is expected, and the Firebase user still has to go
    @Test
    fun aDeletionInProgressKeepsTheSession() {
        val auth = RecordingAuthService(AuthState.SignedIn("u1", "me@example.com"), log)
        val deletion = AccountDeletionInProgress().apply { start("u1") }

        AccountDeletedSignOut(auth, deletion, scope).signOut(tokens)
        scope.advanceUntilIdle()

        assertEquals(emptyList(), log)

        deletion.finish()
        AccountDeletedSignOut(auth, deletion, scope).signOut(tokens)
        scope.advanceUntilIdle()

        assertEquals(listOf("signOut:SESSION_ENDED", "forgetToken"), log)
    }

    // A flag left behind for another account (A) never keeps the signed-in one (B) from being signed out
    @Test
    fun aDeletionOfAnotherAccountDoesNotKeepTheSession() {
        val auth = RecordingAuthService(AuthState.SignedIn("u2", "b@example.com"), log)
        val deletion = AccountDeletionInProgress().apply { start("u1") }

        AccountDeletedSignOut(auth, deletion, scope).signOut(tokens)
        scope.advanceUntilIdle()

        assertEquals(listOf("signOut:SESSION_ENDED", "forgetToken"), log)
    }

    // A screen's own 401 handling may have signed out first: nothing more happens
    @Test
    fun nobodySignedInMeansNothingToEnd() {
        val auth = RecordingAuthService(AuthState.SignedOut, log)

        AccountDeletedSignOut(auth, AccountDeletionInProgress(), scope).signOut(tokens)
        scope.advanceUntilIdle()

        assertEquals(emptyList(), log)
        assertFalse(auth.takeSessionEndedNotice())
    }
}

// Signs out like the real service (the notice, then SignedOut); everything else is the Unavailable service's
private class RecordingAuthService(initial: AuthState, private val log: MutableList<String>) :
    AuthService by UnavailableAuthService() {
    override val state = MutableStateFlow(initial)
    private val notice = SessionNotice()

    override fun currentUid(): String? = (state.value as? AuthState.SignedIn)?.uid

    override suspend fun signOut(reason: SignOutReason) {
        log += "signOut:$reason"
        if (reason == SignOutReason.SESSION_ENDED) notice.post()
        state.value = AuthState.SignedOut
    }

    override fun takeSessionEndedNotice(): Boolean = notice.take()
}
