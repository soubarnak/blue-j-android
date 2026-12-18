package dev.bluej.android.ui.diagram

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bluej.android.parser.ClassMetadata
import dev.bluej.android.parser.DependencyEdge
import dev.bluej.android.project.ClassCardModel
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

object BlueJColors {
    val WindowBackground = Color(0xFFE5E5E5)
    val ClassDiagramCanvas = Color(0xFFF9F7F2)
    val ObjectBenchSurface = Color(0xFFEFEDE8)
    val PaneBorder = Color(0xFF808080)
    val TerminalSurface = Color(0xFFFBFBFB)

    val ClassCard = Color(0xFFEFCC95)
    val ClassCardHover = Color(0xFFF5DEC0)
    val UnitTestCard = Color(0xFFA6BF89)
    val PackageCard = Color(0xFFBD85AA)
    val TextCard = Color(0xFFC5CDCE)
    val StripeUncompiled = Color(0xFF9E8B74)
    val StripeError = Color(0xFFAA503C)

    val ObjectPill = Color(0xFFE34747)
    val VmNavy = Color(0xFF000080)
    val VmBorder = Color(0xFFBEBEBE)
    val ResetArrow = Color(0xFF8C8C8C)
    val StopDarkRed = Color(0xFF8B0000)

    val EditorBackground = Color(0xFFFFFFFF)
    val ScopeClass = Color(0xFFE1F8E1)
    val ScopeClassBorder = Color(0xFFBCDABC)
    val ScopeMethod = Color(0xFFFAFAB4)
    val ScopeMethodBorder = Color(0xFFD7D7CD)
    val ScopeSelection = Color(0xFFE9E9F8)
    val ScopeSelectionBorder = Color(0xFFBCBCD2)
    val ScopeLoop = Color(0xFFF8E9F8)
    val ScopeLoopBorder = Color(0xFFD2B1D2)

    val TokenKw1 = Color(0xFF660033)
    val TokenKw2 = Color(0xFFCC0000)
    val TokenKw3 = Color(0xFF006699)
    val TokenString = Color(0xFF006600)
    val TokenJavadoc = Color(0xFF000099)
    val TokenComment = Color(0xFF999999)
    val TokenInvalid = Color(0xFFFF3300)
    val TokenCaret = Color(0xFFFF0064)

    val TerminalStdout = Color(0xFF000000)
    val TerminalStdin = Color(0xFF0000FF)
    val TerminalMethodCall = Color(0xFFA52A2A)
    val TerminalStderr = Color(0xFFFF0000)
    val TerminalLink = Color(0xFFFF6060)

    val FocusRing = Color(0xFF005FCC)
    val StatusBarBg = Color(0xFFD4D4D4)
}

enum class CompileStatus {
    COMPILED,
    UNCOMPILED,
    ERROR
}

data class ClassCardUiState(
    val model: ClassCardModel,
    val compileStatus: CompileStatus = CompileStatus.UNCOMPILED,
    val errorCount: Int = 0,
    val metadata: ClassMetadata? = null
)

@Composable
fun ClassDiagramScreen(
    cards: List<ClassCardUiState>,
    edges: List<DependencyEdge>,
    selectedClassName: String?,
    onSelectClass: (ClassCardUiState) -> Unit,
    onCreateFirstClass: () -> Unit,
    modifier: Modifier = Modifier
) {
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current

    Surface(
        modifier = modifier
            .fillMaxSize()
            .semantics { contentDescription = "Class Diagram Canvas" },
        color = BlueJColors.ClassDiagramCanvas,
        shape = RoundedCornerShape(5.dp),
        border = BorderStroke(1.dp, BlueJColors.PaneBorder)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(5.dp))
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        panX += dragAmount.x
                        panY += dragAmount.y
                    }
                }
        ) {
            if (cards.isEmpty()) {
                EmptyDiagramOverlay(
                    onCreateFirstClass = onCreateFirstClass,
                    modifier = Modifier.align(Alignment.Center)
                )
            } else {
                // Dependency arrows layer
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cardCenters = cards.associate { card ->
                        val cx = with(density) { (card.model.x.dp.toPx() + card.model.width.dp.toPx() / 2f) } + panX
                        val cy = with(density) { (card.model.y.dp.toPx() + card.model.height.dp.toPx() / 2f) } + panY
                        card.model.name to Offset(cx, cy)
                    }
                    for (edge in edges) {
                        val start = cardCenters[edge.from()] ?: continue
                        val end = cardCenters[edge.to()] ?: continue
                        if (start != end) {
                            drawDependencyArrow(start, end, edge.kind())
                        }
                    }
                }

                // Class cards layer
                for (card in cards) {
                    val xPx = with(density) { card.model.x.dp.toPx() } + panX
                    val yPx = with(density) { card.model.y.dp.toPx() } + panY
                    ClassCardItem(
                        card = card,
                        selected = card.model.name == selectedClassName,
                        onClick = { onSelectClass(card) },
                        modifier = Modifier.offset {
                            IntOffset(xPx.roundToInt(), yPx.roundToInt())
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyDiagramOverlay(
    onCreateFirstClass: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "No classes in this project",
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF222222),
            textAlign = TextAlign.Center
        )
        Text(
            text = "Tap + Class (or New Class...) to create your first Java class, or import an existing BlueJ project.",
            fontSize = 12.sp,
            color = Color(0xFF555555),
            textAlign = TextAlign.Center
        )
        Button(
            onClick = onCreateFirstClass,
            colors = ButtonDefaults.buttonColors(
                containerColor = BlueJColors.ClassCard,
                contentColor = Color.Black
            ),
            border = BorderStroke(1.dp, Color.Black),
            shape = RoundedCornerShape(5.dp),
            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
        ) {
            Text(
                text = "+ Create First Class",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun ClassCardItem(
    card: ClassCardUiState,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val baseColor = when (card.model.type) {
        "UnitTestTarget" -> BlueJColors.UnitTestCard
        "PackageTarget" -> BlueJColors.PackageCard
        "ReadmeTarget" -> BlueJColors.TextCard
        else -> BlueJColors.ClassCard
    }
    val stereotype = when {
        card.model.type == "InterfaceTarget" || card.metadata?.kind() == "interface" -> "<<interface>>"
        card.model.type == "EnumTarget" || card.metadata?.kind() == "enum" -> "<<enum>>"
        card.model.type == "UnitTestTarget" || card.metadata?.kind() == "unit_test" -> "<<unit test>>"
        else -> null
    }
    val statusText = when (card.compileStatus) {
        CompileStatus.COMPILED -> "compiled"
        CompileStatus.UNCOMPILED -> "uncompiled"
        CompileStatus.ERROR -> "${card.errorCount} error"
    }
    val borderWidth = if (selected) 3.dp else 1.dp

    Box(
        modifier = modifier
            .size(
                width = card.model.width.coerceAtLeast(110).dp,
                height = card.model.height.coerceAtLeast(68).dp
            )
            .clip(RoundedCornerShape(4.dp))
            .background(baseColor)
            .border(borderWidth, Color.Black, RoundedCornerShape(4.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = "Class ${card.model.name}, $statusText"
            }
    ) {
        if (card.compileStatus != CompileStatus.COMPILED) {
            val stripeColor = if (card.compileStatus == CompileStatus.ERROR) {
                BlueJColors.StripeError
            } else {
                BlueJColors.StripeUncompiled
            }
            Canvas(modifier = Modifier.fillMaxSize()) {
                val step = 10.dp.toPx()
                val stroke = 3.dp.toPx()
                var x = -size.height
                while (x < size.width + size.height) {
                    drawLine(
                        color = stripeColor.copy(alpha = 0.55f),
                        start = Offset(x, size.height),
                        end = Offset(x + size.height, 0f),
                        strokeWidth = stroke
                    )
                    x += step
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (stereotype != null) {
                Text(
                    text = stereotype,
                    fontSize = 10.sp,
                    color = Color(0xFF222222),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = card.model.name,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Color.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (card.compileStatus == CompileStatus.ERROR && card.errorCount > 0) {
                Spacer(modifier = Modifier.height(2.dp))
                Box(
                    modifier = Modifier
                        .background(BlueJColors.StopDarkRed, RoundedCornerShape(3.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = "${card.errorCount} error",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawDependencyArrow(start: Offset, end: Offset, kind: String) {
    val angle = atan2(end.y - start.y, end.x - start.x)
    val shorten = 38.dp.toPx()
    val dx = end.x - start.x
    val dy = end.y - start.y
    val dist = kotlin.math.hypot(dx, dy)
    if (dist <= shorten * 1.5f) return

    val tipX = end.x - cos(angle) * shorten
    val tipY = end.y - sin(angle) * shorten
    val tailX = start.x + cos(angle) * shorten
    val tailY = start.y + sin(angle) * shorten

    val isDashed = kind == "implements" || kind == "uses"
    val pathEffect = if (isDashed) PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f) else null

    drawLine(
        color = Color(0xFF333333),
        start = Offset(tailX, tailY),
        end = Offset(tipX, tipY),
        strokeWidth = 1.5.dp.toPx(),
        pathEffect = pathEffect
    )

    val headLen = 10.dp.toPx()
    val headAngle = Math.PI / 6.0
    val p1 = Offset(
        (tipX - headLen * cos(angle - headAngle)).toFloat(),
        (tipY - headLen * sin(angle - headAngle)).toFloat()
    )
    val p2 = Offset(
        (tipX - headLen * cos(angle + headAngle)).toFloat(),
        (tipY - headLen * sin(angle + headAngle)).toFloat()
    )

    if (kind == "extends" || kind == "implements") {
        val path = Path().apply {
            moveTo(tipX, tipY)
            lineTo(p1.x, p1.y)
            lineTo(p2.x, p2.y)
            close()
        }
        drawPath(path, color = BlueJColors.ClassDiagramCanvas)
        drawPath(path, color = Color(0xFF333333), style = Stroke(width = 1.5.dp.toPx()))
    } else {
        drawLine(color = Color(0xFF333333), start = Offset(tipX, tipY), end = p1, strokeWidth = 1.5.dp.toPx())
        drawLine(color = Color(0xFF333333), start = Offset(tipX, tipY), end = p2, strokeWidth = 1.5.dp.toPx())
    }
}
