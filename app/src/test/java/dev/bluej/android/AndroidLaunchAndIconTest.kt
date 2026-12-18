package dev.bluej.android

import android.content.Context
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AndroidLaunchAndIconTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Test
    fun test_ac3_launcherIconResourcesAndManifestConfigured() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appInfo = context.applicationInfo
        assertTrue(
            "Expected non-zero launcher icon resource on ApplicationInfo, but was ${appInfo.icon}",
            appInfo.icon != 0
        )

        val icLauncherId = context.resources.getIdentifier("ic_launcher", "mipmap", context.packageName)
        val icLauncherRoundId = context.resources.getIdentifier("ic_launcher_round", "mipmap", context.packageName)
        val icLauncherFgId = context.resources.getIdentifier("ic_launcher_foreground", "mipmap", context.packageName)
        val icLauncherBgId = context.resources.getIdentifier("ic_launcher_background", "drawable", context.packageName)
        assertTrue("mipmap/ic_launcher resource must resolve", icLauncherId != 0)
        assertTrue("mipmap/ic_launcher_round resource must resolve", icLauncherRoundId != 0)
        assertTrue("mipmap/ic_launcher_foreground resource must resolve", icLauncherFgId != 0)
        assertTrue("drawable/ic_launcher_background resource must resolve", icLauncherBgId != 0)

        val appRoot = locateAppRoot()
        val manifestFile = File(appRoot, "src/main/AndroidManifest.xml")
        assertTrue("AndroidManifest.xml must exist", manifestFile.isFile)
        val manifestText = manifestFile.readText()
        assertTrue(
            "AndroidManifest.xml must declare android:icon=\"@mipmap/ic_launcher\"",
            manifestText.contains("android:icon=\"@mipmap/ic_launcher\"")
        )
        assertTrue(
            "AndroidManifest.xml must declare android:roundIcon=\"@mipmap/ic_launcher_round\"",
            manifestText.contains("android:roundIcon=\"@mipmap/ic_launcher_round\"")
        )

        val resDir = File(appRoot, "src/main/res")
        val densities = listOf("mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi")
        val iconNames = listOf("ic_launcher.png", "ic_launcher_round.png", "ic_launcher_foreground.png")
        for (density in densities) {
            for (iconName in iconNames) {
                val iconFile = File(resDir, "mipmap-$density/$iconName")
                assertTrue(
                    "Missing launcher icon asset: mipmap-$density/$iconName",
                    iconFile.isFile && iconFile.length() > 0L
                )
            }
        }

        val adaptiveFiles = listOf(
            "drawable/ic_launcher_background.xml",
            "mipmap-anydpi-v26/ic_launcher.xml",
            "mipmap-anydpi-v26/ic_launcher_round.xml"
        )
        for (rel in adaptiveFiles) {
            val file = File(resDir, rel)
            assertTrue("Missing adaptive icon XML: $rel", file.isFile && file.length() > 0L)
        }
    }

    @Test
    fun test_ac3_mainActivityLaunchesWithSafeDrawingPadding() {
        RuntimeEnvironment.setQualifiers("w390dp-h844dp-xxhdpi")
        val controller = Robolectric.buildActivity(MainActivity::class.java)
        val activity = controller.create().start().resume().visible().get()
        composeRule.waitForIdle()

        assertTrue(
            "MainActivity applicationInfo.icon must be non-zero",
            activity.applicationInfo.icon != 0
        )

        val appRoot = locateAppRoot()
        val mainActivityFile = File(appRoot, "src/main/java/dev/bluej/android/MainActivity.kt")
        assertTrue("MainActivity.kt must exist", mainActivityFile.isFile)
        val source = mainActivityFile.readText()
        assertTrue(
            "MainActivity root BoxWithConstraints must apply safeDrawingPadding() for edge-to-edge displays",
            source.contains("safeDrawingPadding()")
        )
    }

    private fun locateAppRoot(): File {
        val candidates = listOf(
            File("app"),
            File(".")
        )
        for (dir in candidates) {
            if (File(dir, "src/main/AndroidManifest.xml").isFile) {
                return dir
            }
        }
        return File(".")
    }
}
