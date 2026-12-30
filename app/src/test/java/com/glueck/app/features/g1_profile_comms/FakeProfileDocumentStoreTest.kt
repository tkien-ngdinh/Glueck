package com.glueck.app.features.g1_profile_comms

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentContentSource
import com.glueck.app.core.contracts.DocumentQuery
import com.glueck.app.core.contracts.DocumentRevisionRef
import com.glueck.app.core.contracts.DocumentType
import com.glueck.app.core.contracts.GrantStatus
import com.glueck.app.core.contracts.HealthHistoryDraft
import com.glueck.app.core.contracts.HealthHistoryKind
import com.glueck.app.core.contracts.NewDocument
import com.glueck.app.core.contracts.ProfileGrant
import com.glueck.app.core.contracts.ProfileUpdate
import com.glueck.app.core.contracts.RecordSourceKind
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.contracts.TimelineEvent
import com.glueck.app.core.contracts.TimelineQuery
import com.glueck.app.core.contracts.TimelineWithdrawal
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g1_profile_comms.data.FakeChannelAccessChecker
import com.glueck.app.features.g1_profile_comms.data.FakeProfileDocumentStore
import com.glueck.app.features.g1_profile_comms.data.FirestoreProfileDocumentRepository
import com.glueck.app.features.g1_profile_comms.di.G1DiModule
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import javax.inject.Provider
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeProfileDocumentStoreTest {
    private var now = 1_800_000_000_000L
    private val cleanup = SessionCleanupRegistry()
    private val auth = FakeAuthRepository(cleanup)
    private val access = FakeAccessChecker(clock = { now })
    private val channels = FakeChannelAccessChecker()
    private val store = FakeProfileDocumentStore(auth, access, channels, cleanup, { now }, seedDefaults = true)
    private val profileId = FakeProfileDocumentStore.DEMO_PROFILE_ID
    private val unusedReal = Provider<FirestoreProfileDocumentRepository> { error("Loaded the real C01 in FAKE mode") }
    private val demoDocument = FakeProfileDocumentStore.DEMO_DOCUMENT_ID

    @Test
    fun everyApiRequiresASession() = runTest {
        assertFailure<ContractError.Unauthenticated>(store.visibleProfiles())
        assertFailure<ContractError.Unauthenticated>(store.profile(profileId))
        assertFailure<ContractError.Unauthenticated>(store.document(demoDocument))
        assertFailure<ContractError.Unauthenticated>(store.addDocument(newDocument(), bytes("a")))
        assertFailure<ContractError.Unauthenticated>(store.timeline(TimelineQuery(profileId)))
        assertFailure<ContractError.Unauthenticated>(store.publish(event("visit-1")))
    }

    @Test
    fun profileUpdateUsesBaseRevisionAndReadOnlyGrantCannotWrite() = runTest {
        signIn(CareRole.OWNER)
        assertEquals(profileId, store.visibleProfiles().getOrThrow().single().profileId)

        val updated = store.updateProfile(profileId, 1, ProfileUpdate("Tên mới", 1991)).getOrThrow()
        assertEquals(2L, updated.revision)
        assertEquals(updated, store.profile(profileId).getOrThrow())
        val stale = store.updateProfile(profileId, 1, ProfileUpdate("Cũ", null))
        assertEquals(2L, (stale.exceptionOrNull() as ContractError.Conflict).serverRevision)

        signIn(CareRole.FAMILY_CAREGIVER)
        assertEquals("Tên mới", store.profile(profileId).getOrThrow().displayName)
        assertFailure<ContractError.Forbidden>(store.updateProfile(profileId, 2, ProfileUpdate("X", null)))

        signIn(CareRole.VIEW_ONLY)
        assertTrue(store.visibleProfiles().getOrThrow().isEmpty())
        assertFailure<ContractError.Forbidden>(store.profile(profileId))
    }

    @Test
    fun healthHistoryKeepsEarlierRevisionsAndItsSource() = runTest {
        signIn(CareRole.OWNER)
        val draft = HealthHistoryDraft(
            entryId = "h-1",
            kind = HealthHistoryKind.CONDITION,
            text = "Tăng huyết áp",
            sourceKind = RecordSourceKind.FROM_DOCUMENT,
            sourceDocument = DocumentRevisionRef(demoDocument, 1),
        )
        val first = store.saveHealthHistory(profileId, draft, null).getOrThrow()
        assertEquals(first, store.saveHealthHistory(profileId, draft, null).getOrThrow())

        val corrected = draft.copy(text = "Theo dõi huyết áp", isActive = false)
        val second = store.saveHealthHistory(profileId, corrected, 1).getOrThrow()
        assertEquals(second, store.saveHealthHistory(profileId, corrected, 1).getOrThrow())
        assertEquals(listOf(first, second), store.healthHistoryRevisions(profileId, "h-1").getOrThrow())
        assertTrue(second in store.healthHistory(profileId).getOrThrow())
        assertFailure<ContractError.Conflict>(store.saveHealthHistory(profileId, draft, 1))
        assertFailure<ContractError.Conflict>(
            store.saveHealthHistory(profileId, draft.copy(entryId = "h-2", sourceDocument = null), null),
        )
    }

    @Test
    fun addDocumentIsIdempotentAndContentRevisionsStayReadable() = runTest {
        signIn(CareRole.OWNER)
        val added = store.addDocument(newDocument(), bytes("v1")).getOrThrow()
        assertEquals("owner", added.recordedByAccountId.removePrefix("fake-").removeSuffix("-001"))
        assertEquals(2L, added.sizeBytes)
        assertEquals(64, added.checksumSha256.length)
        assertEquals(added, store.addDocument(newDocument(), bytes("v1")).getOrThrow())
        assertFailure<ContractError.Conflict>(store.addDocument(newDocument(), bytes("other")))

        val replaced = store.replaceContent("doc-1", 1, "image/png", bytes("v2")).getOrThrow()
        assertEquals(2L, replaced.revision)
        assertEquals(replaced, store.replaceContent("doc-1", 1, "image/png", bytes("v2")).getOrThrow())
        assertFailure<ContractError.Conflict>(store.replaceContent("doc-1", 1, "image/png", bytes("v3")))
        // The original upload may still be retried after a replacement.
        assertEquals(replaced, store.addDocument(newDocument(), bytes("v1")).getOrThrow())

        assertArrayEquals("v1".toByteArray(), store.openContent("doc-1", 1).getOrThrow().readBytes())
        assertArrayEquals("v2".toByteArray(), store.openContent("doc-1").getOrThrow().readBytes())
        assertEquals(listOf(1L, 2L), store.revisions("doc-1").getOrThrow().map { it.revision })
    }

    @Test
    fun unlinkKeepsTheFileAndItsOtherLinks() = runTest {
        signIn(CareRole.OWNER)
        store.addDocument(newDocument(), bytes("rx")).getOrThrow()
        val prescription = SourceRef(SourceType.PRESCRIPTION, "rx-1")
        val visit = SourceRef(SourceType.VISIT, "visit-1")
        store.link("doc-1", prescription).getOrThrow()
        store.link("doc-1", prescription).getOrThrow()
        assertEquals(setOf(prescription, visit), store.link("doc-1", visit).getOrThrow().links)

        assertEquals(setOf(visit), store.unlink("doc-1", prescription).getOrThrow().links)
        assertTrue(store.documents(DocumentQuery(profileId, linkedTo = prescription)).getOrThrow().isEmpty())
        assertEquals(
            "doc-1",
            store.documents(DocumentQuery(profileId, linkedTo = visit)).getOrThrow().single().documentId,
        )
        assertTrue(store.openContent("doc-1").isSuccess)
    }

    @Test
    fun documentAccessFollowsItsScopeAndStopsAfterRevocation() = runTest {
        signIn(CareRole.OWNER)
        store.addDocument(
            newDocument("vac-1", CareScope.VACCINATION, DocumentType.VACCINATION_CERTIFICATE),
            bytes("vac"),
        ).getOrThrow()
        assertFailure<ContractError.Conflict>(
            store.addDocument(newDocument("bad", CareScope.CARE_CHAT, DocumentType.PRESCRIPTION), bytes("x")),
        )

        signIn(CareRole.VIEW_ONLY)
        assertEquals(
            listOf(demoDocument),
            store.documents(DocumentQuery(profileId)).getOrThrow().map { it.documentId },
        )
        assertTrue(store.openContent(demoDocument).isSuccess)
        assertFailure<ContractError.Forbidden>(store.openContent("vac-1"))
        assertFailure<ContractError.Forbidden>(store.document("does-not-exist"))
        assertFailure<ContractError.Forbidden>(store.addDocument(newDocument("v-2"), bytes("x")))
        assertFailure<ContractError.Forbidden>(store.documents(DocumentQuery("other-profile")))

        access.revokeGrant(FakeAccessChecker.GRANT_VIEW_ONLY)
        assertFailure<ContractError.Forbidden>(store.openContent(demoDocument))
        assertFailure<ContractError.Forbidden>(store.timeline(TimelineQuery(profileId)))
    }

    @Test
    fun householdAssetPhotosDoNotNeedAProfileGrant() = runTest {
        val household = "household-demo-001"
        signIn(CareRole.OWNER)
        access.upsertGrant(
            ProfileGrant(
                grantId = "grant-assets",
                profileId = household,
                ownerAccountId = FakeAccessChecker.ACTOR_OWNER,
                granteeAccountId = FakeAccessChecker.ACTOR_OWNER,
                role = CareRole.OWNER,
                purpose = "test",
                scopes = mapOf(CareScope.SHARED_ASSETS to setOf(CareAction.READ, CareAction.WRITE)),
                status = GrantStatus.ACTIVE,
                effectiveFromEpochMillis = now,
                revision = 1,
                updatedAtEpochMillis = now,
            ),
        )
        val photo = newDocument("asset-1", CareScope.SHARED_ASSETS, DocumentType.ASSET_CONDITION_PHOTO)
            .copy(targetId = household)
        store.addDocument(photo, bytes("photo")).getOrThrow()
        store.publish(
            TimelineEvent(household, CareScope.SHARED_ASSETS, SourceRef(SourceType.DOCUMENT, "asset-1"), 1, now),
        ).getOrThrow()
        assertEquals(1, store.timeline(TimelineQuery(household)).getOrThrow().items.size)
    }

    @Test
    fun publishUpsertsOneItemPerSource() = runTest {
        signIn(CareRole.OWNER)
        val first = store.publish(event("visit-1", summary = "Hẹn khám")).getOrThrow()
        assertEquals(first, store.publish(event("visit-1", summary = "Hẹn khám")).getOrThrow())
        assertFailure<ContractError.Conflict>(store.publish(event("visit-1", summary = "Khác")))
        val second = store.publish(event("visit-1", revision = 2, summary = "Đổi lịch")).getOrThrow()
        assertEquals(first.itemId, second.itemId)
        assertFailure<ContractError.Conflict>(store.publish(event("visit-1", summary = "Hẹn khám")))
        assertFailure<ContractError.Conflict>(
            store.publish(event("visit-2").copy(scope = CareScope.CARE_CHAT)),
        )

        val visits = TimelineQuery(profileId, sourceTypes = setOf(SourceType.VISIT))
        assertEquals(listOf(second), store.timeline(visits).getOrThrow().items)
        store.withdraw(withdrawal("visit-1", 2)).getOrThrow()
        store.withdraw(withdrawal("visit-1", 2)).getOrThrow()
        assertTrue(store.timeline(visits).getOrThrow().items.isEmpty())
    }

    @Test
    fun timelineHidesUnreadableScopesAndPagesNewestFirst() = runTest {
        signIn(CareRole.OWNER)
        store.publish(event("visit-old", time = now + 10)).getOrThrow()
        store.publish(event("visit-b", time = now + 20)).getOrThrow()
        store.publish(event("visit-a", time = now + 20)).getOrThrow()

        val first = store.timeline(TimelineQuery(profileId, limit = 2)).getOrThrow()
        assertEquals(listOf("visit-a", "visit-b"), first.items.map { it.event.source.sourceId })
        val rest = store.timeline(TimelineQuery(profileId, after = first.nextCursor, limit = 2)).getOrThrow()
        assertEquals(listOf("visit-old", demoDocument), rest.items.map { it.event.source.sourceId })
        assertNull(rest.nextCursor)
        val window = TimelineQuery(profileId, fromInclusiveEpochMillis = now + 10, untilExclusiveEpochMillis = now + 20)
        assertEquals("visit-old", store.timeline(window).getOrThrow().items.single().event.source.sourceId)

        // VIEW_ONLY has MEDICATION but not VISITS_REPORTS, so visit previews never reach it.
        signIn(CareRole.VIEW_ONLY)
        assertEquals(
            listOf(demoDocument),
            store.timeline(TimelineQuery(profileId)).getOrThrow().items.map { it.event.source.sourceId },
        )
    }

    @Test
    fun intakeConfirmerCanPublishIntakesButNotPrescriptions() = runTest {
        signIn(CareRole.EXTERNAL_HELPER)
        val intake = TimelineEvent(
            profileId,
            CareScope.MEDICATION,
            SourceRef(SourceType.MEDICATION_INTAKE, "intake-1"),
            1,
            now,
            engagementId = FakeAccessChecker.DEFAULT_ENGAGEMENT_ID,
        )
        assertTrue(store.publish(intake).isSuccess)
        assertFailure<ContractError.Forbidden>(
            store.publish(intake.copy(source = SourceRef(SourceType.PRESCRIPTION, "rx-1"))),
        )
    }

    @Test
    fun realModesNeverFallBackToFakeData() = runTest {
        val fake = Provider { store }
        val real = Provider {
            FirestoreProfileDocumentRepository(
                auth, access, FakeChannelAccessChecker(), InMemoryProfileDocumentRemote(), { now }, cleanup, kotlinx.coroutines.Dispatchers.Unconfined,
            )
        }
        assertSame(store, G1DiModule.provideProfileRepository(DataSourceMode.FAKE, fake, unusedReal))
        assertSame(store, G1DiModule.provideDocumentRepository(DataSourceMode.FAKE, fake, unusedReal))
        val realTimelineRequested = IllegalStateException("Firestore timeline provider requested")
        val realTimeline = Provider<com.glueck.app.features.g1_profile_comms.data.FirestoreTimelineAdapter> {
            throw realTimelineRequested
        }
        assertSame(store, G1DiModule.provideTimelineAdapter(DataSourceMode.FAKE, fake, realTimeline))

        val unused = Provider<FakeProfileDocumentStore> { error("Loaded Fake in a real data mode") }
        for (mode in listOf(DataSourceMode.EMULATOR, DataSourceMode.FIREBASE)) {
            val repository = G1DiModule.provideProfileRepository(mode, unused, real)
            assertTrue(repository is FirestoreProfileDocumentRepository)
            assertFailure<ContractError.Unauthenticated>(repository.visibleProfiles())
            assertTrue(G1DiModule.provideDocumentRepository(mode, unused, real) is FirestoreProfileDocumentRepository)
            // Only the binding is under test here. The Firestore adapter runs against the Android emulator.
            assertSame(
                realTimelineRequested,
                runCatching { G1DiModule.provideTimelineAdapter(mode, unused, realTimeline) }.exceptionOrNull(),
            )
        }
    }

    @Test
    fun chatMediaFollowsCurrentMembershipOfItsOwnChannel() = runTest {
        // Neither channel is tied to a profile, and no C02 grant exists for them.
        channels.join("channel-a", FakeAccessChecker.ACTOR_OWNER)
        channels.join("channel-a", FakeAccessChecker.ACTOR_VIEW_ONLY)
        channels.join("channel-b", FakeAccessChecker.ACTOR_OWNER)
        val media = newDocument("chat-1", CareScope.CARE_CHAT, DocumentType.CHAT_MEDIA).copy(targetId = "channel-a")

        signIn(CareRole.OWNER)
        store.addDocument(media, bytes("a")).getOrThrow()
        store.addDocument(media.copy(documentId = "chat-2", targetId = "channel-b"), bytes("b")).getOrThrow()
        channels.markSent("channel-a", SourceRef(SourceType.DOCUMENT, "chat-1"))

        signIn(CareRole.VIEW_ONLY)
        assertEquals("chat-1", store.documents(DocumentQuery("channel-a")).getOrThrow().single().documentId)
        assertTrue(store.openContent("chat-1").isSuccess)
        assertFailure<ContractError.Forbidden>(store.openContent("chat-2"))
        assertFailure<ContractError.Forbidden>(store.documents(DocumentQuery("channel-b")))

        signIn(CareRole.FAMILY_CAREGIVER)
        assertFailure<ContractError.Forbidden>(store.openContent("chat-1"))
        assertFailure<ContractError.Forbidden>(store.addDocument(media.copy(documentId = "chat-3"), bytes("c")))

        channels.leave("channel-a", FakeAccessChecker.ACTOR_VIEW_ONLY)
        signIn(CareRole.VIEW_ONLY)
        assertFailure<ContractError.Forbidden>(store.openContent("chat-1"))
        assertFailure<ContractError.Forbidden>(store.documents(DocumentQuery("channel-a")))
    }

    @Test
    fun newMemberSeesOnlyMediaSentAfterJoiningAndNeverUnsentOnes() = runTest {
        channels.join("channel-a", FakeAccessChecker.ACTOR_OWNER)
        val media = newDocument("before", CareScope.CARE_CHAT, DocumentType.CHAT_MEDIA).copy(targetId = "channel-a")
        signIn(CareRole.OWNER)
        for (id in listOf("before", "after", "pending")) {
            store.addDocument(media.copy(documentId = id), bytes(id)).getOrThrow()
        }
        fun source(id: String) = SourceRef(SourceType.DOCUMENT, id)
        fun timelineEvent(id: String) = TimelineEvent("channel-a", CareScope.CARE_CHAT, source(id), 1, now)
        channels.markSent("channel-a", source("before"))
        store.publish(timelineEvent("before")).getOrThrow()

        channels.join("channel-a", FakeAccessChecker.ACTOR_FAMILY_CAREGIVER)
        channels.markSent("channel-a", source("after"))
        store.publish(timelineEvent("after")).getOrThrow()

        signIn(CareRole.FAMILY_CAREGIVER)
        assertEquals("after", store.documents(DocumentQuery("channel-a")).getOrThrow().single().documentId)
        assertTrue(store.openContent("after").isSuccess)
        assertFailure<ContractError.Forbidden>(store.openContent("before"))
        assertFailure<ContractError.Forbidden>(store.openContent("pending"))
        assertEquals(
            listOf("after"),
            store.timeline(TimelineQuery("channel-a")).getOrThrow().items.map { it.event.source.sourceId },
        )

        signIn(CareRole.OWNER)
        assertTrue(store.openContent("pending").isSuccess)
    }

    @Test
    fun channelWritesNeedWriteAccessAndOwnershipOrAdmin() = runTest {
        channels.join("channel-a", FakeAccessChecker.ACTOR_OWNER)
        channels.join("channel-a", FakeAccessChecker.ACTOR_VIEW_ONLY, canWrite = false)
        channels.join("channel-a", FakeAccessChecker.ACTOR_FAMILY_CAREGIVER)
        val media = newDocument("chat-1", CareScope.CARE_CHAT, DocumentType.CHAT_MEDIA).copy(targetId = "channel-a")
        val message = SourceRef(SourceType.CHAT_MESSAGE, "message-1")
        signIn(CareRole.OWNER)
        store.addDocument(media, bytes("a")).getOrThrow()
        channels.markSent("channel-a", SourceRef(SourceType.DOCUMENT, "chat-1"))

        signIn(CareRole.VIEW_ONLY)
        assertTrue(store.openContent("chat-1").isSuccess)
        assertFailure<ContractError.Forbidden>(store.addDocument(media.copy(documentId = "chat-2"), bytes("b")))
        assertFailure<ContractError.Forbidden>(store.replaceContent("chat-1", 1, "image/jpeg", bytes("b")))
        assertFailure<ContractError.Forbidden>(store.link("chat-1", message))
        assertFailure<ContractError.Forbidden>(store.unlink("chat-1", message))

        // Another writer may add media but not change someone else's.
        signIn(CareRole.FAMILY_CAREGIVER)
        assertTrue(store.addDocument(media.copy(documentId = "chat-3"), bytes("c")).isSuccess)
        assertFailure<ContractError.Forbidden>(store.replaceContent("chat-1", 1, "image/jpeg", bytes("b")))
        assertFailure<ContractError.Forbidden>(store.link("chat-1", message))

        channels.join("channel-a", FakeAccessChecker.ACTOR_FAMILY_CAREGIVER, isAdmin = true)
        channels.markSent("channel-a", SourceRef(SourceType.DOCUMENT, "chat-3"))
        signIn(CareRole.OWNER)
        assertTrue(store.replaceContent("chat-1", 1, "image/jpeg", bytes("b")).isSuccess)
    }

    @Test
    fun rejoiningHidesOwnSentMediaButNotUnsentUploads() = runTest {
        channels.join("channel-a", FakeAccessChecker.ACTOR_OWNER)
        val media = newDocument("sent", CareScope.CARE_CHAT, DocumentType.CHAT_MEDIA).copy(targetId = "channel-a")
        signIn(CareRole.OWNER)
        store.addDocument(media, bytes("a")).getOrThrow()
        store.addDocument(media.copy(documentId = "unsent"), bytes("b")).getOrThrow()
        channels.markSent("channel-a", SourceRef(SourceType.DOCUMENT, "sent"))
        assertTrue(store.openContent("sent").isSuccess)

        channels.leave("channel-a", FakeAccessChecker.ACTOR_OWNER)
        channels.join("channel-a", FakeAccessChecker.ACTOR_OWNER)

        assertFailure<ContractError.Forbidden>(store.openContent("sent"))
        assertFailure<ContractError.Forbidden>(store.replaceContent("sent", 1, "image/jpeg", bytes("c")))
        assertEquals("unsent", store.documents(DocumentQuery("channel-a")).getOrThrow().single().documentId)
    }

    @Test
    fun chatItemStaysWithItsCreatorAfterAnAdminRevision() = runTest {
        channels.join("channel-a", FakeAccessChecker.ACTOR_FAMILY_CAREGIVER)
        channels.join("channel-a", FakeAccessChecker.ACTOR_OWNER, isAdmin = true)
        channels.join("channel-a", FakeAccessChecker.ACTOR_VIEW_ONLY)
        val message = SourceRef(SourceType.CHAT_MESSAGE, "message-1")
        fun revision(number: Long) = TimelineEvent("channel-a", CareScope.CARE_CHAT, message, number, now)
        fun removal(number: Long) = TimelineWithdrawal("channel-a", CareScope.CARE_CHAT, message, number)

        signIn(CareRole.FAMILY_CAREGIVER)
        store.publish(revision(1)).getOrThrow()
        channels.markSent("channel-a", message)
        signIn(CareRole.OWNER)
        val moderated = store.publish(revision(2)).getOrThrow()
        assertEquals(FakeAccessChecker.ACTOR_OWNER, moderated.publishedByAccountId)
        assertEquals(FakeAccessChecker.ACTOR_FAMILY_CAREGIVER, moderated.createdByAccountId)

        signIn(CareRole.FAMILY_CAREGIVER)
        store.publish(revision(3)).getOrThrow()
        store.withdraw(removal(4)).getOrThrow()

        // Another member can neither revive nor re-withdraw it.
        signIn(CareRole.VIEW_ONLY)
        assertFailure<ContractError.Forbidden>(store.publish(revision(5)))
        assertFailure<ContractError.Forbidden>(store.withdraw(removal(9)))

        signIn(CareRole.OWNER)
        val revived = store.publish(revision(5)).getOrThrow()
        assertEquals(FakeAccessChecker.ACTOR_FAMILY_CAREGIVER, revived.createdByAccountId)
        signIn(CareRole.FAMILY_CAREGIVER)
        assertTrue(store.withdraw(removal(6)).isSuccess)
    }

    @Test
    fun sessionEndingDuringTheLastPermissionCheckStopsTheWrite() = runTest {
        var armed = false
        val slowAccess = object : AccessChecker by access {
            // The last suspending step of a write check.
            override suspend fun listVisibleProfiles(
                actorId: String,
                requiredScope: CareScope?,
                serverNowEpochMillis: Long?,
            ): Result<List<ProfileGrant>> {
                val result = access.listVisibleProfiles(actorId, requiredScope, serverNowEpochMillis)
                if (armed) {
                    armed = false
                    auth.signOut().getOrThrow()
                    auth.signInDemo(CareRole.OWNER).getOrThrow()
                }
                return result
            }
        }
        val slowStore = FakeProfileDocumentStore(auth, slowAccess, channels, cleanup, { now }, seedDefaults = true)
        signIn(CareRole.OWNER)
        slowStore.addDocument(newDocument(), bytes("v1")).getOrThrow()
        // Arms the check only once the content has been read.
        val content = DocumentContentSource {
            armed = true
            "v2".byteInputStream()
        }

        assertFailure<ContractError.Forbidden>(slowStore.replaceContent("doc-1", 1, "image/jpeg", content))
        assertFailure<ContractError.Forbidden>(slowStore.addDocument(newDocument("doc-2"), content))
        assertEquals(1L, slowStore.document("doc-1").getOrThrow().revision)
        assertFailure<ContractError.Forbidden>(slowStore.document("doc-2"))
    }

    @Test
    fun signOutOnAnotherThreadWaitsForTheContentCommit() = runTest {
        var armed = false
        var logout: Thread? = null
        var endedDuringCommit = false
        // The store reads its clock inside the commit, after the last session check.
        val clock = {
            if (armed) {
                armed = false
                logout = thread { runBlocking { auth.signOut().getOrThrow() } }
                    .also { it.join(500) }
                endedDuringCommit = logout?.isAlive == false
            }
            now
        }
        val racingStore = FakeProfileDocumentStore(auth, access, channels, cleanup, clock, seedDefaults = true)
        signIn(CareRole.OWNER)
        racingStore.addDocument(newDocument(), bytes("v1")).getOrThrow()
        val content = DocumentContentSource {
            armed = true
            "v2".byteInputStream()
        }

        for (write in listOf<suspend () -> Result<*>>(
            { racingStore.replaceContent("doc-1", 1, "image/jpeg", content) },
            { racingStore.addDocument(newDocument("doc-2"), content) },
        )) {
            signIn(CareRole.OWNER)
            logout = null
            // The write passed its check first, so it completes and the sign-out follows it.
            assertTrue(write().isSuccess)
            logout!!.join()
            assertTrue(!endedDuringCommit)
            assertTrue(!auth.currentSession.value.isSignedIn)
        }
    }

    @Test
    fun grantTiedToAnotherEngagementIsNotAFallbackForAnyRole() = runTest {
        access.upsertGrant(
            ProfileGrant(
                grantId = "grant-family-b",
                profileId = profileId,
                ownerAccountId = FakeAccessChecker.ACTOR_OWNER,
                granteeAccountId = FakeAccessChecker.ACTOR_VIEW_ONLY,
                role = CareRole.FAMILY_CAREGIVER,
                purpose = "test",
                scopes = mapOf(CareScope.VACCINATION to setOf(CareAction.READ, CareAction.WRITE)),
                engagementId = "engagement-b",
                status = GrantStatus.ACTIVE,
                effectiveFromEpochMillis = now,
                revision = 1,
                updatedAtEpochMillis = now,
            ),
        )
        val certificate = newDocument("a", CareScope.VACCINATION, DocumentType.VACCINATION_CERTIFICATE)
        signIn(CareRole.OWNER)
        store.addDocument(certificate.copy(engagementId = "engagement-a"), bytes("a")).getOrThrow()
        store.addDocument(certificate.copy(documentId = "b", engagementId = "engagement-b"), bytes("b")).getOrThrow()

        signIn(CareRole.VIEW_ONLY)
        assertFailure<ContractError.Forbidden>(store.openContent("a"))
        assertTrue(store.openContent("b").isSuccess)
        assertFailure<ContractError.Forbidden>(store.addDocument(certificate.copy(documentId = "c"), bytes("c")))
    }

    @Test
    fun uploadFromAnEndedSessionIsDroppedAfterSigningInAgain() = runTest {
        signIn(CareRole.OWNER)
        store.addDocument(newDocument(), bytes("v1")).getOrThrow()
        val relogin = whileReading {
            auth.signOut().getOrThrow()
            auth.signInDemo(CareRole.OWNER).getOrThrow()
        }

        assertFailure<ContractError.Forbidden>(store.addDocument(newDocument("doc-2"), relogin))
        assertFailure<ContractError.Forbidden>(store.replaceContent("doc-1", 1, "image/jpeg", relogin))
        assertFailure<ContractError.Forbidden>(store.document("doc-2"))
        assertEquals(1L, store.document("doc-1").getOrThrow().revision)
        // A write started in the new session works normally.
        assertTrue(store.addDocument(newDocument("doc-3"), bytes("c")).isSuccess)
    }

    @Test
    fun helperGrantForOneEngagementDoesNotOpenAnother() = runTest {
        access.upsertGrant(
            ProfileGrant(
                grantId = "grant-helper-old",
                profileId = profileId,
                ownerAccountId = FakeAccessChecker.ACTOR_OWNER,
                granteeAccountId = FakeAccessChecker.ACTOR_EXTERNAL_HELPER,
                role = CareRole.EXTERNAL_HELPER,
                purpose = "test",
                scopes = mapOf(CareScope.MEDICATION to setOf(CareAction.READ, CareAction.WRITE)),
                engagementId = "engagement-old",
                status = GrantStatus.ACTIVE,
                effectiveFromEpochMillis = now,
                expiresAtEpochMillis = now + 1,
                revision = 1,
                updatedAtEpochMillis = now,
            ),
        )
        now += 1
        signIn(CareRole.OWNER)
        val tagged = listOf("old" to "engagement-old", "current" to FakeAccessChecker.DEFAULT_ENGAGEMENT_ID)
        for ((id, engagement) in tagged) {
            store.addDocument(newDocument(id).copy(engagementId = engagement), bytes(id)).getOrThrow()
            store.publish(
                TimelineEvent(
                    profileId,
                    CareScope.MEDICATION,
                    SourceRef(SourceType.DOCUMENT, id),
                    1,
                    now,
                    engagementId = engagement,
                ),
            ).getOrThrow()
        }

        signIn(CareRole.EXTERNAL_HELPER)
        // A valid write permission is still not enough without naming the engagement.
        val task = TimelineEvent(
            profileId,
            CareScope.CARE_TASKS_HANDOFF,
            SourceRef(SourceType.CARE_TASK, "task-1"),
            1,
            now,
        )
        assertFailure<ContractError.Forbidden>(store.publish(task))
        assertTrue(store.publish(task.copy(engagementId = FakeAccessChecker.DEFAULT_ENGAGEMENT_ID)).isSuccess)
        store.withdraw(
            TimelineWithdrawal(
                profileId,
                task.scope,
                task.source,
                1,
                FakeAccessChecker.DEFAULT_ENGAGEMENT_ID,
            ),
        ).getOrThrow()
        assertFailure<ContractError.Expired>(store.openContent("old"))
        assertTrue(store.openContent("current").isSuccess)
        // Records outside any engagement stay readable under a valid grant.
        assertTrue(store.openContent(demoDocument).isSuccess)
        val visible = setOf("current", demoDocument)
        assertEquals(visible, store.documents(DocumentQuery(profileId)).getOrThrow().map { it.documentId }.toSet())
        assertEquals(
            visible,
            store.timeline(TimelineQuery(profileId)).getOrThrow().items.map { it.event.source.sourceId }.toSet(),
        )

        // Family grants carry no engagement and still read tagged records.
        signIn(CareRole.FAMILY_CAREGIVER)
        assertTrue(store.openContent("old").isSuccess)
    }

    @Test
    fun lateWithdrawAndLatePublishCannotUndoNewerState() = runTest {
        signIn(CareRole.OWNER)
        val visits = TimelineQuery(profileId, sourceTypes = setOf(SourceType.VISIT))

        // An old cancellation arrives after a newer publish.
        store.publish(event("visit-1", revision = 3)).getOrThrow()
        assertFailure<ContractError.Conflict>(store.withdraw(withdrawal("visit-1", 2)))
        assertEquals(1, store.timeline(visits).getOrThrow().items.size)

        // An old publish arrives after the cancellation, even if the item never existed.
        store.withdraw(withdrawal("visit-1", 4)).getOrThrow()
        store.withdraw(withdrawal("visit-2", 2)).getOrThrow()
        assertFailure<ContractError.Conflict>(store.publish(event("visit-1", revision = 3)))
        assertFailure<ContractError.Conflict>(store.publish(event("visit-1", revision = 4)))
        assertFailure<ContractError.Conflict>(store.publish(event("visit-2", revision = 1)))
        assertTrue(store.timeline(visits).getOrThrow().items.isEmpty())
        assertTrue(store.publish(event("visit-1", revision = 5)).isSuccess)
    }

    @Test
    fun healthHistoryKeepsTheExactEvidenceRevision() = runTest {
        signIn(CareRole.OWNER)
        store.addDocument(newDocument(), bytes("v1")).getOrThrow()
        val draft = HealthHistoryDraft(
            entryId = "h-1",
            kind = HealthHistoryKind.ALLERGY,
            text = "Penicillin",
            sourceKind = RecordSourceKind.FROM_DOCUMENT,
            sourceDocument = DocumentRevisionRef("doc-1", 1),
        )
        store.saveHealthHistory(profileId, draft, null).getOrThrow()
        store.replaceContent("doc-1", 1, "image/jpeg", bytes("v2")).getOrThrow()

        val saved = store.healthHistoryRevisions(profileId, "h-1").getOrThrow().single().draft.sourceDocument!!
        assertArrayEquals(
            "v1".toByteArray(),
            store.openContent(saved.documentId, saved.revision).getOrThrow().readBytes(),
        )
        assertFailure<ContractError.NotFound>(
            store.saveHealthHistory(
                profileId,
                draft.copy(entryId = "h-2", sourceDocument = DocumentRevisionRef("doc-1", 9)),
                null,
            ),
        )
        assertFailure<ContractError.Conflict>(
            store.saveHealthHistory(
                profileId,
                draft.copy(entryId = "h-3", sourceKind = RecordSourceKind.USER_DECLARED),
                null,
            ),
        )
    }

    @Test
    fun nothingIsStoredWhenSessionOrGrantChangesWhileReadingContent() = runTest {
        signIn(CareRole.OWNER)
        store.addDocument(newDocument(), bytes("v1")).getOrThrow()

        val switched = whileReading { auth.signInDemo(CareRole.FAMILY_CAREGIVER).getOrThrow() }
        assertFailure<ContractError.Forbidden>(store.addDocument(newDocument("doc-2"), switched))
        signIn(CareRole.OWNER)
        val signedOut = whileReading { auth.signOut().getOrThrow() }
        assertFailure<ContractError.Unauthenticated>(store.replaceContent("doc-1", 1, "image/jpeg", signedOut))

        signIn(CareRole.OWNER)
        assertFailure<ContractError.Forbidden>(store.document("doc-2"))
        assertEquals(1L, store.document("doc-1").getOrThrow().revision)

        val revoked = whileReading { access.revokeGrant(FakeAccessChecker.GRANT_OWNER) }
        assertFailure<ContractError.Forbidden>(store.replaceContent("doc-1", 1, "image/jpeg", revoked))
        // The owner grant is gone; the caregiver can still read medication documents.
        signIn(CareRole.FAMILY_CAREGIVER)
        assertEquals(1L, store.document("doc-1").getOrThrow().revision)
    }

    @Test
    fun newDocumentIsDroppedWhenGrantIsRevokedWhileReadingContent() = runTest {
        signIn(CareRole.OWNER)
        val revoked = whileReading { access.revokeGrant(FakeAccessChecker.GRANT_OWNER) }
        assertFailure<ContractError.Forbidden>(store.addDocument(newDocument(), revoked))
        signIn(CareRole.FAMILY_CAREGIVER)
        assertFailure<ContractError.Forbidden>(store.document("doc-1"))
    }

    /** Runs [change] in the middle of the upload, as if it happened during a slow read. */
    private fun whileReading(change: suspend () -> Unit) = DocumentContentSource {
        runBlocking { change() }
        "new".byteInputStream()
    }

    private fun withdrawal(id: String, revision: Long) = TimelineWithdrawal(
        profileId,
        CareScope.VISITS_REPORTS,
        SourceRef(SourceType.VISIT, id),
        revision,
    )

    private suspend fun signIn(role: CareRole) {
        auth.signInDemo(role).getOrThrow()
    }

    private fun newDocument(
        id: String = "doc-1",
        scope: CareScope = CareScope.MEDICATION,
        type: DocumentType = DocumentType.PRESCRIPTION,
    ) = NewDocument(id, profileId, scope, type, "Tài liệu", "image/jpeg")

    private fun bytes(text: String) = DocumentContentSource { text.byteInputStream() }

    private fun event(id: String, revision: Long = 1, time: Long = now, summary: String? = null) = TimelineEvent(
        profileId,
        CareScope.VISITS_REPORTS,
        SourceRef(SourceType.VISIT, id),
        revision,
        time,
        summary,
    )

    private inline fun <reified E : ContractError> assertFailure(result: Result<*>) {
        assertThrows(E::class.java) { result.getOrThrow() }
    }
}
