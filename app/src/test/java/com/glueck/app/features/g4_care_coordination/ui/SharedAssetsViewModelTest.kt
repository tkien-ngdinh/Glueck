package com.glueck.app.features.g4_care_coordination.ui

import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.model.AssetCondition
import com.glueck.app.features.g4_care_coordination.model.AssetStatus
import com.glueck.app.features.g4_care_coordination.model.SharedAsset
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SharedAssetsViewModelTest : G4ViewModelFixture() {

    @Test
    fun reserveAndQrHandoverCheckOutAndReturnAsset() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val vm = assetsViewModel()

        vm.reserveAsset("asset-02")
        assertEquals(R.string.g4_s22_reserve_ok, vm.message.value)
        val reserved = vm.state.value.data<List<SharedAsset>>().first { it.assetId == "asset-02" }
        assertEquals(AssetStatus.RESERVED, reserved.status)
        assertEquals(FakeAccessChecker.ACTOR_OWNER, reserved.reservedById)

        // Check out via QR
        vm.updateForm(qrCode = "GLUECK-ASSET-02", condition = AssetCondition.GOOD, note = "Mượn đo SpO2")
        vm.submitQrHandover()
        assertEquals(R.string.g4_s22_handover_ok, vm.message.value)
        val checkedOut = vm.state.value.data<List<SharedAsset>>().first { it.assetId == "asset-02" }
        assertEquals(AssetStatus.CHECKED_OUT, checkedOut.status)
        assertEquals(FakeAccessChecker.ACTOR_OWNER, checkedOut.currentHolderId)

        // Return via QR by same holder
        vm.updateForm(qrCode = "GLUECK-ASSET-02", condition = AssetCondition.FAIR, note = "Đã trả")
        vm.submitQrHandover()
        val returned = vm.state.value.data<List<SharedAsset>>().first { it.assetId == "asset-02" }
        assertEquals(AssetStatus.AVAILABLE, returned.status)
        assertNull(returned.currentHolderId)
        assertEquals(AssetCondition.FAIR, returned.condition)
    }

    @Test
    fun unknownQrCodeShowsNotFoundError() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val vm = assetsViewModel()

        vm.updateForm(qrCode = "UNKNOWN-QR-999", condition = AssetCondition.GOOD, note = "")
        vm.submitQrHandover()
        assertEquals(R.string.g4_error_not_found, vm.message.value)
    }
}
