package com.glueck.app.core.designsystem

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Test

class DesignSystemTypographyTest {

    @Test
    fun `easy mode typography strictly scales up font sizes and line heights`() {
        val standard = GlueckTypography
        val easy = GlueckEasyTypography

        val pairs = listOf(
            "headlineSmall" to (standard.headlineSmall to easy.headlineSmall),
            "titleLarge" to (standard.titleLarge to easy.titleLarge),
            "titleMedium" to (standard.titleMedium to easy.titleMedium),
            "titleSmall" to (standard.titleSmall to easy.titleSmall),
            "bodyLarge" to (standard.bodyLarge to easy.bodyLarge),
            "bodyMedium" to (standard.bodyMedium to easy.bodyMedium),
            "bodySmall" to (standard.bodySmall to easy.bodySmall),
            "labelLarge" to (standard.labelLarge to easy.labelLarge),
            "labelMedium" to (standard.labelMedium to easy.labelMedium),
            "labelSmall" to (standard.labelSmall to easy.labelSmall),
        )

        pairs.forEach { (role, styles) ->
            val (stdStyle, easyStyle) = styles
            assertTrue(
                "$role EasyMode fontSize (${easyStyle.fontSize}) must exceed standard (${stdStyle.fontSize})",
                easyStyle.fontSize > stdStyle.fontSize,
            )
            assertTrue(
                "$role EasyMode lineHeight (${easyStyle.lineHeight}) must exceed standard (${stdStyle.lineHeight})",
                easyStyle.lineHeight > stdStyle.lineHeight,
            )
        }
    }

    @Test
    fun `easy mode spacing enforces 56dp minimum touch target and larger card padding`() {
        assertTrue(StandardGlueckSpacing.minTouchTarget >= 48.dp)
        assertTrue(EasyGlueckSpacing.minTouchTarget >= 56.dp)
        assertTrue(EasyGlueckSpacing.cardPadding >= StandardGlueckSpacing.cardPadding)
    }
}
