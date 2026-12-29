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
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.glueck.app.core.contracts.DocumentContentSource
import com.glueck.app.core.contracts.DocumentQuery
import com.glueck.app.core.contracts.DocumentStatus
import com.glueck.app.core.contracts.MedicalDocument
import com.glueck.app.core.contracts.NewDocument
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g1_profile_comms.ui.help.RECONCILE_MILLIS
import kotlinx.coroutines.CompletableDeferred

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
        /** Holds the answer back until completed. */
        var gate: CompletableDeferred<Unit>? = null
        val drafts = mutableListOf<HelpDraft>()

        override suspend fun create(draft: HelpDraft): Result<HelpRequest> {
            drafts += draft
            gate?.await()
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
        // The request may still be on its way, so the share gets time to be claimed by it.
        assertTrue(location.stopped.isEmpty())
        advance(RECONCILE_MILLIS + 1)

        assertEquals(listOf("loc-1"), location.stopped)
    }

    @Test
    fun changingTheProfileGivesUpAnUnsentRequest() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = helpViewModel(repository = FlakyHelp())
        viewModel.fillIn()
        viewModel.send()

        auth.setActiveProfile("another-profile").getOrThrow()
        advance(RECONCILE_MILLIS + 1)

        assertEquals(listOf("loc-1"), location.stopped)
    }

    @Test
    fun aPickedPdfStillShowsBeforeItIsSaved() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = profileViewModel()
        viewModel.pickFile { PickedFile("a.pdf", "application/pdf", byteArrayOf(1)) }
        assertEquals("a", viewModel.upload.value?.title)
    }

    @Test
    fun aProfileChangedDuringASendNeverReusesTheOldDraft() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val repository = FlakyHelp().apply { gate = CompletableDeferred() }
        val viewModel = helpViewModel(repository = repository)
        viewModel.fillIn(attach = false)
        viewModel.send()

        auth.setActiveProfile("another-profile").getOrThrow()
        repository.gate?.complete(Unit)
        assertEquals(R.string.g1_s18_unconfirmed, viewModel.message.value)

        repository.failure = null
        viewModel.send()

        assertEquals("another-profile", repository.drafts.last().profileId)
        assertTrue(repository.drafts.first().requestId != repository.drafts.last().requestId)
    }

    @Test
    fun aRequestSavedWhileTheScreenIsLeftKeepsItsLocation() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val repository = FlakyHelp().apply {
            gate = CompletableDeferred()
            saveAnyway = true
        }
        val viewModel = helpViewModel(repository = repository)
        viewModel.fillIn()
        viewModel.send()

        ViewModelStore().apply { put("help", viewModel) }.clear()
        repository.gate?.complete(Unit)
        advance(RECONCILE_MILLIS + 1)

        assertEquals(listOf("loc-1"), location.kept)
        assertTrue(location.stopped.isEmpty())
    }

    @Test
    fun aFailedReadWhileReconcilingKeepsTheShareOfASavedRequest() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        var reads = 0
        val flaky = FlakyHelp().apply {
            gate = CompletableDeferred()
            saveAnyway = true
        }
        // Like Firestore: the listener ends with its error, and the next one can read.
        val repository = object : HelpRequestRepository by flaky {
            override fun observeRequests() = flow {
                reads++
                if (reads == 2) throw ContractError.Network("listener dropped")
                emitAll(help.observeRequests())
            }
        }
        val viewModel = helpViewModel(repository = repository)
        viewModel.fillIn()
        viewModel.send()

        ViewModelStore().apply { put("help", viewModel) }.clear()
        flaky.gate?.complete(Unit)
        advance(RECONCILE_MILLIS + 1)

        assertEquals(3, reads)
        assertEquals(listOf("loc-1"), location.kept)
        assertTrue(location.stopped.isEmpty())
    }

    @Test
    fun aHalfDoneUploadWaitsForItsBytesAndIsFinishedUnderTheSameId() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val bytes = byteArrayOf(7, 8, 9)
        // Stored through the fake, then reported as a real store would while the bytes are missing.
        var uploaded = false
        val documents = object : DocumentRepository by store {
            fun MedicalDocument.asSeen() =
                if (uploaded || title != "scan") this else copy(status = DocumentStatus.FAILED)

            override suspend fun documents(query: DocumentQuery) = store.documents(query).map { all -> all.map { it.asSeen() } }

            override suspend fun revisions(documentId: String) =
                store.revisions(documentId).map { all -> all.map { it.asSeen() } }

            override suspend fun addDocument(request: NewDocument, content: DocumentContentSource) =
                store.addDocument(request, content).mapCatching {
                    if (!uploaded) throw ContractError.Retryable("Upload failed")
                    it
                }
        }
        val viewModel = profileViewModel(documents = documents)
        viewModel.pickFile { PickedFile("scan.pdf", "application/pdf", bytes) }
        val id = viewModel.upload.value!!.documentId
        viewModel.saveUpload()
        viewModel.upload.first { it?.error != null }
        viewModel.dismissUpload()

        val restarted = profileViewModel(documents = documents)
        // The fake store works on a real IO thread, so wait for the screen to load.
        val before = restarted.state.first { it is UiState.Success }.data<ProfileContent>()
        assertTrue(before.timeline.none { it.event.source.sourceId == id })
        assertEquals(listOf(id), pendingTimeline.entries.map { it.sourceId })

        restarted.pickFile { PickedFile("lai.pdf", "application/pdf", bytes) }
        val resumed = restarted.upload.first { it != null }
        assertEquals(id, resumed?.documentId)
        assertEquals("scan", resumed?.title)
        uploaded = true
        restarted.saveUpload()
        restarted.message.first { it == R.string.g1_s01_document_saved }

        assertTrue(pendingTimeline.entries.isEmpty())
        val after = restarted.state.first { state ->
            (state as? UiState.Success)?.data?.timeline?.any { it.event.source.sourceId == id } == true
        }.data<ProfileContent>()
        assertEquals(1, after.documents.count { it.title == "scan" })
    }

    /** Lets a test hold the permission check that follows an access event. */
    private inner class GatedDocuments : DocumentRepository by store {
        var gate: CompletableDeferred<Result<Unit>>? = null

        override suspend fun document(documentId: String): Result<MedicalDocument> {
            val held = gate ?: return store.document(documentId)
            gate = null
            return held.await().fold({ store.document(documentId) }, { Result.failure(it) })
        }
    }

    private suspend fun emitAccessEvent() {
        val grant = access.listVisibleProfiles(auth.currentSession.value.uid).getOrThrow().first()
        access.upsertGrant(grant)
    }

    @Test
    fun aLateRecheckDoesNotReopenAClosedPreview() = runTest(dispatcher) {
        signIn(CareRole.FAMILY_CAREGIVER)
        val documents = GatedDocuments()
        val viewModel = profileViewModel(documents = documents)
        viewModel.openEvidence(viewModel.content().documents.first().documentId)
        viewModel.evidence.first { it != null }

        val answer = CompletableDeferred<Result<Unit>>()
        documents.gate = answer
        emitAccessEvent()
        viewModel.closeEvidence()
        answer.complete(Result.success(Unit))
        advance()

        assertNull(viewModel.evidence.value)
    }

    @Test
    fun aLateRefusalDoesNotCloseAnotherPreview() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val documents = GatedDocuments()
        val viewModel = profileViewModel(documents = documents)
        val (first, second) = viewModel.content().documents.map { it.documentId }
        viewModel.openEvidence(first)
        viewModel.evidence.first { it != null }

        val answer = CompletableDeferred<Result<Unit>>()
        documents.gate = answer
        emitAccessEvent()
        viewModel.openEvidence(second)
        viewModel.evidence.first { it?.document?.documentId == second }
        answer.complete(Result.failure(ContractError.Forbidden()))
        advance()

        assertEquals(second, viewModel.evidence.value?.document?.documentId)
    }

}
