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
        assertFalse(preview.subtitle.contains("fixture C12"))
        assertTrue(preview.summaryLines.any { it.contains("Nhóm máu: O+") })
        assertTrue(preview.summaryLines.any { it.contains("Dị ứng:") })
        assertFalse(preview.summaryLines.any { it.contains("Thuốc đang dùng:") })
        assertFalse(preview.summaryLines.any { it.contains("Bệnh nền:") })

        val pdf = vm.renderedPdf.value!!
        assertEquals("application/pdf", pdf.mimeType)
        assertTrue(pdf.excludedPrivateNotes)
        assertTrue(pdf.pdfBytes.isNotEmpty())

        vm.closeShortCardPreview()
        assertEquals(null, vm.shortCardPreview.value)
        assertEquals(null, vm.renderedPdf.value)
    }

    @Test
    fun exportOmitsUnauthorizedOptionalMedicationScopeAndClearsPhiOnSignOut() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val denyMedAccess = object : com.glueck.app.core.contracts.AccessChecker by accessChecker {
            override suspend fun checkAccess(
                actorId: String,
                profileId: String,
                scope: com.glueck.app.core.contracts.CareScope,
                action: com.glueck.app.core.contracts.CareAction,
                engagementId: String?,
                serverNowEpochMillis: Long?,
            ): Result<com.glueck.app.core.contracts.AccessDecision> =
                if (scope == com.glueck.app.core.contracts.CareScope.MEDICATION) {
                    Result.failure(com.glueck.app.core.contracts.ContractError.Forbidden("Medication scope denied"))
                } else {
                    accessChecker.checkAccess(actorId, profileId, scope, action, engagementId, serverNowEpochMillis)
                }
        }
        val vm = emergencyViewModel(customAccessChecker = denyMedAccess)
        vm.setMedsShared(true)
        vm.exportAndOpenShortCard()

        val pdf = vm.renderedPdf.value!!
        assertFalse(com.glueck.app.core.contracts.CareScope.MEDICATION in pdf.includedScopes)
        assertTrue(com.glueck.app.core.contracts.CareScope.PROFILE_CORE in pdf.includedScopes)
        assertTrue(pdf.excludedPrivateNotes)

        // Sign out immediately clears preview and rendered PDF bytes from memory
        auth.signOut()
        assertEquals(null, vm.shortCardPreview.value)
        assertEquals(null, vm.renderedPdf.value)
        assertEquals(UiState.Error(R.string.g5_error_signed_out), vm.state.value)
    }

    @Test
    fun saveCardEditsAndLockScreenShareToggleUpdateSnapshot() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val vm = emergencyViewModel()

        vm.setLockScreenShareEnabled(true)
        assertTrue(vm.state.value.data<EmergencyCardSnapshot>().lockScreenShareEnabled)

        vm.saveCardEdits(
            displayName = "Bà Nội",
            bloodType = "B+",
            allergiesText = "Aspirin, Tôm",
            conditionsText = "Huyết áp cao",
            contactName = "Minh",
            contactPhone = "0909888777",
        )
        val updated = vm.state.value.data<EmergencyCardSnapshot>()
        assertEquals("Bà Nội", updated.displayName)
        assertEquals("B+", updated.bloodType)
        assertEquals(listOf("Aspirin", "Tôm"), updated.allergies)
        assertEquals("Minh", updated.contacts.first().name)
    }
}
