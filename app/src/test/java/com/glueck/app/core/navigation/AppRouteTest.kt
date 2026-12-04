package com.glueck.app.core.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppRouteTest {

    @Test
    fun topLevelRoutes_keepFiveUniqueTabs() {
        val routes = AppRoute.topLevelRoutes
        assertEquals(5, routes.size)
        assertEquals(5, routes.map { it.route }.toSet().size)
        assertEquals(
            listOf(
                "g5_experience_location",
                "g1_profile_comms",
                "g2_medication",
                "g3_tracking_chat",
                "g4_care_coordination",
            ),
            routes.map { it.route },
        )
    }

    @Test
    fun allScreens_cover25UniqueScreensFlowsAndRoutes() {
        val screens = GlueckScreen.allScreens
        assertEquals(25, screens.size)
        assertEquals(25, screens.map { it.screenId }.toSet().size)
        assertEquals(25, screens.map { it.flowCode }.toSet().size)
        assertEquals(25, screens.map { it.routePattern }.toSet().size)
        assertEquals(ScreenId.entries.toSet(), screens.map { it.screenId }.toSet())
    }

    @Test
    fun allScreens_distributeFiveScreensPerPackage() {
        GlueckPackage.entries.forEach { pkg ->
            val pkgScreens = GlueckScreen.screensForPackage(pkg)
            assertEquals("Package $pkg must own exactly 5 screens", 5, pkgScreens.size)
        }
    }

    @Test
    fun routePatterns_matchProposalSpecExactly() {
        val expected = mapOf(
            ScreenId.S01 to "profiles/{profileId}",
            ScreenId.S02 to "access/{profileId}",
            ScreenId.S03 to "medication/import/{profileId}",
            ScreenId.S04 to "medication/today/{profileId}",
            ScreenId.S05 to "inventory/{householdId}",
            ScreenId.S06 to "visits/{visitId}",
            ScreenId.S07 to "tracking/{profileId}",
            ScreenId.S08 to "maternal-child/{profileId}",
            ScreenId.S09 to "care/{profileId}",
            ScreenId.S10 to "support/{engagementId}",
            ScreenId.S11 to "calls/{callId}",
            ScreenId.S12 to "emergency/{profileId}",
            ScreenId.S13 to "home",
            ScreenId.S14 to "assistant/{profileId}",
            ScreenId.S15 to "reading",
            ScreenId.S16 to "privacy",
            ScreenId.S17 to "medication/transition/{changeSetId}",
            ScreenId.S18 to "help/{requestId}",
            ScreenId.S19 to "offline-packs/{profileId}",
            ScreenId.S20 to "goals/{profileId}",
            ScreenId.S21 to "vaccination/{profileId}",
            ScreenId.S22 to "assets/{householdId}",
            ScreenId.S23 to "shifts/replacement/{requestId}",
            ScreenId.S24 to "location-sharing",
            ScreenId.S25 to "channels/{channelId}",
        )

        expected.forEach { (id, pattern) ->
            assertEquals(pattern, GlueckScreen.byScreenId(id).routePattern)
        }
    }

    @Test
    fun createRoute_buildsValidConcreteRoutesAndRejectsBlankArgs() {
        GlueckScreen.allScreens.forEach { screen ->
            val concrete = screen.createRoute()
            assertFalse("Concrete route for ${screen.screenId} must not contain '{'", concrete.contains('{'))
            assertFalse("Concrete route for ${screen.screenId} must not be blank", concrete.isBlank())
            if (screen.argName == null) {
                assertNull(screen.defaultSampleArg)
                assertTrue(screen.navArguments.isEmpty())
            } else {
                assertNotNull(screen.defaultSampleArg)
                assertEquals(1, screen.navArguments.size)
                assertEquals(screen.argName, screen.navArguments.first().name)
            }
        }

        assertEquals(
            "profiles/user%2F01%20test",
            GlueckScreen.S01ProfileTimeline.createRoute(" user/01 test "),
        )

        val blankFailed = runCatching {
            GlueckScreen.S01ProfileTimeline.createRoute("   ")
        }.isFailure
        assertTrue("Blank route argument must throw", blankFailed)
    }
}
