package com.glueck.app.features.g5_experience_location.ui

import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g5_experience_location.model.EmergencyCardSnapshot
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmergencyCardViewModelTest : G5ViewModelFixture() {

    @Test
    fun freshSourceShowsNoStaleWarningAndToggleSimulatesStaleWarning() = runTest(dispatcher) {
        val vm = emergencyViewModel()
        assertEquals(UiState.Error(R.string.g5_error_signed_out), vm.state.value)

        signIn(CareRole.OWNER)
        val freshCard = vm.state.value.data<EmergencyCardSnapshot>()
        assertFalse(freshCard.isStaleSource)
        assertTrue(freshCard.activeMedications.any { it.contains("Metformin") })

        vm.toggleSimulateStale()
        val staleCard = vm.state.value.data<EmergencyCardSnapshot>()
        assertTrue(staleCard.isStaleSource)
    }

    @Test
    fun oldSourceTimestampTriggersStaleWarningAutomatically() = runTest(dispatcher) {
        medicationUpdatedAtMillis = nowMillis - 30L * 3_600_000L
        signIn(CareRole.OWNER)
        val vm = emergencyViewModel()

        val card = vm.state.value.data<EmergencyCardSnapshot>()
        assertTrue(card.isStaleSource)
    }

    @Test
    fun externalHelperWithoutEmergencyScopeIsForbidden() = runTest(dispatcher) {
        signIn(CareRole.EXTERNAL_HELPER)
        val vm = emergencyViewModel()

        assertEquals(UiState.Error(R.string.g5_error_forbidden), vm.state.value)
    }

    @Test
    fun openSourceAndExportShortCardRespectsShareTogglesAndStaleFlag() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val vm = emergencyViewModel()

        vm.openSource()
        assertTrue(vm.showSourceDialog.value)
        vm.closeSource()
        assertFalse(vm.showSourceDialog.value)

        vm.setMinimalShare(true)
        vm.setMedsShared(false)
        vm.toggleSimulateStale()
        vm.exportAndOpenShortCard()

        val preview = vm.shortCardPreview.value!!
        assertTrue(preview.isStaleSource)
        assertTrue(preview.summaryLines.any { it.contains("Nhóm máu: O+") })
        assertTrue(preview.summaryLines.any { it.contains("Dị ứng:") })
        assertFalse(preview.summaryLines.any { it.contains("Thuốc đang dùng:") })
        assertFalse(preview.summaryLines.any { it.contains("Bệnh nền:") })

        vm.closeShortCardPreview()
        assertEquals(null, vm.shortCardPreview.value)
    }
}
