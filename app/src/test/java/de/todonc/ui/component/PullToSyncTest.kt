package de.todonc.ui.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.platform.testTag
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PullToSyncTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun disabledPullDoesNotShowIndicatorOrTriggerSync() {
        var syncCount = 0
        composeRule.setContent {
            MaterialTheme {
                PullToSync(enabled = false, onSync = { syncCount++ }) {
                    Column(
                        Modifier.fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .testTag("scroll-content"),
                    ) {
                        repeat(30) { Text("Aufgabe $it") }
                    }
                }
            }
        }

        composeRule.onNodeWithTag("scroll-content").performTouchInput {
            swipeDown(startY = 10f, endY = height * 0.9f, durationMillis = 800)
        }

        composeRule.onNodeWithContentDescription("Zum Synchronisieren ziehen").assertDoesNotExist()
        composeRule.runOnIdle { check(syncCount == 0) }
    }
}
