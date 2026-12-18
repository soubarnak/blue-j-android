package dev.bluej.android.ui.terminal

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bluej.android.runner.StackFrameRef
import dev.bluej.android.runner.TerminalEvent
import dev.bluej.android.ui.theme.BlueJColors
import dev.bluej.android.ui.theme.BlueJTokens

@Composable
fun TerminalScreen(
    events: List<TerminalEvent>,
    onClearClick: () -> Unit,
    onStopClick: () -> Unit,
    onSendStdin: (String) -> Unit,
    onStackFrameClick: (StackFrameRef) -> Unit,
    modifier: Modifier = Modifier
) {
    var stdinInput by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(events.size) {
        if (events.isNotEmpty()) {
            listState.animateScrollToItem(events.lastIndex)
        }
    }

    val submitStdin = {
        val line = stdinInput
        if (line.isNotEmpty()) {
            onSendStdin(line)
            stdinInput = ""
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BlueJColors.TerminalSurface)
    ) {
        // Terminal toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(BlueJColors.ToolbarBackground)
                .border(BorderStroke(1.dp, BlueJColors.ToolbarBorder))
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "BlueJ Terminal Window",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = BlueJColors.BlackBorder
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(
                    onClick = onClearClick,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BlueJColors.White,
                        contentColor = BlueJColors.BlackBorder
                    ),
                    border = BorderStroke(1.dp, BlueJColors.ControlBorder),
                    shape = RoundedCornerShape(BlueJTokens.PaneCornerRadius),
                    modifier = Modifier.heightIn(min = 32.dp)
                ) {
                    Text(text = "Clear", fontSize = 11.sp)
                }

                Button(
                    onClick = onStopClick,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BlueJColors.StopOctagonButton,
                        contentColor = BlueJColors.White
                    ),
                    border = BorderStroke(1.dp, BlueJColors.BlackBorder),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .heightIn(min = 32.dp)
                        .semantics { contentDescription = "Stop running code" }
                ) {
                    Text(text = "STOP", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Scrollable terminal log
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(BlueJColors.TerminalSurface)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            items(events) { event ->
                val color = when (event.kind) {
                    TerminalEvent.Kind.STDOUT -> BlueJColors.TerminalStdout
                    TerminalEvent.Kind.STDIN_ECHO -> BlueJColors.TerminalStdinEcho
                    TerminalEvent.Kind.METHOD_CALL -> BlueJColors.TerminalMethodCallRecord
                    TerminalEvent.Kind.STDERR -> BlueJColors.TerminalStderr
                    TerminalEvent.Kind.STACK_FRAME -> BlueJColors.TerminalStackTraceLink
                }

                val frame = event.stackFrame
                if (event.kind == TerminalEvent.Kind.STACK_FRAME && frame != null) {
                    Text(
                        text = event.text,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = color,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onStackFrameClick(frame) }
                            .padding(vertical = 2.dp)
                    )
                } else {
                    Text(
                        text = event.text,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = color,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Live stdin bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(BlueJColors.TerminalInputBarBackground)
                .border(BorderStroke(1.dp, BlueJColors.ToolbarBorder))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val inputShape = RoundedCornerShape(4.dp)
            BasicTextField(
                value = stdinInput,
                onValueChange = { stdinInput = it },
                singleLine = true,
                textStyle = TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    color = BlueJColors.BlackBorder
                ),
                cursorBrush = SolidColor(BlueJColors.SyntaxCaret),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submitStdin() }),
                decorationBox = { innerTextField ->
                    if (stdinInput.isEmpty()) {
                        Text(
                            text = "Send stdin line to running program...",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            color = BlueJColors.LineNumberText
                        )
                    }
                    innerTextField()
                },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 38.dp)
                    .background(BlueJColors.White, inputShape)
                    .border(1.dp, BlueJColors.ControlBorder, inputShape)
                    .padding(horizontal = 8.dp, vertical = 8.dp)
                    .semantics { contentDescription = "Terminal standard input" }
            )

            Button(
                onClick = submitStdin,
                colors = ButtonDefaults.buttonColors(
                    containerColor = BlueJColors.White,
                    contentColor = BlueJColors.BlackBorder
                ),
                border = BorderStroke(1.dp, BlueJColors.ControlBorder),
                shape = RoundedCornerShape(4.dp),
                modifier = Modifier.heightIn(min = 38.dp)
            ) {
                Text(text = "Send", fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}
