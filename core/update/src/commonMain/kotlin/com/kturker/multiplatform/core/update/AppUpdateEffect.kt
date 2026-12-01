package com.kturker.multiplatform.core.update

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kturker.multiplatform.core.navigation.LaunchPrompt
import com.kturker.multiplatform.core.navigation.anyPending
import com.kturker.multiplatform.core.navigation.anyPendingNow
import kotlinx.coroutines.launch
import org.koin.compose.getKoin
import org.koin.compose.koinInject

// Call once in MainScreen: checks at most once a day (every launch while an update is required) and shows
// the platform's update flow, an "Update available" dialog (iOS) or the "Update required" screen. The screen
// also opens as soon as the backend answers 426 (signal), whatever the daily check decided. While that screen is
// up, and at launch until the first check answers (a few seconds at most), requiredUpdate (RequiredUpdateState)
// says so: the launch prompts and the first-launch paywall wait for it. The decision is kept there too, so a
// recreated Activity shows the same screen at once. "Update available" (iOS) and Play's recommended update
// (Android) wait while a launch prompt is due.
@Composable
fun AppUpdateEffect(
    texts: UpdateTexts = UpdateTexts(),
    checker: UpdateChecker = koinInject(),
    signal: ForcedUpdateSignal = koinInject(),
    requiredUpdate: RequiredUpdateState = koinInject()
) {
    val decision by requiredUpdate.decision.collectAsState()
    var downloaded by remember { mutableStateOf(false) }
    val updater = rememberPlatformUpdater(onDownloaded = { downloaded = true })
    val serverRequired by signal.required.collectAsState()
    // The launch prompts (core/insights' analytics consent dialog), none without such a module
    val koin = getKoin()
    val prompts = remember(koin) { koin.getAll<LaunchPrompt>() }
    val promptPending by remember(prompts) { prompts.anyPending() }.collectAsState(initial = prompts.anyPendingNow())
    LaunchedEffect(checker) {
        val answer = checker.check()
        // Handed over before the screen composes, so what waits for it sees it in the same frame (the 426 signal
        // reaches requiredUpdate on its own)
        requiredUpdate.reportCheck(answer)
    }
    // Play's flexible update (Android) once the launch prompts are answered or dismissed; offered once per answer
    LaunchedEffect(decision, promptPending) {
        if (recommendedUpdateDue(decision = decision, promptPending = promptPending)) {
            requiredUpdate.startRecommendedUpdate(updater)
        }
    }
    if (serverRequired) {
        RequiredUpdate(texts = texts, checker = checker, updater = updater, knownStoreUrl = null)
        return
    }
    when (val current = decision) {
        is UpdateDecision.Required -> RequiredUpdate(
            texts = texts,
            checker = checker,
            updater = updater,
            knownStoreUrl = current.storeUrl
        )

        is UpdateDecision.Available -> if (updateAvailableVisible(promptPending = promptPending)) {
            UpdateAlertDialog(
                title = texts.availableTitle,
                message = texts.availableMessage,
                confirm = texts.update,
                dismiss = texts.later,
                onConfirm = {
                    updater.openStore(current.storeUrl)
                    requiredUpdate.clearOffer()
                },
                onDismiss = requiredUpdate::clearOffer
            )
        }

        else -> Unit
    }
    if (downloaded) {
        UpdateAlertDialog(
            title = texts.downloaded,
            message = null,
            confirm = texts.restart,
            dismiss = texts.later,
            onConfirm = { updater.completeUpdate() },
            onDismiss = { downloaded = false }
        )
    }
}

// "Update available" is an ordinary dialog: it waits while a launch prompt is due (answered or dismissed: it
// shows), so the two never open together. The "Update required" screen does not wait for anything.
internal fun updateAvailableVisible(promptPending: Boolean): Boolean = !promptPending

// The check found nothing to require or offer itself (None): Play may still offer a flexible update (Android), and
// its prompt waits for the launch prompts like "Update available"
internal fun recommendedUpdateDue(
    decision: UpdateDecision?,
    promptPending: Boolean
): Boolean = decision == UpdateDecision.None && !promptPending

// "Update" needs the App Store page on iOS; Android starts Play's update (or opens Play) without a URL
internal fun storePageMissing(
    storeUrl: String?,
    platform: UpdatePlatform
): Boolean = storeUrl == null && platform == UpdatePlatform.Ios

// The "Update required" screen, for a 426 (no store page yet) or the daily check (its App Store lookup may have
// failed). It shows before a missing page is found (iOS). One lookup at a time: "Update" tapped while it runs
// opens the page once it answers; tapped after it found nothing, it looks the page up again.
@Composable
private fun RequiredUpdate(
    texts: UpdateTexts,
    checker: UpdateChecker,
    updater: PlatformUpdater,
    knownStoreUrl: String?
) {
    val scope = rememberCoroutineScope()
    var storeUrl by remember(knownStoreUrl) { mutableStateOf(knownStoreUrl) }
    var lookingUp by remember { mutableStateOf(false) }
    var openWhenFound by remember { mutableStateOf(false) }
    val lookUp: () -> Unit = {
        if (!lookingUp) {
            lookingUp = true
            scope.launch {
                try {
                    storeUrl = checker.storeUrl()
                } finally {
                    lookingUp = false
                }
                if (openWhenFound) {
                    openWhenFound = false
                    updater.startRequiredUpdate(storeUrl)
                }
            }
        }
    }
    LaunchedEffect(checker, knownStoreUrl) {
        if (storePageMissing(storeUrl = storeUrl, platform = currentUpdatePlatform)) lookUp()
    }
    RequiredUpdateDialog(
        texts = texts,
        onUpdate = {
            if (!storePageMissing(storeUrl = storeUrl, platform = currentUpdatePlatform)) {
                scope.launch { updater.startRequiredUpdate(storeUrl) }
            } else {
                openWhenFound = true
                lookUp()
            }
        }
    )
}

// Back and a tap outside do not close it: the app is unusable below the minimum version
@Composable
private fun RequiredUpdateDialog(
    texts: UpdateTexts,
    onUpdate: () -> Unit
) {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        UpdateRequiredScreen(texts = texts, onUpdate = onUpdate)
    }
}

@Composable
private fun UpdateAlertDialog(
    title: String,
    message: String?,
    confirm: String,
    dismiss: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title) },
        text = if (message != null) {
            { Text(text = message) }
        } else {
            null
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(text = confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(text = dismiss) } }
    )
}
