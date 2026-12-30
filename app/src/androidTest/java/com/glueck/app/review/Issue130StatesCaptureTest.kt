package com.glueck.app.review

import android.os.SystemClock
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.glueck.app.R
import com.glueck.app.core.contracts.CallMediaType
import com.glueck.app.core.contracts.DocumentStatus
import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g1_profile_comms.model.PackStatus
import com.glueck.app.features.g1_profile_comms.ui.call.CallContent
import com.glueck.app.features.g1_profile_comms.ui.call.CallViewModel
import com.glueck.app.features.g1_profile_comms.ui.offline.OfflinePackViewModel
import com.glueck.app.features.g1_profile_comms.ui.profile.PickedFile
import com.glueck.app.features.g1_profile_comms.ui.profile.ProfileViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The states issue #130 added to S01, S19 and S11. Run one test per process: FAKE data stays in memory
 * for as long as the process lives. S19 opens its pack with airplane mode on.
 */
class Issue130StatesCaptureTest : StatesCapture("review130") {

    @Test fun s01Light() = capture(dark = false) { profile() }

    @Test fun s01Dark() = capture(dark = true) { profile() }

    @Test fun s19Light() = capture(dark = false) { offline() }

    @Test fun s19Dark() = capture(dark = true) { offline() }

    @Test fun s11Light() = capture(dark = false) { call() }

    @Test fun s11Dark() = capture(dark = true) { call() }

    private fun profile() {
        val viewModel = viewModel(ProfileViewModel::class.java)
        click(R.string.g1f_s01_tab_documents)
        compose.runOnIdle { viewModel.pickFile { PickedFile("Phiếu khám mẫu.pdf", "application/pdf", samplePdf()) } }
        compose.waitUntil(10_000) { viewModel.upload.value != null }
        waitForPreview()
        // FAKE stores at once, so the states that wait for the network are held here.
        compose.runOnIdle { flow<Any?>(viewModel, "_upload").value = viewModel.upload.value!!.copy(saving = true) }
        shot("S01-uploading")
        compose.runOnIdle {
            flow<Any?>(viewModel, "_upload").value = viewModel.upload.value!!.copy(saving = false)
            viewModel.dismissUpload()
        }

        val documents = (viewModel.state.value as UiState.Success).data.documents
        val first = documents.first { it.status == DocumentStatus.AVAILABLE }
        compose.runOnIdle { flow<String?>(viewModel, "_evidenceLoading").value = first.documentId }
        compose.onAllNodes(hasText(string(R.string.g1_s01_downloading))).onFirst().performScrollTo()
        shot("S01-downloading")
        // The floating bar covers the button above only until the page is scrolled on.
        repeat(4) {
            compose.onNodeWithTag("s01_profile").performTouchInput { swipeUp() }
            compose.waitForIdle()
        }
        shot("S01-documents-end")
    }

    private fun offline() {
        screen(ScreenId.S19)
        val viewModel = viewModel(OfflinePackViewModel::class.java)
        fun content() = (viewModel.state.value as? UiState.Success)?.data
        compose.waitUntil(10_000) { content() != null }
        // The pack of an earlier run is on disk.
        if (content()?.pack != null) {
            compose.runOnIdle { viewModel.deletePack() }
            compose.waitUntil(10_000) { content()?.pack == null }
        }
        compose.runOnIdle {
            viewModel.toggle(content()!!.documents.first().documentId)
            viewModel.setIncludeSummary(true)
        }
        shot("S19-choose")
        compose.runOnIdle { flow<Boolean>(viewModel, "_preparingSummary").value = true }
        shot("S19-preparing")
        compose.runOnIdle { flow<Boolean>(viewModel, "_preparingSummary").value = false }

        click(R.string.g1_s19_prepare)
        compose.waitUntil(20_000) { content()?.pack?.status == PackStatus.READY }
        assertEquals(2, content()!!.pack!!.items.size)
        shot("S19-ready")

        airplaneMode(true)
        SystemClock.sleep(2_000)
        click(R.string.g1f_s19_open_pack)
        shot("S19-items")
        content()!!.pack!!.items.forEach { item ->
            compose.runOnIdle { viewModel.open(item) }
            compose.waitUntil(10_000) { viewModel.opened.value?.item?.documentId == item.documentId }
            waitForPreview()
            shot(if (item.mimeType == "application/pdf") "S19-offline-summary" else "S19-offline-document")
            compose.runOnIdle { viewModel.close() }
        }
        airplaneMode(false)
    }

    private fun call() {
        screen(ScreenId.S11)
        val viewModel = viewModel(CallViewModel::class.java)
        fun picker() = (viewModel.state.value as? UiState.Success)?.data as? CallContent.Picker
        fun session() = (viewModel.state.value as? UiState.Success)?.data as? CallContent.Session
        fun onCall(action: () -> Unit) {
            compose.runOnIdle(action)
            SystemClock.sleep(400)
            compose.waitForIdle()
        }
        compose.waitUntil(10_000) { picker()?.historyLoading == false }
        shot("S11-history-empty")

        onCall { viewModel.simulateIncoming() }
        assertTrue(session()!!.incoming)
        // The demo note is a toast that lies over the buttons for a few seconds.
        SystemClock.sleep(5_000)
        shot("S11-incoming")
        onCall { viewModel.simulateRingTimeout() }
        onCall { viewModel.backToContacts() }

        compose.waitUntil(10_000) { picker()?.historyLoading == false }
        val contact = picker()!!.contacts.first { it.allowsVideo }
        onCall { viewModel.call(contact, CallMediaType.VIDEO) }
        onCall { viewModel.simulateRemoteAccept() }
        onCall { viewModel.simulateConnected() }
        SystemClock.sleep(5_000)
        onCall { viewModel.onMediaPermissions(microphone = true, camera = false) }
        shot("S11-voice-only")
        onCall { viewModel.end() }
        onCall { viewModel.backToContacts() }

        compose.waitUntil(10_000) { picker()?.history?.size == 2 }
        shot("S11-history-top")
        compose.onAllNodes(hasText(string(R.string.g1_s11_call_back)) and hasClickAction()).onFirst().performScrollTo()
        shot("S11-history")
        click(R.string.g1_s11_call_back)
        assertEquals(contact.accountId, session()!!.peerAccountId)
        onCall { viewModel.end() }
    }

    /** A PDF page is drawn off the main thread; until then the preview says so. */
    private fun waitForPreview() {
        compose.waitForIdle()
        compose.waitUntil(15_000) { count(hasText(string(R.string.g1_s19_rendering))) == 0 }
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> flow(owner: Any, name: String): MutableStateFlow<T> =
        owner.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(owner) as MutableStateFlow<T>
}
