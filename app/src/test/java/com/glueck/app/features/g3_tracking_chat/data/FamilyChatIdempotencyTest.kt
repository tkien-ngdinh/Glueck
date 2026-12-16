package com.glueck.app.features.g3_tracking_chat.data

import com.glueck.app.core.contracts.ContractError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FamilyChatIdempotencyTest {
    @Test
    fun sameAccountAndClientIdAlwaysTargetTheSameDocument() {
        val first = messageDocumentId("account-a", "client-1")
        assertEquals(first, messageDocumentId("account-a", "client-1"))
        assertNotEquals(first, messageDocumentId("account-a", "client-2"))
        assertNotEquals(first, messageDocumentId("account-b", "client-1"))
        assertNotEquals(messageDocumentId("ab", "c"), messageDocumentId("a", "bc"))
    }

    @Test
    fun repeatAfterCommitAcknowledgesTheOriginalWithoutRewritingIt() {
        assertTrue(shouldCreateMessage(false, null, null, null, "account-a", "client-1", "Hello"))
        assertFalse(shouldCreateMessage(true, "account-a", "client-1", "Hello", "account-a", "client-1", "Hello"))
    }

    @Test
    fun sameIdWithAnotherPayloadFailsWithoutOverwriting() {
        assertThrows(ContractError.Conflict::class.java) {
            shouldCreateMessage(true, "account-a", "client-1", "Hello", "account-a", "client-1", "Different")
        }
    }
}
