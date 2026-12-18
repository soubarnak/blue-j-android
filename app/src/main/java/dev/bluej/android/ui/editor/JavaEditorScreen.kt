package dev.bluej.android.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bluej.android.compiler.CompileDiagnostic
import dev.bluej.android.ui.theme.BlueJCodeTextStyle
import dev.bluej.android.ui.theme.BlueJColors
import dev.bluej.android.ui.theme.BlueJTokens

@Composable
fun JavaEditorScreen(
    activeFileName: String?,
    content: String,
    diagnostics: List<CompileDiagnostic>,
    onContentChange: (String) -> Unit,
    onRecompileClick: () -> Unit,
    modifier: Modifier = Modifier,
    openFiles: List<String> = listOfNotNull(activeFileName),
    onSelectFile: (String) -> Unit = {},
    editorTargetLine: Int? = null,
    showSymbolBar: Boolean = true
) {
    var fieldValue by remember(activeFileName) {
        mutableStateOf(TextFieldValue(content))
    }
    val undoStack = remember(activeFileName) { mutableStateListOf<TextFieldValue>() }

    LaunchedEffect(content) {
        if (content != fieldValue.text) {
            fieldValue = fieldValue.copy(
                text = content,
                selection = TextRange(
                    fieldValue.selection.start.coerceIn(0, content.length),
                    fieldValue.selection.end.coerceIn(0, content.length)
                )
            )
        }
    }

    val verticalScroll = rememberScrollState()
    val horizontalScroll = rememberScrollState()
    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }

    val activeDiagnostics = remember(diagnostics, activeFileName) {
        if (activeFileName == null) {
            diagnostics
        } else {
            diagnostics.filter { diag ->
                diag.filePath.endsWith(activeFileName) || diag.filePath == activeFileName
            }.ifEmpty { diagnostics }
        }
    }
    val errorLines = remember(activeDiagnostics) {
        activeDiagnostics.mapNotNull { diag ->
            if (diag.line > 0) diag.line - 1 else null
        }.toSet()
    }
    val scopeBands = remember(fieldValue.text) {
        JavaScopeHighlighter.findScopeBands(fieldValue.text)
    }

    val syntaxTransformation = remember {
        VisualTransformation { text ->
            TransformedText(
                JavaScopeHighlighter.highlightSyntax(text.text),
                OffsetMapping.Identity
            )
        }
    }

    LaunchedEffect(editorTargetLine, textLayoutResult) {
        val target = editorTargetLine ?: return@LaunchedEffect
        val layout = textLayoutResult ?: return@LaunchedEffect
        val lineIdx = (target - 1).coerceIn(0, (layout.lineCount - 1).coerceAtLeast(0))
        if (lineIdx < layout.lineCount) {
            verticalScroll.animateScrollTo(layout.getLineTop(lineIdx).toInt())
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BlueJColors.EditorBackground)
    ) {
        // File tabs
        if (openFiles.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BlueJColors.WindowChromeBackground)
                    .border(BorderStroke(1.dp, BlueJColors.ToolbarBorder))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                openFiles.forEach { fileName ->
                    val isSelected = fileName == activeFileName
                    val tabShape = RoundedCornerShape(4.dp)
                    Box(
                        modifier = Modifier
                            .background(
                                color = if (isSelected) BlueJColors.White else BlueJColors.ToolbarBackground,
                                shape = tabShape
                            )
                            .border(
                                width = 1.dp,
                                color = if (isSelected) BlueJColors.BlackBorder else BlueJColors.PaneBorder,
                                shape = tabShape
                            )
                            .clickable { onSelectFile(fileName) }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = fileName,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = BlueJColors.BlackBorder
                        )
                    }
                }
            }
        }

        // Inline compile-error banner
        if (activeDiagnostics.isNotEmpty()) {
            val firstError = activeDiagnostics.first()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BlueJColors.EditorErrorBarBackground)
                    .border(BorderStroke(1.dp, BlueJColors.CompileErrorDiagonalStripes))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Line ${firstError.line}: ${firstError.message}",
                    color = BlueJColors.EditorErrorBarText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = onRecompileClick,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BlueJColors.White,
                        contentColor = BlueJColors.EditorErrorBarText
                    ),
                    border = BorderStroke(1.dp, BlueJColors.CompileErrorDiagonalStripes),
                    shape = RoundedCornerShape(BlueJTokens.PaneCornerRadius),
                    modifier = Modifier.heightIn(min = 32.dp)
                ) {
                    Text(text = "Recompile", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Main code editor area with synced line-number gutter + nested scope bands
        val lineCount = remember(fieldValue.text) {
            maxOf(1, fieldValue.text.count { it == '\n' } + 1)
        }

        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(verticalScroll)
                .padding(6.dp)
        ) {
            // Line-number gutter
            Column(
                modifier = Modifier
                    .widthIn(min = 32.dp)
                    .padding(end = 8.dp, top = 6.dp, bottom = 6.dp),
                horizontalAlignment = Alignment.End
            ) {
                for (lineIdx in 0 until lineCount) {
                    val isError = lineIdx in errorLines
                    Text(
                        text = (lineIdx + 1).toString(),
                        style = BlueJCodeTextStyle,
                        color = if (isError) BlueJColors.SyntaxInvalid else BlueJColors.LineNumberText,
                        fontWeight = if (isError) FontWeight.Bold else FontWeight.Normal,
                        textAlign = TextAlign.End
                    )
                }
            }

            // Code field with scope bands drawn behind text using TextLayoutResult line bounds
            Box(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(horizontalScroll)
                    .drawBehind {
                        val layout = textLayoutResult ?: return@drawBehind
                        if (layout.lineCount == 0) return@drawBehind

                        val padTop = 6.dp.toPx()
                        val cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                        val strokeWidth = 1.dp.toPx()
                        val depthStep = 6.dp.toPx()

                        for (band in scopeBands) {
                            val startLine = band.startLine.coerceIn(0, layout.lineCount - 1)
                            val endLine = band.endLine.coerceIn(startLine, layout.lineCount - 1)
                            val top = padTop + layout.getLineTop(startLine)
                            val bottom = padTop + layout.getLineBottom(endLine)
                            val inset = band.depth * depthStep
                            val width = (size.width - inset * 2f).coerceAtLeast(0f)
                            val height = (bottom - top).coerceAtLeast(0f)

                            val (fillColor, borderColor) = when (band.kind) {
                                ScopeKind.CLASS -> BlueJColors.ClassScope to BlueJColors.ClassScopeBorder
                                ScopeKind.METHOD -> BlueJColors.MethodScope to BlueJColors.MethodScopeBorder
                                ScopeKind.SELECTION -> BlueJColors.SelectionScope to BlueJColors.SelectionScopeBorder
                                ScopeKind.LOOP -> BlueJColors.LoopScope to BlueJColors.LoopScopeBorder
                            }

                            drawRoundRect(
                                color = fillColor,
                                topLeft = Offset(inset, top),
                                size = Size(width, height),
                                cornerRadius = cornerRadius
                            )
                            drawRoundRect(
                                color = borderColor,
                                topLeft = Offset(inset, top),
                                size = Size(width, height),
                                cornerRadius = cornerRadius,
                                style = Stroke(width = strokeWidth)
                            )
                        }

                        // Highlight error lines and jump target line
                        val targetIdx = editorTargetLine?.let { it - 1 }
                        val highlightedLines = buildSet {
                            addAll(errorLines)
                            if (targetIdx != null && targetIdx in 0 until layout.lineCount) {
                                add(targetIdx)
                            }
                        }
                        for (errLine in highlightedLines) {
                            if (errLine in 0 until layout.lineCount) {
                                val top = padTop + layout.getLineTop(errLine)
                                val bottom = padTop + layout.getLineBottom(errLine)
                                drawRect(
                                    color = BlueJColors.SyntaxInvalid.copy(alpha = 0.14f),
                                    topLeft = Offset(0f, top),
                                    size = Size(size.width, (bottom - top).coerceAtLeast(0f))
                                )
                            }
                        }
                    }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                BasicTextField(
                    value = fieldValue,
                    onValueChange = { next ->
                        if (next.text != fieldValue.text) {
                            undoStack.add(fieldValue)
                            if (undoStack.size > 50) undoStack.removeAt(0)
                            onContentChange(next.text)
                        }
                        fieldValue = next
                    },
                    textStyle = BlueJCodeTextStyle.copy(color = BlueJColors.BlackBorder),
                    cursorBrush = SolidColor(BlueJColors.SyntaxCaret),
                    visualTransformation = syntaxTransformation,
                    onTextLayout = { textLayoutResult = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Java source code editor" }
                )
            }
        }

        // Quick symbol bar
        if (showSymbolBar) {
            JavaSymbolBar(
                onSymbolClick = { symbol ->
                    if (symbol == "Undo") {
                        if (undoStack.isNotEmpty()) {
                            val previous = undoStack.removeAt(undoStack.lastIndex)
                            fieldValue = previous
                            onContentChange(previous.text)
                        }
                    } else {
                        val insertText = if (symbol == "Tab") "    " else symbol
                        val start = fieldValue.selection.min.coerceIn(0, fieldValue.text.length)
                        val end = fieldValue.selection.max.coerceIn(start, fieldValue.text.length)
                        val updatedText = buildString {
                            append(fieldValue.text, 0, start)
                            append(insertText)
                            append(fieldValue.text, end, fieldValue.text.length)
                        }
                        val nextCursor = start + insertText.length
                        undoStack.add(fieldValue)
                        if (undoStack.size > 50) undoStack.removeAt(0)
                        val nextValue = TextFieldValue(
                            text = updatedText,
                            selection = TextRange(nextCursor)
                        )
                        fieldValue = nextValue
                        onContentChange(updatedText)
                    }
                }
            )
        }
    }
}
