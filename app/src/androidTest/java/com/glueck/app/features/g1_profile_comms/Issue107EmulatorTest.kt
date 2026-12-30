package com.glueck.app.features.g1_profile_comms

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.glueck.app.BuildConfig
import com.glueck.app.MainActivity
import com.glueck.app.R
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.contracts.TimelineEvent
import com.glueck.app.core.contracts.TimelineQuery
import com.glueck.app.core.contracts.TimelineWithdrawal
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g1_profile_comms.data.FirebaseProfileDocumentRemote
import com.glueck.app.features.g1_profile_comms.data.FirestoreProfileDocumentRepository
import com.glueck.app.features.g1_profile_comms.data.FirestoreTimelineAdapter
import com.glueck.app.features.g4_care_coordination.data.FirebaseAccessGrantRemoteSource
import com.glueck.app.features.g4_care_coordination.data.FirebaseAuthenticatedSessionProvider
import com.glueck.app.features.g4_care_coordination.data.FirestoreAccessChecker
import com.glueck.app.features.g4_care_coordination.data.FirestoreServerTimeProvider
import com.glueck.app.features.g4_care_coordination.data.G4FirebaseClients
import com.google.firebase.FirebaseApp
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/** Runs against the Firebase Local Emulator Suite only. */
class Issue107EmulatorTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun emailActionsBootstrapHomeAndFirestoreTimeline() {
        assumeTrue(BuildConfig.USE_FIREBASE_EMULATOR)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val auth = compose.activity.authRepository
        val clients = G4FirebaseClients(context, DataSourceMode.EMULATOR)
        val sdk = clients.firebaseAuth
        val projectId = checkNotNull(FirebaseApp.getInstance().options.projectId)
        val serverTime = FirestoreServerTimeProvider(clients)
        val access = FirestoreAccessChecker(
            FirebaseAccessGrantRemoteSource(clients), serverTime, FirebaseAuthenticatedSessionProvider(clients),
        )
        val profiles = FirestoreProfileDocumentRepository(
            auth, access, { _, _, _, _ -> false }, FirebaseProfileDocumentRemote(clients), serverTime, SessionCleanupRegistry(), Dispatchers.IO,
        )
        val timeline = FirestoreTimelineAdapter(auth, access, profiles, clients)
        val email = "issue107-${UUID.randomUUID()}@example.test"
        val password = "EmulatorTest107!"
        val newPassword = "EmulatorTest107New!"

        runBlocking {
            auth.signOut().getOrThrow()
            val session = auth.registerEmail(email, password, "Issue 107 QA").getOrThrow()
            assertTrue(session.needsEmailVerification)
            auth.sendEmailVerification().getOrThrow()
            sdk.applyActionCode(actionCode(projectId, email, "VERIFY_EMAIL")).await()
            assertTrue(auth.refreshEmailVerification().getOrThrow())
        }
        compose.waitUntil(30_000) {
            val home = context.getString(R.string.nav_g5_home)
            compose.onAllNodes(hasContentDescription(home) and isSelected()).fetchSemanticsNodes().isNotEmpty()
        }

        runBlocking {
            val primary = profiles.ensurePrimaryProfile("Different draft").getOrThrow()
            assertEquals(primary.profileId, auth.currentSession.value.activeProfileId)
            assertEquals(primary.profileId, profiles.visibleProfiles().getOrThrow().single().profileId)
            assertEquals("Issue 107 QA", primary.displayName)

            val source = SourceRef(SourceType.HEALTH_LOG, "fixture")
            val event = TimelineEvent(primary.profileId, CareScope.HEALTH_TRACKING, source, 1, 100)
            val first = timeline.publish(event).getOrThrow()
            assertEquals(first, timeline.publish(event).getOrThrow())
            assertEquals(listOf(first), timeline.timeline(TimelineQuery(primary.profileId)).getOrThrow().items)
            assertTrue(timeline.publish(event.copy(summary = "Revision conflict")).exceptionOrNull() is ContractError.Conflict)
            val withdrawal = TimelineWithdrawal(primary.profileId, event.scope, source, 2)
            timeline.withdraw(withdrawal).getOrThrow()
            timeline.withdraw(withdrawal).getOrThrow()
            assertTrue(timeline.timeline(TimelineQuery(primary.profileId)).getOrThrow().items.isEmpty())
            assertTrue(timeline.publish(event).exceptionOrNull() is ContractError.Conflict)
            timeline.publish(event.copy(sourceRevision = 3)).getOrThrow()

            auth.signOut().getOrThrow()
            auth.sendPasswordReset(email).getOrThrow()
            sdk.confirmPasswordReset(actionCode(projectId, email, "PASSWORD_RESET"), newPassword).await()
            assertTrue(auth.signInWithEmail(email, password).isFailure)
            assertTrue(auth.signInWithEmail(email, newPassword).isSuccess)
            assertEquals(primary.profileId, profiles.ensurePrimaryProfile("Issue 107 QA").getOrThrow().profileId)
        }
    }

    private fun actionCode(projectId: String, email: String, type: String): String {
        val host = BuildConfig.FIREBASE_EMULATOR_HOST
        val url = URL("http://$host:9099/emulator/v1/projects/$projectId/oobCodes")
        val connection = url.openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 5_000
            connection.readTimeout = 5_000
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val codes = JSONObject(body).getJSONArray("oobCodes")
            return (codes.length() - 1 downTo 0).asSequence()
                .map(codes::getJSONObject)
                .first { it.getString("email") == email && it.getString("requestType") == type }
                .getString("oobCode")
        } finally {
            connection.disconnect()
        }
    }
}
