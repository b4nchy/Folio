package app.folio.viewer.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.folio.viewer.data.DocFile
import app.folio.viewer.data.DocType
import app.folio.viewer.ui.components.FileBadge
import app.folio.viewer.ui.theme.Motion
import app.folio.viewer.util.formatLongDate
import app.folio.viewer.util.formatSize

/** First run: explain why we need access, with a calm floating illustration. */
@Composable
fun Onboarding(onAllow: () -> Unit, onPick: () -> Unit) {
    val t = rememberInfiniteTransition(label = "float")
    val float by t.animateFloat(
        initialValue = -1f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "float",
    )
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        Box(Modifier.size(220.dp), contentAlignment = Alignment.Center) {
            val cards = listOf(
                Triple(DocType.WORD, -64f, -10f),
                Triple(DocType.EXCEL, 64f, -18f),
                Triple(DocType.POWERPOINT, -40f, 58f),
                Triple(DocType.PDF, 46f, 52f),
            )
            cards.forEachIndexed { i, (type, x, y) ->
                val phase = if (i % 2 == 0) float else -float
                Box(
                    Modifier
                        .offset(x.dp, (y + phase * 6f).dp)
                        .graphicsLayer { rotationZ = x / 9f + phase * 2f }
                        .shadow(10.dp, RoundedCornerShape(22.dp))
                        .clip(RoundedCornerShape(22.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                        .padding(14.dp),
                ) {
                    FileBadge(type, size = 52.dp)
                }
            }
        }
        Spacer(Modifier.height(40.dp))
        Text(
            "All your documents,\none tap away",
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "Folio finds the PDFs, Word, Excel and PowerPoint files on your phone so you can open them instantly. Your files never leave your phone.",
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))
        Button(
            onClick = onAllow,
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(28.dp),
        ) {
            Text("Allow access to files", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onPick, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text("Just open one file", style = MaterialTheme.typography.titleSmall)
        }
        Row(
            Modifier.padding(top = 8.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(Icons.Rounded.Lock, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(6.dp))
            Text("Folio has no internet access", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Placeholder rows that shimmer while the phone is scanned. */
@Composable
fun LoadingList() {
    val t = rememberInfiniteTransition(label = "shimmer")
    val alpha by t.animateFloat(
        0.45f, 0.9f,
        infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse),
        label = "alpha",
    )
    val block = MaterialTheme.colorScheme.surfaceContainerHigh
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(top = 20.dp)) {
        Box(Modifier.padding(start = 24.dp).size(120.dp, 36.dp).clip(RoundedCornerShape(10.dp)).background(block))
        Spacer(Modifier.height(10.dp))
        Box(Modifier.padding(start = 24.dp).size(190.dp, 14.dp).clip(RoundedCornerShape(7.dp)).background(block))
        Spacer(Modifier.height(24.dp))
        Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(56.dp).clip(RoundedCornerShape(28.dp)).background(block))
        Spacer(Modifier.height(24.dp))
        repeat(8) {
            Row(
                Modifier.padding(horizontal = 20.dp, vertical = 10.dp).graphicsLayer { this.alpha = alpha },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(block))
                Spacer(Modifier.width(14.dp))
                Column {
                    Box(Modifier.size((150 + (it * 37) % 90).dp, 14.dp).clip(RoundedCornerShape(7.dp)).background(block))
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.size(110.dp, 10.dp).clip(RoundedCornerShape(5.dp)).background(block))
                }
            }
        }
    }
}

/** Floating bar at the bottom while files are being picked. Hidden when [count] is 0. */
@Composable
fun SelectionBar(count: Int, onClose: () -> Unit, onAll: () -> Unit, onDelete: () -> Unit, modifier: Modifier = Modifier) {
    // Keeps the last number on screen while the bar slides away.
    var shown by remember { mutableIntStateOf(1) }
    if (count > 0) shown = count
    AnimatedVisibility(
        visible = count > 0,
        enter = slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it } + fadeIn(),
        exit = slideOutVertically(tween(Motion.Short, easing = Motion.EmphasizedAccelerate)) { it } + fadeOut(tween(Motion.Short)),
        modifier = modifier,
    ) {
        Surface(
            shape = RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            shadowElevation = 6.dp,
            modifier = Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 16.dp).fillMaxWidth(),
        ) {
            Row(Modifier.height(64.dp).padding(start = 8.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Cancel selection") }
                Text(
                    "$shown selected",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    modifier = Modifier.weight(1f).padding(start = 4.dp),
                )
                IconButton(onClick = onAll) { Icon(Icons.Rounded.SelectAll, "Select all") }
                Spacer(Modifier.width(4.dp))
                Button(
                    onClick = onDelete,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Icon(Icons.Rounded.DeleteOutline, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Delete")
                }
            }
        }
    }
}

@Composable
fun FileInfoSheet(doc: DocFile, onDismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FileBadge(doc.type, size = 52.dp)
                Spacer(Modifier.width(16.dp))
                Text(doc.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(20.dp))
            InfoLine("Type", doc.type.label + " (." + doc.name.substringAfterLast('.', "").lowercase() + ")")
            InfoLine("Size", formatSize(doc.size).ifBlank { "Unknown" })
            InfoLine("Modified", formatLongDate(doc.modified))
            doc.path?.let { InfoLine("Location", it.substringBeforeLast('/')) }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                colors = ButtonDefaults.filledTonalButtonColors(),
            ) { Text("Done") }
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Column(Modifier.padding(vertical = 8.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(2.dp))
        Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}
