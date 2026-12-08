package com.glueck.app.features.g1_profile_comms.ui

import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.features.g1_profile_comms.data.FakeHelpRequestRepository.Companion.DEMO_REQUEST_ID
import com.glueck.app.features.g1_profile_comms.model.HelpDraft
import com.glueck.app.features.g1_profile_comms.model.HelpReason
import com.glueck.app.features.g1_profile_comms.model.HelpStatus
import com.glueck.app.features.g1_profile_comms.ui.help.HelpContent
import com.glueck.app.features.g1_profile_comms.ui.help.HelpViewModel
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker.Companion.ACTOR_CARE_RECIPIENT
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker.Companion.ACTOR_FAMILY_CAREGIVER
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker.Companion.ACTOR_OWNER
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HelpViewModelTest : G1ViewModelFixture() {

    private fun HelpViewModel.content() = state.value.data<HelpContent>()

    private fun HelpViewModel.request(id: String = DEMO_REQUEST_ID) = content().requests.first { it.requestId == id }

    @Test
    fun claimingTwiceKeepsASingleClaim() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = helpViewModel()
        val seen = viewModel.request()

        viewModel.claim(seen)
        viewModel.claim(seen)
        val claimed = viewModel.request()

        assertEquals(HelpStatus.CLAIMED, claimed.status)
        assertEquals(ACTOR_OWNER, claimed.claim?.accountId)
        assertEquals(seen.revision + 1, claimed.revision)
        assertEquals(R.string.g1_s18_claimed_by_you, viewModel.message.value)
    }

    @Test
    fun onlyOneOfTwoRecipientsWins() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = helpViewModel()
        viewModel.toggleRecipient(ACTOR_CARE_RECIPIENT)
        viewModel.toggleRecipient(ACTOR_FAMILY_CAREGIVER)
        viewModel.send()
        val sent = viewModel.content().requests.first { it.requesterAccountId == ACTOR_OWNER }

        val results = List(2) { async { help.simulateRecipientClaim(sent.requestId) } }.awaitAll()
        assertTrue(results.all { it.isSuccess })
        val winner = results.map { it.getOrThrow().claim?.accountId }.toSet().single()
        assertNotNull(winner)

        val loser = if (winner == ACTOR_CARE_RECIPIENT) CareRole.FAMILY_CAREGIVER else CareRole.CARE_RECIPIENT
        signIn(loser)
        val late = help.claim(sent.requestId, sent.revision)
        assertTrue(late.exceptionOrNull() is ContractError.Conflict)
    }

    @Test
    fun theLoserIsToldSomeoneAlreadyTookIt() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = helpViewModel()
        val stale = viewModel.request()
        signIn(CareRole.FAMILY_CAREGIVER)
        help.cancel(DEMO_REQUEST_ID).getOrThrow()
        signIn(CareRole.OWNER)

        viewModel.claim(stale)
        assertEquals(R.string.g1_s18_already_taken, viewModel.message.value)
        assertEquals(HelpStatus.CANCELLED, viewModel.request().status)
    }

    @Test
    fun sendingNeedsARecipientAndARetryDoesNotDuplicate() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = helpViewModel()
        viewModel.send()
        assertEquals(R.string.g1_s18_need_recipient, viewModel.message.value)

        viewModel.toggleRecipient(ACTOR_FAMILY_CAREGIVER)
        viewModel.send()
        assertEquals(2, viewModel.content().requests.size)

        val draft = HelpDraft("help-retry", HelpReason.TRANSPORT, "", setOf(ACTOR_FAMILY_CAREGIVER))
        val first = help.create(draft).getOrThrow()
        assertEquals(first, help.create(draft).getOrThrow())
        assertEquals(3, viewModel.content().requests.size)
    }

    @Test
    fun requestsAreVisibleOnlyToThePeopleInvolved() = runTest(dispatcher) {
        signIn(CareRole.EXTERNAL_HELPER)
        val viewModel = helpViewModel()
        assertTrue(viewModel.content().requests.isEmpty())
        val outsider = help.claim(DEMO_REQUEST_ID, 1)
        assertTrue(outsider.exceptionOrNull() is ContractError.Forbidden)
    }

    @Test
    fun revokedRecipientCannotClaim() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = helpViewModel()
        val seen = viewModel.request()
        access.revokeCallPolicy(ACTOR_FAMILY_CAREGIVER, ACTOR_OWNER)

        viewModel.claim(seen)
        assertEquals(R.string.g1_error_forbidden, viewModel.message.value)
        assertEquals(HelpStatus.WAITING, viewModel.request().status)
    }

    @Test
    fun callingTheOtherPersonDoesNotCompleteTheRequest() = runTest(dispatcher) {
        signIn(CareRole.OWNER)
        val viewModel = helpViewModel()
        viewModel.claim(viewModel.request())
        viewModel.call(viewModel.request())

        assertNotNull(viewModel.openCall.value)
        assertEquals(HelpStatus.CLAIMED, viewModel.request().status)
        viewModel.complete(viewModel.request())
        assertEquals(HelpStatus.COMPLETED, viewModel.request().status)
    }
}
