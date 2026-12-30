package com.glueck.app.review

import android.os.SystemClock
import android.view.WindowManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.glueck.app.R
import com.glueck.app.core.contracts.LocationShareCardRef
import com.glueck.app.core.contracts.LocationShareMode
import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g1_profile_comms.data.FakeHelpRequestRepository
import com.glueck.app.features.g1_profile_comms.model.HelpReason
import com.glueck.app.features.g1_profile_comms.model.HelpRequest
import com.glueck.app.features.g1_profile_comms.model.HelpStatus
import com.glueck.app.features.g1_profile_comms.ui.help.HelpViewModel
import com.glueck.app.features.g1_profile_comms.ui.profile.PickedFile
import com.glueck.app.features.g1_profile_comms.ui.profile.ProfileViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test

/**
 * Captures the states issue #128 added to S01, S16 and S18 on their real routes, with FAKE data, and
 * writes the position and style of every text next to each picture so a frame can be checked against it.
 *
 * Run one test per process: FAKE data and pictures stay in memory for as long as the process lives.
 * Needs the location permission granted beforehand. The offline state turns airplane mode on and off.
 */
class Issue128StatesCaptureTest : StatesCapture("review128") {
    @Test fun s01Light() = capture(dark = false) { profile() }

    @Test fun s01Dark() = capture(dark = true) { profile() }

    @Test fun s16Light() = capture(dark = false) { privateSpace() }

    @Test fun s16Dark() = capture(dark = true) { privateSpace() }

    @Test fun s18Light() = capture(dark = false) { help() }

    @Test fun s18Dark() = capture(dark = true) { help() }

    private fun profile() {
        val viewModel = viewModel(ProfileViewModel::class.java)
        click(R.string.g1f_s01_tab_profile)
        shot("S01-details")
        click(R.string.g1_s01_edit_profile)
        shot("S01-edit")
        compose.runOnIdle { viewModel.closeProfileEdit() }

        click(R.string.g1f_s01_tab_documents)
        shot("S01-documents")
        // The system picker cannot be driven from here; the file enters where the picker would hand it over.
        compose.runOnIdle { viewModel.pickFile { PickedFile("Phiếu khám mẫu.pdf", "application/pdf", samplePdf()) } }
        compose.waitUntil(10_000) { exists(R.string.g1_save) }
        SystemClock.sleep(1_000)
        shot("S01-upload")
        compose.runOnIdle { viewModel.saveUpload() }
        compose.waitUntil(10_000) { viewModel.upload.value == null }
        compose.waitForIdle()

        // Picking another file and cancelling drops the "saved" message, which the frame does not have.
        compose.runOnIdle { viewModel.pickFile { PickedFile("Phiếu khám mẫu.pdf", "application/pdf", samplePdf()) } }
        compose.waitUntil(10_000) { viewModel.upload.value != null }
        compose.runOnIdle { viewModel.dismissUpload() }
        compose.waitUntil(10_000) { viewModel.upload.value == null && viewModel.message.value == null }

        val stored = (viewModel.state.value as UiState.Success).data.documents.first { it.mimeType == "application/pdf" }
        compose.runOnIdle { viewModel.openEvidence(stored.documentId) }
        compose.waitUntil(10_000) { exists(R.string.action_close) }
        SystemClock.sleep(1_000)
        shot("S01-preview")
        click(R.string.action_close)

        // The tab above has the same label, so the chip is the last match. Scrolled just into view it would
        // sit under the floating bar, where a touch lands on the bar.
        compose.onAllNodes(hasText(string(R.string.g1_s01_source_file)) and hasClickAction()).onLast()
            .performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        compose.onAllNodes(hasText(string(R.string.g1_s01_filter_any_date))).onFirst().performScrollTo()
        compose.onNodeWithTag("s01_profile")
            .performTouchInput { swipeUp(startY = bottom * 0.75f, endY = bottom * 0.35f) }
        shot("S01-filter")
    }

    private fun privateSpace() {
        screen(ScreenId.S16)
        // Captures only: the real screen keeps blocking screenshots.
        compose.activityRule.scenario.onActivity {
            it.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        click(R.string.g1_s16_unlock)
        if (exists(R.string.g1_s16_auth_confirm)) click(R.string.g1_s16_auth_confirm)
        if (!exists(R.string.g1f_open)) {
            listOf("Nhật ký cá nhân", "Ghi chú buổi khám").forEach { note ->
                click(R.string.g1f_s16_add)
                compose.onNode(hasSetTextAction()).performTextInput(note)
                click(R.string.g1_save)
            }
            // Locking and opening again drops the "saved" message.
            click(R.string.g1f_s16_lock)
            click(R.string.g1_s16_unlock)
            if (exists(R.string.g1_s16_auth_confirm)) click(R.string.g1_s16_auth_confirm)
        }
        shot("S16-notes")
        click(R.string.g1_s16_data_title)
        shot("S16-data")
        click(R.string.g1_s16_clear_ai)
        shot("S16-clear")
        click(R.string.g1_cancel)
        go { popBackStack() }
    }

    private fun help() {
        screen(ScreenId.S18)
        val viewModel = viewModel(HelpViewModel::class.java)
        val requests = requestsOf(viewModel)
        val before = requests.value
        try {
            compose.onAllNodes(hasText(string(R.string.g1_account_family_caregiver)) and hasClickAction()).onFirst()
                .performScrollTo().performClick()
            compose.onAllNodes(hasText(string(R.string.g1_s18_attach_location)) and hasClickAction()).onFirst()
                .performScrollTo().performClick()
            SystemClock.sleep(1_000)
            shot("S18-location")

            val now = System.currentTimeMillis()
            val card = LocationShareCardRef("share-demo", "p-demo", LocationShareMode.SNAPSHOT, now, now + 15 * 60_000)
            compose.runOnIdle { requests.value = before.mapValues { it.value.copy(locationShare = card) } }
            compose.onNode(hasText(string(R.string.g1_s18_requests), substring = true) and hasClickAction())
                .performScrollTo().performClick()
            compose.waitForIdle()
            compose.onAllNodes(hasText(string(R.string.g1_s18_claim)) and hasClickAction()).onFirst().performScrollTo()
            compose.onAllNodes(isRoot()).onFirst().performTouchInput { swipeUp() }
            shot("S18-request")
            go { popBackStack() }

            compose.runOnIdle { requests.value = mapOf(overdueRequest(now)) }
            screen(ScreenId.S18)
            shot("S18-overdue")
            go { popBackStack() }

            compose.runOnIdle { requests.value = before }
            airplaneMode(true)
            screen(ScreenId.S18)
            compose.waitUntil(10_000) { count(hasText(string(R.string.g1_s18_offline_title))) > 0 }
            shot("S18-offline")
            airplaneMode(false)
            go { popBackStack() }
        } finally {
            requests.value = before
        }
    }

    private fun overdueRequest(now: Long) = "help-overdue" to HelpRequest(
        requestId = "help-overdue",
        requesterAccountId = "fake-owner-001",
        reason = HelpReason.TRANSPORT,
        note = "",
        recipientAccountIds = setOf("fake-family_caregiver-001"),
        status = HelpStatus.WAITING,
        claim = null,
        createdAtEpochMillis = now - 20 * 60_000,
        respondByEpochMillis = now - 5 * 60_000,
        revision = 1,
    )

    /** FAKE has no way to age a request, so the capture writes one straight into its store. */
    @Suppress("UNCHECKED_CAST")
    private fun requestsOf(viewModel: HelpViewModel): MutableStateFlow<Map<String, HelpRequest>> {
        val repository = HelpViewModel::class.java.getDeclaredField("repository")
            .apply { isAccessible = true }.get(viewModel)
        return FakeHelpRequestRepository::class.java.getDeclaredField("requests")
            .apply { isAccessible = true }.get(repository) as MutableStateFlow<Map<String, HelpRequest>>
    }
}
