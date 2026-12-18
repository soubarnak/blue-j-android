package dev.bluej.android.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bluej.android.ui.theme.BlueJColors

/**
 * Quick-insert Java symbols shown above the soft keyboard on mobile screens.
 */
val JavaQuickSymbols: List<String> = listOf(
    "{",
    "}",
    "(",
    ")",
    ";",
    ".",
    "\"",
    "=",
    "Tab",
    "Undo"
)

@Composable
fun JavaSymbolBar(
    onSymbolClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    symbols: List<String> = JavaQuickSymbols
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(BlueJColors.WindowChromeBackground)
            .border(BorderStroke(1.dp, BlueJColors.SymbolBarBorder))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        symbols.forEach { symbol ->
            val shape = RoundedCornerShape(4.dp)
            Box(
                modifier = Modifier
                    .widthIn(min = 38.dp)
                    .height(38.dp)
                    .clip(shape)
                    .background(BlueJColors.White)
                    .border(1.dp, BlueJColors.ControlBorder, shape)
                    .clickable { onSymbolClick(symbol) }
                    .semantics { contentDescription = "Insert $symbol" }
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = symbol,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = BlueJColors.BlackBorder
                )
            }
        }
    }
}
