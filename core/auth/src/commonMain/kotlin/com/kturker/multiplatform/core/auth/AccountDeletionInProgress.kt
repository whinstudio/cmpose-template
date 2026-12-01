package com.kturker.multiplatform.core.auth

import kotlinx.coroutines.flow.MutableStateFlow
import org.koin.core.annotation.Single

/**
 * Set while an account deletion runs, from just before DELETE /me until the Firebase user is deleted, the deletion
 * ends without its server data gone, or the user leaves it (account settings). Meanwhile a backend call with the old
 * token gets 401 ACCOUNT_DELETED; [AccountDeletedSignOut] then does not sign out, so the Firebase user can still be
 * deleted (a sign-out would leave it behind while its server data is gone). It covers only the account being deleted:
 * a flag left behind never keeps another signed-in account from being signed out.
 */
@Single
class AccountDeletionInProgress {
    private val deletingUid = MutableStateFlow<String?>(null)

    /** Whether the account of [uid] is being deleted; false for null (nobody signed in). */
    fun isActiveFor(uid: String?): Boolean = uid != null && deletingUid.value == uid

    fun start(uid: String?) {
        deletingUid.value = uid
    }

    fun finish() {
        deletingUid.value = null
    }
}
