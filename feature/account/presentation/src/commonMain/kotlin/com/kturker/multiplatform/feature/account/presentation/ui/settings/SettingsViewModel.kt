package com.kturker.multiplatform.feature.account.presentation.ui.settings

import androidx.lifecycle.viewModelScope
import com.kturker.multiplatform.core.about.AppInfo
import com.kturker.multiplatform.core.auth.AccountDeletionInProgress
import com.kturker.multiplatform.core.auth.AuthResult
import com.kturker.multiplatform.core.auth.AuthService
import com.kturker.multiplatform.core.auth.AuthState
import com.kturker.multiplatform.core.auth.SessionTokens
import com.kturker.multiplatform.core.auth.SignOutReason
import com.kturker.multiplatform.core.auth.signOutAndForget
import com.kturker.multiplatform.core.domain.RestResult
import com.kturker.multiplatform.core.navigation.NavigationCommand
import com.kturker.multiplatform.core.navigation.NavigationManager
import com.kturker.multiplatform.core.presentation.CoreViewModel
import com.kturker.multiplatform.feature.account.presentation.data.AccountDeletionResume
import com.kturker.multiplatform.feature.account.presentation.data.AccountRepository
import com.kturker.multiplatform.feature.account.presentation.data.PendingAccountDeletion
import com.kturker.multiplatform.feature.account.presentation.data.PendingDisplayName
import com.kturker.multiplatform.feature.account.presentation.data.joinedCount
import com.kturker.multiplatform.feature.account.presentation.data.sharedOwnedCount
import com.kturker.multiplatform.feature.account.presentation.ui.UiError
import com.kturker.multiplatform.feature.account.presentation.ui.isUnauthorized
import com.kturker.multiplatform.feature.account.presentation.ui.isUpgradeRequired
import com.kturker.multiplatform.feature.account.presentation.ui.toUiError
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.annotation.KoinViewModel
import org.koin.core.annotation.Provided

/**
 * Sign-out and account deletion. The confirmation names the shared spaces the deletion takes from their members and the
 * spaces of others where the user's content stays (GET /spaces). Deletion checks with Firebase first (canDeleteNow),
 * then deletes the server's data (DELETE /me), then the Firebase user: an old session asks for a fresh sign-in before
 * anything is deleted. Should Firebase still refuse at the end, the same sign-in starts the whole flow again; the
 * server answers the repeated DELETE /me with 204. An Apple user signs in again before the deletion, because Firebase
 * does not keep the Apple token and revoking it does not block the deletion. Once the Firebase user is gone, so is a
 * sign-up name of theirs still waiting for Firebase ([PendingDisplayName]): personal data does not outlive the account.
 * Between DELETE /me and the Firebase delete the account is marked in [PendingAccountDeletion]: should the app be
 * closed (or the user leave) before the Firebase user is gone, the next start deletes it ([AccountDeletionResume]).
 */
@KoinViewModel
internal class SettingsViewModel(
    private val repository: AccountRepository,
    @Provided private val auth: AuthService,
    @Provided private val tokens: SessionTokens,
    @Provided private val navigationManager: NavigationManager,
    private val pendingName: PendingDisplayName,
    @Provided appInfo: AppInfo,
    @Provided private val deletion: AccountDeletionInProgress,
    private val pendingDeletion: PendingAccountDeletion
) : CoreViewModel(),
    SettingsActions {

    private val _state = MutableStateFlow(SettingsUiState(legalLinks = appInfo.legalLinks))
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    // The account the deletion was confirmed for; a sign-in with another one stops it
    private var deletingUid: String? = null

    // The account whose server data DELETE /me has removed while its Firebase user is still there (Firebase wanted a
    // fresh sign-in): the next round deletes only the Firebase user. A token from a sign-in after the deletion is a
    // new account to the server, so DELETE /me (or any authenticated call) must not follow the re-authentication.
    private var serverDeletedUid: String? = null
    private var sharedSpacesLoad: Job? = null

    // A deletion round (DELETE /me and the Firebase delete) is running; leaving the screen does not stop it
    private var deletionRunning = false

    // The screen was left: the round still running clears the deletion flag when it ends
    private var screenLeft = false

    init {
        viewModelScope.launch {
            auth.state.collect { auth ->
                _state.update { it.copy(email = (auth as? AuthState.SignedIn)?.email) }
            }
        }
    }

    // Leaving clears the ViewModel: a deletion in progress stays on this screen until it has an answer
    override fun onBack() {
        if (_state.value.busy) return
        navigationManager.navigate(NavigationCommand.NavigateUp)
    }

    override fun signOut() {
        viewModelScope.launch { signOutAndForget(SignOutReason.USER) }
    }

    // The backend client caches the bearer token: dropped with the session, so the next user's calls never
    // carry this one's
    private suspend fun signOutAndForget(reason: SignOutReason) =
        auth.signOutAndForget(tokens, reason)

    override fun requestDelete() {
        // The server data is gone already, only the Firebase user is left: no GET /spaces, whose old token would get
        // ACCOUNT_DELETED, and nothing left to count
        if (serverDeletedForCurrentUser()) {
            sharedSpacesLoad?.cancel()
            return _state.update {
                it.copy(
                    confirmingDelete = true,
                    sharedSpacesToDelete = null,
                    joinedSpaces = null,
                    loadingSharedSpaces = false,
                    error = null
                )
            }
        }
        _state.update {
            it.copy(
                confirmingDelete = true,
                sharedSpacesToDelete = null,
                joinedSpaces = null,
                loadingSharedSpaces = true,
                error = null
            )
        }
        sharedSpacesLoad?.cancel()
        // The dialog opens at once; the count follows, and Delete waits for it. Without an answer the dialog shows
        // the general warning only.
        sharedSpacesLoad = viewModelScope.launch {
            val spaces = (repository.spaces() as? RestResult.Success)?.result
            _state.update {
                it.copy(
                    sharedSpacesToDelete = spaces?.sharedOwnedCount(),
                    joinedSpaces = spaces?.joinedCount(),
                    loadingSharedSpaces = false
                )
            }
        }
    }

    override fun dismissDelete() = _state.update { it.copy(confirmingDelete = false) }

    private fun serverDeletedForCurrentUser(): Boolean =
        serverDeletedUid != null && serverDeletedUid == auth.currentUid()

    override fun confirmDelete() {
        if (_state.value.busy || _state.value.loadingSharedSpaces) return
        deletingUid = auth.currentUid()
        _state.update { it.copy(confirmingDelete = false, busy = true, error = null) }
        viewModelScope.launch { if (auth.usesAppleSignIn()) signInWithAppleThenDelete() else deleteAccount() }
    }

    private suspend fun signInWithAppleThenDelete() {
        when (auth.reauthenticateWithAppleToRevoke()) {
            AuthResult.Success -> deleteIfSameUser()

            AuthResult.Cancelled -> _state.update { it.copy(busy = false) }

            // Delete without the revocation; an old session still gets the usual NeedsRecentLogin prompt
            else -> deleteAccount()
        }
    }

    override fun reauthWithEmail(
        email: String,
        password: String
    ) = reauth { auth.signInWithEmail(email.trim(), password) }

    override fun reauthWithGoogle() = reauth { auth.signInWithGoogle() }

    override fun reauthWithApple() = reauth { auth.signInWithAppleToRevoke() }

    private fun reauth(signIn: suspend () -> AuthResult) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            when (val result = signIn()) {
                AuthResult.Success -> deleteIfSameUser()
                AuthResult.Cancelled -> _state.update { it.copy(busy = false) }
                AuthResult.NeedsRecentLogin -> _state.update { it.copy(busy = false, error = UiError.UNKNOWN) }
                is AuthResult.Failure -> _state.update { it.copy(busy = false, error = result.reason.toUiError()) }
            }
        }
    }

    // Firebase's own current user, not [AuthService.state], which may lag behind the sign-in
    private suspend fun deleteIfSameUser() {
        if (auth.currentUid() == deletingUid) {
            _state.update { it.copy(needsReauth = false) }
            // The client may still cache the token from before the sign-in; DELETE /me must carry the new one
            tokens.forget()
            deleteAccount()
        } else {
            // Signed in as someone else: that account was not the one confirmed for deletion
            deletion.finish()
            _state.update { it.copy(needsReauth = false, busy = false) }
        }
    }

    private suspend fun deleteAccount() {
        val check = auth.canDeleteNow()
        if (check != AuthResult.Success) return stopWith(check)

        // Once DELETE /me is sent the server data may be gone: the Firebase user must follow it even if the
        // screen is left (the ViewModel's scope cancelled) before the answer arrives
        // While it runs, and as long as the server data is gone but the Firebase user is not (a fresh sign-in is
        // asked for, or the Firebase delete failed and can be retried), a 401 ACCOUNT_DELETED on another call does not
        // sign the user out (AccountDeletionInProgress): a sign-out would leave the Firebase user behind
        withContext(NonCancellable) {
            deletion.start(deletingUid)
            deletionRunning = true
            var firebaseDeleted = false
            try {
                val serverDeleted = serverDeletedUid != null && serverDeletedUid == deletingUid
                if (!serverDeleted && !deleteServerAccount()) return@withContext
                firebaseDeleted = deleteFirebaseUser() == AuthResult.Success
            } finally {
                deletionRunning = false
                if (firebaseDeleted || screenLeft || !serverDeletedForCurrentUser()) deletion.finish()
            }
        }
    }

    override fun onCleared() {
        onScreenLeft()
        super.onCleared()
    }

    // Leaving the screen ends the deletion (the flag goes; the server data stays deleted). A running round finishes
    // first and clears it then.
    internal fun onScreenLeft() {
        screenLeft = true
        if (!deletionRunning) deletion.finish()
    }

    // True once the server data is gone; false (with the screen updated) when DELETE /me failed
    private suspend fun deleteServerAccount(): Boolean {
        val server = repository.deleteServerAccount()
        if (server is RestResult.Error) {
            // A 401 ends the session (the sign-in screen explains it); a 426 is covered by the forced-update screen
            if (server.error.isUnauthorized) signOutAndForget(SignOutReason.SESSION_ENDED)
            val silent = server.error.isUnauthorized || server.error.isUpgradeRequired
            val error = if (silent) null else server.error.toUiError()
            _state.update { it.copy(busy = false, error = error) }
            return false
        }
        serverDeletedUid = deletingUid
        // Before the Firebase delete: should the app be closed before it ends, the next start finishes it
        deletingUid?.let { pendingDeletion.mark(it) }
        return true
    }

    // Nothing between DELETE /me and here calls the backend: only Apple's revocation and Firebase
    private suspend fun deleteFirebaseUser(): AuthResult {
        auth.revokeAppleToken()
        val firebase = auth.deleteUser()
        if (firebase != AuthResult.Success) {
            stopWith(firebase)
            return firebase
        }
        deletingUid?.let {
            pendingName.clear(it)
            pendingDeletion.clear(it)
        }
        // Firebase has signed the user out already; signOut makes it explicit for every listener
        signOutAndForget(SignOutReason.USER)
        _state.update { it.copy(busy = false) }
        return firebase
    }

    private fun stopWith(result: AuthResult) = _state.update {
        when (result) {
            AuthResult.NeedsRecentLogin -> it.copy(busy = false, needsReauth = true)
            is AuthResult.Failure -> it.copy(busy = false, error = result.reason.toUiError())
            AuthResult.Success, AuthResult.Cancelled -> it.copy(busy = false)
        }
    }
}
