package com.kturker.multiplatform.feature.account.presentation

import androidx.datastore.preferences.core.booleanPreferencesKey
import com.kturker.multiplatform.core.auth.AuthFailure
import com.kturker.multiplatform.core.auth.AuthResult
import com.kturker.multiplatform.core.auth.AuthState
import com.kturker.multiplatform.core.auth.SignOutReason
import com.kturker.multiplatform.feature.account.presentation.data.BackendProfileSync
import com.kturker.multiplatform.feature.account.presentation.data.DataStorePendingAccountDeletion
import com.kturker.multiplatform.feature.account.presentation.data.PersonalSpaceName
import com.kturker.multiplatform.feature.account.presentation.data.StoredAccountDeletionResume
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccountDeletionResumeTest {

    private val log = mutableListOf<String>()
    private val auth = FakeAuthService(log)
    private val tokens = FakeSessionTokens(log)
    private val pendingName = FakePendingDisplayName()
    private val preferences = InMemoryPreferences()
    private val pendingDeletion = DataStorePendingAccountDeletion(preferences)

    private fun resume() = StoredAccountDeletionResume(auth, tokens, pendingDeletion, pendingName)

    // The app was closed between DELETE /me and the Firebase delete: the next sign-in (restored or fresh) deletes
    // the Firebase user
    @Test
    fun aMarkedAccountIsDeletedInFirebaseAndSignedOut() = runTest {
        pendingDeletion.mark("u1")
        pendingName.put("u1", "Ada")

        assertTrue(resume().resume("u1"))

        assertEquals(listOf("deleteUser", "signOut", "forgetToken"), log)
        assertFalse(pendingDeletion.isPending("u1"))
        assertNull(pendingName.get("u1"))
        assertEquals(listOf(SignOutReason.USER), auth.signOutReasons)
        assertEquals(AuthState.SignedOut, auth.state.value)
    }

    // The server data is gone: the account cannot be used, so the user is signed out even when Firebase refuses
    // (a restored, old session), and the mark stays for their next sign-in
    @Test
    fun aRefusedFirebaseDeletionSignsOutAndKeepsTheMark() = runTest {
        auth.deleteUserResults[0] = AuthResult.NeedsRecentLogin
        pendingDeletion.mark("u1")

        assertTrue(resume().resume("u1"))

        assertEquals(listOf("deleteUser", "signOut", "forgetToken"), log)
        assertTrue(pendingDeletion.isPending("u1"))
        assertEquals(listOf(SignOutReason.SESSION_ENDED), auth.signOutReasons)
        assertEquals(AuthState.SignedOut, auth.state.value)
    }

    @Test
    fun aFailedFirebaseDeletionSignsOutAndKeepsTheMark() = runTest {
        auth.deleteUserResults[0] = AuthResult.Failure(AuthFailure.NETWORK)
        pendingDeletion.mark("u1")

        assertTrue(resume().resume("u1"))

        assertTrue(pendingDeletion.isPending("u1"))
        assertEquals(AuthState.SignedOut, auth.state.value)
    }

    @Test
    fun withoutAMarkNothingHappens() = runTest {
        assertFalse(resume().resume("u1"))

        assertEquals(emptyList(), log)
        assertTrue(auth.state.value is AuthState.SignedIn)
    }

    // Another account on the same device keeps its session; the mark waits for its own user
    @Test
    fun anotherUsersMarkLeavesTheSignedInUserAlone() = runTest {
        pendingDeletion.mark("u2")

        assertFalse(resume().resume("u1"))

        assertEquals(emptyList(), log)
        assertTrue(auth.state.value is AuthState.SignedIn)
        assertTrue(pendingDeletion.isPending("u2"))
    }

    // The gate asks with the uid its state reports; Firebase's own current user is the one the delete would remove
    @Test
    fun aMarkForAUserFirebaseNoLongerHasDeletesNothing() = runTest {
        pendingDeletion.mark("u1")
        auth.switchUser("u2")

        assertFalse(resume().resume("u1"))

        assertEquals(emptyList(), log)
        assertTrue(pendingDeletion.isPending("u1"))
    }

    // After a refused delete the user signs in again: the fresh sign-in lets Firebase delete the user, and the
    // sign-in's profile sync sends nothing, so the server does not get a new account for them
    @Test
    fun aFreshSignInFinishesTheDeletionWithoutAProfile() = runTest {
        val repository = FakeAccountRepository(log)
        val signedOut = FakeAuthService(log, initial = AuthState.SignedOut)
        signedOut.displayName = "Ada"
        val sync = BackendProfileSync(
            repository = repository,
            auth = signedOut,
            personalSpaceName = PersonalSpaceName { "Personal" },
            tokens = tokens,
            selectedSpace = FakeSelectedSpace(log),
            pendingName = pendingName,
            pendingDeletion = pendingDeletion,
            scope = this
        )
        pendingDeletion.mark("u1")
        pendingName.put("u1", "Ada")

        // LoginViewModel's success, then the gate seeing the new state
        assertEquals(AuthResult.Success, signedOut.signInWithGoogle())
        sync.afterSignIn()
        assertTrue(StoredAccountDeletionResume(signedOut, tokens, pendingDeletion, pendingName).resume("u1"))
        sync.job?.join()

        assertEquals(emptyList(), repository.profiles)
        assertFalse("updateProfile" in log)
        assertFalse(log.any { it.startsWith("setDisplayName") })
        assertTrue("deleteUser" in log)
        assertFalse(pendingDeletion.isPending("u1"))
        assertEquals(AuthState.SignedOut, signedOut.state.value)
    }

    // One key per user: another account's mark on the same device is not touched
    @Test
    fun theMarksAreKeptPerUser() = runTest {
        pendingDeletion.mark("u1")
        pendingDeletion.mark("u2")

        pendingDeletion.clear("u1")

        val stored = preferences.data.first()
        assertNull(stored[booleanPreferencesKey("pendingAccountDeletion_u1")])
        assertEquals(true, stored[booleanPreferencesKey("pendingAccountDeletion_u2")])
        assertFalse(pendingDeletion.isPending("u1"))
        assertTrue(pendingDeletion.isPending("u2"))
    }
}
