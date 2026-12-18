package dev.bluej.android.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Exact BlueJ colour tokens from `docs/design.md` (upstream BlueJ 6.0.1).
 */
object BlueJColors {
    // Surfaces & Chrome
    val WindowChromeBackground = Color(0xFFE5E5E5)
    val ClassDiagramCanvas = Color(0xFFF9F7F2)
    val ObjectBenchSurface = Color(0xFFEFEDE8)
    val PaneBorder = Color(0xFF808080)
    val TerminalSurface = Color(0xFFFBFBFB)

    // Class Diagram Cards & Object Bench
    val JavaClassCard = Color(0xFFEFCC95)
    val JavaClassCardHover = Color(0xFFF5DEC0)
    val BlackBorder = Color(0xFF000000)
    val UnitTestCard = Color(0xFFA6BF89)
    val PackageCard = Color(0xFFBD85AA)
    val ReadmeTextCard = Color(0xFFC5CDCE)
    val UncompiledDiagonalStripes = Color(0xFF9E8B74)
    val CompileErrorDiagonalStripes = Color(0xFFAA503C)
    val ObjectBenchInstancePill = Color(0xFFE34747)
    val White = Color(0xFFFFFFFF)

    // Java Editor Scopes & Syntax Tokens
    val EditorBackground = Color(0xFFFFFFFF)
    val ClassScope = Color(0xFFE1F8E1)
    val ClassScopeBorder = Color(0xFFBCDABC)
    val MethodScope = Color(0xFFFAFAB4)
    val MethodScopeBorder = Color(0xFFD7D7CD)
    val SelectionScope = Color(0xFFE9E9F8)
    val SelectionScopeBorder = Color(0xFFBCBCD2)
    val LoopScope = Color(0xFFF8E9F8)
    val LoopScopeBorder = Color(0xFFD2B1D2)

    val SyntaxKeyword1 = Color(0xFF660033)
    val SyntaxKeyword2 = Color(0xFFCC0000)
    val SyntaxKeyword3 = Color(0xFF006699)
    val SyntaxStringLiteral = Color(0xFF006600)
    val SyntaxJavadoc = Color(0xFF000099)
    val SyntaxComment = Color(0xFF999999)
    val SyntaxInvalid = Color(0xFFFF3300)
    val SyntaxCaret = Color(0xFFFF0064)

    // Terminal & VM Indicators
    val TerminalStdout = Color(0xFF000000)
    val TerminalStdinEcho = Color(0xFF0000FF)
    val TerminalMethodCallRecord = Color(0xFFA52A2A)
    val TerminalStderr = Color(0xFFFF0000)
    val TerminalStackTraceLink = Color(0xFFFF6060)
    val VmActivityBarActive = Color(0xFF000080)
    val VmActivityBarTrackBorder = Color(0xFFBEBEBE)
    val ResetVmIcon = Color(0xFF8C8C8C)
    val StopOctagonButton = Color(0xFF8B0000)

    // Supporting UI Chrome & Error States
    val FocusRing = Color(0xFF005FCC)
    val EditorErrorBarBackground = Color(0xFFFDECEA)
    val EditorErrorBarText = Color(0xFF7A180B)
    val LineNumberText = Color(0xFF7A7A7A)
    val ToolbarBackground = Color(0xFFECECEC)
    val ToolbarBorder = Color(0xFFC5C5C5)
    val SymbolBarBorder = Color(0xFFC0C0C0)
    val ControlBorder = Color(0xFF999999)
    val TerminalInputBarBackground = Color(0xFFEFEFEF)
    val ValidationErrorText = Color(0xFF8B0000)
}
