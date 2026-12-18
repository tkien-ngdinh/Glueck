package com.glueck.app.features.g4_care_coordination

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.PushEventPayload
import com.glueck.app.core.contracts.PushEventType
import com.glueck.app.core.contracts.PushGenericTitleKey
import com.glueck.app.core.contracts.PushRouteDirective
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.core.notification.PushPayloadSanitizer
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.data.FakePushEventRouter
import com.glueck.app.features.g4_care_coordination.data.FcmTokenManager
import com.glueck.app.features.g4_care_coordination.data.FcmTokenStore
import com.glueck.app.features.g4_care_coordination.data.RegisteredFcmToken
import com.glueck.app.features.g4_care_coordination.data.FcmTokenRegistrationPrefs
import com.glueck.app.features.g4_care_coordination.data.FcmTokenProvider
import com.glueck.app.features.g4_care_coordination.data.FirebasePushEventRouter
import com.glueck.app.features.g4_care_coordination.data.ServerTimeProvider
import com.glueck.app.features.g4_care_coordination.di.G4DiModule
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import javax.inject.Provider

/**
 * Unit tests for T02b [FakePushEventRouter] & [PushPayloadSanitizer].
 * Covers deep-link routing for C11, C18, C25, C02, T03, C02 permission re-verification,
 * sensitive-payload rejection, and fail-closed Hilt DI binding.
 */
class PushEventRouterTest {

    private var fakeNow = BASE_SERVER_NOW
    private lateinit var auth: FakeAuthRepository
    private lateinit var accessChecker: FakeAccessChecker
    private lateinit var router: FakePushEventRouter

    @Before
    fun setUp() {
        fakeNow = BASE_SERVER_NOW
        auth = FakeAuthRepository(SessionCleanupRegistry())
        accessChecker = FakeAccessChecker(clock = { fakeNow }, seedDefaults = true)
        router = FakePushEventRouter(auth, accessChecker) { fakeNow }
    }

    @Test
    fun `unauthenticated session is rejected with Unauthenticated`() = runTest {
        val payload = PushEventPayload(
            eventId = "evt-unauth-1",
            type = PushEventType.CHAT_MESSAGE_NEW,
            targetRouteId = "channel-family-01",
            genericTitleKey = PushGenericTitleKey.CHAT_MESSAGE,
            occurredAtEpochMillis = fakeNow,
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
        )

        val result = router.routeEvent(payload)
        assertTrue(result.exceptionOrNull() is ContractError.Unauthenticated)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `c11 incoming call routes to calls deep-link when CallPolicy is valid and emits event`() = runTest {
        auth.signInDemo(CareRole.FAMILY_CAREGIVER).getOrThrow()

        val observedDeferred = async(start = CoroutineStart.UNDISPATCHED) {
            router.routedEvents.first()
        }
        runCurrent()

        val rawData = mapOf(
            PushPayloadSanitizer.KEY_EVENT_ID to "evt-call-01",
            PushPayloadSanitizer.KEY_EVENT_TYPE to PushEventType.CALL_INCOMING.name,
            PushPayloadSanitizer.KEY_TARGET_ROUTE_ID to "call-01",
            PushPayloadSanitizer.KEY_GENERIC_TITLE_KEY to PushGenericTitleKey.CALL_INCOMING.wireValue,
            PushPayloadSanitizer.KEY_OCCURRED_AT to fakeNow.toString(),
            PushPayloadSanitizer.KEY_SENDER_ACCOUNT_ID to FakeAccessChecker.ACTOR_OWNER,
        )

        val result = router.routeRawData(rawData).getOrThrow()
        assertEquals("calls/call-01", result.deepLinkRoute)
        assertEquals(PushRouteDirective.NAVIGATE, result.directive)
        assertEquals(PushGenericTitleKey.CALL_INCOMING, result.genericTitleKey)
        assertTrue(result.isSimulated)
        assertEquals(result, observedDeferred.await())
    }

    @Test
    fun `c11 incoming call is denied when actor has no CallPolicy or policy expired`() = runTest {
        // VIEW_ONLY has no CallPolicy -> Forbidden
        auth.signInDemo(CareRole.VIEW_ONLY).getOrThrow()
        val viewOnlyResult = router.routeEvent(
            PushEventPayload(
                eventId = "evt-call-denied",
                type = PushEventType.CALL_INCOMING,
                targetRouteId = "call-02",
                genericTitleKey = PushGenericTitleKey.CALL_INCOMING,
                occurredAtEpochMillis = fakeNow,
                senderAccountId = FakeAccessChecker.ACTOR_OWNER,
            ),
        )
        assertTrue(viewOnlyResult.exceptionOrNull() is ContractError.Forbidden)

        // EXTERNAL_HELPER after 7-day engagement expiry -> Expired
        auth.signInDemo(CareRole.EXTERNAL_HELPER).getOrThrow()
        val expiredResult = router.routeEvent(
            payload = PushEventPayload(
                eventId = "evt-call-expired",
                type = PushEventType.CALL_INCOMING,
                targetRouteId = "call-03",
                genericTitleKey = PushGenericTitleKey.CALL_INCOMING,
                occurredAtEpochMillis = fakeNow,
                engagementId = FakeAccessChecker.DEFAULT_ENGAGEMENT_ID,
                senderAccountId = FakeAccessChecker.ACTOR_OWNER,
            ),
            serverNowEpochMillis = fakeNow + 8L * ONE_DAY_MILLIS,
        )
        assertTrue(expiredResult.exceptionOrNull() is ContractError.Expired)
    }

    @Test
    fun `c11 call revoked still dispatches DISCONNECT_CALL directive after policy revocation`() = runTest {
        auth.signInDemo(CareRole.FAMILY_CAREGIVER).getOrThrow()
        accessChecker.revokeCallPolicy(
            callerAccountId = FakeAccessChecker.ACTOR_OWNER,
            calleeAccountId = FakeAccessChecker.ACTOR_FAMILY_CAREGIVER,
        )

        val result = router.routeEvent(
            PushEventPayload(
                eventId = "evt-call-revoke-1",
                type = PushEventType.CALL_REVOKED,
                targetRouteId = "call-01",
                genericTitleKey = PushGenericTitleKey.CALL_REVOKED,
                occurredAtEpochMillis = fakeNow,
            ),
        ).getOrThrow()

        assertEquals("calls/call-01", result.deepLinkRoute)
        assertEquals(PushRouteDirective.DISCONNECT_CALL, result.directive)
    }

    @Test
    fun `c18 help request routes to help deep-link for authorized family and helper and denies unauthorized`() = runTest {
        auth.signInDemo(CareRole.FAMILY_CAREGIVER).getOrThrow()
        val familyResult = router.routeEvent(
            PushEventPayload(
                eventId = "evt-help-01",
                type = PushEventType.HELP_REQUEST_CREATED,
                targetRouteId = "help-01",
                genericTitleKey = PushGenericTitleKey.HELP_REQUEST,
                occurredAtEpochMillis = fakeNow,
                profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            ),
        ).getOrThrow()
        assertEquals("help/help-01", familyResult.deepLinkRoute)
        assertEquals(PushRouteDirective.NAVIGATE, familyResult.directive)

        // EXTERNAL_HELPER with active engagement has CARE_TASKS_HANDOFF READ -> allowed
        auth.signInDemo(CareRole.EXTERNAL_HELPER).getOrThrow()
        val helperResult = router.routeEvent(
            PushEventPayload(
                eventId = "evt-help-02",
                type = PushEventType.HELP_REQUEST_CLAIMED,
                targetRouteId = "help-01",
                genericTitleKey = PushGenericTitleKey.HELP_REQUEST,
                occurredAtEpochMillis = fakeNow,
                profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
                engagementId = FakeAccessChecker.DEFAULT_ENGAGEMENT_ID,
            ),
        ).getOrThrow()
        assertEquals("help/help-01", helperResult.deepLinkRoute)

        // VIEW_ONLY lacks PROFILE_CORE / CARE_TASKS_HANDOFF -> Forbidden
        auth.signInDemo(CareRole.VIEW_ONLY).getOrThrow()
        val deniedResult = router.routeEvent(
            PushEventPayload(
                eventId = "evt-help-03",
                type = PushEventType.HELP_REQUEST_UNCLAIMED,
                targetRouteId = "help-01",
                genericTitleKey = PushGenericTitleKey.HELP_REQUEST,
                occurredAtEpochMillis = fakeNow,
                profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            ),
        )
        assertTrue(deniedResult.exceptionOrNull() is ContractError.Forbidden)
    }

    @Test
    fun `c25 chat message routes to channels deep-link when actor has CARE_CHAT scope and denies VIEW_ONLY`() = runTest {
        auth.signInDemo(CareRole.FAMILY_CAREGIVER).getOrThrow()
        val allowed = router.routeEvent(
            PushEventPayload(
                eventId = "evt-chat-01",
                type = PushEventType.CHAT_MESSAGE_NEW,
                targetRouteId = "channel-family-01",
                genericTitleKey = PushGenericTitleKey.CHAT_MESSAGE,
                occurredAtEpochMillis = fakeNow,
                profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            ),
        ).getOrThrow()
        assertEquals("channels/channel-family-01", allowed.deepLinkRoute)
        assertEquals(PushRouteDirective.NAVIGATE, allowed.directive)

        auth.signInDemo(CareRole.VIEW_ONLY).getOrThrow()
        val denied = router.routeEvent(
            PushEventPayload(
                eventId = "evt-chat-02",
                type = PushEventType.CHAT_MESSAGE_NEW,
                targetRouteId = "channel-family-01",
                genericTitleKey = PushGenericTitleKey.CHAT_MESSAGE,
                occurredAtEpochMillis = fakeNow,
                profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            ),
        )
        assertTrue(denied.exceptionOrNull() is ContractError.Forbidden)
    }

    @Test
    fun `c02 access changed and t03 sync hint resolve expected routes and directives`() = runTest {
        auth.signInDemo(CareRole.OWNER).getOrThrow()

        val accessChanged = router.routeEvent(
            PushEventPayload(
                eventId = "evt-access-01",
                type = PushEventType.ACCESS_CHANGED,
                targetRouteId = FakeAccessChecker.DEFAULT_PROFILE_ID,
                genericTitleKey = PushGenericTitleKey.ACCESS_CHANGED,
                occurredAtEpochMillis = fakeNow,
            ),
        ).getOrThrow()
        assertEquals("access/${FakeAccessChecker.DEFAULT_PROFILE_ID}", accessChanged.deepLinkRoute)
        assertEquals(PushRouteDirective.REFRESH_ACCESS, accessChanged.directive)

        val syncHint = router.routeEvent(
            PushEventPayload(
                eventId = "evt-sync-01",
                type = PushEventType.SYNC_HINT,
                targetRouteId = "home",
                genericTitleKey = PushGenericTitleKey.SYNC_HINT,
                occurredAtEpochMillis = fakeNow,
            ),
        ).getOrThrow()
        assertEquals("home", syncHint.deepLinkRoute)
        assertEquals(PushRouteDirective.TRIGGER_SYNC, syncHint.directive)
    }

    @Test
    fun `sanitizer rejects payloads containing sensitive medical, GPS, or chat fields`() = runTest {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val baseCleanMap = mapOf(
            PushPayloadSanitizer.KEY_EVENT_ID to "evt-clean-1",
            PushPayloadSanitizer.KEY_EVENT_TYPE to PushEventType.CHAT_MESSAGE_NEW.name,
            PushPayloadSanitizer.KEY_TARGET_ROUTE_ID to "channel-family-01",
            PushPayloadSanitizer.KEY_GENERIC_TITLE_KEY to PushGenericTitleKey.CHAT_MESSAGE.wireValue,
            PushPayloadSanitizer.KEY_OCCURRED_AT to fakeNow.toString(),
            PushPayloadSanitizer.KEY_PROFILE_ID to FakeAccessChecker.DEFAULT_PROFILE_ID,
        )

        val dirtyVariants = listOf(
            baseCleanMap + ("medicationName" to "Metformin 500mg"),
            baseCleanMap + ("prescription" to "Uong 2 vien sau an"),
            baseCleanMap + ("latitude" to "10.7626") + ("longitude" to "106.6601"),
            baseCleanMap + ("messageBody" to "Me da uong thuoc chua"),
            baseCleanMap + (PushPayloadSanitizer.KEY_GENERIC_TITLE_KEY to "Tin nhan rieng tu me"),
            baseCleanMap + (PushPayloadSanitizer.KEY_TARGET_ROUTE_ID to "../private/notes"),
        )

        for (dirty in dirtyVariants) {
            val result = router.routeRawData(dirty)
            assertTrue(
                "Expected Forbidden for dirty payload keys=${dirty.keys}",
                result.exceptionOrNull() is ContractError.Forbidden,
            )
        }
    }

    @Test
    fun `di module provides fake in FAKE mode and FirebasePushEventRouter in EMULATOR and FIREBASE modes`() = runTest {
        val realRouter = FirebasePushEventRouter(auth, accessChecker, object : ServerTimeProvider { override suspend fun currentServerTimeMillis(uid: String): Long? = fakeNow })
        val failIfFakeUsed = Provider<FakePushEventRouter> {
            error("FakePushEventRouter must not be instantiated outside FAKE mode")
        }
        val failIfFirebaseUsed = Provider<FirebasePushEventRouter> {
            error("FirebasePushEventRouter must not be instantiated in FAKE mode")
        }

        assertSame(
            router,
            G4DiModule.providePushEventRouter(DataSourceMode.FAKE, Provider { router }, failIfFirebaseUsed),
        )
        for (mode in listOf(DataSourceMode.EMULATOR, DataSourceMode.FIREBASE)) {
            val resolved = G4DiModule.providePushEventRouter(mode, failIfFakeUsed, Provider { realRouter })
            assertSame(realRouter, resolved)
        }
    }

    @Test
    fun `firebase push router authorizes caregiver chat with isSimulated false and blocks out-of-scope or revoked`() = runTest {
        val realRouter = FirebasePushEventRouter(auth, accessChecker, object : ServerTimeProvider { override suspend fun currentServerTimeMillis(uid: String): Long? = fakeNow })

        auth.signInDemo(CareRole.FAMILY_CAREGIVER).getOrThrow()
        val allowed = realRouter.routeRawData(
            mapOf(
                PushPayloadSanitizer.KEY_EVENT_ID to "evt-real-chat-01",
                PushPayloadSanitizer.KEY_EVENT_TYPE to PushEventType.CHAT_MESSAGE_NEW.name,
                PushPayloadSanitizer.KEY_TARGET_ROUTE_ID to "channel-family-01",
                PushPayloadSanitizer.KEY_GENERIC_TITLE_KEY to PushGenericTitleKey.CHAT_MESSAGE.wireValue,
                PushPayloadSanitizer.KEY_OCCURRED_AT to fakeNow.toString(),
                PushPayloadSanitizer.KEY_PROFILE_ID to FakeAccessChecker.DEFAULT_PROFILE_ID,
            ),
        ).getOrThrow()
        assertEquals("channels/channel-family-01", allowed.deepLinkRoute)
        assertEquals(PushRouteDirective.NAVIGATE, allowed.directive)
        assertFalse(allowed.isSimulated)

        // Out-of-scope VIEW_ONLY account must be denied
        auth.signInDemo(CareRole.VIEW_ONLY).getOrThrow()
        val denied = realRouter.routeRawData(
            mapOf(
                PushPayloadSanitizer.KEY_EVENT_ID to "evt-real-chat-02",
                PushPayloadSanitizer.KEY_EVENT_TYPE to PushEventType.CHAT_MESSAGE_NEW.name,
                PushPayloadSanitizer.KEY_TARGET_ROUTE_ID to "channel-family-01",
                PushPayloadSanitizer.KEY_GENERIC_TITLE_KEY to PushGenericTitleKey.CHAT_MESSAGE.wireValue,
                PushPayloadSanitizer.KEY_OCCURRED_AT to fakeNow.toString(),
                PushPayloadSanitizer.KEY_PROFILE_ID to FakeAccessChecker.DEFAULT_PROFILE_ID,
            ),
        )
        assertTrue(denied.exceptionOrNull() is ContractError.Forbidden)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `fcm token manager auto-registers on sign-in, survives process restart via prefs, and revokes local token on sign-out`() = runTest {
        val cleanup = SessionCleanupRegistry()
        val sessionAuth = FakeAuthRepository(cleanup)
        val stored = linkedMapOf<String, String>()
        var failRemoteDelete = false
        var localDeleteCount = 0
        var persisted: RegisteredFcmToken? = null

        val memoryStore = object : FcmTokenStore {
            override suspend fun saveToken(uid: String, tokenId: String, token: String) {
                stored["$uid/$tokenId"] = token
            }
            override suspend fun deleteToken(uid: String, tokenId: String) {
                if (failRemoteDelete) error("PERMISSION_DENIED after external sign-out")
                stored.remove("$uid/$tokenId")
            }
        }
        val rawToken = "valid_android_fcm_token_0123456789"
        val tokenProvider = object : FcmTokenProvider {
            override suspend fun fetchToken(): String = rawToken
            override suspend fun deleteLocalToken() {
                localDeleteCount += 1
            }
        }
        val memoryPrefs = object : FcmTokenRegistrationPrefs {
            override fun read(): RegisteredFcmToken? = persisted
            override fun write(record: RegisteredFcmToken) {
                persisted = record
            }
            override fun clear() {
                persisted = null
            }
        }

        val manager = FcmTokenManager(
            authRepository = sessionAuth,
            dataSourceMode = DataSourceMode.EMULATOR,
            tokenStore = memoryStore,
            tokenProvider = tokenProvider,
            prefs = memoryPrefs,
            cleanupRegistry = cleanup,
        )
        manager.start(backgroundScope)
        runCurrent()

        // Unauthenticated manual registration rejected
        assertTrue(manager.registerToken(rawToken).exceptionOrNull() is ContractError.Unauthenticated)

        // Sign-in automatically fetches and registers token via session observer (Blocking #1)
        sessionAuth.signInDemo(CareRole.OWNER).getOrThrow()
        runCurrent()
        val ownerUid = sessionAuth.currentSession.value.uid
        val expectedHash = FcmTokenManager.hashTokenId(rawToken)
        assertEquals(rawToken, stored["$ownerUid/$expectedHash"])
        assertEquals(RegisteredFcmToken(ownerUid, expectedHash), persisted)

        // Short/invalid token rejected
        assertTrue(manager.registerToken("short").exceptionOrNull() is ContractError.Forbidden)

        // Simulate process restart: new manager reading same prefs still revokes previous token
        // even when Firestore remote delete fails after external auth loss (Should fix #8).
        failRemoteDelete = true
        val restartedManager = FcmTokenManager(
            authRepository = sessionAuth,
            dataSourceMode = DataSourceMode.EMULATOR,
            tokenStore = memoryStore,
            tokenProvider = tokenProvider,
            prefs = memoryPrefs,
            cleanupRegistry = cleanup,
        )
        sessionAuth.signOut()
        assertEquals(1, localDeleteCount)
        assertEquals(null, persisted)
        assertTrue(restartedManager.unregisterCurrentToken().isSuccess)
    }

    @Test
    fun `push router rejects payload whose server-stamped recipientAccountId does not match signed-in user`() = runTest {
        auth.signInDemo(CareRole.FAMILY_CAREGIVER).getOrThrow()
        val rawForAnotherUser = mapOf(
            PushPayloadSanitizer.KEY_EVENT_ID to "evt-wrong-recipient-1",
            PushPayloadSanitizer.KEY_EVENT_TYPE to PushEventType.CHAT_MESSAGE_NEW.name,
            PushPayloadSanitizer.KEY_TARGET_ROUTE_ID to "channel-family-01",
            PushPayloadSanitizer.KEY_GENERIC_TITLE_KEY to PushGenericTitleKey.CHAT_MESSAGE.wireValue,
            PushPayloadSanitizer.KEY_OCCURRED_AT to fakeNow.toString(),
            PushPayloadSanitizer.KEY_PROFILE_ID to FakeAccessChecker.DEFAULT_PROFILE_ID,
            PushPayloadSanitizer.KEY_RECIPIENT_ACCOUNT_ID to FakeAccessChecker.ACTOR_OWNER,
        )
        val denied = router.routeRawData(rawForAnotherUser)
        assertTrue(denied.exceptionOrNull() is ContractError.Forbidden)

        // Matching recipientAccountId succeeds
        val rawForCurrentUser = rawForAnotherUser + (
            PushPayloadSanitizer.KEY_RECIPIENT_ACCOUNT_ID to auth.currentSession.value.uid
        )
        val allowed = router.routeRawData(rawForCurrentUser).getOrThrow()
        assertEquals("channels/channel-family-01", allowed.deepLinkRoute)
    }

    @Test
    fun `c11 call missed routes when CallPolicy is valid and is denied after policy revocation`() = runTest {
        auth.signInDemo(CareRole.FAMILY_CAREGIVER).getOrThrow()

        val missedPayload = PushEventPayload(
            eventId = "evt-call-missed-01",
            type = PushEventType.CALL_MISSED,
            targetRouteId = "call-01",
            genericTitleKey = PushGenericTitleKey.CALL_MISSED,
            occurredAtEpochMillis = fakeNow,
            senderAccountId = FakeAccessChecker.ACTOR_OWNER,
        )

        // Active CallPolicy -> allowed to open call record
        val allowed = router.routeEvent(missedPayload).getOrThrow()
        assertEquals("calls/call-01", allowed.deepLinkRoute)
        assertEquals(PushRouteDirective.NAVIGATE, allowed.directive)

        // Simulate CallPolicy revoked AFTER push was sent -> opening push must be denied
        accessChecker.revokeCallPolicy(
            callerAccountId = FakeAccessChecker.ACTOR_OWNER,
            calleeAccountId = FakeAccessChecker.ACTOR_FAMILY_CAREGIVER,
        )
        val revokedResult = router.routeEvent(missedPayload)
        assertTrue(revokedResult.exceptionOrNull() is ContractError.Forbidden)
    }

    @Test
    fun `sanitizer rejects payloads missing required context fields for eventType`() = runTest {
        val missingFieldPayloads = listOf(
            // CALL_INCOMING missing senderAccountId
            mapOf(
                PushPayloadSanitizer.KEY_EVENT_ID to "evt-missing-1",
                PushPayloadSanitizer.KEY_EVENT_TYPE to PushEventType.CALL_INCOMING.name,
                PushPayloadSanitizer.KEY_TARGET_ROUTE_ID to "call-01",
                PushPayloadSanitizer.KEY_GENERIC_TITLE_KEY to PushGenericTitleKey.CALL_INCOMING.wireValue,
                PushPayloadSanitizer.KEY_OCCURRED_AT to fakeNow.toString(),
            ),
            // CALL_MISSED missing senderAccountId
            mapOf(
                PushPayloadSanitizer.KEY_EVENT_ID to "evt-missing-2",
                PushPayloadSanitizer.KEY_EVENT_TYPE to PushEventType.CALL_MISSED.name,
                PushPayloadSanitizer.KEY_TARGET_ROUTE_ID to "call-01",
                PushPayloadSanitizer.KEY_GENERIC_TITLE_KEY to PushGenericTitleKey.CALL_MISSED.wireValue,
                PushPayloadSanitizer.KEY_OCCURRED_AT to fakeNow.toString(),
            ),
            // HELP_REQUEST_CREATED missing profileId
            mapOf(
                PushPayloadSanitizer.KEY_EVENT_ID to "evt-missing-3",
                PushPayloadSanitizer.KEY_EVENT_TYPE to PushEventType.HELP_REQUEST_CREATED.name,
                PushPayloadSanitizer.KEY_TARGET_ROUTE_ID to "help-01",
                PushPayloadSanitizer.KEY_GENERIC_TITLE_KEY to PushGenericTitleKey.HELP_REQUEST.wireValue,
                PushPayloadSanitizer.KEY_OCCURRED_AT to fakeNow.toString(),
            ),
            // CHAT_MESSAGE_NEW missing profileId
            mapOf(
                PushPayloadSanitizer.KEY_EVENT_ID to "evt-missing-4",
                PushPayloadSanitizer.KEY_EVENT_TYPE to PushEventType.CHAT_MESSAGE_NEW.name,
                PushPayloadSanitizer.KEY_TARGET_ROUTE_ID to "channel-family-01",
                PushPayloadSanitizer.KEY_GENERIC_TITLE_KEY to PushGenericTitleKey.CHAT_MESSAGE.wireValue,
                PushPayloadSanitizer.KEY_OCCURRED_AT to fakeNow.toString(),
            ),
        )

        for (raw in missingFieldPayloads) {
            val parseResult = router.parseAndValidateRawData(raw)
            assertTrue(
                "Expected Forbidden for missing required field in ${raw[PushPayloadSanitizer.KEY_EVENT_TYPE]}",
                parseResult.exceptionOrNull() is ContractError.Forbidden,
            )
        }
    }

    @Test
    fun `firebase push router fails closed with Retryable when server time is unavailable`() = runTest {
        val unavailableClock = object : ServerTimeProvider {
            override suspend fun currentServerTimeMillis(uid: String): Long? = null
        }
        val realRouter = FirebasePushEventRouter(auth, accessChecker, unavailableClock)
        auth.signInDemo(CareRole.FAMILY_CAREGIVER).getOrThrow()

        val result = realRouter.routeRawData(
            mapOf(
                PushPayloadSanitizer.KEY_EVENT_ID to "evt-null-clock-01",
                PushPayloadSanitizer.KEY_EVENT_TYPE to PushEventType.CHAT_MESSAGE_NEW.name,
                PushPayloadSanitizer.KEY_TARGET_ROUTE_ID to "channel-family-01",
                PushPayloadSanitizer.KEY_GENERIC_TITLE_KEY to PushGenericTitleKey.CHAT_MESSAGE.wireValue,
                PushPayloadSanitizer.KEY_OCCURRED_AT to fakeNow.toString(),
                PushPayloadSanitizer.KEY_PROFILE_ID to FakeAccessChecker.DEFAULT_PROFILE_ID,
            ),
        )
        assertTrue(result.exceptionOrNull() is ContractError.Retryable)
    }

    companion object {
        private const val BASE_SERVER_NOW = 1_765_000_000_000L
        private const val ONE_DAY_MILLIS = 86_400_000L
    }
}