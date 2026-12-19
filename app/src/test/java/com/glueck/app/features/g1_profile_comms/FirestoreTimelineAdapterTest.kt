package com.glueck.app.features.g1_profile_comms

import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.SourceRef
import com.glueck.app.core.contracts.SourceType
import com.glueck.app.core.contracts.TimelineCursor
import com.glueck.app.core.contracts.TimelineEvent
import com.glueck.app.core.contracts.TimelineItem
import com.glueck.app.core.contracts.TimelineQuery
import com.glueck.app.features.g1_profile_comms.data.timelinePage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FirestoreTimelineAdapterTest {
    @Test
    fun equalTimestampsPageByIdAndRespectExclusiveEnd() {
        val records = listOf(item("b", 10), item("z", 20), item("a", 10), item("c", 5))
        val query = TimelineQuery("profile", untilExclusiveEpochMillis = 20, limit = 1)

        val first = timelinePage(records, query)
        val second = timelinePage(records, query.copy(after = first.nextCursor, limit = 2))

        assertEquals(listOf("a"), first.items.map { it.itemId })
        assertEquals(TimelineCursor(10, "a"), first.nextCursor)
        assertEquals(listOf("b", "c"), second.items.map { it.itemId })
        assertNull(second.nextCursor)
    }

    private fun item(id: String, time: Long) = TimelineItem(
        id,
        TimelineEvent("profile", CareScope.HEALTH_TRACKING, SourceRef(SourceType.HEALTH_LOG, id), 1, time),
        "owner",
        "owner",
    )
}
