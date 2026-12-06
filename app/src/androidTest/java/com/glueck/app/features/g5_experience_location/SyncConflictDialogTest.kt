package com.glueck.app.features.g5_experience_location

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.glueck.app.R
import com.glueck.app.core.contracts.SyncConflictItem
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.ui.SyncConflictDialog
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SyncConflictDialogTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val sampleConflict = SyncConflictItem(
        operationId = "op-ui-1",
        entityType = "medication_intake",
        entityId = "dose-7",
        baseRevision = 2L,
        serverRevision = 4L,
        basePayloadJson = "Chưa uống",
        localPayloadJson = "Đã uống lúc 08:00",
        serverPayloadJson = "Đã hoãn sang 09:00",
        detectedAtEpochMs = 5_000L,
    )

    @Test
    fun displaysLocalServerAndBase_andInvokesCallbacks() {
        var action = ""

        composeRule.setContent {
            GlueckTheme(easyMode = true) {
                SyncConflictDialog(
                    conflict = sampleConflict,
                    onKeepLocal = { action = "local" },
                    onKeepServer = { action = "server" },
                    onDismiss = { action = "dismiss" },
                )
            }
        }

        composeRule.onNodeWithText("Đã uống lúc 08:00").assertIsDisplayed()
        composeRule.onNodeWithText("Đã hoãn sang 09:00").assertIsDisplayed()
        composeRule.onNodeWithText("Chưa uống").assertIsDisplayed()

        composeRule.onNodeWithText(context.getString(R.string.sync_conflict_keep_local)).performClick()
        assertEquals("local", action)

        composeRule.onNodeWithText(context.getString(R.string.sync_conflict_keep_server)).performClick()
        assertEquals("server", action)

        composeRule.onNodeWithText(context.getString(R.string.sync_conflict_defer)).performClick()
        assertEquals("dismiss", action)
    }

    @Test
    fun resolvingState_disablesActionButtons() {
        composeRule.setContent {
            GlueckTheme {
                SyncConflictDialog(
                    conflict = sampleConflict,
                    onKeepLocal = {},
                    onKeepServer = {},
                    onDismiss = {},
                    isResolving = true,
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.sync_conflict_keep_local)).assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.sync_conflict_keep_server)).assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.sync_conflict_defer)).assertIsNotEnabled()
    }
}
