package dev.bluej.android.ui

import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class JavaScopeHighlighterTest {

    private val sampleJava = """
        /**
         * Counter class javadoc
         */
        public class Counter {
            private int value = 0;

            public int compute(int limit) {
                boolean active = true;
                // loop over range
                if (active) {
                    for (int i = 0; i < limit; i++) {
                        this.value += i;
                    }
                }
                String label = "done";
                return this.value;
            }
        }
    """.trimIndent()

    @Test
    fun test_ac20_scopeHighlighterAssignsClassMethodSelectionAndLoopBands() {
        val highlighterClass = requireClass("dev.bluej.android.ui.editor.JavaScopeHighlighter")
        val instance = instanceOrNull(highlighterClass)
        val findMethod = highlighterClass.methods.firstOrNull {
            it.name == "findScopeBands" && it.parameterCount == 1
        } ?: run {
            fail("JavaScopeHighlighter must declare findScopeBands(source: String): List<ScopeBand>")
            throw AssertionError()
        }

        @Suppress("UNCHECKED_CAST")
        val bands = findMethod.invoke(instance, sampleJava) as? List<Any>
            ?: run {
                fail("findScopeBands must return a List<ScopeBand>")
                throw AssertionError()
            }

        assertTrue("Expected at least 4 scope bands (class, method, selection, loop), got ${bands.size}", bands.size >= 4)

        val kinds = bands.map { readProperty(it, "kind").toString().uppercase() }
        assertTrue("Expected CLASS scope band, found $kinds", kinds.any { it.contains("CLASS") })
        assertTrue("Expected METHOD scope band, found $kinds", kinds.any { it.contains("METHOD") })
        assertTrue("Expected SELECTION scope band, found $kinds", kinds.any { it.contains("SELECTION") || it.contains("IF") })
        assertTrue("Expected LOOP scope band, found $kinds", kinds.any { it.contains("LOOP") })

        val classBand = bands.first { readProperty(it, "kind").toString().uppercase().contains("CLASS") }
        val methodBand = bands.first { readProperty(it, "kind").toString().uppercase().contains("METHOD") }
        val selectionBand = bands.first {
            val k = readProperty(it, "kind").toString().uppercase()
            k.contains("SELECTION") || k.contains("IF")
        }
        val loopBand = bands.first { readProperty(it, "kind").toString().uppercase().contains("LOOP") }

        val classStart = readInt(classBand, "startLine")
        val classEnd = readInt(classBand, "endLine")
        val methodStart = readInt(methodBand, "startLine")
        val methodEnd = readInt(methodBand, "endLine")
        val selStart = readInt(selectionBand, "startLine")
        val selEnd = readInt(selectionBand, "endLine")
        val loopStart = readInt(loopBand, "startLine")
        val loopEnd = readInt(loopBand, "endLine")

        assertTrue("Class band ($classStart..$classEnd) must enclose method band ($methodStart..$methodEnd)",
            classStart <= methodStart && methodEnd <= classEnd)
        assertTrue("Method band ($methodStart..$methodEnd) must enclose selection band ($selStart..$selEnd)",
            methodStart <= selStart && selEnd <= methodEnd)
        assertTrue("Selection band ($selStart..$selEnd) must enclose loop band ($loopStart..$loopEnd)",
            selStart <= loopStart && loopEnd <= selEnd)
    }

    @Test
    fun test_ac20_scopeHighlighterAssignsBlueJSyntaxTokenStyles() {
        val highlighterClass = requireClass("dev.bluej.android.ui.editor.JavaScopeHighlighter")
        val instance = instanceOrNull(highlighterClass)
        val highlightMethod = highlighterClass.methods.firstOrNull {
            it.name == "highlightSyntax" && it.parameterCount == 1
        } ?: run {
            fail("JavaScopeHighlighter must declare highlightSyntax(source: String): AnnotatedString")
            throw AssertionError()
        }

        val result = highlightMethod.invoke(instance, sampleJava) as? AnnotatedString
            ?: run {
                fail("highlightSyntax must return androidx.compose.ui.text.AnnotatedString")
                throw AssertionError()
            }

        val spanColors = result.spanStyles.map {
            ((it.item.color.value.toLong() ushr 32) and 0xFFFFFFFFL).toInt()
        }.toSet()

        val expectedTokenColors = mapOf(
            "javadoc (#000099)" to 0xFF000099.toInt(),
            "comment (#999999)" to 0xFF999999.toInt(),
            "string-literal (#006600)" to 0xFF006600.toInt(),
            "keyword1 (#660033)" to 0xFF660033.toInt(),
            "keyword2/primitive (#CC0000)" to 0xFFCC0000.toInt(),
            "keyword3 (#006699)" to 0xFF006699.toInt()
        )

        val missing = expectedTokenColors.filterValues { it !in spanColors }
        assertTrue(
            "highlightSyntax is missing BlueJ token colors: ${missing.keys.joinToString()}",
            missing.isEmpty()
        )
    }

    @Test
    fun test_ac21_javaSymbolBarExposesQuickSymbols() {
        val symbolBarKt = requireClass("dev.bluej.android.ui.editor.JavaSymbolBarKt")
        val hasComposable = symbolBarKt.methods.any { it.name == "JavaSymbolBar" }
        assertTrue("JavaSymbolBarKt must declare JavaSymbolBar composable", hasComposable)

        val symbolsField = symbolBarKt.methods.firstOrNull {
            it.name == "getJavaQuickSymbols" && it.parameterCount == 0
        }
        assertNotNull("JavaSymbolBarKt must expose JavaQuickSymbols list", symbolsField)
        @Suppress("UNCHECKED_CAST")
        val symbols = symbolsField!!.invoke(null) as List<String>
        val expected = listOf("{", "}", "(", ")", ";", ".", "\"", "=", "Tab", "Undo")
        for (sym in expected) {
            assertTrue("JavaQuickSymbols must contain '$sym'", sym in symbols)
        }
    }

    @Test
    fun test_ac21_javaEditorScreenAndTerminalScreenExist() {
        val editorKt = requireClass("dev.bluej.android.ui.editor.JavaEditorScreenKt")
        assertTrue(
            "JavaEditorScreenKt must declare JavaEditorScreen composable",
            editorKt.methods.any { it.name == "JavaEditorScreen" }
        )

        val terminalKt = requireClass("dev.bluej.android.ui.terminal.TerminalScreenKt")
        assertTrue(
            "TerminalScreenKt must declare TerminalScreen composable",
            terminalKt.methods.any { it.name == "TerminalScreen" }
        )
    }

    private fun requireClass(fqcn: String): Class<*> {
        return try {
            Class.forName(fqcn)
        } catch (e: ClassNotFoundException) {
            fail("Missing required class $fqcn: ${e.message}")
            throw AssertionError(e)
        }
    }

    private fun instanceOrNull(clazz: Class<*>): Any? {
        return try {
            clazz.getField("INSTANCE").get(null)
        } catch (_: NoSuchFieldException) {
            clazz.getDeclaredConstructor().newInstance()
        }
    }

    private fun readProperty(target: Any, propName: String): Any? {
        val capitalized = propName.replaceFirstChar { it.uppercaseChar() }
        val getter = target.javaClass.methods.firstOrNull {
            it.name == "get$capitalized" || it.name == propName
        } ?: run {
            fail("Missing property $propName on ${target.javaClass.simpleName}")
            throw AssertionError()
        }
        return getter.invoke(target)
    }

    private fun readInt(target: Any, propName: String): Int = readProperty(target, propName) as Int
}
