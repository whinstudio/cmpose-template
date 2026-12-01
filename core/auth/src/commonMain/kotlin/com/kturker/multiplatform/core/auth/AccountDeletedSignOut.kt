package com.kturker.multiplatform.core.auth

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Ends the session when the backend answers 401 `ACCOUNT_DELETED` (core:api ErrorCodes): the token is from a sign-in
 * before this account was deleted, so no refresh helps. The user is signed out with [SignOutReason.SESSION_ENDED] (the
 * sign-in screen says why) and the cached token is dropped, whichever call got the answer. Only while someone is
 * signed in (the screens' own 401 handling may have signed out already), and never while this app is deleting the
 * account itself ([AccountDeletionInProgress], for the signed-in account only): there the answer is expected, and
 * the Firebase user still has to go.
 */
class AccountDeletedSignOut(
    private val auth: AuthService,
    private val deletion: AccountDeletionInProgress,
    private val scope: CoroutineScope
) {
    fun signOut(tokens: SessionTokens) {
        if (auth.state.value !is AuthState.SignedIn || deletion.isActiveFor(auth.currentUid())) return
        scope.launch { auth.signOutAndForget(tokens, SignOutReason.SESSION_ENDED) }
    }
}
