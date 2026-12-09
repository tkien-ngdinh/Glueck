package com.glueck.app.features.g1_profile_comms.ui

import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentContentSource
import com.glueck.app.core.contracts.DocumentQuery
import com.glueck.app.core.contracts.DocumentRepository
import com.glueck.app.core.contracts.MedicalDocument
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g1_profile_comms.data.FakeProfileDocumentStore.Companion.DEMO_DOCUMENT_ID
import com.glueck.app.features.g1_profile_comms.data.FakeProfileDocumentStore.Companion.DEMO_PROFILE_ID
import com.glueck.app.features.g1_profile_comms.data.FakeProfileDocumentStore.Companion.DEMO_VISIT_NOTE_ID
import com.glueck.app.features.g1_profile_comms.model.PackItemStatus
import com.glueck.app.features.g1_profile_comms.model.PackStatus
import com.glueck.app.features.g1_profile_comms.ui.offline.OfflinePackContent
import com.glueck.app.features.g1_profile_comms.ui.offline.OfflinePackViewModel
import java.io.ByteArrayInputStream
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OfflinePackViewModelTest : G1ViewModelFixture() {

    private fun OfflinePackViewModel.content() = state.value.data<OfflinePackContent>()

    private fun OfflinePackViewModel.prepareBoth() {
        toggle(DEMO_DOCUMENT_ID)
        toggle(DEMO_VISIT_NOTE_ID)
        createPack()
    }

    @Test
    fun downloadShowsProgressThenReadyAndOpensOffline() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = offlineViewModel()
        assertNull(viewModel.content().pack)

        viewModel.prepareBoth()
        assertEquals(PackStatus.DOWNLOADING, viewModel.content().pack?.status)
        advance()

        val pack = viewModel.content().pack!!
        assertEquals(PackStatus.READY, pack.status)
        assertEquals(2, pack.verifiedCount)
        viewModel.open(pack.items.first { it.documentId == DEMO_DOCUMENT_ID })
        assertEquals("Glueck demo prescription", viewModel.opened.value?.text)
    }

    @Test
    fun aFailedPartKeepsThePackIncompleteUntilResumed() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = offlineViewModel()
        viewModel.failNextDownload()
        viewModel.prepareBoth()
        advance()

        val incomplete = viewModel.content().pack!!
        assertEquals(PackStatus.INCOMPLETE, incomplete.status)
        assertEquals(1, incomplete.items.count { it.status == PackItemStatus.FAILED })

        viewModel.resume()
        advance()
        assertEquals(PackStatus.READY, viewModel.content().pack?.status)
    }

    @Test
    fun aNewerSourceRevisionMarksThePackStale() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = offlineViewModel()
        viewModel.prepareBoth()
        advance()
        store.replaceContent(
            DEMO_DOCUMENT_ID, 1, "text/plain", DocumentContentSource { ByteArrayInputStream("v2".toByteArray()) },
        ).getOrThrow()
        packs.checkFreshness(DEMO_PROFILE_ID).getOrThrow()

        // The store hashes content on a real IO thread, so wait for the state instead of reading it.
        viewModel.state.first { (it as? UiState.Success)?.data?.pack?.status == PackStatus.STALE }
    }

    @Test
    fun onlyTheOwnerOfTheActiveProfileMayPrepare() = runTest(dispatcher) {
        signIn(CareRole.FAMILY_CAREGIVER)
        auth.setActiveProfile(DEMO_PROFILE_ID)
        assertEquals(UiState.Error(R.string.g1_s19_owner_only), offlineViewModel().state.value)
    }

    @Test
    fun theShownPackFollowsTheActiveProfile() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        grantProfile("profile-other")
        val viewModel = offlineViewModel()
        viewModel.prepareBoth()
        advance()

        // Shared with the owner account but not owned by it.
        auth.setActiveProfile("profile-other")
        assertEquals(UiState.Error(R.string.g1_s19_owner_only), viewModel.state.value)
        auth.setActiveProfile(DEMO_PROFILE_ID)
        assertEquals(PackStatus.READY, viewModel.content().pack?.status)
    }

    @Test
    fun aVerifiedPackStillOpensWhenTheSourceListCannotBeRead() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        offlineViewModel().prepareBoth()
        advance()
        val unreachable = object : DocumentRepository by store {
            override suspend fun documents(query: DocumentQuery): Result<List<MedicalDocument>> =
                Result.failure(ContractError.Network("offline"))
        }

        val viewModel = offlineViewModel(sources = unreachable)

        val pack = viewModel.content().pack!!
        assertEquals(PackStatus.READY, pack.status)
        assertEquals(R.string.g1_error_network, viewModel.content().sourcesError)
        viewModel.open(pack.items.first { it.documentId == DEMO_DOCUMENT_ID })
        assertEquals("Glueck demo prescription", viewModel.opened.value?.text)
    }

    @Test
    fun withoutAPackAnUnreadableSourceListIsAnError() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val unreachable = object : DocumentRepository by store {
            override suspend fun documents(query: DocumentQuery): Result<List<MedicalDocument>> =
                Result.failure(ContractError.Network("offline"))
        }

        assertEquals(UiState.Error(R.string.g1_error_network), offlineViewModel(sources = unreachable).state.value)
    }

    @Test
    fun signOutRemovesThePack() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = offlineViewModel()
        viewModel.prepareBoth()
        advance(150)
        auth.signOut()
        advance()

        signIn(CareRole.OWNER)
        assertNull(viewModel.content().pack)
    }
}
