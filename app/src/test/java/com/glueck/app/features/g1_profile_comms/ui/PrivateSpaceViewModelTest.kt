package com.glueck.app.features.g1_profile_comms.ui

import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g1_profile_comms.ui.privacy.PrivateSpaceContent
import com.glueck.app.features.g1_profile_comms.ui.privacy.PrivateSpaceViewModel
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker.Companion.ACTOR_OWNER
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivateSpaceViewModelTest : G1ViewModelFixture() {

    private fun PrivateSpaceViewModel.content() = state.value.data<PrivateSpaceContent>()

    private fun PrivateSpaceViewModel.unlock() {
        requestUnlock()
        onAuthResult(true)
    }

    private fun PrivateSpaceViewModel.notes() = (content() as PrivateSpaceContent.Unlocked).notes

    @Test
    fun cancelledAuthenticationStaysLocked() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = privateSpaceViewModel()
        assertEquals(PrivateSpaceContent.Locked, viewModel.content())

        viewModel.requestUnlock()
        viewModel.onAuthResult(false)
        assertEquals(PrivateSpaceContent.Locked, viewModel.content())
        assertEquals(R.string.g1_s16_auth_cancelled, viewModel.message.value)
        // A late success without a prompt must not open the space.
        viewModel.onAuthResult(true)
        assertEquals(PrivateSpaceContent.Locked, viewModel.content())
    }

    @Test
    fun notesAreSavedEncryptedAndHiddenOnceLocked() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = privateSpaceViewModel()
        viewModel.unlock()
        viewModel.editForm(text = "ghi chú bí mật")
        viewModel.saveNote()

        assertEquals("ghi chú bí mật", viewModel.notes().single().text)
        val stored = privateSpace.storedBodies(ACTOR_OWNER).single()
        assertFalse(String(stored).contains("ghi chú bí mật"))

        viewModel.lock()
        assertEquals(PrivateSpaceContent.Locked, viewModel.content())
        assertEquals("", viewModel.form.value.text)
    }

    @Test
    fun editingReplacesTheNoteAndDeleteAllClearsThem() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = privateSpaceViewModel()
        viewModel.unlock()
        viewModel.editForm(text = "một")
        viewModel.saveNote()
        viewModel.editNote(viewModel.notes().single())
        viewModel.editForm(text = "hai")
        viewModel.saveNote()
        assertEquals(listOf("hai"), viewModel.notes().map { it.text })

        viewModel.deleteAll()
        assertTrue(viewModel.notes().isEmpty())
    }

    @Test
    fun anotherAccountStartsLockedAndNeverSeesTheNotes() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = privateSpaceViewModel()
        viewModel.unlock()
        viewModel.editForm(text = "của chủ hồ sơ")
        viewModel.saveNote()

        signIn(CareRole.FAMILY_CAREGIVER)
        assertEquals(PrivateSpaceContent.Locked, viewModel.content())
        viewModel.unlock()
        assertTrue(viewModel.notes().isEmpty())

        auth.signOut()
        assertEquals(UiState.Error(R.string.g1_error_signed_out), viewModel.state.value)
    }
}
