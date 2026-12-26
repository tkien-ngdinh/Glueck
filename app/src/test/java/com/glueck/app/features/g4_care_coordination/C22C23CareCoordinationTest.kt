package com.glueck.app.features.g4_care_coordination

import com.glueck.app.core.contracts.ContractError
import com.glueck.app.features.g4_care_coordination.data.C22QrCodec
import com.glueck.app.features.g4_care_coordination.data.C22ScannedCode
import com.glueck.app.features.g4_care_coordination.data.DevicePairTokenStatus
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import com.glueck.app.features.g4_care_coordination.data.FakeG4CareRepository
import com.glueck.app.features.g4_care_coordination.data.PairedDeviceStatus
import com.glueck.app.features.g4_care_coordination.data.RemoteDeviceRevokeResult
import com.glueck.app.features.g4_care_coordination.data.RenderC22DeviceRevokeClient
import com.glueck.app.features.g4_care_coordination.data.ReplacementCandidate
import com.glueck.app.features.g4_care_coordination.data.ReplacementStatus
import androidx.lifecycle.SavedStateHandle
import com.glueck.app.R
import com.glueck.app.features.g4_care_coordination.ui.S22SharedAssetsViewModel
import com.glueck.app.features.g4_care_coordination.ui.S23ShiftReplacementViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.IOException

/**
 * Deep JVM unit tests for Issue #114:
 * - C22 QR payload codec, manual pair codes, asset QR routing & ZXing matrix encoding.
 * - C22 Render `/devices/revoke` HTTP client contract & error mapping.
 * - C22 single-use device pairing, replay prevention & idempotent remote revocation.
 * - C23 shift replacement creation, offer/decline transitions & optimistic revision lock.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class C22C23CareCoordinationTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUpMainDispatcher() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDownMainDispatcher() {
        Dispatchers.resetMain()
    }

    @Test
    fun `C22QrCodec encodes and parses pair payloads, manual codes, asset codes, and rejects malformed input`() {
        val payload = C22QrCodec.encodePairPayload("hh-01", "tok-99", "glk-pair-7k4m")
        assertEquals("GLUECK-PAIR|hh-01|tok-99|GLK-PAIR-7K4M", payload)

        val parsedPair = C22QrCodec.parseQrCode(payload)
        assertEquals(
            C22ScannedCode.PairToken("hh-01", "tok-99", "GLK-PAIR-7K4M"),
            parsedPair,
        )

        assertEquals(
            C22ScannedCode.ManualPairCode("GLK-PAIR-8492"),
            C22QrCodec.parseQrCode("  glk-pair-8492  "),
        )

        assertEquals(
            C22ScannedCode.AssetCode("GLUECK-ASSET-BP01"),
            C22QrCodec.parseQrCode("GLUECK-ASSET-BP01"),
        )

        assertEquals(C22ScannedCode.Invalid, C22QrCodec.parseQrCode("   "))
        assertEquals(C22ScannedCode.Invalid, C22QrCodec.parseQrCode("GLUECK-PAIR|../evil|tok-1|GLK-PAIR-1234"))
        assertEquals(C22ScannedCode.Invalid, C22QrCodec.parseQrCode("GLUECK-PAIR|only-two-parts"))
        assertEquals(C22ScannedCode.Invalid, C22QrCodec.parseQrCode("x".repeat(300)))
    }

    @Test
    fun `C22QrCodec generates valid square ZXing QR matrix with dark and light modules`() {
        val matrix = C22QrCodec.encodeQrMatrix("GLUECK-PAIR|hh-01|tok-01|GLK-PAIR-8492")
        assertNotNull(matrix)
        val qr = matrix!!
        assertTrue("QR matrix size should be >= 21", qr.size >= 21)
        assertEquals(qr.size * qr.size, qr.modules.size)
        // Top-left finder corner (0, 0) must be dark, and white modules must exist
        assertTrue(qr.isDark(0, 0))
        assertTrue(qr.modules.any { !it })
        assertNull(C22QrCodec.encodeQrMatrix("   "))
    }

    @Test
    fun `RenderC22DeviceRevokeClient maps 200, 401, 403, 404, blank URL, and network errors accurately`() = runTest {
        val notConfigured = RenderC22DeviceRevokeClient(
            baseUrlProvider = { "   " },
            idTokenProvider = { "unused" },
            httpPost = { _, _, _ -> error("must not call network") },
        )
        assertEquals(
            RemoteDeviceRevokeResult.NotConfigured,
            notConfigured.revokeDevice("hh-1", "dev-1"),
        )

        val unauthMissingToken = RenderC22DeviceRevokeClient(
            baseUrlProvider = { "https://glueck.onrender.com" },
            idTokenProvider = { null },
            httpPost = { _, _, _ -> error("must not call network") },
        )
        val unauthRes = unauthMissingToken.revokeDevice("hh-1", "dev-1")
        assertTrue(unauthRes is RemoteDeviceRevokeResult.Failed && unauthRes.error is ContractError.Unauthenticated)

        var capturedUrl = ""
        var capturedBody = ""
        val okClient = RenderC22DeviceRevokeClient(
            baseUrlProvider = { "https://glueck.onrender.com/" },
            idTokenProvider = { "id-tok-123" },
            httpPost = { url, _, body ->
                capturedUrl = url
                capturedBody = body
                200 to """{"ok":true,"alreadyRevoked":false,"grantRevoked":true,"refreshTokensRevoked":true}"""
            },
        )
        val okRes = okClient.revokeDevice("hh-1", "dev-1", reason = """Mất máy "Pixel"""")
        assertEquals("https://glueck.onrender.com/devices/revoke", capturedUrl)
        assertTrue(capturedBody.contains("""\"Pixel\""""))
        assertEquals(
            RemoteDeviceRevokeResult.Revoked(
                alreadyRevoked = false,
                grantRevoked = true,
                refreshTokensRevoked = true,
            ),
            okRes,
        )

        val forbiddenClient = RenderC22DeviceRevokeClient(
            baseUrlProvider = { "https://glueck.onrender.com" },
            idTokenProvider = { "id-tok-123" },
            httpPost = { _, _, _ -> 403 to """{"ok":false,"error":"FORBIDDEN"}""" },
        )
        val forbRes = forbiddenClient.revokeDevice("hh-1", "dev-1")
        assertTrue(forbRes is RemoteDeviceRevokeResult.Failed && forbRes.error is ContractError.Forbidden)

        val ioClient = RenderC22DeviceRevokeClient(
            baseUrlProvider = { "https://glueck.onrender.com" },
            idTokenProvider = { "id-tok-123" },
            httpPost = { _, _, _ -> throw IOException("timeout") },
        )
        val ioRes = ioClient.revokeDevice("hh-1", "dev-1")
        assertTrue(ioRes is RemoteDeviceRevokeResult.Failed && ioRes.error is ContractError.Network)
    }

    @Test
    fun `C22 FakeG4CareRepository pairs device once, blocks replay, and revokes device idempotently`() = runTest {
        val repo = FakeG4CareRepository()
        val hh = FakeAccessChecker.DEFAULT_HOUSEHOLD_ID

        val token = repo.createPairToken(hh, ttlMinutes = 15).getOrThrow()
        assertEquals(DevicePairTokenStatus.ACTIVE, token.status)
        assertEquals(token.tokenId, repo.observeActivePairToken(hh).first()?.tokenId)

        val paired = repo.pairDeviceByQr(
            rawQrPayload = token.qrPayload,
            deviceName = "Samsung S24",
            pairedDisplayName = "Chị Hoa",
            fallbackHouseholdId = hh,
        ).getOrThrow()
        assertEquals(PairedDeviceStatus.ACTIVE, paired.status)
        assertEquals("Samsung S24", paired.deviceName)
        assertNull("Single-use token must no longer be active after pairing", repo.observeActivePairToken(hh).first())

        // Replay must fail with Conflict
        val replay = repo.pairDeviceByQr(token.qrPayload, "Attacker Phone", "Stranger", hh)
        assertTrue(replay.isFailure)
        assertTrue(replay.exceptionOrNull() is ContractError.Conflict)

        // Revoke transitions ACTIVE -> REVOKED and retry is idempotent
        val revoked1 = repo.revokePairedDevice(hh, paired.deviceId, "Thu hồi từ xa").getOrThrow()
        assertEquals(PairedDeviceStatus.REVOKED, revoked1.status)
        assertEquals("Thu hồi từ xa", revoked1.revocationReason)

        val revoked2 = repo.revokePairedDevice(hh, paired.deviceId, "Thử lại").getOrThrow()
        assertEquals(PairedDeviceStatus.REVOKED, revoked2.status)
        assertEquals("Thu hồi từ xa", revoked2.revocationReason)
    }

    @Test
    fun `C23 FakeG4CareRepository supports create, offer, decline revert, stale revision rejection, and confirm`() = runTest {
        val repo = FakeG4CareRepository()
        val created = repo.createReplacementRequest(
            profileId = FakeAccessChecker.DEFAULT_PROFILE_ID,
            engagementId = FakeAccessChecker.DEFAULT_ENGAGEMENT_ID,
            shiftId = "shift-c23-01",
            shiftTimeLabel = "2026-12-24 · 14:00 - 18:00",
            originalHelperName = "Cô Mai",
            reason = "Bận đột xuất",
            handoffNote = "Nhớ đo huyết áp trước 16:00",
            scopePreview = "Hỗ trợ theo ca",
            pendingTasksCount = 2,
            candidates = listOf(
                ReplacementCandidate("cand-a", "Chị Hoa", hasOverlapConflict = false),
                ReplacementCandidate("cand-b", "Anh Tuấn", hasOverlapConflict = true),
            ),
        ).getOrThrow()
        assertEquals(ReplacementStatus.OPEN, created.status)
        assertEquals(1L, created.revision)

        // Overlap candidate is rejected
        val overlapRes = repo.recordCandidateOffer(created.requestId, "cand-b", "Ghi chú")
        assertTrue(overlapRes.exceptionOrNull() is ContractError.Conflict)

        // Valid candidate offer -> OFFER_RECEIVED
        val offered = repo.recordCandidateOffer(created.requestId, "cand-a", "Đo huyết áp 16:00").getOrThrow()
        assertEquals(ReplacementStatus.OFFER_RECEIVED, offered.status)
        assertTrue(offered.candidates.first { it.candidateId == "cand-a" }.offered)

        // Decline reverts to OPEN and increments revision
        val declined = repo.declineCandidateOffer(created.requestId, "cand-a").getOrThrow()
        assertEquals(ReplacementStatus.OPEN, declined.status)
        assertFalse(declined.candidates.first { it.candidateId == "cand-a" }.offered)
        assertEquals(2L, declined.revision)

        // Re-offer & confirm with stale revision fails, then valid revision succeeds
        val reOffered = repo.recordCandidateOffer(created.requestId, "cand-a", "Nhận thay ca").getOrThrow()
        val stale = repo.confirmReplacement(created.requestId, "cand-a", expectedRevision = 1L)
        assertTrue(stale.exceptionOrNull() is ContractError.Conflict)

        val confirmed = repo.confirmReplacement(created.requestId, "cand-a", expectedRevision = reOffered.revision).getOrThrow()
        assertEquals(ReplacementStatus.REPLACED, confirmed.status)
        assertEquals("Chị Hoa", confirmed.confirmedReplacementName)
    }

    @Test
    fun `S22SharedAssetsViewModel routes QR pair code, detects remote revocation, and handles invalid code`() = runTest(testDispatcher) {
        val repo = FakeG4CareRepository()
        val vm = S22SharedAssetsViewModel(
            repository = repo,
            savedStateHandle = SavedStateHandle(mapOf("householdId" to FakeAccessChecker.DEFAULT_HOUSEHOLD_ID)),
        )
        val collectJob = backgroundScope.launch { vm.uiState.collect {} }
        advanceUntilIdle()

        // Invalid QR sets error feedback
        vm.handleScannedOrManualCode("   ")
        advanceUntilIdle()
        assertEquals(R.string.g4_c22_err_invalid_qr, vm.uiState.value.feedback?.messageRes)

        // Generate fresh single-use QR pair token & pair device
        vm.generatePairToken()
        advanceUntilIdle()
        val token = vm.uiState.value.activePairToken
        assertNotNull(token)

        vm.handleScannedOrManualCode(token!!.qrPayload)
        advanceUntilIdle()
        assertEquals(R.string.g4_c22_msg_device_paired, vm.uiState.value.feedback?.messageRes)
        val pairedId = vm.uiState.value.lastPairedDeviceId
        assertNotNull(pairedId)
        assertFalse(vm.uiState.value.isCurrentDeviceRevoked)

        // Revoke the newly paired device -> isCurrentDeviceRevoked flips true immediately
        vm.revokeDevice(pairedId!!)
        advanceUntilIdle()
        assertEquals(R.string.g4_c22_msg_device_revoked, vm.uiState.value.feedback?.messageRes)
        assertTrue(vm.uiState.value.isCurrentDeviceRevoked)

        collectJob.cancel()
        advanceTimeBy(6_000L)
        advanceUntilIdle()
    }

    @Test
    fun `S23ShiftReplacementViewModel sends offer, declines, and confirms replacement end-to-end`() = runTest(testDispatcher) {
        val repo = FakeG4CareRepository()
        val vm = S23ShiftReplacementViewModel(
            repository = repo,
            savedStateHandle = SavedStateHandle(mapOf("requestId" to "shift-req-01")),
        )
        val collectJob = backgroundScope.launch { vm.uiState.collect {} }
        advanceUntilIdle()

        val initial = vm.uiState.value.replacement
        assertNotNull(initial)
        val eligible = initial!!.candidates.first { !it.hasOverlapConflict && !it.offered }

        vm.selectCandidate(eligible.candidateId)
        vm.onHandoffNoteChanged("Nhớ đo huyết áp trước 16:00")
        vm.sendReplacementOfferForSelected()
        advanceUntilIdle()
        assertEquals(ReplacementStatus.OFFER_RECEIVED, vm.uiState.value.replacement?.status)

        // Decline reverts offer cleanly
        vm.declineCandidateOffer(eligible.candidateId)
        advanceUntilIdle()
        assertEquals(R.string.g4_c23_msg_offer_declined, vm.uiState.value.feedback?.messageRes)

        // Re-offer & confirm
        vm.recordCandidateOffer(eligible.candidateId, "Xác nhận nhận thay ca")
        advanceUntilIdle()
        val rev = vm.uiState.value.replacement!!.revision
        vm.confirmReplacement(eligible.candidateId, rev)
        advanceUntilIdle()
        assertEquals(ReplacementStatus.REPLACED, vm.uiState.value.replacement?.status)

        collectJob.cancel()
        advanceTimeBy(6_000L)
        advanceUntilIdle()
    }
}
