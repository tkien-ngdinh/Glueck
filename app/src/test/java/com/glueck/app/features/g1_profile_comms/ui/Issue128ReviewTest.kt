package com.glueck.app.features.g1_profile_comms.ui

import androidx.lifecycle.ViewModelStore
import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentRepository
import com.glueck.app.core.contracts.DocumentRevisionRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.contracts.TimelineAdapter
import com.glueck.app.core.contracts.TimelineEvent
import com.glueck.app.core.contracts.TimelineItem
import com.glueck.app.features.g1_profile_comms.data.FakeProfileDocumentStore.Companion.DEMO_VISIT_NOTE_ID
import com.glueck.app.features.g1_profile_comms.model.HelpDraft
import com.glueck.app.features.g1_profile_comms.model.HelpRequest
import com.glueck.app.features.g1_profile_comms.model.HelpRequestRepository
import com.glueck.app.features.g1_profile_comms.ui.help.HelpViewModel
import com.glueck.app.features.g1_profile_comms.ui.profile.PickedFile
import com.glueck.app.features.g1_profile_comms.ui.profile.ProfileContent
import com.glueck.app.features.g1_profile_comms.ui.profile.ProfileViewModel
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker.Companion.ACTOR_FAMILY_CAREGIVER
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The cases raised in the review of #128. */
class Issue128ReviewTest : G1ViewModelFixture() {

    private fun ProfileViewModel.content() = state.value.data<ProfileContent>()

    /** A timeline that is down until [up]. */
    private inner class FlakyTimeline : TimelineAdapter by store {
        var up = false

        override suspend fun publish(event: TimelineEvent): Result<TimelineItem> =
            if (up) store.publish(event) else Result.failure(ContractError.Network("down"))
    }

    /** Fails with [failure] first; [saveAnyway] models an answer lost after the server saved. */
    private inner class FlakyHelp : HelpRequestRepository by help {
        var failure: ContractError? = ContractError.Network("no answer")
        var saveAnyway = false
        val drafts = mutableListOf<HelpDraft>()

        override suspend fun create(draft: HelpDraft): Result<HelpRequest> {
            drafts += draft
            val error = failure ?: return help.create(draft)
            if (saveAnyway) help.create(draft).getOrThrow()
            return Result.failure(error)
        }
    }

    private fun HelpViewModel.fillIn(attach: Boolean = true) {
        toggleRecipient(ACTOR_FAMILY_CAREGIVER)
        setAttachLocation(attach)
    }

    @Test
    fun aFailedPublishIsFinishedAfterARestartWithoutASecondRecord() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val timeline = FlakyTimeline()
        val first = profileViewModel(timeline = timeline)
        first.editForm(text = "Dị ứng phấn hoa")
        first.addHistory()
        assertEquals(1, first.content().pendingTimeline)
        assertEquals("", first.form.value.text)

        timeline.up = true
        val restarted = profileViewModel(timeline = timeline)
        val content = restarted.content()
        assertEquals(0, content.pendingTimeline)
        val entry = content.history.single { it.draft.text == "Dị ứng phấn hoa" }
        assertEquals(1, content.timeline.count { it.event.source.sourceId == entry.draft.entryId })
        assertTrue(pendingTimeline.entries.isEmpty())
    }

    @Test
    fun aHistoryEventOpensTheEntryAndItsEvidence() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = profileViewModel()
        viewModel.editForm(text = "Theo phiếu khám", source = DocumentRevisionRef(DEMO_VISIT_NOTE_ID, 1))
        viewModel.addHistory()
        val event = viewModel.content().timeline.first { it.event.source.sourceType == SourceType.HEALTH_HISTORY }.event

        viewModel.openHistory(event.source.sourceId, event.sourceRevision)
        assertEquals("Theo phiếu khám", viewModel.historyView.value?.draft?.text)
        assertEquals(DEMO_VISIT_NOTE_ID, viewModel.historyView.value?.draft?.sourceDocument?.documentId)
    }

    @Test
    fun anOpenPreviewClosesWhenItsPermissionIsRevoked() = runTest(dispatcher) {
        signIn(CareRole.FAMILY_CAREGIVER)
        var revoked = false
        val documents = object : DocumentRepository by store {
            override suspend fun document(documentId: String) =
                if (revoked) Result.failure(ContractError.Forbidden()) else store.document(documentId)
        }
        val viewModel = profileViewModel(documents = documents)
        val shown = viewModel.content().documents.first()
        viewModel.openEvidence(shown.documentId)
        viewModel.evidence.first { it != null }

        revoked = true
        val account = auth.currentSession.value.uid
        val grant = access.listVisibleProfiles(account).getOrThrow().first()
        access.revokeGrant(grant.grantId)
        advance()

        assertNull(viewModel.evidence.value)
    }

    @Test
    fun aRetryAfterNoAnswerSendsTheSameRequestAndKeepsItsLocation() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        location.available = false
        val repository = FlakyHelp()
        val viewModel = helpViewModel(repository = repository)
        viewModel.fillIn()
        viewModel.send()

        // The location works now, but the request already written must not change.
        location.available = true
        repository.failure = null
        viewModel.send()

        assertEquals(repository.drafts[0], repository.drafts[1])
        assertTrue(location.shared.isEmpty())
        assertEquals(R.string.g1_s18_sent_without_location, viewModel.message.value)
    }

    @Test
    fun aLostAnswerIsReconciledWithTheSavedRequest() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val repository = FlakyHelp().apply { saveAnyway = true }
        val viewModel = helpViewModel(repository = repository)
        viewModel.fillIn()
        viewModel.send()
        advance()

        assertTrue(viewModel.form.value.recipients.isEmpty())
        assertEquals(listOf("loc-1"), location.kept)
        assertTrue(location.stopped.isEmpty())
    }

    @Test
    fun aRefusedRequestStopsItsLocationShare() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val repository = FlakyHelp().apply { failure = ContractError.Forbidden() }
        val viewModel = helpViewModel(repository = repository)
        viewModel.fillIn()
        viewModel.send()

        assertEquals(listOf("loc-1"), location.stopped)
        assertEquals(R.string.g1_error_forbidden, viewModel.message.value)
    }

    @Test
    fun leavingTheScreenGivesUpAnUnsentRequest() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = helpViewModel(repository = FlakyHelp())
        viewModel.fillIn()
        viewModel.send()
        assertTrue(location.stopped.isEmpty())

        ViewModelStore().apply { put("help", viewModel) }.clear()

        assertEquals(listOf("loc-1"), location.stopped)
    }

    @Test
    fun changingTheProfileGivesUpAnUnsentRequest() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = helpViewModel(repository = FlakyHelp())
        viewModel.fillIn()
        viewModel.send()

        auth.setActiveProfile("another-profile").getOrThrow()

        assertEquals(listOf("loc-1"), location.stopped)
    }

    @Test
    fun aPickedPdfStillShowsBeforeItIsSaved() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = profileViewModel()
        viewModel.pickFile { PickedFile("a.pdf", "application/pdf", byteArrayOf(1)) }
        assertEquals("a", viewModel.upload.value?.title)
    }
}
