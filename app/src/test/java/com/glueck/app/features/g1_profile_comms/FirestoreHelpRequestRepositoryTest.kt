package com.glueck.app.features.g1_profile_comms

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.PushEventType
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g1_profile_comms.data.BackendHelpPushNotifier
import com.glueck.app.features.g1_profile_comms.data.FirestoreHelpRequestRepository
import com.glueck.app.features.g1_profile_comms.data.HelpPushNotifier
import com.glueck.app.features.g1_profile_comms.data.HelpRequestStore
import com.glueck.app.features.g1_profile_comms.data.HelpWrite
import com.glueck.app.features.g1_profile_comms.data.changeFields
import com.glueck.app.features.g1_profile_comms.data.parseHelpRequest
import com.glueck.app.features.g1_profile_comms.data.toDocument
import com.glueck.app.features.g1_profile_comms.model.HelpClaim
import com.glueck.app.features.g1_profile_comms.model.HelpDraft
import com.glueck.app.features.g1_profile_comms.model.HelpReason
import com.glueck.app.features.g1_profile_comms.model.HelpRequest
import com.glueck.app.features.g1_profile_comms.model.HelpStatus
import com.glueck.app.features.g4_care_coordination.data.BackendHttpResponse
import com.glueck.app.features.g4_care_coordination.data.BackendHttpTransport
import com.glueck.app.features.g4_care_coordination.data.BackendIdTokenProvider
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker.Companion.ACTOR_FAMILY_CAREGIVER
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker.Companion.ACTOR_OWNER
import com.glueck.app.features.g4_care_coordination.data.GlueckBackendPushDispatcher
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** C18 on the real repository, with the same in-memory store the rules would otherwise provide. */
class FirestoreHelpRequestRepositoryTest {

    private class MemoryStore : HelpRequestStore {
        val docs = MutableStateFlow<Map<String, HelpRequest>>(emptyMap())
        /** Runs after the read of [write] and before [decide], like another device committing first. */
        var concurrent: (() -> Unit)? = null

        override fun observe(accountId: String): Flow<List<HelpRequest>> = docs.map { all ->
            all.values.filter { it.requesterAccountId == accountId || accountId in it.recipientAccountIds }
        }

        override suspend fun get(requestId: String) = docs.value[requestId]

        override suspend fun write(requestId: String, decide: (HelpRequest?) -> HelpRequest): HelpWrite {
            concurrent?.also { concurrent = null }?.invoke()
            val existing = docs.value[requestId]
            val next = decide(existing)
            if (next != existing) docs.value = docs.value + (requestId to next)
            return HelpWrite(next, next != existing)
        }
    }

    private class Notifier : HelpPushNotifier {
        val sent = mutableListOf<String>()
        override suspend fun created(request: HelpRequest) { sent += "created:${request.requestId}" }
        override suspend fun claimed(request: HelpRequest) { sent += "claimed:${request.requestId}" }
    }

    private val cleanup = SessionCleanupRegistry()
    private val auth = FakeAuthRepository(cleanup)
    private val clock = { 1_800_000_000_000L }
    private val access = FakeAccessChecker(clock = clock)
    private val store = MemoryStore()
    private val notifier = Notifier()
    private val repo = FirestoreHelpRequestRepository(auth, access, cleanup, store, notifier, clock)

    private suspend fun signIn(role: CareRole) = auth.signInDemo(role).getOrThrow()

    private fun draft(id: String = "help-1", to: Set<String> = setOf(ACTOR_FAMILY_CAREGIVER), note: String = "Cần đi khám") =
        HelpDraft(id, HelpReason.TRANSPORT, note, to)

    @Test
    fun signedOutNeverReachesTheStore() = runTest {
        assertTrue(repo.create(draft()).exceptionOrNull() is ContractError.Unauthenticated)
        assertTrue(runCatching { repo.observeRequests().first() }.exceptionOrNull() is ContractError.Unauthenticated)
        assertTrue(store.docs.value.isEmpty())
    }

    @Test
    fun createSavesAWaitingRequestAndTellsTheRecipientsOnce() = runTest {
        signIn(CareRole.OWNER)
        val saved = repo.create(draft()).getOrThrow()
        assertEquals(HelpStatus.WAITING, saved.status)
        assertEquals(ACTOR_OWNER, saved.requesterAccountId)
        assertEquals(1L, saved.revision)
        assertEquals(clock() + FirestoreHelpRequestRepository.RESPONSE_WINDOW_MILLIS, saved.respondByEpochMillis)
        assertNotNull("the requester's active profile routes the push", saved.profileId)
        assertEquals(listOf("created:help-1"), notifier.sent)

        // A retry after a lost answer returns the saved request and sends nothing more.
        assertEquals(saved, repo.create(draft()).getOrThrow())
        assertEquals(1, notifier.sent.size)
        assertTrue(repo.create(draft(note = "another")).exceptionOrNull() is ContractError.Conflict)
    }

    @Test
    fun createRefusesBadDraftsAndPeopleC02DoesNotAllow() = runTest {
        signIn(CareRole.OWNER)
        val refused = listOf(
            draft(to = emptySet()), draft(to = setOf(ACTOR_OWNER)), draft(id = "a/b"), draft(note = "x".repeat(501)),
            draft(to = (1..11).map { "p$it" }.toSet()),
        )
        refused.forEach { assertTrue(it.toString(), repo.create(it).exceptionOrNull() is ContractError.Conflict) }
        assertTrue(repo.create(draft(to = setOf("fake-view_only-001"))).exceptionOrNull() is ContractError.Forbidden)
        assertTrue(store.docs.value.isEmpty())
        assertTrue(notifier.sent.isEmpty())
    }

    @Test
    fun onlyOneRecipientWinsAndAnswersTheRequester() = runTest {
        signIn(CareRole.OWNER)
        val sent = repo.create(draft(to = setOf(ACTOR_FAMILY_CAREGIVER, "fake-care_recipient-001"))).getOrThrow()

        signIn(CareRole.FAMILY_CAREGIVER)
        val claimed = repo.claim(sent.requestId, sent.revision).getOrThrow()
        assertEquals(HelpStatus.CLAIMED, claimed.status)
        assertEquals(ACTOR_FAMILY_CAREGIVER, claimed.claim?.accountId)
        assertEquals(2L, claimed.revision)
        assertEquals(listOf("created:help-1", "claimed:help-1"), notifier.sent)

        // The winner's retry is not a second claim.
        assertEquals(claimed, repo.claim(sent.requestId, sent.revision).getOrThrow())
        assertEquals(2, notifier.sent.size)

        signIn(CareRole.CARE_RECIPIENT)
        assertTrue(repo.claim(sent.requestId, sent.revision).exceptionOrNull() is ContractError.Conflict)
        assertTrue(repo.claim(sent.requestId, claimed.revision).exceptionOrNull() is ContractError.Conflict)
    }

    @Test
    fun aStaleRevisionLosesAndOutsidersAndTheRequesterCannotClaim() = runTest {
        signIn(CareRole.OWNER)
        val sent = repo.create(draft()).getOrThrow()
        assertTrue(repo.claim(sent.requestId, sent.revision).exceptionOrNull() is ContractError.Forbidden)

        signIn(CareRole.EXTERNAL_HELPER)
        assertTrue(repo.claim(sent.requestId, sent.revision).exceptionOrNull() is ContractError.Forbidden)
        assertTrue(repo.claim("nope", 1).exceptionOrNull() is ContractError.Forbidden)

        signIn(CareRole.FAMILY_CAREGIVER)
        // Another device cancelled it between the screen and the tap.
        store.concurrent = { store.docs.value = store.docs.value + ("help-1" to sent.copy(status = HelpStatus.CANCELLED, revision = 2)) }
        assertTrue(repo.claim(sent.requestId, sent.revision).exceptionOrNull() is ContractError.Conflict)
    }

    @Test
    fun aRevokedRelationshipCannotClaim() = runTest {
        signIn(CareRole.OWNER)
        val sent = repo.create(draft()).getOrThrow()
        access.revokeCallPolicy(ACTOR_FAMILY_CAREGIVER, ACTOR_OWNER)
        signIn(CareRole.FAMILY_CAREGIVER)
        assertTrue(repo.claim(sent.requestId, sent.revision).exceptionOrNull() is ContractError.Forbidden)
        assertEquals(HelpStatus.WAITING, store.docs.value.getValue("help-1").status)
    }

    @Test
    fun onlyTheRequesterCancelsAndEitherSideCompletes() = runTest {
        signIn(CareRole.OWNER)
        val sent = repo.create(draft()).getOrThrow()
        signIn(CareRole.FAMILY_CAREGIVER)
        repo.claim(sent.requestId, sent.revision).getOrThrow()
        assertTrue(repo.cancel(sent.requestId).exceptionOrNull() is ContractError.Forbidden)

        signIn(CareRole.EXTERNAL_HELPER)
        assertTrue(repo.complete(sent.requestId).exceptionOrNull() is ContractError.Forbidden)

        signIn(CareRole.FAMILY_CAREGIVER)
        val done = repo.complete(sent.requestId).getOrThrow()
        assertEquals(HelpStatus.COMPLETED, done.status)
        assertEquals(done, repo.complete(sent.requestId).getOrThrow())

        signIn(CareRole.OWNER)
        assertTrue("a finished request stays finished", repo.cancel(sent.requestId).exceptionOrNull() is ContractError.Conflict)
    }

    @Test
    fun theRequesterCancelsAWaitingRequestOnce() = runTest {
        signIn(CareRole.OWNER)
        val sent = repo.create(draft()).getOrThrow()
        val cancelled = repo.cancel(sent.requestId).getOrThrow()
        assertEquals(HelpStatus.CANCELLED, cancelled.status)
        assertEquals(cancelled, repo.cancel(sent.requestId).getOrThrow())
        assertEquals(2L, cancelled.revision)
    }

    @Test
    fun observeListsOnlyMyRequestsNewestFirst() = runTest {
        signIn(CareRole.OWNER)
        repo.create(draft("help-a")).getOrThrow()
        store.docs.value = store.docs.value + ("help-old" to store.docs.value.getValue("help-a").copy(requestId = "help-old", createdAtEpochMillis = 5))
        store.docs.value = store.docs.value + ("help-x" to store.docs.value.getValue("help-a").copy(
            requestId = "help-x", requesterAccountId = "stranger", recipientAccountIds = setOf("someone"),
        ))
        assertEquals(listOf("help-a", "help-old"), repo.observeRequests().first().map { it.requestId })
    }

    @Test
    fun documentsRoundTripAndTheRulesOnlySeeTheChangedFields() {
        val request = HelpRequest(
            "help-1", ACTOR_OWNER, HelpReason.OTHER, "note", setOf("b", "a"), HelpStatus.CLAIMED,
            HelpClaim("a", 7), 1, 2, 3, profileId = "profile-1",
        )
        val doc = request.toDocument()
        assertEquals(listOf(ACTOR_OWNER, "a", "b"), doc["participants"])
        assertEquals(request, parseHelpRequest("help-1", doc))
        assertEquals(setOf("status", "claim", "revision"), request.changeFields().keys)

        assertNull(parseHelpRequest("x", doc + ("status" to "NOPE")))
        assertNull(parseHelpRequest("x", doc - "note"))
        assertNull(parseHelpRequest("x", doc + ("claim" to mapOf("accountId" to "a"))))
        assertNull(parseHelpRequest("x", doc + ("profileId" to null))?.profileId)
    }

    // ───────────── T02b ─────────────

    private class Transport(private val failure: IOException? = null) : BackendHttpTransport {
        val bodies = mutableListOf<String>()
        override suspend fun get(url: String, headers: Map<String, String>) = error("unused")
        override suspend fun postJson(url: String, jsonBody: String, headers: Map<String, String>): BackendHttpResponse {
            bodies += jsonBody
            failure?.let { throw it }
            return BackendHttpResponse(200, """{"ok":true,"fcmSentCount":1,"deniedCount":0,"deduplicatedCount":0}""")
        }
    }

    private fun notifier(transport: Transport) = BackendHelpPushNotifier(
        GlueckBackendPushDispatcher(DataSourceMode.FIREBASE, BackendIdTokenProvider { "id-token" }, transport),
    )

    private fun request(profileId: String? = "profile-1") = HelpRequest(
        "help-1", ACTOR_OWNER, HelpReason.TRANSPORT, "", setOf(ACTOR_FAMILY_CAREGIVER), HelpStatus.WAITING, null, 10, 20, 1,
        profileId = profileId,
    )

    @Test
    fun createdAndClaimedBecomeT02bPushesToTheRightPeople() = runTest {
        val transport = Transport()
        val push = notifier(transport)
        push.created(request())
        push.claimed(request().copy(status = HelpStatus.CLAIMED, claim = HelpClaim(ACTOR_FAMILY_CAREGIVER, 99)))
        assertEquals(2, transport.bodies.size)
        assertTrue(transport.bodies[0].contains(PushEventType.HELP_REQUEST_CREATED.name))
        assertTrue(transport.bodies[0].contains(ACTOR_FAMILY_CAREGIVER))
        assertTrue(transport.bodies[0].contains("\"profileId\":\"profile-1\""))
        assertTrue(transport.bodies[1].contains(PushEventType.HELP_REQUEST_CLAIMED.name))
        assertTrue("the claim goes to the requester", transport.bodies[1].contains(ACTOR_OWNER))
        assertTrue("no note or name leaves the device", transport.bodies.none { it.contains("Cần") })
    }

    @Test
    fun noProfileNoPushAndAFailedPushNeverFailsTheRequest() = runTest {
        val silent = Transport()
        notifier(silent).created(request(profileId = null))
        assertTrue(silent.bodies.isEmpty())

        val down = Transport(IOException("offline"))
        notifier(down).created(request())
        notifier(down).claimed(request().copy(claim = HelpClaim("x", 1)))
        assertTrue(down.bodies.isNotEmpty())
    }
}
