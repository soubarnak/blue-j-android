package dev.bluej.android.ui.editor

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import dev.bluej.android.ui.theme.BlueJColors

/**
 * Scope band categories matching BlueJ's nested scope highlighting.
 */
enum class ScopeKind {
    CLASS,
    METHOD,
    SELECTION,
    LOOP
}

/**
 * A 0-based line range representing a nested Java scope rectangle.
 */
data class ScopeBand(
    val kind: ScopeKind,
    val startLine: Int,
    val endLine: Int,
    val depth: Int = 0
)

/**
 * Parses Java source for BlueJ scope bands (class, method, selection, loop)
 * and produces [AnnotatedString] syntax highlighting with exact BlueJ token colours.
 */
object JavaScopeHighlighter {

    private val KEYWORD1 = setOf(
        "abstract", "class", "enum", "extends", "final", "implements", "import",
        "interface", "native", "new", "package", "private", "protected", "public",
        "record", "static", "strictfp", "super", "synchronized", "this", "throws",
        "transient", "void", "volatile"
    )

    private val KEYWORD2 = setOf(
        "boolean", "byte", "char", "double", "false", "float", "int", "long",
        "null", "short", "true", "var"
    )

    private val KEYWORD3 = setOf(
        "assert", "break", "case", "catch", "continue", "default", "do", "else",
        "finally", "for", "if", "instanceof", "return", "switch", "throw", "try",
        "while"
    )

    private val CLASS_PATTERN = Regex("""\b(class|interface|enum|record)\b""")
    private val SELECTION_PATTERN = Regex("""\b(if|else|switch)\b""")
    private val LOOP_PATTERN = Regex("""\b(for|while|do)\b""")

    private data class OpenBrace(
        val kind: ScopeKind?,
        val startLine: Int,
        val depth: Int
    )

    fun findScopeBands(source: String): List<ScopeBand> {
        if (source.isEmpty()) return emptyList()

        val bands = mutableListOf<ScopeBand>()
        val stack = ArrayDeque<OpenBrace>()
        val header = StringBuilder()

        var line = 0
        var parenDepth = 0
        var i = 0
        val n = source.length

        while (i < n) {
            val c = source[i]

            // Line comment
            if (c == '/' && i + 1 < n && source[i + 1] == '/') {
                i += 2
                while (i < n && source[i] != '\n') i++
                continue
            }

            // Block or Javadoc comment
            if (c == '/' && i + 1 < n && source[i + 1] == '*') {
                i += 2
                while (i + 1 < n && !(source[i] == '*' && source[i + 1] == '/')) {
                    if (source[i] == '\n') line++
                    i++
                }
                i = minOf(i + 2, n)
                continue
            }

            // String literal
            if (c == '"') {
                i++
                while (i < n) {
                    val sc = source[i]
                    if (sc == '\\') {
                        i += 2
                        continue
                    }
                    if (sc == '\n') line++
                    i++
                    if (sc == '"') break
                }
                continue
            }

            // Char literal
            if (c == '\'') {
                i++
                while (i < n) {
                    val cc = source[i]
                    if (cc == '\\') {
                        i += 2
                        continue
                    }
                    if (cc == '\n') line++
                    i++
                    if (cc == '\'') break
                }
                continue
            }

            when (c) {
                '\n' -> {
                    line++
                    header.append(' ')
                }
                '(' -> {
                    parenDepth++
                    header.append(c)
                }
                ')' -> {
                    if (parenDepth > 0) parenDepth--
                    header.append(c)
                }
                ';' -> {
                    if (parenDepth == 0) {
                        header.clear()
                    } else {
                        header.append(c)
                    }
                }
                '{' -> {
                    val headerText = header.toString().trim()
                    header.clear()
                    val parentKind = stack.lastOrNull { it.kind != null }?.kind
                    val kind = classifyScope(headerText, parentKind, parenDepth)
                    val depth = stack.count { it.kind != null }
                    stack.addLast(OpenBrace(kind = kind, startLine = line, depth = depth))
                }
                '}' -> {
                    header.clear()
                    if (stack.isNotEmpty()) {
                        val open = stack.removeLast()
                        if (open.kind != null) {
                            bands.add(
                                ScopeBand(
                                    kind = open.kind,
                                    startLine = open.startLine,
                                    endLine = maxOf(open.startLine, line),
                                    depth = open.depth
                                )
                            )
                        }
                    }
                }
                else -> header.append(c)
            }
            i++
        }

        // Close any unclosed scopes at the final line so incomplete edits still render bands
        val lastLine = line
        while (stack.isNotEmpty()) {
            val open = stack.removeLast()
            if (open.kind != null) {
                bands.add(
                    ScopeBand(
                        kind = open.kind,
                        startLine = open.startLine,
                        endLine = maxOf(open.startLine, lastLine),
                        depth = open.depth
                    )
                )
            }
        }

        return bands.sortedWith(compareBy<ScopeBand> { it.startLine }.thenBy { it.depth })
    }

    private fun classifyScope(
        headerText: String,
        parentKind: ScopeKind?,
        parenDepth: Int
    ): ScopeKind? {
        if (parenDepth > 0) return null
        if (headerText.endsWith("=") || headerText.endsWith("]")) return null

        return when {
            CLASS_PATTERN.containsMatchIn(headerText) -> ScopeKind.CLASS
            LOOP_PATTERN.containsMatchIn(headerText) -> ScopeKind.LOOP
            SELECTION_PATTERN.containsMatchIn(headerText) -> ScopeKind.SELECTION
            parentKind == ScopeKind.CLASS -> ScopeKind.METHOD
            else -> null
        }
    }

    fun highlightSyntax(source: String): AnnotatedString {
        if (source.isEmpty()) return AnnotatedString("")

        return buildAnnotatedString {
            append(source)

            var i = 0
            val n = source.length

            while (i < n) {
                val c = source[i]

                // Line comment
                if (c == '/' && i + 1 < n && source[i + 1] == '/') {
                    val start = i
                    i += 2
                    while (i < n && source[i] != '\n') i++
                    addStyle(SpanStyle(color = BlueJColors.SyntaxComment), start, i)
                    continue
                }

                // Block / Javadoc comment
                if (c == '/' && i + 1 < n && source[i + 1] == '*') {
                    val start = i
                    val isJavadoc = i + 2 < n && source[i + 2] == '*'
                    i += 2
                    while (i + 1 < n && !(source[i] == '*' && source[i + 1] == '/')) {
                        i++
                    }
                    i = minOf(i + 2, n)
                    val color = if (isJavadoc) BlueJColors.SyntaxJavadoc else BlueJColors.SyntaxComment
                    addStyle(SpanStyle(color = color), start, i)
                    continue
                }

                // String literal
                if (c == '"') {
                    val start = i
                    i++
                    while (i < n) {
                        val sc = source[i]
                        if (sc == '\\') {
                            i = minOf(i + 2, n)
                            continue
                        }
                        i++
                        if (sc == '"') break
                    }
                    addStyle(SpanStyle(color = BlueJColors.SyntaxStringLiteral), start, i)
                    continue
                }

                // Char literal
                if (c == '\'') {
                    val start = i
                    i++
                    while (i < n) {
                        val cc = source[i]
                        if (cc == '\\') {
                            i = minOf(i + 2, n)
                            continue
                        }
                        i++
                        if (cc == '\'') break
                    }
                    addStyle(SpanStyle(color = BlueJColors.SyntaxStringLiteral), start, i)
                    continue
                }

                // Identifier / Keyword
                if (c.isJavaIdentifierStart()) {
                    val start = i
                    i++
                    while (i < n && source[i].isJavaIdentifierPart()) i++
                    val word = source.substring(start, i)
                    val color = when (word) {
                        in KEYWORD1 -> BlueJColors.SyntaxKeyword1
                        in KEYWORD2 -> BlueJColors.SyntaxKeyword2
                        in KEYWORD3 -> BlueJColors.SyntaxKeyword3
                        else -> null
                    }
                    if (color != null) {
                        addStyle(
                            SpanStyle(color = color, fontWeight = FontWeight.Bold),
                            start,
                            i
                        )
                    }
                    continue
                }

                i++
            }
        }
    }
}
