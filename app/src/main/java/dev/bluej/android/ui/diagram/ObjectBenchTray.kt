package dev.bluej.android.ui.diagram

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class ObjectInstanceUi(
    val name: String,
    val className: String
)

@Composable
fun ObjectBenchTray(
    instances: List<ObjectInstanceUi>,
    collapsible: Boolean,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onClickInstance: (ObjectInstanceUi) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = BlueJColors.ObjectBenchSurface,
        shape = RoundedCornerShape(5.dp),
        border = BorderStroke(1.dp, BlueJColors.PaneBorder)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .then(
                        if (collapsible) {
                            Modifier.clickable(role = Role.Button, onClick = onToggleExpand)
                        } else {
                            Modifier
                        }
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .semantics {
                        contentDescription = "Object Bench with ${instances.size} instances"
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Object Bench (${instances.size})",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF1A1A1A)
                )
                if (collapsible) {
                    Text(
                        text = if (expanded) "Hide" else "Show",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFF444444)
                    )
                }
            }

            if (!collapsible || expanded) {
                if (instances.isEmpty()) {
                    Text(
                        text = "No instances yet. Tap a class card to instantiate.",
                        fontSize = 12.sp,
                        color = Color(0xFF555555),
                        modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        for (instance in instances) {
                            ObjectBenchPill(
                                instance = instance,
                                onClick = { onClickInstance(instance) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ObjectBenchPill(
    instance: ObjectInstanceUi,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 88.dp, minHeight = 48.dp)
            .shadow(3.dp, shape)
            .clip(shape)
            .background(BlueJColors.ObjectPill)
            .border(1.5.dp, Color.Black, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .semantics {
                contentDescription = "Object ${instance.name} of class ${instance.className}"
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "${instance.name}:\n${instance.className}",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            textAlign = TextAlign.Center,
            lineHeight = 15.sp
        )
    }
}
