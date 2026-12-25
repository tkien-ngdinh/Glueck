package com.glueck.app.features.g1_profile_comms

import com.glueck.app.features.g1_profile_comms.data.mediaHeartbeat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MediaHeartbeatTest {

    private fun beats(expiresInMillis: Long?) = mutableListOf<Long>().also { at ->
        runTest {
            val job = launch { mediaHeartbeat(expiresInMillis) { at += currentTime } }
            advanceTimeBy(60_001)
            job.cancel()
        }
    }

    @Test
    fun reportsEveryTwentySecondsWithoutAnyUserAction() {
        assertEquals(listOf(20_000L, 40_000L, 60_000L), beats(null))
    }

    @Test
    fun alsoReportsJustAfterThePolicyRunsOut() {
        assertEquals(listOf(20_000L, 26_000L, 46_000L), beats(25_000))
    }
}
