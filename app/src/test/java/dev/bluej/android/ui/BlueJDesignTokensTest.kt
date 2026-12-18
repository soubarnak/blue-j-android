package dev.bluej.android.ui

import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BlueJDesignTokensTest {

    @Test
    fun test_ac19_blueJColorsEncodesAllExactDesignTokens() {
        val colorsClass = requireClass("dev.bluej.android.ui.theme.BlueJColors")
        val instance = try {
            colorsClass.getField("INSTANCE").get(null)
        } catch (_: NoSuchFieldException) {
            null
        }

        val argbValues = mutableSetOf<Int>()
        for (method in colorsClass.methods) {
            if (method.parameterCount != 0) continue
            if (!method.name.startsWith("get")) continue
            val value = try {
                method.invoke(instance)
            } catch (_: Throwable) {
                continue
            }
            when (value) {
                is Long -> argbValues.add(((value ushr 32) and 0xFFFFFFFFL).toInt())
                is Int -> argbValues.add(value)
                is androidx.compose.ui.graphics.Color -> {
                    argbValues.add(((value.value.toLong() ushr 32) and 0xFFFFFFFFL).toInt())
                }
            }
        }

        val expectedHexTokens = mapOf(
            "Window / Chrome background" to 0xFFE5E5E5.toInt(),
            "Class Diagram canvas" to 0xFFF9F7F2.toInt(),
            "Object Bench surface" to 0xFFEFEDE8.toInt(),
            "Pane border" to 0xFF808080.toInt(),
            "Terminal surface" to 0xFFFBFBFB.toInt(),
            "Java Class card" to 0xFFEFCC95.toInt(),
            "Java Class card hover" to 0xFFF5DEC0.toInt(),
            "Black border / stdout" to 0xFF000000.toInt(),
            "Unit Test card" to 0xFFA6BF89.toInt(),
            "Package card" to 0xFFBD85AA.toInt(),
            "README / Text file card" to 0xFFC5CDCE.toInt(),
            "Uncompiled diagonal stripes" to 0xFF9E8B74.toInt(),
            "Compile-error diagonal stripes" to 0xFFAA503C.toInt(),
            "Object Bench instance pill" to 0xFFE34747.toInt(),
            "White text / Editor background" to 0xFFFFFFFF.toInt(),
            "Class scope" to 0xFFE1F8E1.toInt(),
            "Class scope border" to 0xFFBCDABC.toInt(),
            "Method scope" to 0xFFFAFAB4.toInt(),
            "Method scope border" to 0xFFD7D7CD.toInt(),
            "Selection / if scope" to 0xFFE9E9F8.toInt(),
            "Selection scope border" to 0xFFBCBCD2.toInt(),
            "Loop scope" to 0xFFF8E9F8.toInt(),
            "Loop scope border" to 0xFFD2B1D2.toInt(),
            "Syntax keyword1" to 0xFF660033.toInt(),
            "Syntax keyword2 / primitive" to 0xFFCC0000.toInt(),
            "Syntax keyword3" to 0xFF006699.toInt(),
            "Syntax string-literal" to 0xFF006600.toInt(),
            "Syntax javadoc" to 0xFF000099.toInt(),
            "Syntax comment" to 0xFF999999.toInt(),
            "Syntax invalid" to 0xFFFF3300.toInt(),
            "Syntax caret" to 0xFFFF0064.toInt(),
            "Terminal stdin echo" to 0xFF0000FF.toInt(),
            "Terminal method call record" to 0xFFA52A2A.toInt(),
            "Terminal stderr" to 0xFFFF0000.toInt(),
            "Clickable stack-trace link" to 0xFFFF6060.toInt(),
            "VM activity bar active" to 0xFF000080.toInt(),
            "VM activity bar track border" to 0xFFBEBEBE.toInt(),
            "Reset VM icon" to 0xFF8C8C8C.toInt(),
            "STOP octagon button" to 0xFF8B0000.toInt()
        )

        val missing = expectedHexTokens.filterValues { it !in argbValues }
        assertTrue(
            "BlueJColors is missing exact design.md hex tokens: ${
                missing.entries.joinToString { "${it.key} (#${Integer.toHexString(it.value).uppercase()})" }
            }",
            missing.isEmpty()
        )
    }

    @Test
    fun test_ac19_blueJThemeExistsAndExposesThemeComposable() {
        val themeKt = requireClass("dev.bluej.android.ui.theme.BlueJThemeKt")
        val hasThemeMethod = themeKt.methods.any { it.name == "BlueJTheme" }
        assertTrue("BlueJThemeKt must declare BlueJTheme composable", hasThemeMethod)
    }

    private fun requireClass(fqcn: String): Class<*> {
        return try {
            Class.forName(fqcn)
        } catch (e: ClassNotFoundException) {
            fail("Missing required class $fqcn: ${e.message}")
            throw AssertionError(e)
        }
    }
}
