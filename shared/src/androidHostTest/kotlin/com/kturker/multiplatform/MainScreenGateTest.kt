package com.kturker.multiplatform

import com.kturker.multiplatform.core.api.Role
import com.kturker.multiplatform.core.api.Space
import com.kturker.multiplatform.core.auth.AuthState
import com.kturker.multiplatform.core.auth.SessionTokens
import com.kturker.multiplatform.core.navigation.DeepLinkHandler
import com.kturker.multiplatform.core.navigation.DeepLinkRoute
import com.kturker.multiplatform.core.navigation.NavigationCommand
import com.kturker.multiplatform.core.navigation.NavigationManager
import com.kturker.multiplatform.feature.account.contract.LoginDestination
import com.kturker.multiplatform.feature.account.presentation.data.AccountDeletionResume
import com.kturker.multiplatform.feature.sharing.contract.InviteDestination
import com.kturker.multiplatform.feature.sharing.contract.SelectedSpace
import com.kturker.multiplatform.feature.sharing.presentation.data.PendingInviteTokenStore
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MainScreenGateTest {

    @Serializable
    private data object Home : NavigationCommand.Destination

    @Serializable
    private data object Settings : NavigationCommand.Destination

    @Serializable
    private data object Profile : NavigationCommand.Destination

    private val log = mutableListOf<String>()
    private val tokens = SessionTokens { log += "forget" }
    private val selectedSpace = RecordingSelectedSpace(log)
    private val pendingInvites = MemoryPendingInvites(log)
    private val reconnections = MutableSharedFlow<Unit>()
    private val links = PendingDeepLink()

    // The users with an interrupted account deletion; finishing it is logged
    private val markedForDeletion = mutableSetOf<String>()
    private val deletionResume = AccountDeletionResume { uid ->
        (uid in markedForDeletion).also { if (it) log += "finishDeletion:$uid" }
    }

    private fun TestScope.gate() = SessionGate(
        home = Home,
        tokens = tokens,
        selectedSpace = selectedSpace,
        pendingInvites = pendingInvites,
        links = links,
        reconnections = reconnections,
        scope = backgroundScope,
        deletionResume = deletionResume
    )

    // The pure part: (AuthState, pending invite) -> where the shell goes

    @Test
    fun loadingWaitsOnAnEmptyScreen() {
        assertEquals(GateTarget.Wait, gateTarget(AuthState.Loading, pendingInvite = null))
        assertEquals(GateTarget.Wait, gateTarget(AuthState.Loading, pendingInvite = "abc"))
    }

    @Test
    fun signedOutGoesToTheSignInAndTheInviteWaits() {
        assertEquals(GateTarget.SignIn, gateTarget(AuthState.SignedOut, pendingInvite = null))
        assertEquals(GateTarget.SignIn, gateTarget(AuthState.SignedOut, pendingInvite = "abc"))
    }

    // An app without a Firebase config opens the sign-in screen, which says so
    @Test
    fun withoutFirebaseTheSignInOpens() {
        assertEquals(GateTarget.SignIn, gateTarget(AuthState.Unavailable, pendingInvite = null))
    }

    @Test
    fun signedInGoesHomeOrToTheWaitingInvite() {
        val signedIn = AuthState.SignedIn(uid = "u1", email = null)

        assertEquals(GateTarget.Home, gateTarget(signedIn, pendingInvite = null))
        assertEquals(GateTarget.Invite("abc"), gateTarget(signedIn, pendingInvite = "abc"))
    }

    // The session gate: first screen, user changes, token and selection

    @Test
    fun loadingDoesNothing() = runTest {
        assertNull(gate().onState(AuthState.Loading))
        assertEquals(emptyList(), log)
    }

    @Test
    fun aRestoredSessionStartsHomeAndLoadsTheSpace() = runTest {
        val gate = gate()

        val step = gate.onState(signedIn("u1"))
        runCurrent()

        assertEquals(GateStep(start = Home, commands = emptyList()), step)
        assertEquals(listOf("take", "refresh"), log)
    }

    @Test
    fun aSignedOutStartOpensTheSignInAndForgetsTheLastSelection() = runTest {
        val step = gate().onState(AuthState.SignedOut)
        runCurrent()

        assertEquals(GateStep(start = LoginDestination, commands = emptyList()), step)
        // The invite waits for the sign-in; the selection of whoever used the app before is dropped
        assertEquals(listOf("clear"), log)
    }

    @Test
    fun withoutFirebaseTheAppStartsOnTheSignIn() = runTest {
        val step = gate().onState(AuthState.Unavailable)

        assertEquals(GateStep(start = LoginDestination, commands = emptyList()), step)
    }

    @Test
    fun signingInLeavesTheSignInForHome() = runTest {
        val gate = gate()
        gate.onState(AuthState.SignedOut)
        log.clear()

        val step = gate.onState(signedIn("u1"))
        runCurrent()

        assertEquals(GateStep(start = null, commands = listOf(home(clear = true))), step)
        assertEquals(listOf("forget", "clear", "take", "refresh"), log)
    }

    // An interrupted account deletion: the restored session finishes it (which signs the user out) and never
    // reaches home; the sign-out that follows starts the app on the sign-in
    @Test
    fun aRestoredSessionMarkedForDeletionNeverStartsHome() = runTest {
        markedForDeletion += "u1"
        val gate = gate()

        assertNull(gate.onState(signedIn("u1")))
        runCurrent()
        assertEquals(listOf("finishDeletion:u1"), log)

        assertEquals(GateStep(start = LoginDestination, commands = emptyList()), gate.onState(AuthState.SignedOut))
    }

    // A fresh sign-in lets the Firebase delete succeed: the user stays on the sign-in, with nothing loaded for them,
    // and the waiting invite and link stay for whoever signs in next
    @Test
    fun aUserMarkedForDeletionSigningInStaysOnTheSignIn() = runTest {
        markedForDeletion += "u1"
        pendingInvites.token = "abc"
        val gate = gate()
        gate.onState(AuthState.SignedOut)
        assertTrue(links.hold(Settings))
        log.clear()

        assertNull(gate.onState(signedIn("u1")))
        runCurrent()
        assertNull(gate.onState(AuthState.SignedOut))

        assertEquals(listOf("finishDeletion:u1"), log)
        assertEquals("abc", pendingInvites.token)
        assertTrue(links.hold(Profile))
    }

    // The settings screen marks the user mid-deletion and may sign them in again itself: that round is its own
    @Test
    fun theSameUserMarkedWhileSignedInIsLeftToTheSettingsScreen() = runTest {
        val gate = gate()
        gate.onState(signedIn("u1"))
        markedForDeletion += "u1"
        log.clear()

        assertNull(gate.onState(signedIn("u1")))

        assertEquals(emptyList(), log)
    }

    @Test
    fun anotherUsersMarkDoesNotStopTheSignIn() = runTest {
        markedForDeletion += "u2"
        val gate = gate()
        gate.onState(AuthState.SignedOut)
        log.clear()

        val step = gate.onState(signedIn("u1"))
        runCurrent()

        assertEquals(GateStep(start = null, commands = listOf(home(clear = true))), step)
        assertEquals(listOf("forget", "clear", "take", "refresh"), log)
    }

    // An invite that waited for the sign-in opens on top of home, so its Accept and Close go back there
    @Test
    fun anInviteWaitingForTheSignInOpensOnTopOfHome() = runTest {
        val gate = gate()
        gate.onState(AuthState.SignedOut)
        pendingInvites.put("abc")

        val step = gate.onState(signedIn("u1"))

        assertEquals(
            GateStep(start = null, commands = listOf(home(clear = true), NavigationCommand.NavigateTo(InviteDestination("abc")))),
            step
        )
        // Taken once: a later change of user does not open it again
        assertNull(pendingInvites.token)
    }

    @Test
    fun aRestoredSessionWithAWaitingInviteStartsHomeThenOpensIt() = runTest {
        pendingInvites.put("abc")

        val step = gate().onState(signedIn("u1"))

        assertEquals(GateStep(start = Home, commands = listOf(NavigationCommand.NavigateTo(InviteDestination("abc")))), step)
    }

    @Test
    fun signingOutForgetsTheTokenAndTheSelectionAndOpensTheSignIn() = runTest {
        val gate = gate()
        gate.onState(signedIn("u1"))
        runCurrent()
        log.clear()

        val step = gate.onState(AuthState.SignedOut)
        runCurrent()

        assertEquals(GateStep(start = null, commands = listOf(signIn())), step)
        // No take (the invite of a signed-out user waits) and no refresh (nobody to load spaces for)
        assertEquals(listOf("forget", "clear"), log)
    }

    @Test
    fun anotherUserGetsTheirOwnTokenAndSpace() = runTest {
        val gate = gate()
        gate.onState(signedIn("u1"))
        runCurrent()
        log.clear()

        val step = gate.onState(signedIn("u2"))
        runCurrent()

        assertEquals(GateStep(start = null, commands = listOf(home(clear = true))), step)
        assertEquals(listOf("forget", "clear", "take", "refresh"), log)
    }

    // A fresh sign-in as the same user (before deleting the account) changes nothing
    @Test
    fun theSameUserAgainChangesNothing() = runTest {
        val gate = gate()
        gate.onState(signedIn("u1"))
        runCurrent()
        log.clear()

        assertNull(gate.onState(signedIn("u1")))
        assertNull(gate.onState(AuthState.Loading))
        assertEquals(emptyList(), log)
    }

    // A refresh still running for the previous user is cancelled before the selection is cleared
    @Test
    fun aRefreshForThePreviousUserIsCancelled() = runTest {
        selectedSpace.suspendRefresh = true
        val gate = gate()
        gate.onState(signedIn("u1"))
        runCurrent()

        gate.onState(AuthState.SignedOut)
        runCurrent()

        assertEquals(1, selectedSpace.cancelledRefreshes)
    }

    // An offline start shows no space; it loads when the connection comes back, without a screen reload
    @Test
    fun aReconnectionAfterAnOfflineStartRefreshesTheSelectedSpace() = runTest {
        selectedSpace.offline = true
        gate().onState(signedIn("u1"))
        runCurrent()
        assertNull(selectedSpace.current.value)
        log.clear()

        selectedSpace.offline = false
        reconnections.emit(Unit)
        runCurrent()

        assertEquals(listOf("refresh"), log)
        assertNotNull(selectedSpace.current.value)
    }

    @Test
    fun aReconnectionWithASpaceAlreadyShownDoesNotRefresh() = runTest {
        gate().onState(signedIn("u1"))
        runCurrent()
        log.clear()

        reconnections.emit(Unit)
        runCurrent()

        assertEquals(emptyList(), log)
    }

    // Signed out while offline: the reconnection must not load the old user's space back
    @Test
    fun afterSignOutAReconnectionDoesNotRefresh() = runTest {
        selectedSpace.offline = true
        val gate = gate()
        gate.onState(signedIn("u1"))
        runCurrent()
        gate.onState(AuthState.SignedOut)
        runCurrent()
        log.clear()

        selectedSpace.offline = false
        reconnections.emit(Unit)
        runCurrent()

        assertEquals(emptyList(), log)
        assertNull(selectedSpace.current.value)
    }

    @Test
    fun aSignedOutStartDoesNotRefreshOnAReconnection() = runTest {
        gate().onState(AuthState.SignedOut)
        runCurrent()
        log.clear()

        reconnections.emit(Unit)
        runCurrent()

        assertEquals(emptyList(), log)
    }

    // Links: kept until the gate reports a signed-in user, then opened on top of the first screen

    @Test
    fun aLinkBeforeTheSessionIsKnownOpensOnceItIsSignedIn() = runTest {
        val gate = gate()

        assertTrue(links.hold(Settings))
        assertNull(gate.onState(AuthState.Loading))

        assertEquals(GateStep(start = Home, commands = listOf(open(Settings))), gate.onState(signedIn("u1")))
    }

    @Test
    fun aLinkWhileSignedOutWaitsForTheSignIn() = runTest {
        val gate = gate()
        assertTrue(links.hold(Settings))

        assertEquals(GateStep(start = LoginDestination, commands = emptyList()), gate.onState(AuthState.SignedOut))
        // Opened from the sign-in screen: kept as well
        assertTrue(links.hold(Settings))

        assertEquals(
            GateStep(start = null, commands = listOf(home(clear = true), open(Settings))),
            gate.onState(signedIn("u1"))
        )
        // Delivered once: another user does not get it
        assertEquals(listOf(home(clear = true)), gate.onState(signedIn("u2"))?.commands)
    }

    // An app without a Firebase config never signs in: the link stays kept
    @Test
    fun withoutFirebaseALinkStaysKept() = runTest {
        val gate = gate()

        gate.onState(AuthState.Unavailable)

        assertTrue(links.hold(Settings))
    }

    @Test
    fun aLinkWhileSignedInOpensAtOnce() = runTest {
        gate().onState(signedIn("u1"))

        assertFalse(links.hold(Settings))
    }

    @Test
    fun onlyTheLatestLinkIsKept() = runTest {
        val gate = gate()
        links.hold(Settings)
        links.hold(Profile)

        assertEquals(GateStep(start = Home, commands = listOf(open(Profile))), gate.onState(signedIn("u1")))
    }

    // After a sign-out links wait again; a link kept then opens for the next sign-in
    @Test
    fun afterASignOutLinksWaitAgain() = runTest {
        val gate = gate()
        gate.onState(signedIn("u1"))

        gate.onState(AuthState.SignedOut)

        assertTrue(links.hold(Settings))
        assertEquals(listOf(home(clear = true), open(Settings)), gate.onState(signedIn("u2"))?.commands)
    }

    // A sign-out drops the link it found kept: it was opened for the user who left
    @Test
    fun signingOutDropsAKeptLink() {
        assertTrue(links.hold(Settings))

        links.close()

        // Still closed, and nothing left for the next sign-in
        assertTrue(links.hold(Profile))
        links.close()
        assertNull(links.open())
    }

    // The invite flow: an invite link is not kept here. It opens at once, and its screen saves the token and shows the
    // sign-in (InviteViewModelTest.aPendingInviteSurvivesTheSignIn): the saved token outlives the process, which
    // an external sign-in (Google, Apple) may end. After the sign-in, the invite's preview opens on top of the first
    // screen (so Accept and Close go back there), once.
    @Test
    fun anInviteLinkOpenedWhileSignedOutGoesThroughTheSavedToken() = runTest {
        val gate = gate()
        assertEquals(GateStep(start = LoginDestination, commands = emptyList()), gate.onState(AuthState.SignedOut))
        val navigator = RecordingNavigator()
        val handler = handler(navigator)

        assertTrue(handler.handle("multiplatform://invite/abc"))
        assertEquals(listOf<NavigationCommand>(InviteDestination("abc")), navigator.commands)
        // What the invite screen does signed out
        pendingInvites.put("abc")

        assertEquals(
            GateStep(start = null, commands = listOf(home(clear = true), open(InviteDestination("abc")))),
            gate.onState(signedIn("u1"))
        )
    }

    // Any other link through the same handler still waits for the sign-in
    @Test
    fun aLinkOtherThanAnInviteIsStillKeptWhileSignedOut() = runTest {
        val gate = gate()
        gate.onState(AuthState.SignedOut)
        val navigator = RecordingNavigator()
        val handler = handler(navigator)

        assertTrue(handler.handle("multiplatform://settings"))

        assertEquals(emptyList(), navigator.commands)
        assertEquals(listOf(home(clear = true), open(SettingsLink)), gate.onState(signedIn("u1"))?.commands)
    }

    // Before the session is known as well; and an invite does not replace the kept link
    @Test
    fun anInviteLinkIsNeverKeptAndLeavesTheKeptLink() = runTest {
        val gate = gate()
        assertTrue(links.hold(Settings))

        assertFalse(links.hold(InviteDestination("abc")))

        assertEquals(GateStep(start = Home, commands = listOf(open(Settings))), gate.onState(signedIn("u1")))
    }

    // An invite saved for the sign-in (a session the server ended, or a link opened signed out) opens before a link
    // that waited with it
    @Test
    fun aWaitingInviteOpensBeforeAKeptLink() = runTest {
        val gate = gate()
        gate.onState(AuthState.SignedOut)
        pendingInvites.put("abc")
        assertTrue(links.hold(Settings))

        assertEquals(
            listOf(home(clear = true), open(InviteDestination("abc")), open(Settings)),
            gate.onState(signedIn("u1"))?.commands
        )
    }

    private fun handler(navigator: NavigationManager) =
        DeepLinkHandler(navigationManager = navigator, gate = links, routes = { listOf(InviteRoute, SettingsRoute) })

    private fun signedIn(uid: String) = AuthState.SignedIn(uid = uid, email = null)

    private fun home(clear: Boolean) = NavigationCommand.NavigateTo(Home, clearBackStack = clear)

    private fun open(destination: NavigationCommand.Destination) = NavigationCommand.NavigateTo(destination)

    private fun signIn() = NavigationCommand.NavigateTo(LoginDestination, clearBackStack = true)
}

private object InviteRoute : DeepLinkRoute {
    override val pattern = "invite/{token}"

    override fun destination(arguments: Map<String, String>) = arguments["token"]?.let(::InviteDestination)
}

private object SettingsRoute : DeepLinkRoute {
    override val pattern = "settings"

    override fun destination(arguments: Map<String, String>) = SettingsLink
}

@Serializable
private data object SettingsLink : NavigationCommand.Destination

private class RecordingNavigator : NavigationManager {
    val commands = mutableListOf<NavigationCommand>()

    override val navigationCommandFlow = emptyFlow<NavigationCommand>()

    override fun navigate(navigationCommand: NavigationCommand) {
        commands += navigationCommand
    }
}

private class RecordingSelectedSpace(private val log: MutableList<String>) : SelectedSpace {
    override val current = MutableStateFlow<Space?>(null)
    var suspendRefresh = false
    var cancelledRefreshes = 0

    // A failed refresh (no connection) keeps what is shown, like PersistedSelectedSpace
    var offline = false

    override suspend fun select(spaceId: String) {
        log += "select:$spaceId"
    }

    override suspend fun refresh() {
        log += "refresh"
        if (suspendRefresh) {
            try {
                kotlinx.coroutines.awaitCancellation()
            } finally {
                cancelledRefreshes++
            }
        }
        if (offline) return
        current.value = Space(id = "personal", name = "Personal", role = Role.OWNER, personal = true, memberCount = 1)
    }

    override suspend fun clear() {
        log += "clear"
        current.value = null
    }
}

private class MemoryPendingInvites(private val log: MutableList<String>) : PendingInviteTokenStore {
    var token: String? = null

    override suspend fun put(token: String) {
        this.token = token
    }

    override suspend fun take(): String? {
        log += "take"
        return token.also { token = null }
    }
}
