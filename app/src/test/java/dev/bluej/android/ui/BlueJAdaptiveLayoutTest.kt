package dev.bluej.android.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BlueJAdaptiveLayoutTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Test
    fun test_ac22_phoneLayoutRendersBottomNavCollapsibleBenchAndQuickSymbolBar() {
        RuntimeEnvironment.setQualifiers("w390dp-h844dp-xxhdpi")
        val activityClass = requireMainActivityClass()
        val controller = Robolectric.buildActivity(activityClass)
        controller.create().start().resume().visible()

        composeRule.waitForIdle()

        // Phone (< 600dp) renders 4-tab Bottom Navigation: Diagram, Editor, Terminal, Projects
        composeRule.onNodeWithText("Diagram", substring = true, ignoreCase = true).assertIsDisplayed()
        composeRule.onNodeWithText("Editor", substring = true, ignoreCase = true).assertIsDisplayed()
        composeRule.onNodeWithText("Terminal", substring = true, ignoreCase = true).assertIsDisplayed()
        composeRule.onNodeWithText("Projects", substring = true, ignoreCase = true).assertIsDisplayed()

        // Collapsible Object Bench tray on Diagram tab
        composeRule.onNodeWithText("Object Bench", substring = true, ignoreCase = true).assertIsDisplayed()

        // Switching to Editor tab reveals Java Quick-Symbol Bar ({ } ( ) ;)
        composeRule.onNodeWithText("Editor", substring = true, ignoreCase = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("{").assertIsDisplayed()
        composeRule.onNodeWithText("}").assertIsDisplayed()
        composeRule.onNodeWithText("(").assertIsDisplayed()
        composeRule.onNodeWithText(")").assertIsDisplayed()
        composeRule.onNodeWithText(";").assertIsDisplayed()
    }

    @Test
    fun test_ac23_tabletLayoutRendersLeftRailSplitPanePersistentBenchAndStatusBar() {
        RuntimeEnvironment.setQualifiers("w1024dp-h680dp-mdpi")
        val activityClass = requireMainActivityClass()
        val controller = Robolectric.buildActivity(activityClass)
        controller.create().start().resume().visible()

        composeRule.waitForIdle()

        // Tablet (>= 600dp) renders left tool rail actions
        composeRule.onNodeWithText("New Class", substring = true, ignoreCase = true).assertIsDisplayed()
        composeRule.onNodeWithText("Compile", substring = true, ignoreCase = true).assertIsDisplayed()
        composeRule.onNodeWithText("Reset VM", substring = true, ignoreCase = true).assertIsDisplayed()

        // Split pane view switchers and persistent Object Bench
        assertTrue(
            "Tablet layout must display Editor view switcher",
            composeRule.onAllNodesWithText("Editor", substring = true, ignoreCase = true)
                .fetchSemanticsNodes().isNotEmpty()
        )
        assertTrue(
            "Tablet layout must display Terminal view switcher",
            composeRule.onAllNodesWithText("Terminal", substring = true, ignoreCase = true)
                .fetchSemanticsNodes().isNotEmpty()
        )
        composeRule.onNodeWithText("Object Bench", substring = true, ignoreCase = true).assertIsDisplayed()

        // Accessibility content descriptions for primary controls
        composeRule.onNodeWithContentDescription("Reset Virtual Machine", substring = true, ignoreCase = true)
            .assertIsDisplayed()
    }

    @Test
    fun test_ac24_manifestDeclaresMainLauncherAndExportedFalseRunnerService() {
        val manifestFile = locateRepoFile("app/src/main/AndroidManifest.xml", "src/main/AndroidManifest.xml")
        assertTrue("AndroidManifest.xml must exist at ${manifestFile.absolutePath}", manifestFile.isFile)

        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(manifestFile)

        val activities = doc.getElementsByTagName("activity")
        var foundMainActivity = false
        for (i in 0 until activities.length) {
            val node = activities.item(i)
            val attrs = node.attributes
            val name = attrs.getNamedItem("android:name")?.nodeValue ?: ""
            if (name == ".MainActivity" || name == "dev.bluej.android.MainActivity") {
                foundMainActivity = true
                val exported = attrs.getNamedItem("android:exported")?.nodeValue
                assertEquals("MainActivity must have android:exported=\"true\"", "true", exported)

                val xmlText = nodeToString(node)
                assertTrue(
                    "MainActivity must declare android.intent.action.MAIN",
                    xmlText.contains("android.intent.action.MAIN")
                )
                assertTrue(
                    "MainActivity must declare android.intent.category.LAUNCHER",
                    xmlText.contains("android.intent.category.LAUNCHER")
                )
            }
        }
        assertTrue("AndroidManifest.xml must declare MainActivity", foundMainActivity)

        val services = doc.getElementsByTagName("service")
        var foundRunnerService = false
        for (i in 0 until services.length) {
            val node = services.item(i)
            val attrs = node.attributes
            val name = attrs.getNamedItem("android:name")?.nodeValue ?: ""
            if (name == ".runner.IsolatedRunnerService" ||
                name == "dev.bluej.android.runner.IsolatedRunnerService"
            ) {
                foundRunnerService = true
                val exported = attrs.getNamedItem("android:exported")?.nodeValue
                val process = attrs.getNamedItem("android:process")?.nodeValue
                assertEquals("IsolatedRunnerService must have android:exported=\"false\"", "false", exported)
                assertEquals("IsolatedRunnerService must run in android:process=\":runner\"", ":runner", process)
            }
        }
        assertTrue("AndroidManifest.xml must declare IsolatedRunnerService", foundRunnerService)
    }

    @Suppress("UNCHECKED_CAST")
    private fun requireMainActivityClass(): Class<out ComponentActivity> {
        val clazz = try {
            Class.forName("dev.bluej.android.MainActivity")
        } catch (e: ClassNotFoundException) {
            fail("Missing required MainActivity class dev.bluej.android.MainActivity: ${e.message}")
            throw AssertionError(e)
        }
        assertTrue(
            "MainActivity must extend androidx.activity.ComponentActivity",
            ComponentActivity::class.java.isAssignableFrom(clazz)
        )
        return clazz as Class<out ComponentActivity>
    }

    private fun locateRepoFile(vararg candidates: String): File {
        for (candidate in candidates) {
            val f = File(candidate)
            if (f.exists()) return f
        }
        return File(candidates.first())
    }

    private fun nodeToString(node: org.w3c.dom.Node): String {
        val sb = StringBuilder()
        val children = node.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            val attrs = child.attributes
            if (attrs != null) {
                for (j in 0 until attrs.length) {
                    sb.append(attrs.item(j).nodeValue).append(' ')
                }
            }
            sb.append(nodeToString(child))
        }
        return sb.toString()
    }
}
