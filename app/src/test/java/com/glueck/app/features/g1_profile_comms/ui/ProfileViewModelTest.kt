package com.glueck.app.features.g1_profile_comms.ui

import com.glueck.app.features.g1_profile_comms.data.FakeProfileDocumentStore
import com.glueck.app.core.contracts.DocumentRepository
import com.glueck.app.core.contracts.ContractError
import kotlinx.coroutines.CompletableDeferred
import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g1_profile_comms.data.FakeProfileDocumentStore.Companion.DEMO_DOCUMENT_ID
import com.glueck.app.features.g1_profile_comms.data.FakeProfileDocumentStore.Companion.DEMO_PROFILE_ID
import com.glueck.app.features.g1_profile_comms.ui.profile.ProfileContent
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileViewModelTest : G1ViewModelFixture() {

    @Test
    fun signedOutShowsErrorAndSigningInLoadsTheActiveProfile() = runTest(dispatcher) {
        val viewModel = profileViewModel()
        assertEquals(UiState.Error(R.string.g1_error_signed_out), viewModel.state.value)

        signIn(CareRole.OWNER)
        val content = viewModel.state.value.data<ProfileContent>()
        assertEquals(DEMO_PROFILE_ID, content.profile.profileId)
        assertEquals(2, content.history.size)
        assertEquals(2, content.documents.size)
        assertEquals(1, content.timeline.size)

        auth.signOut()
        assertEquals(UiState.Error(R.string.g1_error_signed_out), viewModel.state.value)
    }

    @Test
    fun profileAndDocumentsStayUsableWhenTheTimelineSourceIsDown() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        // The real modes have no timeline source yet: it answers NotFound.
        val viewModel = com.glueck.app.features.g1_profile_comms.ui.profile.ProfileViewModel(
            androidx.lifecycle.SavedStateHandle(mapOf("profileId" to null)),
            auth, store, store,
            com.glueck.app.features.g1_profile_comms.data.UnavailableProfileDocumentSource,
            dispatcher, access, pendingTimeline,
        )
        val content = viewModel.state.value.data<ProfileContent>()
        assertEquals(DEMO_PROFILE_ID, content.profile.profileId)
        assertEquals(2, content.documents.size)
        assertTrue(content.timeline.isEmpty())
        assertEquals(false, content.timelineAvailable)
    }

    @Test
    fun contentFollowsTheT01ActiveProfile() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        grantProfile("profile-other")
        // The C01 fake has no record for the second profile, so selecting it must not keep showing
        // the data of the first one.
        val viewModel = profileViewModel()
        assertEquals(DEMO_PROFILE_ID, viewModel.state.value.data<ProfileContent>().profile.profileId)

        auth.setActiveProfile("profile-unknown")
        assertEquals("falls back to a readable profile", DEMO_PROFILE_ID, auth.currentSession.value.activeProfileId)
        val content = viewModel.state.value.data<ProfileContent>()
        assertTrue(content.documents.all { it.targetId == DEMO_PROFILE_ID })
        assertTrue(content.timeline.all { it.event.targetId == DEMO_PROFILE_ID })
    }

    @Test
    fun routeProfileTheAccountCannotReadIsIgnored() = runTest(dispatcher) {
        signIn(CareRole.FAMILY_CAREGIVER)
        val viewModel = profileViewModel("profile-grandpa-01")
        assertEquals(DEMO_PROFILE_ID, viewModel.state.value.data<ProfileContent>().profile.profileId)
        assertEquals(DEMO_PROFILE_ID, auth.currentSession.value.activeProfileId)
    }

    @Test
    fun accountWithoutReadableProfileShowsEmpty() = runTest(dispatcher) {
        signIn(CareRole.VIEW_ONLY)
        assertEquals(UiState.Empty, profileViewModel().state.value)
    }

    @Test
    fun declaringHistorySavesOnceAndShowsIt() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = profileViewModel()
        viewModel.editForm(text = "Dị ứng hải sản")
        viewModel.addHistory()
        viewModel.addHistory()

        val history = viewModel.state.value.data<ProfileContent>().history
        assertEquals(1, history.count { it.draft.text == "Dị ứng hải sản" })
        assertEquals("", viewModel.form.value.text)
        assertEquals(R.string.g1_s01_history_saved, viewModel.message.value)
    }

    @Test
    fun readOnlyAccountCannotDeclareAndKeepsTheDraft() = runTest(dispatcher) {
        signIn(CareRole.FAMILY_CAREGIVER)
        val viewModel = profileViewModel()
        viewModel.editForm(text = "X")
        viewModel.addHistory()

        assertEquals(R.string.g1_error_forbidden, viewModel.message.value)
        assertEquals("X", viewModel.form.value.text)
    }

    @Test
    fun openedEvidenceIsClosedWhenTheAccountChanges() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = profileViewModel()
        viewModel.openEvidence(DEMO_DOCUMENT_ID)
        assertEquals("Glueck demo prescription", viewModel.evidence.value?.text)

        signIn(CareRole.VIEW_ONLY)
        assertNull(viewModel.evidence.value)
    }

    @Test
    fun aMissingRevisionIsNotReplacedByAnotherOne() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = profileViewModel()

        viewModel.openEvidence(DEMO_DOCUMENT_ID, revision = 99)

        assertNull(viewModel.evidence.value)
        assertEquals(R.string.g1_error_not_found, viewModel.message.value)
        viewModel.openEvidence(DEMO_DOCUMENT_ID, revision = 1)
        assertEquals(1L, viewModel.evidence.value?.document?.revision)
    }

    @Test
    fun evidenceStillBeingReadIsDroppedWhenTheProfileChanges() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        grantProfile("profile-other")
        // The read of the content waits until the scheduler is run.
        val viewModel = profileViewModel(io = StandardTestDispatcher(dispatcher.scheduler))
        viewModel.openEvidence(DEMO_DOCUMENT_ID)
        assertNull(viewModel.evidence.value)

        auth.setActiveProfile("profile-other")
        dispatcher.scheduler.runCurrent()

        assertNull(viewModel.evidence.value)
        assertNull(viewModel.message.value)
    }

    @Test
    fun evidenceStillBeingReadIsDroppedWhenTheAccountChanges() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = profileViewModel(io = StandardTestDispatcher(dispatcher.scheduler))
        viewModel.openEvidence(DEMO_DOCUMENT_ID)

        signIn(CareRole.VIEW_ONLY)
        dispatcher.scheduler.runCurrent()

        assertNull(viewModel.evidence.value)
        assertNull(viewModel.message.value)
    }

    @Test
    fun theDocumentBeingDownloadedIsMarkedUntilItOpensOrFails() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val gate = CompletableDeferred<Unit>()
        val slow = object : DocumentRepository by store {
            override suspend fun openContent(documentId: String, revision: Long?): Result<java.io.InputStream> {
                gate.await()
                return Result.failure(ContractError.Network("offline"))
            }
        }
        val viewModel = profileViewModel(documents = slow)
        val id = FakeProfileDocumentStore.DEMO_DOCUMENT_ID
        viewModel.openEvidence(id)
        assertEquals(id, viewModel.evidenceLoading.value)
        gate.complete(Unit)
        assertNull(viewModel.evidenceLoading.value)
        assertNull(viewModel.evidence.value)
    }
}
