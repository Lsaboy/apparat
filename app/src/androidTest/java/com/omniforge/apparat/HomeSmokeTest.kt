package com.omniforge.apparat

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeSmokeTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun searchFindsAToolAndOpensIt() {
        compose.onNode(hasSetTextAction()).performTextInput("merge")
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText("Merge PDFs")).fetchSemanticsNodes().isNotEmpty()
        }
        // The card, not the screen title: nothing's been opened yet.
        compose.onAllNodes(hasText("Merge PDFs")).onFirst().performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText("Select PDFs to Merge")).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun everyToolRouteHasAScreenTest() {
        assertEquals(MainActivity.TOOL_ROUTES, ToolScreensSmokeTest.screens().map { it[0] }.toSet())
    }
}
