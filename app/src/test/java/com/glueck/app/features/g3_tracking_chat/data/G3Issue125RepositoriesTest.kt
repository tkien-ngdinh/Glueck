package com.glueck.app.features.g3_tracking_chat.data

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ChannelItemRef
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.GrantStatus
import com.glueck.app.core.contracts.ProfileGrant
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import java.util.TimeZone
import java.util.UUID
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class G3Issue125RepositoriesTest {
    private val now = 1_798_000_000_000L
    private val zone = TimeZone.getTimeZone("Asia/Ho_Chi_Minh")
    private val ownerProfile = "profile-self-001"
    private val childProfile = "child-001"

    // region FirestoreChannelAccessChecker

    @Test
    fun channelCheckerEnforcesMembershipHistoryRolesAndPublishedSources() = runTest {
        val cleanup = SessionCleanupRegistry()
        val auth = FakeAuthRepository(cleanup)
        val profiles = FakeAccessChecker(clock = { now })
        val session = auth.signInDemo(CareRole.OWNER).getOrThrow()
        val member = ChannelMemberRecord("MEMBER", joinedAtEpochMillis = now - 10_000L, removedAtEpochMillis = null)
        val reader = ChannelMemberRecord("READER", joinedAtEpochMillis = now - 10_000L, removedAtEpochMillis = null)
        val admin = ChannelMemberRecord("ADMIN", joinedAtEpochMillis = now - 10_000L, removedAtEpochMillis = null)
        var currentMember = member
        var channelType = "FAMILY"
        var source = PublishedSourceRecord(exists = true, createdByAccountId = "other", sentAtEpochMillis = now - 10_000L)
        val checker = FirestoreChannelAccessChecker(
            auth = auth,
            cleanup = cleanup,
            profiles = profiles,
            clock = { now },
            remote = object : ChannelAccessRemote {
                override suspend fun getChannel(channelId: String) = ChannelMetaRecord(channelType, ownerProfile)
                override suspend fun getMember(channelId: String, accountId: String) = currentMember
                override suspend fun getPublishedSource(channelId: String, sourceKey: String) = source
            },
        )
        val item = ChannelItemRef(SourceRef(SourceType.CHAT_MESSAGE, "msg-1"), "other")

        assertTrue(checker.canAccess("fam-1", session.uid, CareAction.READ, item))
        assertFalse(checker.canAccess("fam-1", session.uid, CareAction.WRITE, item))

        source = PublishedSourceRecord(exists = true, createdByAccountId = "other", sentAtEpochMillis = now - 10_001L)
        assertFalse(checker.canAccess("fam-1", session.uid, CareAction.READ, item))

        source = PublishedSourceRecord(exists = false, createdByAccountId = null, sentAtEpochMillis = null)
        assertFalse(checker.canAccess("fam-1", session.uid, CareAction.READ, item))
        assertTrue(checker.canAccess("fam-1", session.uid, CareAction.READ, item.copy(createdByAccountId = session.uid)))

        source = PublishedSourceRecord(exists = true, createdByAccountId = "different", sentAtEpochMillis = now - 5_000L)
        assertFalse(checker.canAccess("fam-1", session.uid, CareAction.READ, item))

        channelType = "DIRECT_1ON1"
        source = PublishedSourceRecord(exists = true, createdByAccountId = "other", sentAtEpochMillis = now - 5_000L)
        currentMember = reader
        assertTrue(checker.canAccess("dm-1", session.uid, CareAction.READ, item))
        assertFalse(checker.canAccess("dm-1", session.uid, CareAction.WRITE, null))

        currentMember = admin
        assertTrue(checker.canAccess("dm-1", session.uid, CareAction.WRITE, item))

        currentMember = admin.copy(removedAtEpochMillis = now - 1_000L)
        assertFalse(checker.canAccess("dm-1", session.uid, CareAction.READ, null))
    }

    @Test
    fun channelCheckerRequiresCareChatScopeForEngagementAndHandlesKeysErrorsAndSession() = runTest {
        val cleanup = SessionCleanupRegistry()
        val auth = FakeAuthRepository(cleanup)
        val profiles = FakeAccessChecker(clock = { now })
        val session = auth.signInDemo(CareRole.OWNER).getOrThrow()
        var returnChannelType: String? = "CARE_ENGAGEMENT"
        var signOutMidRead = false
        val checker = FirestoreChannelAccessChecker(
            auth = auth,
            cleanup = cleanup,
            profiles = profiles,
            clock = { now },
            remote = object : ChannelAccessRemote {
                override suspend fun getChannel(channelId: String): ChannelMetaRecord {
                    return ChannelMetaRecord(returnChannelType, ownerProfile)
                }

                override suspend fun getMember(channelId: String, accountId: String): ChannelMemberRecord {
                    if (signOutMidRead) auth.signOut()
                    return ChannelMemberRecord("MEMBER", now - 5_000L, null)
                }

                override suspend fun getPublishedSource(channelId: String, sourceKey: String) =
                    PublishedSourceRecord(false, null, null)
            },
        )

        assertFalse(checker.canAccess("bad/key", session.uid, CareAction.READ, null))
        assertFalse(checker.canAccess("..", session.uid, CareAction.READ, null))
        assertFalse(checker.canAccess("care-1", "other-uid", CareAction.READ, null))
        assertTrue(checker.canAccess("care-1", session.uid, CareAction.READ, null))

        val ownerGrant = profiles.listVisibleProfiles(session.uid).getOrThrow().single { it.profileId == ownerProfile }
        profiles.upsertGrant(ownerGrant.copy(scopes = ownerGrant.scopes - CareScope.CARE_CHAT))
        assertFalse(checker.canAccess("care-1", session.uid, CareAction.READ, null))

        profiles.upsertGrant(ownerGrant)
        returnChannelType = null
        assertFalse(checker.canAccess("care-1", session.uid, CareAction.READ, null))
        returnChannelType = "UNKNOWN_TYPE"
        assertFalse(checker.canAccess("care-1", session.uid, CareAction.READ, null))

        returnChannelType = "CARE_ENGAGEMENT"
        signOutMidRead = true
        assertFalse(checker.canAccess("care-1", session.uid, CareAction.READ, null))
    }

    // endregion

    // region LiveGoalsRepository

    @Test
    fun liveGoalsRepositoryValidatesWritesIsIdempotentAndClearsCacheOnRevokeAndSignOut() = runTest {
        val cleanup = SessionCleanupRegistry()
        val auth = FakeAuthRepository(cleanup)
        val profiles = FakeAccessChecker(clock = { now })
        val access = G3Access(auth, profiles, cleanup)
        val session = auth.signInDemo(CareRole.OWNER).getOrThrow()
        val target = G3Target(session.uid, ownerProfile)
        val today = localGoalDay(System.currentTimeMillis(), zone)

        val storedRemote = linkedMapOf<String, Map<String, Any>>()
        val cached = mutableListOf<GoalVersionRow>()
        var clearAllCalls = 0
        val stream = MutableStateFlow<List<GoalVersionRow>?>(null)

        val repo = LiveGoalsRepository(
            access = access,
            cleanup = cleanup,
            cache = object : GoalVersionCache {
                override suspend fun goalVersions(accountId: String, profileId: String) =
                    cached.filter { it.accountId == accountId && it.profileId == profileId }

                override suspend fun replaceGoalVersions(target: G3Target, rows: List<GoalVersionRow>) {
                    cached.removeAll { it.accountId == target.accountId && it.profileId == target.profileId }
                    cached.addAll(rows)
                }

                override suspend fun clearGoalVersions(accountId: String, profileId: String) {
                    cached.removeAll { it.accountId == accountId && it.profileId == profileId }
                }

                override suspend fun clearAllGoalVersions() {
                    clearAllCalls++
                    cached.clear()
                }
            },
            remote = object : GoalRemoteSource {
                override fun observeServerVersions(target: G3Target): Flow<List<GoalVersionRow>?> = stream

                override suspend fun saveVersion(target: G3Target, id: String, version: Map<String, Any>) {
                    val existing = storedRemote[id]
                    if (existing == null) {
                        storedRemote[id] = version
                    } else if (version.any { (k, v) -> existing[k] != v }) {
                        throw ContractError.Conflict(message = "Goal version ID already used")
                    }
                }
            },
        )

        val opId = UUID.randomUUID()
        assertTrue(repo.save(target, opId, HealthMetric.Weight, 60.0, today, GoalStatus.ACTIVE, zone).exceptionOrNull() is ContractError.Conflict)
        assertTrue(repo.save(target, opId, HealthMetric.Steps, 0.0, today, GoalStatus.ACTIVE, zone).exceptionOrNull() is ContractError.Conflict)
        assertTrue(repo.save(target, opId, HealthMetric.Steps, 5000.0, today - 1, GoalStatus.ACTIVE, zone).exceptionOrNull() is ContractError.Conflict)
        assertTrue(repo.save(target, opId, HealthMetric.Steps, 5000.0, today + 8, GoalStatus.ACTIVE, zone).exceptionOrNull() is ContractError.Conflict)

        assertTrue(repo.save(target, opId, HealthMetric.Water, 1500.0, today, GoalStatus.ACTIVE, zone).isSuccess)
        assertEquals(true, storedRemote[opId.toString()]?.get("phaseChange"))
        // Identical retry succeeds.
        assertTrue(repo.save(target, opId, HealthMetric.Water, 1500.0, today, GoalStatus.ACTIVE, zone).isSuccess)
        // Reusing same ID with a different payload conflicts.
        assertTrue(repo.save(target, opId, HealthMetric.Water, 1800.0, today, GoalStatus.ACTIVE, zone).exceptionOrNull() is ContractError.Conflict)

        val futureOp = UUID.randomUUID()
        assertTrue(repo.save(target, futureOp, HealthMetric.Water, 2000.0, today + 3, GoalStatus.ACTIVE, zone).isSuccess)
        assertEquals(false, storedRemote[futureOp.toString()]?.get("phaseChange"))

        // Offline snapshot returns cached row.
        val seeded = GoalVersionRow(session.uid, ownerProfile, "g-1", "Steps", 6000.0, today, 100L, "ACTIVE", true)
        cached.add(seeded)
        val offlineState = repo.versions(target).first { it is UiState.Success } as UiState.Success
        assertEquals(listOf("g-1"), offlineState.data.map { it.id })

        // Server snapshot replaces cache.
        val serverRow = GoalVersionRow(session.uid, ownerProfile, "g-2", "Water", 1500.0, today, 200L, "ACTIVE", true)
        stream.value = listOf(serverRow)
        val onlineState = repo.versions(target).first { it is UiState.Success } as UiState.Success
        assertEquals(listOf("g-2"), onlineState.data.map { it.id })
        assertEquals(listOf("g-2"), cached.map { it.id })

        // Revocation wipes profile cache via onReadDenied.
        val grant = profiles.listVisibleProfiles(session.uid).getOrThrow().single { it.profileId == ownerProfile }
        profiles.revokeGrant(grant.grantId)
        val deniedState = repo.versions(target).first { it is UiState.Error }
        assertTrue(deniedState is UiState.Error)
        assertTrue(cached.isEmpty())

        // Session sign-out cleanup wipes all cached goals.
        cached.add(serverRow)
        auth.signOut().getOrThrow()
        assertTrue(clearAllCalls >= 1)
        assertTrue(cached.isEmpty())
    }

    // endregion

    // region LiveMaternalLinks

    @Test
    fun liveMaternalLinksRestrictsChildLinksToOwnerWithoutBlockingCaregiverDueDate() = runTest {
        val cleanup = SessionCleanupRegistry()
        val auth = FakeAuthRepository(cleanup)
        val profiles = FakeAccessChecker(clock = { now })
        val access = G3Access(auth, profiles, cleanup)
        val session = auth.signInDemo(CareRole.FAMILY_CAREGIVER).getOrThrow()
        val motherProfile = session.activeProfileId!!
        val target = G3Target(session.uid, motherProfile)
        var rawLinksSubscribed = false
        var dueDay = 20_900L

        val repo = LiveMaternalLinks(
            access = access,
            checker = profiles,
            remote = object : MaternalLinksRemote {
                override suspend fun isProfileOwner(profileId: String, accountId: String) = false
                override fun observeRawChildLinks(profileId: String): Flow<List<ProfileLink>?> {
                    rawLinksSubscribed = true
                    return flowOf(listOf(ProfileLink(childProfile, 20_400L)))
                }

                override suspend fun writeExistingLink(target: G3Target, link: ProfileLink) {
                    error("Caregiver must not write child links")
                }

                override suspend fun writeNewChildAndOwnerGrant(
                    target: G3Target,
                    operationId: UUID,
                    displayName: String,
                    birthDay: Long,
                    birthYear: Int,
                ) {
                    error("Caregiver must not create child links")
                }

                override fun observeDueDate(profileId: String): Flow<UiState<Long>> = flowOf(UiState.Success(dueDay))
                override suspend fun writeDueDate(target: G3Target, preview: DueDatePreview) {
                    dueDay = preview.proposed
                }
            },
        )

        profiles.upsertGrant(
            ProfileGrant(
                grantId = "PROFILE__${motherProfile}__${session.uid}",
                profileId = motherProfile,
                ownerAccountId = "mom-owner",
                granteeAccountId = session.uid,
                role = CareRole.FAMILY_CAREGIVER,
                purpose = "Family maternal care",
                scopes = mapOf(CareScope.MATERNAL_CHILD to setOf(CareAction.READ, CareAction.WRITE)),
                status = GrantStatus.ACTIVE,
                effectiveFromEpochMillis = now - 10_000L,
                revision = 1L,
                updatedAtEpochMillis = now - 10_000L,
            ),
        )

        val linksState = repo.links(target).first { it !is UiState.Loading }
        assertEquals(UiState.Empty, linksState)
        assertFalse(rawLinksSubscribed)
        assertTrue(repo.canEditDueDate(target))
        assertEquals(UiState.Success(20_900L), repo.dueDate(target).first { it !is UiState.Loading })
        assertTrue(repo.confirmDueDate(target, previewDueDate(20_900L, 20_905L)).isSuccess)
        assertEquals(20_905L, dueDay)
        assertTrue(repo.linkExisting(target, ProfileLink(childProfile, 20_400L)).exceptionOrNull() is ContractError.Forbidden)
        assertTrue(repo.createAndLink(target, UUID.randomUUID(), "Baby", 20_400L).exceptionOrNull() is ContractError.Forbidden)
    }

    @Test
    fun liveMaternalLinksShowsOwnerOnlyLinksAndExcludesNonOwnedProfilesFromChoices() = runTest {
        val cleanup = SessionCleanupRegistry()
        val auth = FakeAuthRepository(cleanup)
        val profiles = FakeAccessChecker(clock = { now })
        val access = G3Access(auth, profiles, cleanup)
        val session = auth.signInDemo(CareRole.OWNER).getOrThrow()
        val target = G3Target(session.uid, ownerProfile)
        val otherOwnersProfile = "shared-from-other"
        val readableChild = "child-readable"
        val unreadableChild = "child-unreadable"

        profiles.upsertGrant(
            ProfileGrant(
                grantId = "PROFILE__${readableChild}__${session.uid}",
                profileId = readableChild,
                ownerAccountId = session.uid,
                granteeAccountId = session.uid,
                role = CareRole.OWNER,
                purpose = "Own child",
                scopes = mapOf(CareScope.PROFILE_CORE to setOf(CareAction.READ, CareAction.WRITE)),
                status = GrantStatus.ACTIVE,
                effectiveFromEpochMillis = now - 10_000L,
                revision = 1L,
                updatedAtEpochMillis = now - 10_000L,
            ),
        )
        profiles.upsertGrant(
            ProfileGrant(
                grantId = "PROFILE__${otherOwnersProfile}__${session.uid}",
                profileId = otherOwnersProfile,
                ownerAccountId = "someone-else",
                granteeAccountId = session.uid,
                role = CareRole.FAMILY_CAREGIVER,
                purpose = "Shared",
                scopes = mapOf(CareScope.PROFILE_CORE to setOf(CareAction.READ, CareAction.WRITE)),
                status = GrantStatus.ACTIVE,
                effectiveFromEpochMillis = now - 10_000L,
                revision = 1L,
                updatedAtEpochMillis = now - 10_000L,
            ),
        )

        val repo = LiveMaternalLinks(
            access = access,
            checker = profiles,
            remote = object : MaternalLinksRemote {
                override suspend fun isProfileOwner(profileId: String, accountId: String) = true
                override fun observeRawChildLinks(profileId: String) = flowOf(
                    listOf(ProfileLink(readableChild, 20_400L), ProfileLink(unreadableChild, 20_401L)),
                )

                override suspend fun writeExistingLink(target: G3Target, link: ProfileLink) = Unit
                override suspend fun writeNewChildAndOwnerGrant(
                    target: G3Target,
                    operationId: UUID,
                    displayName: String,
                    birthDay: Long,
                    birthYear: Int,
                ) = Unit

                override fun observeDueDate(profileId: String): Flow<UiState<Long>> = flowOf(UiState.Empty)
                override suspend fun writeDueDate(target: G3Target, preview: DueDatePreview) = Unit
            },
        )

        val linksState = repo.links(target).first { it !is UiState.Loading } as UiState.Success
        assertEquals(listOf(readableChild), linksState.data.map { it.childProfileId })
        val owned = repo.ownedProfileIds(target)
        assertTrue(readableChild in owned)
        assertFalse(otherOwnersProfile in owned)
    }

    // endregion
}
