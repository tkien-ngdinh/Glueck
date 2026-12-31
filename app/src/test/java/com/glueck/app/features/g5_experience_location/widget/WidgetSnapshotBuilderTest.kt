package com.glueck.app.features.g5_experience_location.widget

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.auth.UserSession
import com.glueck.app.core.contracts.AccessChangedEvent
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.AccessDecision
import com.glueck.app.core.contracts.CallContextRef
import com.glueck.app.core.contracts.CallDecision
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.GrantStatus
import com.glueck.app.core.contracts.HealthHistoryDraft
import com.glueck.app.core.contracts.HealthHistoryEntry
import com.glueck.app.core.contracts.Profile
import com.glueck.app.core.contracts.ProfileGrant
import com.glueck.app.core.contracts.ProfileRepository
import com.glueck.app.core.contracts.ProfileUpdate
import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.features.g5_experience_location.model.FamilyHomeRepository
import com.glueck.app.features.g5_experience_location.model.FamilyHomeSnapshot
import com.glueck.app.features.g5_experience_location.model.FamilyQueueItem
import com.glueck.app.features.g5_experience_location.model.QueueCategory
import com.glueck.app.features.g5_experience_location.model.WidgetPreviewData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetSnapshotBuilderTest {

    private var now = 1_800_000_000_000L
    private val ownerSession = UserSession(
        uid = "u-owner",
        displayName = "Minh Anh",
        email = "owner@glueck.app",
        isSignedIn = true,
        activeProfileId = "p-owned",
        defaultRole = CareRole.OWNER,
    )

    private var grants: List<ProfileGrant> = listOf(
        ProfileGrant(
            grantId = "PROFILE__p-owned__u-owner",
            profileId = "p-owned",
            ownerAccountId = "u-owner",
            granteeAccountId = "u-owner",
            role = CareRole.OWNER,
            purpose = "owner",
            scopes = mapOf(
                CareScope.PROFILE_CORE to setOf(CareAction.READ, CareAction.WRITE),
                CareScope.MEDICATION to setOf(CareAction.READ),
            ),
            status = GrantStatus.ACTIVE,
            effectiveFromEpochMillis = 0L,
            revision = 1L,
            updatedAtEpochMillis = now,
        ),
        ProfileGrant(
            grantId = "PROFILE__p-shared__u-owner",
            profileId = "p-shared",
            ownerAccountId = "u-other",
            granteeAccountId = "u-owner",
            role = CareRole.FAMILY_CAREGIVER,
            purpose = "shared",
            scopes = mapOf(CareScope.PROFILE_CORE to setOf(CareAction.READ)),
            status = GrantStatus.ACTIVE,
            effectiveFromEpochMillis = 0L,
            revision = 1L,
            updatedAtEpochMillis = now,
        ),
    )

    private val accessChecker = object : AccessChecker {
        override suspend fun checkAccess(
            actorId: String,
            profileId: String,
            scope: CareScope,
            action: CareAction,
            engagementId: String?,
            serverNowEpochMillis: Long?,
        ): Result<AccessDecision> {
            val match = grants.firstOrNull {
                it.profileId == profileId &&
                    it.granteeAccountId == actorId &&
                    it.status == GrantStatus.ACTIVE &&
                    action in it.scopes[scope].orEmpty()
            }
            return if (match != null) {
                Result.success(AccessDecision(match.grantId, actorId, profileId, match.role, scope, action, now, 1L))
            } else {
                Result.failure(ContractError.Forbidden("No access"))
            }
        }

        override suspend fun listVisibleProfiles(
            actorId: String,
            requiredScope: CareScope?,
            serverNowEpochMillis: Long?,
        ): Result<List<ProfileGrant>> = Result.success(
            grants.filter { it.granteeAccountId == actorId && it.status == GrantStatus.ACTIVE },
        )

        override suspend fun canCall(callerAccountId: String, calleeAccountId: String, context: CallContextRef?, serverNowEpochMillis: Long?) =
            Result.failure<CallDecision>(ContractError.Forbidden())

        override suspend fun canReceiveCall(callerAccountId: String, calleeAccountId: String, context: CallContextRef?, serverNowEpochMillis: Long?) =
            Result.failure<CallDecision>(ContractError.Forbidden())

        override fun observeAccessChanged(actorId: String): Flow<AccessChangedEvent> = emptyFlow()
    }

    private val profileRepo = object : ProfileRepository {
        override suspend fun visibleProfiles(): Result<List<Profile>> = Result.success(
            listOf(
                Profile("p-owned", "hh-1", "Nguyễn Minh Anh", 1960, 1L, "u-owner", now),
                Profile("p-shared", "hh-2", "Người được chia sẻ", 1955, 1L, "u-other", now),
            ),
        )
        override suspend fun profile(profileId: String) = Result.failure<Profile>(ContractError.NotFound())
        override suspend fun updateProfile(profileId: String, baseRevision: Long, update: ProfileUpdate) =
            Result.failure<Profile>(ContractError.Forbidden())
        override suspend fun healthHistory(profileId: String) = Result.success(emptyList<HealthHistoryEntry>())
        override suspend fun saveHealthHistory(profileId: String, draft: HealthHistoryDraft, baseRevision: Long?) =
            Result.failure<HealthHistoryEntry>(ContractError.Forbidden())
        override suspend fun healthHistoryRevisions(profileId: String, entryId: String) =
            Result.success(emptyList<HealthHistoryEntry>())
    }

    private val homeRepo = object : FamilyHomeRepository {
        override suspend fun loadHomeSnapshot(
            actorId: String,
            profileId: String,
            pendingSyncCount: Int,
            conflictCount: Int,
        ): Result<FamilyHomeSnapshot> = Result.success(
            FamilyHomeSnapshot(
                profileId = profileId,
                profileName = "Nguyễn Minh Anh",
                queue = listOf(
                    FamilyQueueItem(
                        id = "med-1",
                        title = "Metformin 500mg",
                        subtitle = "1 viên sau ăn tối",
                        category = QueueCategory.MEDICATION,
                        urgent = false,
                        targetScreen = ScreenId.S04,
                        timeLabel = "19:00",
                    ),
                ),
                widget = WidgetPreviewData("Nguyễn Minh Anh", "Metformin 500mg", "19:00", 0, 0, 0),
            ),
        )
    }

    private fun builder() = WidgetSnapshotBuilder(
        accessChecker = accessChecker,
        profileRepository = profileRepo,
        homeRepository = homeRepo,
        clock = { now },
        isEnglishProvider = { false },
    )

    @Test
    fun eligibleProfilesExcludeSharedProfiles() = runTest {
        val eligible = builder().listEligibleOwnedProfiles("u-owner").getOrThrow()
        assertEquals(listOf("p-owned"), eligible.map { it.profileId })
    }

    @Test
    fun masksDrugNameByDefaultAndLocksOnSignOutOrSharedProfile() = runTest {
        val cfg = WidgetConfiguration(
            appWidgetId = 42,
            accountId = "u-owner",
            profileId = "p-owned",
            profileDisplayName = "Nguyễn Minh Anh",
            layoutStyle = WidgetLayoutStyle.WIDE,
            hideSensitiveDetails = true,
        )
        val hidden = builder().buildSnapshot(cfg, ownerSession)
        assertEquals(WidgetSnapshotState.READY, hidden.state)
        assertFalse(hidden.primaryHeadline.contains("Metformin"))
        assertEquals("19:00", hidden.nextTimeLabel)
        assertEquals(ScreenId.S04, hidden.targetScreen)

        val visible = builder().buildSnapshot(cfg.copy(hideSensitiveDetails = false), ownerSession)
        assertTrue(visible.primaryHeadline.contains("Metformin"))

        val lockedOut = builder().buildSnapshot(cfg, ownerSession.copy(isSignedIn = false, uid = ""))
        assertEquals(WidgetSnapshotState.LOCKED_SIGNED_OUT, lockedOut.state)
        assertNull(lockedOut.profileId)
        assertEquals("", lockedOut.profileLabel)

        val sharedRejected = builder().buildSnapshot(cfg.copy(profileId = "p-shared"), ownerSession)
        assertEquals(WidgetSnapshotState.LOCKED_NO_ACCESS, sharedRejected.state)
        assertNull(sharedRejected.profileId)

        val stale = builder().markStaleIfExpired(hidden, now + WidgetSnapshotBuilder.DEFAULT_STALE_AFTER_MS)
        assertTrue(stale.isStale)
        assertEquals(WidgetSnapshotState.STALE, stale.state)
    }

    @Test
    fun deepLinkVerifierRejectsWrongAccountAndFallsBackWhenScopeRevoked() = runTest {
        val sessionFlow = MutableStateFlow(ownerSession)
        val fakeAuth = object : AuthRepository {
            override val currentSession: StateFlow<UserSession> = sessionFlow
            override suspend fun signInDemo(role: CareRole) = Result.success(ownerSession)
            override suspend fun signOut(): Result<Unit> = Result.success(Unit)
            override suspend fun setActiveProfile(profileId: String): Result<Unit> = Result.success(Unit)
            override suspend fun setActiveProfileFor(uid: String, profileId: String): Result<Unit> = Result.success(Unit)
        }
        val verifier = WidgetDeepLinkVerifier(fakeAuth, accessChecker)

        val wrongAccount = verifier.verify(PendingWidgetOpen(42, ScreenId.S04, "p-owned", "someone-else"))
        assertNull(wrongAccount)

        val okRoute = verifier.verify(PendingWidgetOpen(42, ScreenId.S04, "p-owned", "u-owner"))
        assertEquals(ScreenId.S04, okRoute?.screenId)
        assertEquals("p-owned", okRoute?.routeArg)

        val deniedRoute = verifier.verify(PendingWidgetOpen(42, ScreenId.S12, "p-owned", "u-owner"))
        assertEquals(ScreenId.S13, deniedRoute?.screenId)

        val blockedSensitive = verifier.verify(PendingWidgetOpen(42, ScreenId.S16, "p-owned", "u-owner"))
        assertNull(blockedSensitive)
    }

    @Test
    fun coordinatorWipesOnLogoutAndStillPushesRefreshOnReLoginWithEmptyConfigs() = runTest {
        val sessionFlow = MutableStateFlow(ownerSession)
        val fakeAuth = object : AuthRepository {
            override val currentSession: StateFlow<UserSession> = sessionFlow
            override suspend fun signInDemo(role: CareRole) = Result.success(ownerSession)
            override suspend fun signOut(): Result<Unit> = Result.success(Unit)
            override suspend fun setActiveProfile(profileId: String): Result<Unit> = Result.success(Unit)
            override suspend fun setActiveProfileFor(uid: String, profileId: String): Result<Unit> = Result.success(Unit)
        }
        val store = InMemoryWidgetConfigStore()
        var pushCount = 0
        var cancelCount = 0
        val refresher = object : WidgetSurfaceRefresher {
            override suspend fun pushUpdateToAllWidgets() {
                pushCount++
            }
        }
        val scheduler = object : WidgetRefreshScheduler {
            override fun enqueueImmediate() = Unit
            override fun enqueuePeriodic() = Unit
            override fun cancelAll() {
                cancelCount++
            }
        }
        val coordinator = GlueckWidgetCoordinator(
            authRepository = fakeAuth,
            configStore = store,
            snapshotBuilder = builder(),
            surfaceRefresher = refresher,
            scheduler = scheduler,
            cleanupRegistry = SessionCleanupRegistry(),
        )
        store.saveConfiguration(
            WidgetConfiguration(
                appWidgetId = 99,
                accountId = "u-owner",
                profileId = "p-owned",
                profileDisplayName = "Nguyễn Minh Anh",
                layoutStyle = WidgetLayoutStyle.WIDE,
            ),
        )
        coordinator.wipeAllWidgetsOnLogout()
        assertEquals(1, cancelCount)
        assertEquals(1, pushCount)
        assertTrue(store.getAllConfigurations().isEmpty())

        // Re-login with empty configs must still push update so Glance transitions to NEEDS_CONFIG.
        sessionFlow.value = ownerSession
        coordinator.refreshAllWidgets()
        assertEquals(2, pushCount)
    }

    @Test
    fun resolveRenderedWidgetSnapshotRecoversFromLogoutLockToNeedsConfigAfterReLogin() {
        val snapBuilder = builder()
        val lockedSignedOut = snapBuilder.lockedSnapshot(
            appWidgetId = 7,
            layoutStyle = WidgetLayoutStyle.COMPACT,
            state = WidgetSnapshotState.LOCKED_SIGNED_OUT,
        )
        val signedOutRendered = resolveRenderedWidgetSnapshot(
            appWidgetId = 7,
            config = null,
            storedSnapshot = lockedSignedOut,
            sessionSignedIn = false,
            snapshotBuilder = snapBuilder,
        )
        assertEquals(WidgetSnapshotState.LOCKED_SIGNED_OUT, signedOutRendered.state)

        val reLoginAfterLogout = resolveRenderedWidgetSnapshot(
            appWidgetId = 7,
            config = null,
            storedSnapshot = lockedSignedOut,
            sessionSignedIn = true,
            snapshotBuilder = snapBuilder,
        )
        assertEquals(WidgetSnapshotState.NEEDS_CONFIG, reLoginAfterLogout.state)
        assertEquals(WidgetLayoutStyle.COMPACT, reLoginAfterLogout.layoutStyle)

        val cfg = WidgetConfiguration(
            appWidgetId = 7,
            accountId = "u-owner",
            profileId = "p-shared",
            profileDisplayName = "Shared",
            layoutStyle = WidgetLayoutStyle.WIDE,
        )
        val revokedSnapshot = snapBuilder.lockedSnapshot(
            appWidgetId = 7,
            layoutStyle = WidgetLayoutStyle.WIDE,
            state = WidgetSnapshotState.LOCKED_NO_ACCESS,
        )
        val revokedRecovered = resolveRenderedWidgetSnapshot(
            appWidgetId = 7,
            config = cfg,
            storedSnapshot = revokedSnapshot,
            sessionSignedIn = true,
            snapshotBuilder = snapBuilder,
        )
        assertEquals(WidgetSnapshotState.NEEDS_CONFIG, revokedRecovered.state)
    }
}
