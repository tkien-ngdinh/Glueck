package com.glueck.app.features.g1_profile_comms

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.CleanupReason
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentContentSource
import com.glueck.app.core.contracts.DocumentQuery
import com.glueck.app.core.contracts.DocumentStatus
import com.glueck.app.core.contracts.DocumentType
import com.glueck.app.core.contracts.HealthHistoryDraft
import com.glueck.app.core.contracts.HealthHistoryKind
import com.glueck.app.core.contracts.NewDocument
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.GrantStatus
import com.glueck.app.core.contracts.Profile
import com.glueck.app.core.contracts.ProfileGrant
import com.glueck.app.core.contracts.ProfileUpdate
import com.glueck.app.core.contracts.RecordSourceKind
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.features.g1_profile_comms.data.FakeChannelAccessChecker
import com.glueck.app.features.g1_profile_comms.data.FakeProfileDocumentStore
import com.glueck.app.features.g1_profile_comms.data.DocumentListFilter
import com.glueck.app.features.g1_profile_comms.data.FirestoreProfileDocumentRepository
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** The real C01 repository against an in-memory remote, with the C02 fake deciding permissions. */
class FirestoreProfileDocumentRepositoryTest {
    private var now = 1_800_000_000_000L
    private var serverTimeCalls = 0
    private val cleanup = SessionCleanupRegistry()
    private val auth = FakeAuthRepository(cleanup)
    private val access = FakeAccessChecker(clock = { now })
    private val channels = FakeChannelAccessChecker()
    private val remote = InMemoryProfileDocumentRemote()
    private val repo = FirestoreProfileDocumentRepository(auth, access, channels, remote, { serverTimeCalls++; now }, cleanup, Dispatchers.Unconfined)
    private val profileId = FakeProfileDocumentStore.DEMO_PROFILE_ID

    init {
        remote.profiles[profileId] = Profile(profileId, "household-demo-001", "Hồ sơ", 1990, 1, "fake-owner-001", now)
    }

    @Test
    fun everyApiRequiresASession() = runTest {
        assertFailure<ContractError.Unauthenticated>(repo.visibleProfiles())
        assertFailure<ContractError.Unauthenticated>(repo.profile(profileId))
        assertFailure<ContractError.Unauthenticated>(repo.document("doc-1"))
        assertFailure<ContractError.Unauthenticated>(repo.addDocument(newDocument(), bytes("a")))
    }

    @Test
    fun profileFollowsGrantsAndBaseRevision() = runTest {
        signIn(CareRole.OWNER)
        assertEquals(profileId, repo.visibleProfiles().getOrThrow().single().profileId)
        val updated = repo.updateProfile(profileId, 1, ProfileUpdate("Tên mới", 1991)).getOrThrow()
        assertEquals(2L, updated.revision)
        assertEquals("fake-owner-001", updated.updatedByAccountId)
        val stale = repo.updateProfile(profileId, 1, ProfileUpdate("Cũ", null))
        assertEquals(2L, (stale.exceptionOrNull() as ContractError.Conflict).serverRevision)

        signIn(CareRole.FAMILY_CAREGIVER)
        assertEquals("Tên mới", repo.profile(profileId).getOrThrow().displayName)
        assertFailure<ContractError.Forbidden>(repo.updateProfile(profileId, 2, ProfileUpdate("X", null)))

        signIn(CareRole.VIEW_ONLY)
        assertTrue(repo.visibleProfiles().getOrThrow().isEmpty())
        assertFailure<ContractError.Forbidden>(repo.profile(profileId))
    }

    @Test
    fun healthHistoryAppendsRevisionsAndIgnoresIdenticalRetries() = runTest {
        signIn(CareRole.OWNER)
        val draft = HealthHistoryDraft("h-1", HealthHistoryKind.ALLERGY, "Penicillin", RecordSourceKind.USER_DECLARED)
        val first = repo.saveHealthHistory(profileId, draft, null).getOrThrow()
        assertEquals(first, repo.saveHealthHistory(profileId, draft, null).getOrThrow())

        val corrected = draft.copy(text = "Penicillin (nhẹ)")
        val second = repo.saveHealthHistory(profileId, corrected, 1).getOrThrow()
        assertEquals(second, repo.saveHealthHistory(profileId, corrected, 1).getOrThrow())
        assertEquals(listOf(first, second), repo.healthHistoryRevisions(profileId, "h-1").getOrThrow())
        assertFailure<ContractError.Conflict>(repo.saveHealthHistory(profileId, draft, 1))
        assertFailure<ContractError.NotFound>(repo.healthHistoryRevisions(profileId, "missing"))
    }

    @Test
    fun healthHistoryFromDocumentNeedsReadableEvidenceOfTheSameProfile() = runTest {
        signIn(CareRole.OWNER)
        repo.addDocument(newDocument("evidence"), bytes("scan")).getOrThrow()
        val draft = HealthHistoryDraft(
            "h-2", HealthHistoryKind.CONDITION, "Tăng huyết áp", RecordSourceKind.FROM_DOCUMENT,
            sourceDocument = com.glueck.app.core.contracts.DocumentRevisionRef("evidence", 1),
        )
        assertEquals(1L, repo.saveHealthHistory(profileId, draft, null).getOrThrow().revision)
        assertFailure<ContractError.NotFound>(
            repo.saveHealthHistory(
                profileId,
                draft.copy(entryId = "h-3", sourceDocument = draft.sourceDocument?.copy(revision = 9)),
                null,
            ),
        )
        assertFailure<ContractError.Conflict>(repo.saveHealthHistory(profileId, draft.copy(entryId = "h-4", sourceDocument = null), null))
    }

    @Test
    fun addDocumentUploadsOnceAndRetriesReturnTheStoredDocument() = runTest {
        signIn(CareRole.OWNER)
        val added = repo.addDocument(newDocument(), bytes("v1")).getOrThrow()
        assertEquals(DocumentStatus.AVAILABLE, added.status)
        assertEquals(64, added.checksumSha256.length)
        assertEquals(added, repo.addDocument(newDocument(), bytes("v1")).getOrThrow())
        assertEquals(1, remote.contentWrites)
        assertFailure<ContractError.Conflict>(repo.addDocument(newDocument(), bytes("other")))
        assertFailure<ContractError.Conflict>(repo.addDocument(newDocument("bad id"), bytes("x")))
        assertFailure<ContractError.Conflict>(repo.addDocument(newDocument(mime = "application/zip"), bytes("x")))
        assertFailure<ContractError.Conflict>(repo.addDocument(newDocument("e"), bytes("")))
        assertFailure<ContractError.Conflict>(
            repo.addDocument(newDocument("w", CareScope.VACCINATION, DocumentType.PRESCRIPTION), bytes("x")),
        )
        assertFailure<ContractError.Forbidden>(
            repo.addDocument(newDocument("c", CareScope.CARE_CHAT, DocumentType.CHAT_MEDIA), bytes("x")),
        )
    }

    @Test
    fun failedUploadIsMarkedFailedAndTheSameRequestResumesIt() = runTest {
        signIn(CareRole.OWNER)
        remote.failNextUpload = true
        assertFailure<ContractError.Network>(repo.addDocument(newDocument(), bytes("v1")))
        assertEquals(DocumentStatus.FAILED, repo.document("doc-1").getOrThrow().status)
        assertFailure<ContractError.Retryable>(repo.openContent("doc-1", 1))

        val resumed = repo.addDocument(newDocument(), bytes("v1")).getOrThrow()
        assertEquals(DocumentStatus.AVAILABLE, resumed.status)
        assertArrayEquals("v1".toByteArray(), repo.openContent("doc-1").getOrThrow().readBytes())
    }

    @Test
    fun replaceContentKeepsEarlierRevisionsReadable() = runTest {
        signIn(CareRole.OWNER)
        repo.addDocument(newDocument(), bytes("v1")).getOrThrow()
        val replaced = repo.replaceContent("doc-1", 1, "image/png", bytes("v2")).getOrThrow()
        assertEquals(2L, replaced.revision)
        assertEquals(replaced, repo.replaceContent("doc-1", 1, "image/png", bytes("v2")).getOrThrow())
        assertFailure<ContractError.Conflict>(repo.replaceContent("doc-1", 1, "image/png", bytes("v3")))
        assertEquals(replaced, repo.addDocument(newDocument(), bytes("v1")).getOrThrow())

        assertArrayEquals("v1".toByteArray(), repo.openContent("doc-1", 1).getOrThrow().readBytes())
        assertArrayEquals("v2".toByteArray(), repo.openContent("doc-1").getOrThrow().readBytes())
        assertEquals(listOf(1L, 2L), repo.revisions("doc-1").getOrThrow().map { it.revision })
        assertFailure<ContractError.NotFound>(repo.openContent("doc-1", 7))
    }

    @Test
    fun corruptedContentIsNeverHandedOut() = runTest {
        signIn(CareRole.OWNER)
        repo.addDocument(newDocument(), bytes("v1")).getOrThrow()
        remote.blobs["doc-1" to 1L] = "tampered".toByteArray()
        assertFailure<ContractError.Retryable>(repo.openContent("doc-1"))
    }

    @Test
    fun linksAreIdempotentAndUnlinkKeepsTheFile() = runTest {
        signIn(CareRole.OWNER)
        repo.addDocument(newDocument(), bytes("rx")).getOrThrow()
        val prescription = SourceRef(SourceType.PRESCRIPTION, "rx-1")
        val visit = SourceRef(SourceType.VISIT, "visit-1")
        repo.link("doc-1", prescription).getOrThrow()
        assertEquals(setOf(prescription, visit), repo.link("doc-1", visit).getOrThrow().links.plus(prescription))
        assertEquals(setOf(visit), repo.unlink("doc-1", prescription).getOrThrow().links)
        assertEquals(setOf(visit), repo.unlink("doc-1", prescription).getOrThrow().links)
        assertEquals("doc-1", repo.documents(DocumentQuery(profileId, linkedTo = visit)).getOrThrow().single().documentId)
        assertTrue(repo.openContent("doc-1").isSuccess)
    }

    @Test
    fun twoDemoAccountsSeeDocumentsOnlyInTheirOwnScopes() = runTest {
        signIn(CareRole.OWNER)
        repo.addDocument(newDocument("rx-1"), bytes("rx")).getOrThrow()
        repo.addDocument(
            newDocument("vac-1", CareScope.VACCINATION, DocumentType.VACCINATION_CERTIFICATE), bytes("vac"),
        ).getOrThrow()
        assertEquals(
            setOf("rx-1", "vac-1"),
            repo.documents(DocumentQuery(profileId)).getOrThrow().map { it.documentId }.toSet(),
        )

        signIn(CareRole.VIEW_ONLY)
        assertEquals(listOf("rx-1"), repo.documents(DocumentQuery(profileId)).getOrThrow().map { it.documentId })
        assertTrue(repo.openContent("rx-1").isSuccess)
        assertFailure<ContractError.Forbidden>(repo.openContent("vac-1"))
        assertFailure<ContractError.Forbidden>(repo.document("does-not-exist"))
        assertFailure<ContractError.Forbidden>(repo.addDocument(newDocument("v-2"), bytes("x")))
        assertFailure<ContractError.Forbidden>(repo.documents(DocumentQuery("other-profile")))

        access.revokeGrant(FakeAccessChecker.GRANT_VIEW_ONLY)
        assertFailure<ContractError.Forbidden>(repo.openContent("rx-1"))
    }

    @Test
    fun signOutDropsAWriteThatWasReadingItsContent() = runTest {
        signIn(CareRole.OWNER)
        val source = DocumentContentSource {
            // The user signs out while the file is being read.
            kotlinx.coroutines.runBlocking { auth.signOut() }
            "late".byteInputStream()
        }
        assertFailure<ContractError.Forbidden>(repo.addDocument(newDocument(), source))
        assertTrue(remote.documents.isEmpty())
        assertEquals(0, remote.contentWrites)
    }

    @Test
    fun signingBackInAsTheSameAccountStillDropsTheOldWrite() = runTest {
        signIn(CareRole.OWNER)
        val source = DocumentContentSource {
            kotlinx.coroutines.runBlocking {
                auth.signOut()
                auth.signInDemo(CareRole.OWNER)
            }
            "late".byteInputStream()
        }
        assertFailure<ContractError.Forbidden>(repo.addDocument(newDocument(), source))
        assertTrue(remote.documents.isEmpty())
    }

    @Test
    fun retryFinishesTheMetadataOfAnObjectThatWasAlreadyStored() = runTest {
        signIn(CareRole.OWNER)
        // The bytes are stored, then the status update is lost (connection drop, app killed).
        remote.failNextUpdate = true
        assertFailure<ContractError.Network>(repo.addDocument(newDocument(), bytes("v1")))
        assertEquals(1, remote.contentWrites)

        val resumed = repo.addDocument(newDocument(), bytes("v1")).getOrThrow()

        assertEquals(DocumentStatus.AVAILABLE, resumed.status)
        assertEquals(1, remote.contentWrites) // the stored object is not written again
        assertArrayEquals("v1".toByteArray(), repo.openContent("doc-1").getOrThrow().readBytes())
    }

    @Test
    fun aStoredObjectWithAnotherChecksumIsNeverOverwritten() = runTest {
        signIn(CareRole.OWNER)
        remote.failNextUpdate = true
        repo.addDocument(newDocument(), bytes("v1"))
        remote.blobs["doc-1" to 1L] = "tampered".toByteArray()

        assertFailure<ContractError.Retryable>(repo.addDocument(newDocument(), bytes("v1")))
        assertEquals(1, remote.contentWrites)
        assertArrayEquals("tampered".toByteArray(), remote.blobs["doc-1" to 1L])
    }

    @Test
    fun endingTheSessionWhileTheRemoteWorksStopsFurtherWritesAndWritesNothingBack() = runTest {
        signIn(CareRole.OWNER)
        remote.duringPut = { signOutWhileBusy() } // the user signs out while the upload runs

        assertFailure<ContractError.Forbidden>(repo.addDocument(newDocument(), bytes("late")))
        signOutJob?.join()

        // Neither AVAILABLE nor a compensating FAILED was written with the next session's credentials.
        assertTrue(remote.statusWrites.isEmpty())
        assertEquals(DocumentStatus.UPLOADING, remote.documents.getValue("doc-1").latest.status)
    }

    @Test
    fun theOwnerOfTheProfileIsRecordedInTheDocument() = runTest {
        signIn(CareRole.OWNER)
        repo.addDocument(newDocument(), bytes("v1")).getOrThrow()
        assertEquals("fake-owner-001", remote.documents.getValue("doc-1").ownerAccountId)
    }

    @Test
    fun listQueriesPinScopeAndEngagementToWhatTheGrantMayRead() = runTest {
        signIn(CareRole.OWNER)
        repo.addDocument(newDocument("doc-a").copy(engagementId = "eng-A"), bytes("a")).getOrThrow()
        repo.addDocument(newDocument("doc-b").copy(engagementId = "eng-B"), bytes("b")).getOrThrow()
        repo.addDocument(newDocument("shared"), bytes("s")).getOrThrow()

        // An unscoped grant is asked per scope only.
        remote.listFilters.clear()
        signIn(CareRole.VIEW_ONLY)
        repo.documents(DocumentQuery(profileId)).getOrThrow()
        assertEquals(setOf(DocumentListFilter(CareScope.MEDICATION, anyEngagement = true)), remote.listFilters.last())

        // A grant of engagement A is asked for its own engagement and for the shared documents, never B.
        access.upsertGrant(
            ProfileGrant(
                grantId = FakeAccessChecker.GRANT_VIEW_ONLY,
                profileId = profileId,
                ownerAccountId = FakeAccessChecker.ACTOR_OWNER,
                granteeAccountId = FakeAccessChecker.ACTOR_VIEW_ONLY,
                role = CareRole.FAMILY_CAREGIVER,
                purpose = "test",
                scopes = mapOf(CareScope.MEDICATION to setOf(CareAction.READ)),
                engagementId = "eng-A",
                status = GrantStatus.ACTIVE,
                effectiveFromEpochMillis = now - 1,
                revision = 2,
                updatedAtEpochMillis = now,
            ),
        )
        val listed = repo.documents(DocumentQuery(profileId)).getOrThrow().map { it.documentId }.sorted()
        assertEquals(
            setOf(
                DocumentListFilter(CareScope.MEDICATION, false, "eng-A"),
                DocumentListFilter(CareScope.MEDICATION, false, null),
            ),
            remote.listFilters.last(),
        )
        assertEquals(listOf("doc-a", "shared"), listed)
    }

    @Test
    fun replacingWhileThePreviousUploadRunsIsBusyUntilItIsAbandoned() = runTest {
        signIn(CareRole.OWNER)
        repo.addDocument(newDocument(), bytes("v1")).getOrThrow()
        // Revision 1 is still uploading (as left by an app that died mid-upload).
        remote.documents["doc-1"] = remote.documents.getValue("doc-1").let { stored ->
            stored.copy(revisions = stored.revisions.map { it.copy(status = DocumentStatus.UPLOADING, recordedAtEpochMillis = now) })
        }

        assertFailure<ContractError.Busy>(repo.replaceContent("doc-1", 1, "image/png", bytes("v2")))

        now += 11 * 60 * 1000
        val replaced = repo.replaceContent("doc-1", 1, "image/png", bytes("v2")).getOrThrow()
        assertEquals(2L, replaced.revision)
        assertEquals(DocumentStatus.AVAILABLE, replaced.status)
        assertEquals(DocumentStatus.FAILED, repo.revisions("doc-1").getOrThrow().first().status)
    }

    @Test
    fun aSessionThatEndsRightBeforeTheCommitWritesNothing() = runTest {
        signIn(CareRole.OWNER)
        remote.beforeCommit = { signOutWhileBusy() }

        assertFailure<ContractError.Forbidden>(repo.addDocument(newDocument(), bytes("late")))
        signOutJob?.join()

        assertTrue(remote.documents.isEmpty())
        assertEquals(0, remote.contentWrites)
    }

    private var signOutJob: Job? = null

    /** Starts a sign-out from another thread and gives it time to reach the wait for in-flight writes. */
    private fun signOutWhileBusy() {
        signOutJob = CoroutineScope(Dispatchers.Default).launch { auth.signOut() }
        Thread.sleep(300)
    }

    @Test
    fun signOutWaitsForACommitThatAlreadyLeftAndThenRefusesNewWork() = runTest {
        signIn(CareRole.OWNER)
        val inCommit = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        remote.beforeCommit = {
            inCommit.complete(Unit)
            withContext(Dispatchers.Default) { release.await() }
        }
        val write = CoroutineScope(Dispatchers.Default).async { repo.addDocument(newDocument(), bytes("v1")) }
        withContext(Dispatchers.Default) { inCommit.await() }
        remote.beforeCommit = null
        val out = CoroutineScope(Dispatchers.Default).launch { auth.signOut() }
        Thread.sleep(300)

        // T01 is still closing the session: the commit is not finished, so the session stays open.
        assertTrue(auth.currentSession.value.isSignedIn)
        release.complete(Unit)
        withContext(Dispatchers.Default) { out.join() }
        // The write that had already left is waited for; the guard inside it then refuses to commit.
        assertFailure<ContractError.Forbidden>(write.await())
        assertTrue(remote.documents.isEmpty())
        assertTrue(!auth.currentSession.value.isSignedIn)
        assertFailure<ContractError.Unauthenticated>(repo.document("doc-1"))
    }

    @Test
    fun cleanupWaitsForACommitPastTheGuardAndIsCleanOnceItIsAcknowledged() = runTest {
        signIn(CareRole.OWNER)
        val inCommit = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        remote.afterGuard = { inCommit.complete(Unit); withContext(Dispatchers.Default) { release.await() } }
        val write = CoroutineScope(Dispatchers.Default).async { repo.addDocument(newDocument(), bytes("v1")) }
        withContext(Dispatchers.Default) { inCommit.await() }

        val report = CoroutineScope(Dispatchers.Default).async { cleanup.runAll(CleanupReason.SIGN_OUT) }
        Thread.sleep(300)
        assertTrue(!report.isCompleted) // still waiting for the acknowledgement
        release.complete(Unit)

        assertTrue(withContext(Dispatchers.Default) { report.await() }.isClean)
        write.await()
        assertTrue("doc-1" in remote.documents) // the commit that had left was completed, not abandoned
    }

    @Test
    fun cleanupReportsAWriteThatIsNotAcknowledgedInTime() = runTest {
        signIn(CareRole.OWNER)
        repo.drainTimeoutMs = 200
        val inCommit = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        remote.afterGuard = { inCommit.complete(Unit); withContext(Dispatchers.Default) { release.await() } }
        val write = CoroutineScope(Dispatchers.Default).async { repo.addDocument(newDocument(), bytes("v1")) }
        withContext(Dispatchers.Default) { inCommit.await() }

        val report = withContext(Dispatchers.Default) { cleanup.runAll(CleanupReason.SIGN_OUT) }

        assertTrue(!report.isClean)
        assertTrue(report.failed.keys.single().contains("c01"))
        release.complete(Unit)
        write.await()
    }

    @Test
    fun newWorkIsRefusedWhileT01IsChangingTheSession() = runTest {
        signIn(CareRole.OWNER)
        val closing = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val transition = CoroutineScope(Dispatchers.Default).launch {
            cleanup.duringTransition { started.complete(Unit); closing.await() }
        }
        withContext(Dispatchers.Default) { started.await() }

        assertFailure<ContractError.Forbidden>(repo.addDocument(newDocument(), bytes("late")))
        assertFailure<ContractError.Forbidden>(repo.profile(profileId))
        assertFailure<ContractError.Forbidden>(repo.visibleProfiles())
        assertTrue(remote.documents.isEmpty())
        // Refused before anything started: no server time, no remote read.
        assertEquals(0, serverTimeCalls)
        assertTrue(remote.listFilters.isEmpty())
        assertEquals(0, remote.profileReads)

        closing.complete(Unit)
        transition.join()
        repo.addDocument(newDocument(), bytes("ok")).getOrThrow()
    }

    @Test
    fun theOwnerIsReadFromAProfileGrantNotFromAHouseholdGrantWithTheSameId() = runTest {
        signIn(CareRole.OWNER)
        val profileGrant = access.listVisibleProfiles(FakeAccessChecker.ACTOR_OWNER, CareScope.MEDICATION).getOrThrow().first()
        // A household grant of the same ID, from another owner, that is listed before the profile grant.
        access.upsertGrant(
            profileGrant.copy(
                grantId = "grant-household-same-id",
                ownerAccountId = "other-owner",
                scopes = mapOf(CareScope.HOUSEHOLD_INVENTORY to setOf(CareAction.READ, CareAction.WRITE)),
            ),
        )
        access.revokeGrant(profileGrant.grantId)
        access.upsertGrant(profileGrant.copy(grantId = "grant-profile-moved", revision = profileGrant.revision + 5))

        repo.addDocument(newDocument(), bytes("v1")).getOrThrow()

        assertEquals("fake-owner-001", remote.documents.getValue("doc-1").ownerAccountId)
    }

    // region Household and channel scopes (#130)

    private val householdId = FakeAccessChecker.DEFAULT_HOUSEHOLD_ID

    private suspend fun grantHousehold(scope: CareScope, vararg actions: CareAction) {
        access.upsertGrant(
            ProfileGrant(
                grantId = "grant-house-$scope",
                profileId = householdId,
                ownerAccountId = "fake-household-owner",
                granteeAccountId = FakeAccessChecker.ACTOR_FAMILY_CAREGIVER,
                role = CareRole.FAMILY_CAREGIVER,
                purpose = "test",
                scopes = mapOf(scope to actions.toSet()),
                status = GrantStatus.ACTIVE,
                effectiveFromEpochMillis = 0,
                revision = 1,
                updatedAtEpochMillis = 0,
            ),
        )
    }

    @Test
    fun householdDocumentsAreSavedReadAndListedUnderTheirOwnScopeOnly() = runTest {
        signIn(CareRole.FAMILY_CAREGIVER)
        val photo = newDocument("photo", CareScope.SHARED_ASSETS, DocumentType.ASSET_CONDITION_PHOTO).copy(targetId = householdId)
        val receipt = newDocument("bill", CareScope.HOUSEHOLD_INVENTORY, DocumentType.PURCHASE_RECEIPT).copy(targetId = householdId)
        assertFailure<ContractError.Forbidden>(repo.addDocument(photo, bytes("p")))

        grantHousehold(CareScope.SHARED_ASSETS, CareAction.READ, CareAction.WRITE)
        assertEquals(DocumentStatus.AVAILABLE, repo.addDocument(photo, bytes("p")).getOrThrow().status)
        assertEquals("fake-household-owner", remote.documents.getValue("photo").ownerAccountId)
        assertEquals("p", String(repo.openContent("photo").getOrThrow().readBytes()))
        assertFailure<ContractError.Forbidden>(repo.addDocument(receipt, bytes("b")))
        assertEquals(listOf("photo"), repo.documents(DocumentQuery(householdId)).getOrThrow().map { it.documentId })

        access.revokeGrant("grant-house-SHARED_ASSETS")
        assertFailure<ContractError.Forbidden>(repo.openContent("photo"))
    }

    @Test
    fun aReadOnlyHouseholdGrantCannotAddAReceipt() = runTest {
        signIn(CareRole.FAMILY_CAREGIVER)
        grantHousehold(CareScope.HOUSEHOLD_INVENTORY, CareAction.READ)
        val receipt = newDocument("bill", CareScope.HOUSEHOLD_INVENTORY, DocumentType.PURCHASE_RECEIPT).copy(targetId = householdId)
        assertFailure<ContractError.Forbidden>(repo.addDocument(receipt, bytes("b")))
        assertTrue(remote.documents.isEmpty())
    }

    @Test
    fun chatAttachmentsFollowTheChannelPolicyPerItem() = runTest {
        val channel = "channel-1"
        val media = newDocument("img", CareScope.CARE_CHAT, DocumentType.CHAT_MEDIA).copy(targetId = channel)
        channels.join(channel, FakeAccessChecker.ACTOR_OWNER)
        channels.join(channel, FakeAccessChecker.ACTOR_FAMILY_CAREGIVER)

        signIn(CareRole.OWNER)
        repo.addDocument(media, bytes("chat")).getOrThrow()
        assertEquals(FakeAccessChecker.ACTOR_OWNER, remote.documents.getValue("img").ownerAccountId)
        assertEquals(listOf("img"), repo.documents(DocumentQuery(channel)).getOrThrow().map { it.documentId })

        // Not sent yet: private to its creator, and never writable by another plain member.
        signIn(CareRole.FAMILY_CAREGIVER)
        assertFailure<ContractError.Forbidden>(repo.openContent("img"))
        channels.markSent(channel, SourceRef(SourceType.DOCUMENT, "img"))
        assertEquals("chat", String(repo.openContent("img").getOrThrow().readBytes()))
        assertFailure<ContractError.Forbidden>(repo.replaceContent("img", 1, "image/jpeg", bytes("mine")))
        // Someone else's attachment is opened from its message, not listed.
        assertTrue(repo.documents(DocumentQuery(channel)).getOrThrow().isEmpty())

        channels.leave(channel, FakeAccessChecker.ACTOR_FAMILY_CAREGIVER)
        assertFailure<ContractError.Forbidden>(repo.openContent("img"))
        assertFailure<ContractError.Forbidden>(repo.documents(DocumentQuery(channel)))
    }

    @Test
    fun aTypeTheByteStoreRefusesIsNotRecorded() = runTest {
        signIn(CareRole.OWNER)
        remote.refusedMime = "image/gif"
        assertFailure<ContractError.Conflict>(repo.addDocument(newDocument(mime = "image/gif"), bytes("x")))
        assertTrue(remote.documents.isEmpty())
    }

    @Test
    fun videoAndAudioAreRejectedOutsideCareChatScope() = runTest {
        signIn(CareRole.OWNER)
        val disallowedMimes = listOf("video/mp4", "audio/mp4", "audio/m4a", "audio/aac")
        disallowedMimes.forEachIndexed { idx, mime ->
            assertFailure<ContractError.Conflict>(
                repo.addDocument(
                    newDocument(id = "vid-visit-$idx", scope = CareScope.VISITS_REPORTS, type = DocumentType.VISIT_NOTE, mime = mime),
                    bytes("media"),
                ),
            )
            assertFailure<ContractError.Conflict>(
                repo.addDocument(
                    newDocument(id = "vid-med-$idx", scope = CareScope.MEDICATION, type = DocumentType.PRESCRIPTION, mime = mime),
                    bytes("media"),
                ),
            )
        }
        assertTrue(remote.documents.isEmpty())

        // CARE_CHAT accepts chat video/audio MIME types.
        val channel = "channel-mime-ok"
        channels.join(channel, FakeAccessChecker.ACTOR_OWNER)
        disallowedMimes.forEachIndexed { idx, mime ->
            val chatDoc = newDocument(id = "chat-media-$idx", scope = CareScope.CARE_CHAT, type = DocumentType.CHAT_MEDIA, mime = mime)
                .copy(targetId = channel)
            assertEquals(mime, repo.addDocument(chatDoc, bytes("media")).getOrThrow().mimeType)
        }
    }

    // endregion

    private suspend fun signIn(role: CareRole) {
        auth.signInDemo(role).getOrThrow()
    }

    private fun newDocument(
        id: String = "doc-1",
        scope: CareScope = CareScope.MEDICATION,
        type: DocumentType = DocumentType.PRESCRIPTION,
        mime: String = "image/jpeg",
    ) = NewDocument(id, profileId, scope, type, "Tài liệu", mime)

    private fun bytes(text: String) = DocumentContentSource { text.byteInputStream() }

    private inline fun <reified E : ContractError> assertFailure(result: Result<*>) {
        assertThrows(E::class.java) { result.getOrThrow() }
    }
}
