package com.glueck.app.features.g4_care_coordination.ui

import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.GrantStatus
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.model.AccessSharingSnapshot
import com.glueck.app.features.g4_care_coordination.model.GrantCategory
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessSharingViewModelTest : G4ViewModelFixture() {

    @Test
    fun signedOutShowsErrorAndOwnerLoadsGrants() = runTest(dispatcher) {
        val vm = accessViewModel()
        assertEquals(UiState.Error(R.string.g4_error_signed_out), vm.state.value)

        signIn(CareRole.OWNER)
        val snapshot = vm.state.value.data<AccessSharingSnapshot>()
        assertTrue(snapshot.canManage)
        assertTrue(snapshot.grants.isNotEmpty())
    }

    @Test
    fun ownerCanGrantWithTtlAndRevokeScopeAndFullGrant() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val vm = accessViewModel()

        vm.updateForm(
            inviteeLabel = "Cô Mai",
            inviteeAccountId = "fake-helper-mai",
            purpose = "Hỗ trợ cuối tuần",
            category = GrantCategory.MEDICAL_CARE,
            ttlHours = 24,
            includeCallPolicy = false,
        )
        vm.submitInviteAndGrant()

        assertEquals(R.string.g4_s02_grant_created, vm.message.value)
        val afterGrant = vm.state.value.data<AccessSharingSnapshot>()
        val created = afterGrant.grants.first { it.granteeAccountId == "fake-helper-mai" }
        assertEquals(GrantStatus.ACTIVE, created.status)
        assertTrue(created.expiresAtEpochMillis != null)

        // Partial scope revoke keeps remaining scopes intact
        vm.revokeScope(created.grantId, CareScope.MEDICATION)
        assertEquals(R.string.g4_s02_scope_revoked, vm.message.value)
        val afterPartial = vm.state.value.data<AccessSharingSnapshot>()
            .grants.first { it.grantId == created.grantId }
        assertFalse(afterPartial.scopes.containsKey(CareScope.MEDICATION))
        assertTrue(afterPartial.scopes.containsKey(CareScope.CARE_TASKS_HANDOFF))

        // Full grant revoke marks grant REVOKED and clears scopes
        vm.revokeGrant(created.grantId)
        assertEquals(R.string.g4_s02_grant_revoked, vm.message.value)
        val afterFull = vm.state.value.data<AccessSharingSnapshot>()
            .grants.first { it.grantId == created.grantId }
        assertEquals(GrantStatus.REVOKED, afterFull.status)
        assertTrue(afterFull.scopes.isEmpty())
    }

    @Test
    fun revokingCallPolicyLeavesMedicalScopesIntact() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val vm = accessViewModel()

        // Family caregiver has both medical scopes and a CallPolicy
        assertTrue(
            accessChecker.canCall(
                FakeAccessChecker.ACTOR_OWNER,
                FakeAccessChecker.ACTOR_FAMILY_CAREGIVER,
            ).isSuccess,
        )

        vm.revokeCallPolicy(FakeAccessChecker.ACTOR_FAMILY_CAREGIVER)
        assertEquals(R.string.g4_s02_call_revoked, vm.message.value)

        // Call is now denied, while medical scopes remain active
        assertTrue(
            accessChecker.canCall(
                FakeAccessChecker.ACTOR_OWNER,
                FakeAccessChecker.ACTOR_FAMILY_CAREGIVER,
            ).isFailure,
        )
        assertTrue(
            accessChecker.checkAccess(
                FakeAccessChecker.ACTOR_FAMILY_CAREGIVER,
                FakeAccessChecker.DEFAULT_PROFILE_ID,
                CareScope.MEDICATION,
                CareAction.READ,
            ).isSuccess,
        )
    }

    @Test
    fun callOnlyInviteDoesNotGrantMedicalAccess() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val vm = accessViewModel()

        vm.updateForm(
            inviteeLabel = "Người thân chỉ gọi",
            inviteeAccountId = "fake-call-only-01",
            purpose = "Gọi video thăm hỏi",
            category = GrantCategory.CALL_ONLY,
            ttlHours = 24,
        )
        vm.submitInviteAndGrant()

        assertTrue(
            accessChecker.canCall(
                FakeAccessChecker.ACTOR_OWNER,
                "fake-call-only-01",
            ).isSuccess,
        )
        assertTrue(
            accessChecker.checkAccess(
                "fake-call-only-01",
                FakeAccessChecker.DEFAULT_PROFILE_ID,
                CareScope.PROFILE_CORE,
                CareAction.READ,
            ).isFailure,
        )
    }

    @Test
    fun careRecipientHasReadOnlyAccessToGrants() = runTest(dispatcher) {
        signIn(CareRole.CARE_RECIPIENT)
        val vm = accessViewModel()

        val snapshot = vm.state.value.data<AccessSharingSnapshot>()
        assertFalse(snapshot.canManage)
    }
}
