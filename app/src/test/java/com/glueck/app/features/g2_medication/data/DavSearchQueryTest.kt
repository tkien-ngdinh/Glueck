package com.glueck.app.features.g2_medication.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DavSearchQueryTest {
    @Test fun emptyAndOnlyPunctuationReturnNoMatch() {
        assertNull(DavSearchQuery.toMatchExpression("  "))
        assertNull(DavSearchQuery.toMatchExpression("* : \" ( )"))
    }

    @Test fun accentsAndFtsSyntaxBecomeBoundLiteralTokens() {
        assertEquals("\"thuoc\" AND \"cefixime\" AND \"200mg\"", DavSearchQuery.toMatchExpression("Thuốc cefixime 200mg"))
        assertEquals("\"abc\" AND \"or\" AND \"def\"", DavSearchQuery.toMatchExpression("abc\" OR def*"))
    }
}
