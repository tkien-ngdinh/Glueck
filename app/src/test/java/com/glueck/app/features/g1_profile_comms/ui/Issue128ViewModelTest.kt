package com.glueck.app.features.g1_profile_comms.ui

import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.DocumentRevisionRef
import com.glueck.app.core.contracts.DocumentType
import com.glueck.app.core.contracts.RecordSourceKind
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g1_profile_comms.data.FakeProfileDocumentStore.Companion.DEMO_VISIT_NOTE_ID
import com.glueck.app.features.g1_profile_comms.ui.help.HelpContent
import com.glueck.app.features.g1_profile_comms.ui.privacy.PrivateSpaceViewModel
import com.glueck.app.features.g1_profile_comms.ui.profile.MAX_UPLOAD_BYTES
import com.glueck.app.features.g1_profile_comms.ui.profile.PickedFile
import com.glueck.app.features.g1_profile_comms.ui.profile.ProfileContent
import com.glueck.app.features.g1_profile_comms.ui.profile.ProfileViewModel
import com.glueck.app.features.g1_profile_comms.ui.profile.TimelineFilter
import com.glueck.app.features.g1_profile_comms.ui.profile.localMidnight
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker.Companion.ACTOR_FAMILY_CAREGIVER
import java.io.IOException
import java.util.TimeZone
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Issue128ViewModelTest : G1ViewModelFixture() {

    private fun ProfileViewModel.content() = state.value.data<ProfileContent>()

    private fun pdf(bytes: ByteArray = byteArrayOf(1, 2, 3)) = PickedFile("ket-qua.pdf", "application/pdf", bytes)

    @Test
    fun editingTheProfileSavesANewRevision() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = profileViewModel()
        viewModel.openProfileEdit()
        viewModel.editProfile(name = "Tên mới", birthYear = "1985")
        viewModel.saveProfile()

        assertNull(viewModel.edit.value)
        assertEquals("Tên mới", viewModel.content().profile.displayName)
        assertEquals(1985, viewModel.content().profile.birthYear)
        assertEquals(2L, viewModel.content().profile.revision)
    }

    @Test
    fun aStaleEditDoesNotOverwriteANewerProfile() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = profileViewModel()
        viewModel.openProfileEdit()
        store.updateProfile(
            viewModel.content().profile.profileId,
            1,
            com.glueck.app.core.contracts.ProfileUpdate("Người khác sửa", null),
        ).getOrThrow()
        viewModel.editProfile(name = "Bản cũ")
        viewModel.saveProfile()

        assertEquals(R.string.g1_s01_profile_changed, viewModel.message.value)
        assertEquals("Người khác sửa", viewModel.content().profile.displayName)
    }

    @Test
    fun anImpossibleBirthYearIsRefused() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = profileViewModel()
        viewModel.openProfileEdit()
        viewModel.editProfile(birthYear = "1800")
        viewModel.saveProfile()

        assertEquals(R.string.g1_s01_birth_year_invalid, viewModel.edit.value?.error)
        assertEquals(1L, viewModel.content().profile.revision)
    }

    @Test
    fun anUploadedPdfIsStoredListedOnTheTimelineAndOpensAsBytes() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = profileViewModel()
        viewModel.pickFile { pdf() }
        assertEquals("ket-qua", viewModel.upload.value?.title)
        assertEquals(DocumentType.VISIT_REPORT_PDF, viewModel.upload.value?.type)
        viewModel.saveUpload()
        viewModel.saveUpload()

        // The store hashes the content on a real IO thread.
        viewModel.message.first { it == R.string.g1_s01_document_saved }
        assertNull(viewModel.upload.value)
        // A load that overlaps the save may list the document before its event; the reload adds it.
        val content = viewModel.state.first { state ->
            val data = (state as? UiState.Success)?.data
            val saved = data?.documents?.firstOrNull { it.title == "ket-qua" }
            saved != null && data.timeline.any { it.event.source.sourceId == saved.documentId }
        }.data<ProfileContent>()
        val document = content.documents.single { it.title == "ket-qua" }
        viewModel.openEvidence(document.documentId)
        // The reload after the save may still hold the store, so the bytes can arrive later.
        val evidence = viewModel.evidence.first { it != null }
        assertArrayEquals(byteArrayOf(1, 2, 3), evidence?.bytes)
        assertNull(evidence?.text)
    }

    @Test
    fun unreadableOversizedAndOtherFilesAreRefused() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = profileViewModel()

        viewModel.pickFile { throw IOException("gone") }
        assertEquals(R.string.g1_s01_file_unreadable, viewModel.message.value)
        viewModel.pickFile { pdf(ByteArray(MAX_UPLOAD_BYTES + 1)) }
        assertEquals(R.string.g1_s01_file_too_large, viewModel.message.value)
        viewModel.pickFile { PickedFile("a.zip", "application/zip", byteArrayOf(1)) }
        assertEquals(R.string.g1_s01_file_unsupported, viewModel.message.value)
        // The byte store would refuse a GIF after the document is recorded.
        viewModel.pickFile { PickedFile("a.gif", "image/gif", byteArrayOf(1)) }
        assertEquals(R.string.g1_s01_file_unsupported, viewModel.message.value)
        assertNull(viewModel.upload.value)
    }

    @Test
    fun aReadOnlyAccountKeepsTheUploadFormWithTheError() = runTest(dispatcher) {
        signIn(CareRole.FAMILY_CAREGIVER)
        val viewModel = profileViewModel()
        viewModel.pickFile { pdf() }
        viewModel.saveUpload()

        assertEquals(R.string.g1_error_forbidden, viewModel.upload.value?.error)
        signIn(CareRole.VIEW_ONLY)
        assertNull("a picked file does not follow another account", viewModel.upload.value)
    }

    @Test
    fun historyTakenFromADocumentKeepsItsSourceAndAppearsOnTheTimeline() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = profileViewModel()
        viewModel.editForm(text = "Theo phiếu khám", source = DocumentRevisionRef(DEMO_VISIT_NOTE_ID, 1))
        viewModel.addHistory()

        val entry = viewModel.content().history.single { it.draft.text == "Theo phiếu khám" }
        assertEquals(RecordSourceKind.FROM_DOCUMENT, entry.draft.sourceKind)
        assertEquals(DEMO_VISIT_NOTE_ID, entry.draft.sourceDocument?.documentId)
        assertTrue(viewModel.content().timeline.any { it.event.source.sourceId == entry.draft.entryId })
    }

    @Test
    fun theTimelineFiltersBySourceAndDate() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = profileViewModel()
        viewModel.editForm(text = "Một mục tiền sử")
        viewModel.addHistory()

        viewModel.setTimelineFilter(TimelineFilter(SourceType.HEALTH_HISTORY))
        assertEquals(
            listOf(SourceType.HEALTH_HISTORY),
            viewModel.content().timeline.map { it.event.source.sourceType }.distinct(),
        )
        viewModel.setTimelineFilter(TimelineFilter(fromInclusiveEpochMillis = 0, untilExclusiveEpochMillis = 1))
        assertTrue(viewModel.content().timeline.isEmpty())
    }

    @Test
    fun pickedDaysAreTheDevicesDays() {
        val zone = TimeZone.getTimeZone("GMT+7")
        val dayUtc = 1_800_000_000_000L / 86_400_000 * 86_400_000
        assertEquals(dayUtc - 7 * 3_600_000, localMidnight(dayUtc, 0, zone))
        assertEquals(dayUtc + 17 * 3_600_000, localMidnight(dayUtc, 1, zone))
    }

    @Test
    fun consentIsStoredAndAiCleanupReportsWhatItRemoved() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel: PrivateSpaceViewModel = privateSpaceViewModel()
        viewModel.requestUnlock()
        viewModel.onAuthResult(true)
        viewModel.setAiConsent(true)
        assertEquals(true, privateSpace.aiConsent().getOrThrow())

        aiData.register("ok") { account -> if (account == auth.currentSession.value.uid) 2 else 0 }
        aiData.register("broken") { error("boom") }
        viewModel.clearAiData()
        assertEquals(2, viewModel.aiCleanup.value?.removedItems)
        assertEquals(setOf("broken"), viewModel.aiCleanup.value?.failed)

        viewModel.lock()
        assertNull(viewModel.aiCleanup.value)
    }

    @Test
    fun locationIsSharedOnlyWithConsentAndOnlyOncePerRequest() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = helpViewModel()
        viewModel.toggleRecipient(ACTOR_FAMILY_CAREGIVER)
        viewModel.send()
        assertTrue(location.shared.isEmpty())

        viewModel.toggleRecipient(ACTOR_FAMILY_CAREGIVER)
        viewModel.setAttachLocation(true)
        viewModel.send()
        assertEquals(listOf(setOf(ACTOR_FAMILY_CAREGIVER)), location.shared)
        val sent = viewModel.state.value.data<HelpContent>().requests
        val card = sent.single { it.locationShare != null }.locationShare
        assertEquals("loc-1", card?.shareId)
        assertEquals(listOf("loc-1"), location.kept)
        assertTrue(location.stopped.isEmpty())
    }

    @Test
    fun theRequestStillGoesOutWithoutALocation() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        location.available = false
        val viewModel = helpViewModel()
        viewModel.toggleRecipient(ACTOR_FAMILY_CAREGIVER)
        viewModel.setAttachLocation(true)
        viewModel.send()

        assertEquals(R.string.g1_s18_sent_without_location, viewModel.message.value)
        assertEquals(2, viewModel.state.value.data<HelpContent>().requests.size)
    }

    @Test
    fun anUnclaimedRequestNeedsFollowUpAfterItsWindow() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val request = helpViewModel().state.value.data<HelpContent>().requests.single()

        assertTrue(!request.needsFollowUp(request.respondByEpochMillis))
        assertTrue(request.needsFollowUp(request.respondByEpochMillis + 1))
        assertTrue(
            !request.copy(status = com.glueck.app.features.g1_profile_comms.model.HelpStatus.CLAIMED)
                .needsFollowUp(request.respondByEpochMillis + 1),
        )
    }
}
