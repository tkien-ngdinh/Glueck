package com.glueck.app.features.g2_medication.data

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import com.glueck.app.BuildConfig
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.MedicationProduct
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.contracts.TimelineItem
import com.glueck.app.core.contracts.TimelineQuery
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import dagger.hilt.android.EntryPointAccessors
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * #131 on the production graph against the Auth, Firestore and Storage emulators with the repository rules. Needs an
 * EMULATOR APK and `-e issue131 true`.
 */
class Issue131InstrumentedTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val entry by lazy { EntryPointAccessors.fromApplication(context.applicationContext, Issue74EntryPoint::class.java) }
    private val product = MedicationProduct("Thuốc mẫu 131", "5 mg", null, null)

    @Test
    fun everyFlowReachesTheTimelineAndItsPaperOpensUntilAccessEnds() = runBlocking<Unit> {
        assumeTrue("Use an EMULATOR APK and run with -e issue131 true",
            BuildConfig::class.java.getField("USE_FIREBASE_EMULATOR").getBoolean(null) &&
                InstrumentationRegistry.getArguments().getString("issue131") == "true")
        val (profile, household) = signInOwner()
        val writes = entry.pendingWrites()
        val store = entry.store()

        // C03: a bill goes to the household, a prescription to the profile.
        writes.submit(profile, G2WriteCommand.Import(ImportKind.RECEIPT, product, household, photo(Color.RED), false), "bill")
        val bill = timeline(household).single()
        assertEquals(SourceType.STOCK_RECEIPT to "bill", bill.event.source.sourceType to bill.event.source.sourceId)
        assertFalse(profile in bill.event.summary.orEmpty())
        writes.submit(profile, G2WriteCommand.Import(ImportKind.PRESCRIPTION, product, null, photo(Color.GREEN), false), "rx")
        assertEquals(1L, revisions(profile, SourceType.PRESCRIPTION)["rx"])

        // C04: recorded, corrected, recorded again.
        val tomorrow = System.currentTimeMillis() + DAY
        listOf("dose", "open").forEach { store.createIntake(profile, ScheduleInput(it, "rx", tomorrow, null, null)) }
        writes.submit(profile, G2WriteCommand.Intake("dose", 1L, snooze = false))
        assertEquals(mapOf("dose" to 2L), revisions(profile, SourceType.MEDICATION_INTAKE))
        writes.submit(profile, G2WriteCommand.Correction("dose", 2L, "Bấm nhầm"))
        assertTrue(revisions(profile, SourceType.MEDICATION_INTAKE).isEmpty())
        writes.submit(profile, G2WriteCommand.Intake("dose", 3L, snooze = false))
        assertEquals(mapOf("dose" to 4L), revisions(profile, SourceType.MEDICATION_INTAKE))

        // C17
        val review = requireNotNull(entry.repository().transition(profile, LATEST_TRANSITION))
        val decisions = review.lines.map { requireNotNull(it.decide(LineDraft(ChangeKind.KEEP), System.currentTimeMillis())) }
        writes.submit(profile, G2WriteCommand.Transition(review.id, review.sources.map { it.id }, decisions))
        assertEquals(setOf("rx", review.id), revisions(profile, SourceType.PRESCRIPTION).keys)

        // C21: an appointment shows once it is completed, and a merged duplicate leaves.
        val day = System.currentTimeMillis() - DAY
        writes.submit(profile, G2WriteCommand.Vaccination("Mũi mẫu", day, null, false, photo(Color.BLUE)), "vax")
        writes.submit(profile, G2WriteCommand.Vaccination("Mũi mẫu", day, null, false, null), "vax-copy")
        writes.submit(profile, G2WriteCommand.Vaccination("Mũi hẹn", tomorrow, null, true, null), "plan")
        assertEquals(setOf("vax", "vax-copy"), revisions(profile, SourceType.VACCINATION).keys)
        writes.submit(profile, G2WriteCommand.VaccinationReview("vax-copy", 1L, "vax", merge = true))
        writes.submit(profile, G2WriteCommand.VaccinationChange("plan", 1L, null, System.currentTimeMillis()))
        assertEquals(mapOf("vax" to 1L, "plan" to 2L), revisions(profile, SourceType.VACCINATION))

        // S05, S17 and S21 papers.
        val receipt = entry.evidence().receipts(household, profile).getValue("bill")
        println("issue131 receipt opened from ${receipt.scope}")
        val prescription = requireNotNull(store.prescriptions(profile).single().evidenceSource(profile))
        val certificate = store.vaccinations(profile).single { it.draft.id == "vax" }.certificate
        val vaccination = vaccinationEvidence(profile, "vax", requireNotNull(certificate))
        listOf(receipt to Color.RED, prescription to Color.GREEN, vaccination to Color.BLUE).forEach { (paper, color) ->
            assertEquals(color, entry.viewer().open(paper, 0).bitmap.getPixel(0, 0))
        }

        // Losing the grants closes the open paper and blocks the next one.
        val scope = CoroutineScope(Dispatchers.Main)
        try {
            val errors = mutableListOf<Throwable>()
            val open = withContext(Dispatchers.Main) { entry.viewer().session(scope) { errors += it } }
            delay(1_000L)
            withContext(Dispatchers.Main) { open.open(prescription) }
            withTimeout(15_000L) { while (open.preview.value == null) delay(50L) }
            revoke("PROFILE", profile)
            withTimeout(15_000L) { while (open.preview.value != null) delay(50L) }
            withContext(Dispatchers.Main) { open.open(prescription) }
            withTimeout(15_000L) { while (errors.isEmpty()) delay(50L) }
            assertNull(open.preview.value)
            assertTrue(errors.single().toString(), errors.single() is ContractError.Forbidden)
        } finally {
            scope.cancel()
            entry.auth().signOut().getOrThrow()
        }
    }

    private suspend fun timeline(target: String): List<TimelineItem> =
        entry.timelineAdapter().timeline(TimelineQuery(target)).getOrThrow().items

    private suspend fun revisions(target: String, type: SourceType): Map<String, Long> = timeline(target).map { it.event }
        .filter { it.source.sourceType == type }.associate { it.source.sourceId to it.sourceRevision }

    private fun photo(color: Int): PendingEvidence {
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        val bytes = ByteArrayOutputStream().apply { bitmap.compress(Bitmap.CompressFormat.PNG, 100, this) }.toByteArray()
        return PendingEvidence("synthetic.png", "image/png", bytes)
    }

    /** Ends a grant through the admin endpoint of the emulator, as another device would. */
    private suspend fun revoke(type: String, target: String) = withContext(Dispatchers.IO) {
        val uid = entry.auth().currentSession.value.uid
        val database = "projects/${entry.firestore().app.options.projectId}/databases/(default)"
        val write = JSONObject()
            .put("update", JSONObject().put("name", "$database/documents/profile_grants/${type}__${target}__$uid")
                .put("fields", JSONObject().put("status", JSONObject().put("stringValue", "REVOKED"))
                    .put("revision", JSONObject().put("integerValue", "2"))))
            .put("updateMask", JSONObject().put("fieldPaths", JSONArray(listOf("status", "revision"))))
        val connection = URL("http://${BuildConfig.FIREBASE_EMULATOR_HOST}:8080/v1/$database/documents:commit").openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.setRequestProperty("Authorization", "Bearer owner")
        connection.setRequestProperty("Content-Type", "application/json")
        connection.outputStream.use { it.write(JSONObject().put("writes", JSONArray(listOf(write))).toString().toByteArray()) }
        assertEquals(200, connection.responseCode)
    }

    private suspend fun signInOwner(): Pair<String, String> {
        val id = UUID.randomUUID().toString()
        val email = "g2-$id@example.invalid"
        val password = UUID.randomUUID().toString()
        val sdk = FirebaseAuth.getInstance()
        val db = entry.firestore()
        val user = requireNotNull(sdk.createUserWithEmailAndPassword(email, password).await().user)
        user.sendEmailVerification().await()
        val codes = withContext(Dispatchers.IO) {
            JSONObject(URL("http://${BuildConfig.FIREBASE_EMULATOR_HOST}:9099/emulator/v1/projects/${db.app.options.projectId}/oobCodes").readText())
                .getJSONArray("oobCodes")
        }
        sdk.applyActionCode((0 until codes.length()).map(codes::getJSONObject).last { it.getString("email") == email }.getString("oobCode")).await()
        sdk.signOut()
        entry.auth().signInWithEmail(email, password).getOrThrow()
        val profile = "g2-131-profile-$id"
        val household = "g2-131-household-$id"
        db.collection("profiles").document(profile).set(mapOf(
            "ownerAccountId" to user.uid, "householdId" to household, "displayName" to "Hồ sơ mẫu", "updatedAt" to FieldValue.serverTimestamp(),
        )).await()
        db.collection("households").document(household).set(mapOf(
            "ownerAccountId" to user.uid, "updatedAt" to FieldValue.serverTimestamp(),
        )).await()
        suspend fun grant(type: String, target: String, scopes: Map<String, List<String>>) {
            db.collection("profile_grants").document("${type}__${target}__${user.uid}").set(mapOf(
                "targetType" to type, "profileId" to target, "ownerAccountId" to user.uid, "granteeAccountId" to user.uid,
                "status" to "ACTIVE", "role" to "OWNER", "revision" to 1L, "effectiveFrom" to Timestamp(0, 0),
                "scopes" to scopes, "updatedAt" to FieldValue.serverTimestamp(),
            )).await()
        }
        grant("PROFILE", profile, mapOf(
            "PROFILE_CORE" to listOf("READ", "WRITE"), "MEDICATION" to listOf("READ", "WRITE", "CONFIRM_INTAKE"),
            "VACCINATION" to listOf("READ", "WRITE")))
        grant("HOUSEHOLD", household, mapOf("HOUSEHOLD_INVENTORY" to listOf("READ", "WRITE")))
        entry.auth().setActiveProfile(profile).getOrThrow()
        return profile to household
    }

    private companion object {
        const val DAY = 86_400_000L
    }
}
