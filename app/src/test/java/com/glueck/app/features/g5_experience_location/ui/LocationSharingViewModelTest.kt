package com.glueck.app.features.g5_experience_location.ui

import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.LocationShareMode
import com.glueck.app.core.contracts.LocationShareSession
import com.glueck.app.core.contracts.LocationShareStatus
import com.glueck.app.core.contracts.LocationShareTtl
import com.glueck.app.core.ui.UiState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LocationSharingViewModelTest : G5ViewModelFixture() {

    @Test
    fun startWithTtlAndStopHidesCoordinatesImmediately() = runTest(dispatcher) {
        val vm = locationViewModel()
        assertEquals(UiState.Error(R.string.g5_error_signed_out), vm.state.value)

        signIn(CareRole.OWNER)
        vm.selectMode(LocationShareMode.LIVE)
        vm.selectTtl(LocationShareTtl.MINUTES_15)
        vm.startSharing()

        assertEquals(R.string.g5_s24_started_ok, vm.message.value)
        val activeSession = vm.state.value.data<List<LocationShareSession>>().first()
        assertEquals(LocationShareStatus.ACTIVE, activeSession.status)
        assertEquals(LocationShareTtl.MINUTES_15, activeSession.ttl)
        assertNotNull(activeSession.latestPoint)

        // Stopping clears coordinates immediately
        vm.stopSharing(activeSession.shareId)
        assertEquals(R.string.g5_s24_stopped_ok, vm.message.value)
        val stoppedSession = vm.state.value.data<List<LocationShareSession>>()
            .first { it.shareId == activeSession.shareId }
        assertEquals(LocationShareStatus.STOPPED, stoppedSession.status)
        assertNull(stoppedSession.latestPoint)
    }

    @Test
    fun ttlExpiryTransitionsSessionToExpiredAndHidesCoordinates() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val vm = locationViewModel()
        vm.selectTtl(LocationShareTtl.MINUTES_30)
        vm.startSharing()

        // Advance past 30 minutes
        nowMillis += 31L * 60_000L
        vm.retry()

        val expired = vm.state.value.data<List<LocationShareSession>>().first()
        assertEquals(LocationShareStatus.EXPIRED, expired.status)
        assertNull(expired.latestPoint)
    }

    @Test
    fun simulatePointUpdateAdvancesSequenceForLiveSession() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val vm = locationViewModel()
        vm.selectMode(LocationShareMode.LIVE)
        vm.selectTtl(LocationShareTtl.MINUTES_60)
        vm.startSharing()

        val initial = vm.state.value.data<List<LocationShareSession>>().first()
        val initialSeq = initial.lastSequence

        vm.simulatePointUpdate(initial.shareId)
        val updated = vm.state.value.data<List<LocationShareSession>>().first()
        assertEquals(initialSeq + 1L, updated.lastSequence)
        assertNotNull(updated.latestPoint)
    }
}
