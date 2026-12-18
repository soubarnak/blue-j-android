package dev.bluej.android

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import dev.bluej.android.project.ClassCardModel
import dev.bluej.android.runner.AndroidRunnerClient
import dev.bluej.android.ui.diagram.ClassActionSheet
import dev.bluej.android.ui.diagram.ClassCardUiState
import dev.bluej.android.ui.diagram.CompileStatus
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AndroidPhoneCompileUiTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Test
    fun test_ac2_androidRunnerClientLoadDexThrowsWhenBinderUnavailable() {
        val client = AndroidRunnerClient(RuntimeEnvironment.getApplication())
        try {
            client.loadDex(byteArrayOf(1, 2, 3))
            fail("Expected AndroidRunnerClient.loadDex to throw IllegalStateException when runner binder is unavailable")
        } catch (expected: IllegalStateException) {
            assertTrue(
                "Exception message should explain runner connection failure, got: ${expected.message}",
                !expected.message.isNullOrBlank()
            )
        }
    }

    @Test
    fun test_ac3_phoneWorkspaceLayoutDisplaysStatusBarAndFitsTopBarButtonsWithoutClipping() {
        RuntimeEnvironment.setQualifiers("w360dp-h800dp-xxhdpi")
        val controller = Robolectric.buildActivity(MainActivity::class.java)
        controller.create().start().resume().visible()
        composeRule.waitForIdle()

        // Status bar should be visible on phone viewports
        val hasReadyOrEmptyStatus =
            composeRule.onAllNodesWithText("Ready", substring = true).fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodesWithText("Empty project", substring = true).fetchSemanticsNodes().isNotEmpty()
        assertTrue(
            "PhoneWorkspaceLayout must display statusMessage in a visible status bar",
            hasReadyOrEmptyStatus
        )

        // All top-bar buttons must be displayed and fit within root width without clipping
        val rootBounds = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        for (label in listOf("HelloBlueJ", "+ Class", "Compile", "↻")) {
            val node = composeRule.onNodeWithText(label, substring = false)
            node.assertIsDisplayed()
            val bounds = node.fetchSemanticsNode().boundsInRoot
            assertTrue(
                "Top bar button '$label' must not be clipped on the right (right=${bounds.right}, rootRight=${rootBounds.right})",
                bounds.right <= rootBounds.right + 1f
            )
            assertTrue(
                "Top bar button '$label' must have positive width",
                bounds.width > 0f
            )
        }
    }

    @Test
    fun test_ac3_classActionSheetShowsCompileFirstHintWhenUncompiled() {
        RuntimeEnvironment.setQualifiers("w390dp-h844dp-xxhdpi")
        val controller = Robolectric.buildActivity(ComponentActivity::class.java)
        controller.create().start().resume().visible()
        controller.get().setContent {
            ClassActionSheet(
                card = ClassCardUiState(
                    model = ClassCardModel("Greeter", "ClassTarget", 40, 40, 120, 80),
                    compileStatus = CompileStatus.UNCOMPILED
                ),
                onDismiss = {},
                onInstantiate = {},
                onRunMain = {},
                onOpenEditor = {},
                onCompile = {},
                onDelete = {}
            )
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Compile first to create objects or run main().")
            .assertIsDisplayed()
    }
}
