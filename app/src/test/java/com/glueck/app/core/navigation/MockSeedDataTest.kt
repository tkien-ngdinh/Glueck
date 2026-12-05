package com.glueck.app.core.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MockSeedDataTest {

    private fun resolveMockDir(): File {
        val candidates = listOf(
            File("src/main/assets/mock"),
            File("app/src/main/assets/mock"),
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate assets/mock directory from ${File(".").absolutePath}")
    }

    @Test
    fun mockSeedFiles_parseCleanlyAndContainExpectedCrossReferences() {
        val mockDir = resolveMockDir()
        MockSeedLoader.requiredFiles.forEach { name ->
            assertTrue("Missing $name in ${mockDir.absolutePath}", File(mockDir, name).isFile)
        }

        val bundle = MockSeedLoader.loadFromDirectory(mockDir)

        @Suppress("UNCHECKED_CAST")
        val household = bundle.familyProfiles["household"] as Map<String, Any?>
        val householdId = household["householdId"] as String
        assertEquals("household-01", householdId)

        @Suppress("UNCHECKED_CAST")
        val profiles = bundle.familyProfiles["profiles"] as List<Map<String, Any?>>
        val profileIds = profiles.map { it["profileId"] as String }.toSet()
        assertEquals(4, profileIds.size)
        assertEquals(
            setOf("GRANDPARENT", "PARENT", "CHILD"),
            profiles.map { it["generation"] as String }.toSet(),
        )

        @Suppress("UNCHECKED_CAST")
        val davSamples = bundle.medicationsSample["davCatalogSamples"] as List<Map<String, Any?>>
        assertTrue(davSamples.size >= 3)
        val incompleteDav = davSamples.first { it["davId"] == "VN-30811-21" }
        assertNull("Missing DAV strength must remain null", incompleteDav["strength"])
        assertNull("Missing DAV dosageForm must remain null", incompleteDav["dosageForm"])
        assertNull("Missing DAV activeIngredient must remain null", incompleteDav["activeIngredient"])

        @Suppress("UNCHECKED_CAST")
        val visits = bundle.whoMaternalChild["visits"] as List<Map<String, Any?>>
        assertTrue(visits.all { (it["profileId"] as String) in profileIds })

        @Suppress("UNCHECKED_CAST")
        val maternalChild = bundle.whoMaternalChild["maternalChild"] as Map<String, Any?>
        assertTrue((maternalChild["profileId"] as String) in profileIds)
        assertTrue((maternalChild["motherProfileId"] as String) in profileIds)

        @Suppress("UNCHECKED_CAST")
        val engagements = bundle.careShiftsSample["supportEngagements"] as List<Map<String, Any?>>
        assertTrue(engagements.all { it["householdId"] == householdId })

        @Suppress("UNCHECKED_CAST")
        val channels = bundle.chatChannelsSample["channels"] as List<Map<String, Any?>>
        assertTrue(channels.all { it["householdId"] == householdId })

        val sampleIds = buildSet {
            add(householdId)
            addAll(profileIds)
            addAll(visits.map { it["visitId"] as String })
            addAll(engagements.map { it["engagementId"] as String })
            @Suppress("UNCHECKED_CAST")
            val transitions = bundle.medicationsSample["transitionChangeSets"] as List<Map<String, Any?>>
            addAll(transitions.map { it["changeSetId"] as String })
            @Suppress("UNCHECKED_CAST")
            val helpRequests = bundle.careShiftsSample["helpRequests"] as List<Map<String, Any?>>
            addAll(helpRequests.map { it["requestId"] as String })
            @Suppress("UNCHECKED_CAST")
            val shiftReplacements = bundle.careShiftsSample["shiftReplacements"] as List<Map<String, Any?>>
            addAll(shiftReplacements.map { it["requestId"] as String })
            @Suppress("UNCHECKED_CAST")
            val calls = bundle.chatChannelsSample["calls"] as List<Map<String, Any?>>
            addAll(calls.map { it["callId"] as String })
            addAll(channels.map { it["channelId"] as String })
        }

        GlueckScreen.allScreens.forEach { screen ->
            val defaultArg = screen.defaultSampleArg
            if (defaultArg != null) {
                assertNotNull(defaultArg)
                assertTrue(
                    "Default sample arg '$defaultArg' for ${screen.screenId} must exist in mock seeds",
                    defaultArg in sampleIds,
                )
            }
        }
    }

    @Test
    fun mockJsonParser_rejectsMalformedJson() {
        val invalidInputs = listOf(
            "",
            "{",
            """{"a": }""",
            """{"a": 1} trailing""",
            """[1, 2, 3]""",
        )
        invalidInputs.forEach { bad ->
            val failed = runCatching { MockJsonParser.parseObject(bad) }.isFailure
            assertTrue("Malformed JSON '$bad' should fail", failed)
        }
    }
}
