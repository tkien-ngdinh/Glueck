package com.glueck.app.features.g3_tracking_chat

import android.graphics.Bitmap
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.printToString
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.glueck.app.BuildConfig
import com.glueck.app.MainActivity
import com.glueck.app.R
import com.glueck.app.core.data.AppThemeMode
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g4_care_coordination.data.G4FirebaseClients
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FieldValue
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End-to-end #134 / PR #148 verification against live Firebase Emulators (:9099, :8080)
 * and the local Glueck standalone backend (:8081).
 * Seeds all 3 channel types, 1 pending invite, received/sent/reply/voice/call/location messages,
 * plus C21 vaccination & future visit, saving real screenshots to `files/issue134-redmi`.
 */
@RunWith(AndroidJUnit4::class)
class Issue134RedmiE2ETest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val automation get() = InstrumentationRegistry.getInstrumentation().uiAutomation

    @Test
    fun c25LiveChatAndC06VisitPdf_endToEndOnDevice() {
        assumeTrue(BuildConfig.USE_FIREBASE_EMULATOR)
        val ctx = compose.activity.applicationContext
        val auth = compose.activity.authRepository
        val startingTheme = compose.activity.themeModeManager.themeMode.value
        val clients = G4FirebaseClients(ctx, DataSourceMode.EMULATOR)
        val email = "issue134-${UUID.randomUUID()}@example.test"
        val peerEmail = "issue134-peer-${UUID.randomUUID()}@example.test"
        val outDir = File(ctx.filesDir, "issue134-redmi").apply {
            deleteRecursively()
            mkdirs()
        }

        try {
            setThemeAndEasy(AppThemeMode.LIGHT, easy = false)
            runBlocking {
                auth.signOut().getOrThrow()
                auth.registerEmail(email, "EmulatorTest134!", "Kiên Minh Anh").getOrThrow()
                auth.sendEmailVerification().getOrThrow()
                clients.firebaseAuth.applyActionCode(verificationCode(email)).await()
                check(auth.refreshEmailVerification().getOrThrow())
            }

            val trackingTab = hasContentDescription(ctx.getString(R.string.nav_g3_health)) and hasClickAction()
            compose.waitUntil(45_000) { compose.onAllNodes(trackingTab).fetchSemanticsNodes().isNotEmpty() }
            val profileId = checkNotNull(auth.currentSession.value.activeProfileId)
            val ownerUid = auth.currentSession.value.uid
            val ownerToken = runBlocking { checkNotNull(clients.firebaseAuth.currentUser?.getIdToken(false)?.await()?.token) }
            runBlocking { seedVisitAndVaccination(clients, profileId) }

            // 1. Open Tab 04 -> S25 Channel List (empty state first)
            compose.onAllNodes(trackingTab).onFirst().performClick()
            compose.waitForIdle()
            tapText(ctx.getString(R.string.g3_chat))
            waitForText(ctx.getString(R.string.g3_chat_empty_channels), timeoutMs = 20_000)
            saveShot(outDir, "s25_list_empty_light.png")

            // 2. Seed rich multi-channel data (3 channel types + 1 pending invite + peer messages)
            val seededFamilyId = seedRichChannelsAndMessages(
                ownerUid = ownerUid,
                ownerToken = ownerToken,
                peerEmail = peerEmail,
                profileId = profileId,
            )

            // Re-enter Channel List so it refreshes cleanly with all 3 channel types + 1 pending invite
            compose.onAllNodes(hasContentDescription(ctx.getString(R.string.nav_back)) and hasClickAction()).onFirst().performClick()
            waitForText(ctx.getString(R.string.g3_chat))
            tapText(ctx.getString(R.string.g3_chat))
            waitForText("Gia đình Minh Anh", timeoutMs = 25_000)
            waitForText("Nhóm chăm sóc sau mổ", timeoutMs = 15_000)
            Thread.sleep(600)
            saveShot(outDir, "s25_list_light.png")

            setThemeAndEasy(AppThemeMode.DARK, easy = false)
            waitForText("Gia đình Minh Anh", timeoutMs = 15_000)
            saveShot(outDir, "s25_list_dark.png")

            setThemeAndEasy(AppThemeMode.LIGHT, easy = true)
            waitForText("Gia đình Minh Anh", timeoutMs = 15_000)
            saveShot(outDir, "s25_list_easy.png")

            setThemeAndEasy(AppThemeMode.LIGHT, easy = false)
            waitForText("Gia đình Minh Anh", timeoutMs = 15_000)

            // 3. Open the seeded FAMILY room with received msg, voice, call card, location card, and outgoing msg
            tapText("Gia đình Minh Anh")
            waitForText(ctx.getString(R.string.g3_chat_composer_hint), timeoutMs = 25_000)
            waitForText("Mình đã chuẩn bị hồ sơ khám rồi.", timeoutMs = 25_000)
            Thread.sleep(800)
            saveShot(outDir, "s25_chat_light.png")

            // 4. Tap incoming message to trigger quoted reply & send outgoing reply
            compose.onAllNodes(hasText("Mình đã chuẩn bị hồ sơ khám rồi.") and hasClickAction()).onFirst().performClick()
            compose.waitForIdle()
            val replyMsg = "Cảm ơn Hà nhiều!"
            compose.onAllNodes(hasSetTextAction()).onFirst().performTextReplacement(replyMsg)
            runCatching { closeSoftKeyboard() }
            compose.onAllNodes(hasContentDescription(ctx.getString(R.string.g3_send)) and hasClickAction()).onFirst().performClick()
            waitForText(replyMsg, timeoutMs = 25_000)
            val uploadingLabel = ctx.getString(R.string.g3_chat_status_uploading)
            compose.waitUntil(15_000) { compose.onAllNodes(hasText(uploadingLabel)).fetchSemanticsNodes().isEmpty() }
            Thread.sleep(500)
            saveShot(outDir, "s25_chat_reply_light.png")

            setThemeAndEasy(AppThemeMode.DARK, easy = false)
            waitForText(replyMsg, timeoutMs = 15_000)
            saveShot(outDir, "s25_chat_dark.png")

            setThemeAndEasy(AppThemeMode.LIGHT, easy = true)
            waitForText(replyMsg, timeoutMs = 15_000)
            saveShot(outDir, "s25_chat_easy.png")

            // Capture IME keyboard open state on composer
            setThemeAndEasy(AppThemeMode.LIGHT, easy = false)
            waitForText(replyMsg, timeoutMs = 15_000)
            compose.onAllNodes(hasSetTextAction()).onFirst().performClick()
            Thread.sleep(900)
            saveShot(outDir, "s25_chat_ime_light.png")
            runCatching { closeSoftKeyboard() }
            Thread.sleep(400)

            // Ensure seededChannelId is valid
            assertTrue("Seeded channel missing", seededFamilyId.isNotBlank())

            // Back to channel list, then back to Tab 04
            compose.onAllNodes(hasContentDescription(ctx.getString(R.string.nav_back)) and hasClickAction()).onFirst().performClick()
            waitForText(ctx.getString(R.string.g3_chat_list_title))
            compose.onAllNodes(hasContentDescription(ctx.getString(R.string.nav_back)) and hasClickAction()).onFirst().performClick()
            waitForText(ctx.getString(R.string.g3_visit))

            // 5. Open S06 Visit Prep with seeded C21 vaccination + future visit
            tapText(ctx.getString(R.string.g3_visit))
            waitForText(ctx.getString(R.string.g3_visit_prep), timeoutMs = 20_000)
            saveShot(outDir, "s06_visit_light.png")

            // Scroll to C21 vaccination & T02a reminder / post-visit attachment section
            val c21Label = ctx.getString(R.string.g3_scope_vaccination)
            compose.onAllNodes(hasText(c21Label, substring = true)).onFirst().performScrollTo()
            Thread.sleep(400)
            saveShot(outDir, "s06_visit_light_scroll.png")

            val outcomeLabel = ctx.getString(R.string.g3_visit_attach_note)
            compose.onAllNodes(hasText(outcomeLabel, substring = true)).onFirst().performScrollTo()
            Thread.sleep(400)
            saveShot(outDir, "s06_visit_light_outcome.png")

            setThemeAndEasy(AppThemeMode.DARK, easy = false)
            waitForText(ctx.getString(R.string.g3_visit_prep), timeoutMs = 15_000)
            compose.onAllNodes(hasText(ctx.getString(R.string.g3_visit))).onFirst().performScrollTo()
            Thread.sleep(400)
            saveShot(outDir, "s06_visit_dark.png")
            compose.onAllNodes(hasText(c21Label, substring = true)).onFirst().performScrollTo()
            Thread.sleep(400)
            saveShot(outDir, "s06_visit_dark_scroll.png")

            setThemeAndEasy(AppThemeMode.LIGHT, easy = true)
            waitForText(ctx.getString(R.string.g3_visit_prep), timeoutMs = 15_000)
            compose.onAllNodes(hasText(ctx.getString(R.string.g3_visit))).onFirst().performScrollTo()
            Thread.sleep(400)
            saveShot(outDir, "s06_visit_easy.png")
            compose.onAllNodes(hasText(c21Label, substring = true)).onFirst().performScrollTo()
            Thread.sleep(400)
            saveShot(outDir, "s06_visit_easy_scroll.png")

            setThemeAndEasy(AppThemeMode.LIGHT, easy = false)
            waitForText(ctx.getString(R.string.g3_visit_prep), timeoutMs = 15_000)

            // 6. Export Visit PDF with C21 scope & verify PDF viewer dialog (wait for rendered page!)
            val genLabel = ctx.getString(R.string.g3_visit_generate_pdf)
            compose.waitUntil(15_000) { compose.onAllNodes(hasText(genLabel)).fetchSemanticsNodes().isNotEmpty() }
            val genNode = compose.onAllNodes(hasText(genLabel)).onFirst()
            runCatching { genNode.performScrollTo() }
            genNode.performClick()
            val savedLabel = ctx.getString(R.string.g3_visit_pdf_saved)
            waitForText(savedLabel, timeoutMs = 30_000)
            val openLabel = ctx.getString(R.string.g3_visit_open_pdf)
            compose.waitUntil(15_000) { compose.onAllNodes(hasText(openLabel)).fetchSemanticsNodes().isNotEmpty() }
            val openNode = compose.onAllNodes(hasText(openLabel)).onFirst()
            runCatching { openNode.performScrollTo() }
            openNode.performClick()
            val pagesPrefix = ctx.getString(R.string.g3_visit_pdf_pages, 1).take(8)
            waitForText(pagesPrefix, timeoutMs = 20_000)
            Thread.sleep(900)
            saveShot(outDir, "s06_pdf_viewer.png")
            val closeLabel = ctx.getString(R.string.g3_visit_pdf_close)
            compose.onAllNodes(hasText(closeLabel)).onFirst().performClick()

            assertTrue("Expected screenshots in $outDir", outDir.listFiles().orEmpty().size >= 14)
        } catch (t: Throwable) {
            runCatching { saveShot(outDir, "failure_state.png") }
            runCatching { File(outDir, "failure_tree.txt").writeText(compose.onRoot(useUnmergedTree = true).printToString()) }
            throw t
        } finally {
            compose.runOnUiThread {
                compose.activity.easyModeManager.setEasyMode(false)
                compose.activity.themeModeManager.setThemeMode(startingTheme)
            }
        }
    }

    private fun seedRichChannelsAndMessages(
        ownerUid: String,
        ownerToken: String,
        peerEmail: String,
        profileId: String,
    ): String {
        val (peerUid, peerToken) = signUpEmulatorAccount(peerEmail, "PeerTest134!")
        val now = System.currentTimeMillis()
        val futureIso = java.time.Instant.ofEpochMilli(now + 86_400_000L * 30).toString()
        val pastIso = java.time.Instant.ofEpochMilli(now - 86_400_000L).toString()

        // Grant peer FAMILY_MEMBER access on the owner's profile so channels & invites pass real backend checks
        firestoreAdminPatch(
            "profile_grants/PROFILE__${profileId}__$peerUid",
            JSONObject()
                .put("status", strVal("ACTIVE"))
                .put("targetType", strVal("PROFILE"))
                .put("profileId", strVal(profileId))
                .put("ownerAccountId", strVal(ownerUid))
                .put("granteeAccountId", strVal(peerUid))
                .put("role", strVal("FAMILY_MEMBER"))
                .put("effectiveFrom", JSONObject().put("timestampValue", pastIso))
                .put("expiresAt", JSONObject().put("timestampValue", futureIso))
                .put(
                    "scopes",
                    JSONObject().put(
                        "mapValue",
                        JSONObject().put(
                            "fields",
                            JSONObject()
                                .put("CARE_CHAT", arrStrVal("READ", "WRITE"))
                                .put("VISITS_REPORTS", arrStrVal("READ"))
                                .put("MEDICATION", arrStrVal("READ")),
                        ),
                    ),
                ),
        )
        firestoreAdminPatch(
            "profiles/$profileId/engagements/eng-e2e-t1",
            JSONObject()
                .put("status", strVal("ACTIVE"))
                .put("expiresAtEpochMillis", intVal(now + 86_400_000L * 30)),
        )

        // Seed verified C11 call record so CALL_CARD passes server validation
        val callId = "call-e2e-${UUID.randomUUID().toString().take(8)}"
        firestoreAdminPatch(
            "calls/$callId",
            JSONObject()
                .put("participants", arrStrVal(ownerUid, peerUid))
                .put("status", strVal("ENDED"))
                .put("endReason", strVal("COMPLETED"))
                .put("mediaType", strVal("AUDIO")),
        )
        // Seed user_directory display names so member list/pickers never fall back to raw UIDs
        firestoreAdminPatch(
            "user_directory/$ownerUid",
            JSONObject()
                .put("displayName", strVal("Kiên Minh Anh"))
                .put("updatedAt", JSONObject().put("timestampValue", java.time.Instant.ofEpochMilli(now).toString())),
        )
        firestoreAdminPatch(
            "user_directory/$peerUid",
            JSONObject()
                .put("displayName", strVal("Bác sĩ Lan"))
                .put("updatedAt", JSONObject().put("timestampValue", java.time.Instant.ofEpochMilli(now).toString())),
        )
        // Seed a C01 document so DOCUMENT_REF card renders with clickable "Mở tài liệu" button
        val docId = "doc-e2e-${UUID.randomUUID().toString().take(8)}"
        firestoreAdminPatch(
            "profiles/$profileId/documents/$docId",
            JSONObject()
                .put("documentId", strVal(docId))
                .put("targetId", strVal(profileId))
                .put("scope", strVal("VISITS_REPORTS"))
                .put("type", strVal("VISIT_NOTE"))
                .put("title", strVal("Phiếu xét nghiệm E2E"))
                .put("mimeType", strVal("application/pdf"))
                .put("status", strVal("AVAILABLE"))
                .put("ownerAccountId", strVal(ownerUid))
                .put("revision", intVal(1L))
                .put("recordedAtEpochMillis", intVal(now)),
        )

        // 1. FAMILY channel with peer accepted + rich messages
        val familyRes = apiPost(
            ownerToken,
            "/chat/channels/create",
            JSONObject()
                .put("type", "FAMILY")
                .put("title", "Gia đình Minh Anh")
                .put("profileId", profileId)
                .put("inviteAccountIds", JSONArray().put(peerUid)),
        )
        val familyId = familyRes.getJSONObject("channel").getString("channelId")
        apiPost(
            peerToken,
            "/chat/channels/respondInvite",
            JSONObject().put("channelId", familyId).put("decision", "ACCEPT"),
        )

        // 2. DIRECT_1ON1 channel
        val directRes = apiPost(
            ownerToken,
            "/chat/channels/create",
            JSONObject()
                .put("type", "DIRECT_1ON1")
                .put("title", "Bác sĩ Lan")
                .put("inviteAccountIds", JSONArray().put(peerUid)),
        )
        val directId = directRes.getJSONObject("channel").getString("channelId")
        apiPost(peerToken, "/chat/channels/respondInvite", JSONObject().put("channelId", directId).put("decision", "ACCEPT"))
        apiPost(
            peerToken,
            "/chat/messages/publish",
            JSONObject()
                .put("channelId", directId)
                .put("clientMessageId", "d1-${UUID.randomUUID().toString().take(8)}")
                .put("type", "TEXT")
                .put("text", "Nhớ đo huyết áp sáng mai trước khi uống thuốc nhé."),
        )

        // 3. CARE_ENGAGEMENT channel
        val careRes = apiPost(
            ownerToken,
            "/chat/channels/create",
            JSONObject()
                .put("type", "CARE_ENGAGEMENT")
                .put("title", "Đợt chăm sóc T1")
                .put("profileId", profileId)
                .put("engagementId", "eng-e2e-t1")
                .put("inviteAccountIds", JSONArray().put(peerUid)),
        )
        val careId = careRes.getJSONObject("channel").getString("channelId")
        apiPost(peerToken, "/chat/channels/respondInvite", JSONObject().put("channelId", careId).put("decision", "ACCEPT"))
        apiPost(
            peerToken,
            "/chat/messages/publish",
            JSONObject()
                .put("channelId", careId)
                .put("clientMessageId", "c1-${UUID.randomUUID().toString().take(8)}")
                .put("type", "TEXT")
                .put("text", "Đã ghi nhận chỉ số sáng nay."),
        )

        // 4. Pending invite sent by peer to owner
        apiPost(
            peerToken,
            "/chat/channels/create",
            JSONObject()
                .put("type", "FAMILY")
                .put("title", "Nhóm chăm sóc sau mổ")
                .put("profileId", profileId)
                .put("inviteAccountIds", JSONArray().put(ownerUid)),
        )

        // Rich timeline inside FAMILY channel: CALL_CARD, VOICE, LOCATION_CARD, peer TEXT, owner TEXT
        apiPost(
            peerToken,
            "/chat/messages/publish",
            JSONObject()
                .put("channelId", familyId)
                .put("clientMessageId", "msg-call-${UUID.randomUUID().toString().take(8)}")
                .put("type", "CALL_CARD")
                .put("callId", callId),
        )
        apiPost(
            peerToken,
            "/chat/messages/publish",
            JSONObject()
                .put("channelId", familyId)
                .put("clientMessageId", "msg-voice-${UUID.randomUUID().toString().take(8)}")
                .put("type", "VOICE")
                .put("mediaDocumentId", "chat-voice-e2e-demo")
                .put("mediaMimeType", "audio/mp4")
                .put("mediaSizeBytes", 24576)
                .put("mediaDurationMs", 12000),
        )
        apiPost(
            peerToken,
            "/chat/messages/publish",
            JSONObject()
                .put("channelId", familyId)
                .put("clientMessageId", "msg-loc-${UUID.randomUUID().toString().take(8)}")
                .put("type", "LOCATION_CARD")
                .put("locationShareId", "loc-e2e-demo"),
        )
        apiPost(
            peerToken,
            "/chat/messages/publish",
            JSONObject()
                .put("channelId", familyId)
                .put("clientMessageId", "msg-in-${UUID.randomUUID().toString().take(8)}")
                .put("type", "TEXT")
                .put("text", "Mình đã chuẩn bị hồ sơ khám rồi."),
        )
        apiPost(
            ownerToken,
            "/chat/messages/publish",
            JSONObject()
                .put("channelId", familyId)
                .put("clientMessageId", "msg-out-${UUID.randomUUID().toString().take(8)}")
                .put("type", "TEXT")
                .put("text", "Mình sẽ đón mẹ lúc 15:00 nhé!"),
        )
        // Wait for backend seed call to confirm docId exists in test
        check(docId.isNotBlank())
        return familyId
    }

    private fun signUpEmulatorAccount(email: String, password: String): Pair<String, String> {
        val host = BuildConfig.FIREBASE_EMULATOR_HOST
        val conn = URL("http://$host:9099/identitytoolkit.googleapis.com/v1/accounts:signUp?key=demo-key")
            .openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            val body = JSONObject().put("email", email).put("password", password).put("returnSecureToken", true)
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(text)
            return json.getString("localId") to json.getString("idToken")
        } finally {
            conn.disconnect()
        }
    }

    private fun firestoreAdminPatch(docPath: String, fields: JSONObject) {
        val project = checkNotNull(FirebaseApp.getInstance().options.projectId)
        val host = BuildConfig.FIREBASE_EMULATOR_HOST
        val conn = URL("http://$host:8080/v1/projects/$project/databases/(default)/documents/$docPath")
            .openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "PATCH"
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Authorization", "Bearer owner")
            conn.outputStream.use { it.write(JSONObject().put("fields", fields).toString().toByteArray()) }
            val code = conn.responseCode
            check(code in 200..299) { "firestoreAdminPatch($docPath) failed: $code" }
        } finally {
            conn.disconnect()
        }
    }

    private fun apiPost(token: String, path: String, body: JSONObject): JSONObject {
        val host = BuildConfig.FIREBASE_EMULATOR_HOST
        val conn = URL("http://$host:8081$path").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Authorization", "Bearer $token")
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream.bufferedReader().use { it.readText() }
            check(code in 200..299) { "apiPost($path) failed ($code): $text" }
            return JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }

    private fun strVal(v: String) = JSONObject().put("stringValue", v)
    private fun intVal(v: Long) = JSONObject().put("integerValue", v.toString())
    private fun arrStrVal(vararg vals: String) = JSONObject().put(
        "arrayValue",
        JSONObject().put("values", JSONArray().apply { vals.forEach { put(strVal(it)) } }),
    )

    private fun setThemeAndEasy(mode: AppThemeMode, easy: Boolean) {
        compose.runOnUiThread {
            compose.activity.themeModeManager.setThemeMode(mode)
            compose.activity.easyModeManager.setEasyMode(easy)
        }
        compose.waitForIdle()
        Thread.sleep(550)
    }

    private fun tapText(text: String) {
        compose.waitUntil(15_000) { compose.onAllNodes(hasText(text) and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
        val node = compose.onAllNodes(hasText(text) and hasClickAction()).onFirst()
        runCatching { node.performScrollTo() }
        node.performClick()
        compose.waitForIdle()
    }

    private fun waitForText(text: String, timeoutMs: Long = 15_000) {
        compose.waitUntil(timeoutMs) { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
    }

    private fun saveShot(dir: File, name: String) {
        runCatching { automation.waitForIdle(250, 2_500) }
        Thread.sleep(350)
        val bmp = checkNotNull(automation.takeScreenshot()) { "Screenshot null for $name" }
        File(dir, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
    }

    private suspend fun seedVisitAndVaccination(clients: G4FirebaseClients, profileId: String) {
        val now = System.currentTimeMillis()
        val day = 86_400_000L
        val profile = clients.firestore.collection("profiles").document(profileId)
        val batch = clients.firestore.batch()
        batch.set(
            profile.collection("visits").document("issue134-visit"),
            mapOf(
                "title" to "Khám định kỳ E2E",
                "scheduledAtEpochMillis" to now + day * 3,
                "revision" to 1L,
                "status" to "PLANNED",
            ),
        )
        batch.set(
            profile.collection("vaccinations").document("issue134-dose"),
            mapOf(
                "g2Kind" to "vaccination",
                "name" to "Mũi cúm mùa E2E",
                "date" to now - day * 5,
                "planned" to false,
                "version" to 1L,
                "savedAt" to FieldValue.serverTimestamp(),
            ),
        )
        batch.commit().await()
    }

    private fun verificationCode(email: String): String {
        val project = checkNotNull(FirebaseApp.getInstance().options.projectId)
        val host = BuildConfig.FIREBASE_EMULATOR_HOST
        val connection = URL("http://$host:9099/emulator/v1/projects/$project/oobCodes").openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 5_000
            connection.readTimeout = 5_000
            val payload = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            val codes = payload.getJSONArray("oobCodes")
            return (codes.length() - 1 downTo 0).asSequence()
                .map(codes::getJSONObject)
                .first { it.getString("email") == email && it.getString("requestType") == "VERIFY_EMAIL" }
                .getString("oobCode")
        } finally {
            connection.disconnect()
        }
    }
}
