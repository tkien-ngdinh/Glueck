package com.glueck.app

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.data.AppLanguagePreference
import com.glueck.app.core.navigation.AppRoute
import com.glueck.app.features.g1_profile_comms.data.FakeG1DataSource
import com.glueck.app.features.g2_medication.data.FakeG2DataSource
import com.glueck.app.features.g3_tracking_chat.data.FakeG3DataSource
import com.glueck.app.features.g4_care_coordination.data.FakeG4DataSource
import com.glueck.app.features.g5_experience_location.data.FakeG5DataSource
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlueckSkeletonTest {

    @Test
    fun topLevelRoutes_coverAllFivePackagesUniquely() {
        val routes = AppRoute.topLevelRoutes
        assertEquals(5, routes.size)
        assertEquals(5, routes.map { it.route }.toSet().size)
    }

    @Test
    fun fakeAuthRepository_supportsDemoSignInAndProfileSwitch() = runTest {
        val repo = FakeAuthRepository(SessionCleanupRegistry())
        assertFalse(repo.currentSession.value.isSignedIn)

        repo.signInDemo(CareRole.FAMILY_CAREGIVER)
        assertTrue(repo.currentSession.value.isSignedIn)
        assertEquals(CareRole.FAMILY_CAREGIVER, repo.currentSession.value.defaultRole)

        repo.setActiveProfile("profile-child-01")
        assertEquals("profile-child-01", repo.currentSession.value.activeProfileId)

        repo.signOut()
        assertFalse(repo.currentSession.value.isSignedIn)
    }

    @Test
    fun languagePreference_defaultsUnsupportedTagsToVietnamese() {
        assertEquals(AppLanguagePreference.SYSTEM, AppLanguagePreference.fromLanguageTag(null))
        assertEquals(AppLanguagePreference.VIETNAMESE, AppLanguagePreference.fromLanguageTag("vi-VN"))
        assertEquals(AppLanguagePreference.ENGLISH, AppLanguagePreference.fromLanguageTag("en-US"))
        assertEquals(AppLanguagePreference.VIETNAMESE, AppLanguagePreference.fromLanguageTag("ja-JP"))
    }

    @Test
    fun featureFakeDataSources_initializeWithoutAndroidContext() {
        assertEquals(2, FakeG1DataSource().sampleProfileCount())
        assertEquals(3, FakeG2DataSource().sampleMedicationCount())
        assertEquals(2, FakeG3DataSource().sampleChannelCount())
        assertEquals(3, FakeG4DataSource().sampleTaskCount())
        assertEquals(3, FakeG5DataSource().sampleQueueItemCount())
    }
}
