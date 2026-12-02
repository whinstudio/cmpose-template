package com.kturker.multiplatform.feature.account.presentation.data

import co.touchlab.kermit.Logger
import com.kturker.multiplatform.core.auth.AuthResult
import com.kturker.multiplatform.core.auth.AuthService
import com.kturker.multiplatform.core.auth.SessionTokens
import com.kturker.multiplatform.core.auth.SignOutReason
import com.kturker.multiplatform.core.auth.signOutAndForget

private val log = Logger.withTag("Account")

/**
 * Finishes an account deletion that was interrupted. The sign-in gate asks it for every signed-in user, restored or
 * fresh, before it lets them in; true: the user was marked, and is signed out now.
 */
fun interface AccountDeletionResume {
    suspend fun resume(uid: String): Boolean
}

/**
 * If [uid] is marked in [pendingDeletion] (their server data is gone) and is Firebase's current user, deletes the
 * Firebase user again and signs them out. The account cannot be used without its server data, so the sign-out follows
 * a refused or failed delete as well ([SignOutReason.SESSION_ENDED]: the sign-in screen says the session ended), and
 * the mark stays: a restored session is usually too old for Firebase, the user's next sign-in is fresh enough. A
 * success also clears the user's sign-up name still waiting for Firebase, like the deletion on the settings screen.
 * Meanwhile [ProfileSync] sends nothing for a marked user.
 */
internal class StoredAccountDeletionResume(
    private val auth: AuthService,
    private val tokens: SessionTokens,
    private val pendingDeletion: PendingAccountDeletion,
    private val pendingName: PendingDisplayName
) : AccountDeletionResume {

    override suspend fun resume(uid: String): Boolean {
        // deleteUser removes Firebase's current user: only when that is the marked one
        if (auth.currentUid() != uid || !pendingDeletion.isPending(uid)) return false

        val result = auth.deleteUser()
        if (result == AuthResult.Success) {
            pendingName.clear(uid)
            pendingDeletion.clear(uid)
            // Firebase has signed the user out already; signOut makes it explicit for every listener
            auth.signOutAndForget(tokens, SignOutReason.USER)
        } else {
            log.w { "Account deletion not finished: $result" }
            auth.signOutAndForget(tokens, SignOutReason.SESSION_ENDED)
        }
        return true
    }
}
