package dev.bluej.android

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.bluej.android.compiler.BuildPipeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class IntegrationFixesTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Test
    fun test_ac1_java17StringConcatLambdaAndRecordCompileAndDexWithStdlibStubs() {
        val stdlibJar = locateRepoFile(
            "build/generated/assets/stdlib/java-stdlib-stubs.jar",
            "app/build/generated/assets/stdlib/java-stdlib-stubs.jar"
        )
        assertTrue(
            "Generated java-stdlib-stubs.jar must exist at ${stdlibJar.absolutePath}",
            stdlibJar.isFile
        )

        val tempDir = Files.createTempDirectory("t1-ac1-java17").toFile()
        try {
            val srcDir = File(tempDir, "src").apply { mkdirs() }
            val outDir = File(tempDir, "out").apply { mkdirs() }

            val calculatorJava = File(srcDir, "Calculator.java")
            calculatorJava.writeText(
                """
                public class Calculator {
                    public int add(int a, int b) {
                        return a + b;
                    }

                    public static void main(String[] args) {
                        Calculator calc = new Calculator();
                        System.out.println("2 + 3 = " + calc.add(2, 3));
                    }
                }
                """.trimIndent() + "\n",
                StandardCharsets.UTF_8
            )

            val java17Features = File(srcDir, "Java17Features.java")
            java17Features.writeText(
                """
                import java.util.function.IntUnaryOperator;

                public class Java17Features {
                    public record Point(int x, int y) {}

                    public String describe(Point p) {
                        IntUnaryOperator doubler = n -> n * 2;
                        return "pt=" + p.x() + "," + doubler.applyAsInt(p.y());
                    }
                }
                """.trimIndent() + "\n",
                StandardCharsets.UTF_8
            )

            val pipeline = BuildPipeline()
            val compileResult = pipeline.compile(
                listOf(calculatorJava.toPath(), java17Features.toPath()),
                outDir.toPath(),
                stdlibJar.toPath(),
                emptyList()
            )
            assertEquals(
                "Expected zero diagnostics, got: ${compileResult.diagnostics().joinToString { it.message() }}",
                0,
                compileResult.diagnostics().size
            )
            assertTrue("Expected Java 17 compilation to succeed", compileResult.success())

            val dexBytes = pipeline.toDex(compileResult.classFiles(), stdlibJar.toPath())
            assertTrue("Expected non-empty classes.dex bytes", dexBytes.isNotEmpty())
            assertEquals("Expected DEX magic 'd'", 'd'.code.toByte(), dexBytes[0])
            assertEquals("Expected DEX magic 'e'", 'e'.code.toByte(), dexBytes[1])
            assertEquals("Expected DEX magic 'x'", 'x'.code.toByte(), dexBytes[2])
            assertEquals("Expected DEX magic '\\n'", '\n'.code.toByte(), dexBytes[3])
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun test_ac2_mainActivityRendersJavaEditorScreenAndTerminalScreenOnPhone() {
        RuntimeEnvironment.setQualifiers("w390dp-h844dp-xxhdpi")
        val controller = Robolectric.buildActivity(MainActivity::class.java)
        controller.create().start().resume().visible()
        composeRule.waitForIdle()

        // Phone bottom navigation switches to JavaEditorScreen
        composeRule.onNodeWithText("Editor", substring = true, ignoreCase = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Java source code editor").assertIsDisplayed()

        // Phone bottom navigation switches to TerminalScreen
        composeRule.onNodeWithText("Terminal", substring = true, ignoreCase = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("BlueJ Terminal Window").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Stop running code").assertIsDisplayed()
    }

    @Test
    fun test_ac2_mainActivityRendersJavaEditorScreenAndTerminalScreenOnTablet() {
        RuntimeEnvironment.setQualifiers("w1024dp-h680dp-mdpi")
        val controller = Robolectric.buildActivity(MainActivity::class.java)
        controller.create().start().resume().visible()
        composeRule.waitForIdle()

        // Tablet right split pane defaults to JavaEditorScreen
        composeRule.onNodeWithContentDescription("Java source code editor").assertIsDisplayed()

        // Switching tablet right split pane to Terminal renders TerminalScreen
        val terminalNodes = composeRule.onAllNodesWithText("Terminal", substring = true, ignoreCase = true)
        terminalNodes[0].performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("BlueJ Terminal Window").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Stop running code").assertIsDisplayed()
    }

    private fun locateRepoFile(vararg candidates: String): File {
        for (candidate in candidates) {
            val f = File(candidate)
            if (f.exists()) return f
        }
        return File(candidates.first())
    }
}
