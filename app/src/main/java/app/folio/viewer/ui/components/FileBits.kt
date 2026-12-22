package app.folio.viewer.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.folio.viewer.data.DocFile
import app.folio.viewer.data.DocType
import app.folio.viewer.ui.docContainer
import app.folio.viewer.ui.sharedPiece
import app.folio.viewer.ui.theme.color
import app.folio.viewer.ui.theme.icon
import app.folio.viewer.ui.viewer.rememberPdfThumbnail
import app.folio.viewer.util.formatShortDate
import app.folio.viewer.util.formatSize

/** Rounded tile with the file type's icon, tinted in its brand color. */
@Composable
fun FileBadge(type: DocType, modifier: Modifier = Modifier, size: Dp = 44.dp) {
    val tint = type.color()
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.32f))
            .background(tint.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(type.icon, contentDescription = type.label, tint = tint, modifier = Modifier.size(size * 0.55f))
    }
}

/** Gentle press-down scale used on tappable cards. */
@Composable
fun pressScale(source: MutableInteractionSource): Float {
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.97f else 1f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "press")
    return s
}

@Composable
fun FileRow(
    doc: DocFile,
    sharedKey: String,
    onClick: () -> Unit,
    onShare: () -> Unit,
    onOpenWith: () -> Unit,
    onInfo: () -> Unit,
    onDelete: () -> Unit,
    /** Ticks or unticks this file. */
    onSelect: () -> Unit,
    /** True while files are being picked: a tap ticks instead of opening. */
    selecting: Boolean,
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    val source = remember { MutableInteractionSource() }
    val scale = pressScale(source)
    var menu by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val background by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
        label = "selected",
    )
    Surface(
        color = background,
        shape = RoundedCornerShape(20.dp),
        modifier = modifier
            .semantics { if (selecting) this.selected = selected }
            .padding(horizontal = 8.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .docContainer(sharedKey)
            .clip(RoundedCornerShape(20.dp))
            .combinedClickable(
                interactionSource = source,
                indication = androidx.compose.material3.ripple(),
                onClick = if (selecting) onSelect else onClick,
                onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onSelect() },
            ),
    ) {
        Row(Modifier.padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            FileBadge(doc.type, Modifier.sharedPiece("badge-$sharedKey"))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    doc.name.substringBeforeLast('.'),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    listOfNotNull(
                        doc.name.substringAfterLast('.', "").uppercase().ifBlank { null },
                        formatSize(doc.size).ifBlank { null },
                        formatShortDate(doc.modified).ifBlank { null },
                        doc.folder,
                    ).joinToString("  ·  "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Crossfade(selecting, label = "trailing") { picking ->
                if (picking) {
                    // The whole row is the button; this only shows the state.
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        Icon(
                            if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                            contentDescription = null,
                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        )
                    }
                } else {
                    Box {
                        IconButton(onClick = { menu = true }) {
                            Icon(Icons.Rounded.MoreVert, "More options", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        FileMenu(
                            menu,
                            onDismiss = { menu = false },
                            onSelect = onSelect,
                            onShare = onShare,
                            onOpenWith = onOpenWith,
                            onInfo = onInfo,
                            onDelete = onDelete,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FileMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onSelect: () -> Unit,
    onShare: () -> Unit,
    onOpenWith: () -> Unit,
    onInfo: () -> Unit,
    onDelete: () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss, shape = RoundedCornerShape(16.dp)) {
        DropdownMenuItem(
            text = { Text("Select") },
            leadingIcon = { Icon(Icons.Rounded.CheckCircleOutline, null) },
            onClick = { onDismiss(); onSelect() },
        )
        DropdownMenuItem(
            text = { Text("Share") },
            leadingIcon = { Icon(Icons.Rounded.Share, null) },
            onClick = { onDismiss(); onShare() },
        )
        DropdownMenuItem(
            text = { Text("Open with…") },
            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) },
            onClick = { onDismiss(); onOpenWith() },
        )
        DropdownMenuItem(
            text = { Text("File info") },
            leadingIcon = { Icon(Icons.Rounded.Info, null) },
            onClick = { onDismiss(); onInfo() },
        )
        DeleteMenuItem(onClick = { onDismiss(); onDelete() })
    }
}

/** Card in the "Recent" row: page preview for PDFs, a big badge for the rest. Long press opens its menu. */
@Composable
fun RecentCard(
    doc: DocFile,
    sharedKey: String,
    onClick: () -> Unit,
    onForget: () -> Unit,
    /** Null when Folio can't delete this file. */
    onDelete: (() -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val fade by animateFloatAsState(if (enabled) 1f else 0.38f, label = "enabled")
    var menu by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val source = remember { MutableInteractionSource() }
    val scale = pressScale(source)
    val widthPx = with(LocalDensity.current) { 132.dp.roundToPx() }
    val thumb by rememberPdfThumbnail(doc, widthPx)
    val tint = doc.type.color()
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(22.dp),
        modifier = modifier
            .width(132.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = fade }
            .docContainer(sharedKey, cornerRadius = 22)
            .clip(RoundedCornerShape(22.dp))
            .combinedClickable(
                interactionSource = source,
                indication = androidx.compose.material3.ripple(),
                enabled = enabled,
                onClick = onClick,
                onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); menu = true },
            ),
    ) {
        DropdownMenu(menu, onDismissRequest = { menu = false }, shape = RoundedCornerShape(16.dp)) {
            DropdownMenuItem(
                text = { Text("Remove from Recent") },
                leadingIcon = { Icon(Icons.Rounded.Close, null) },
                onClick = { menu = false; onForget() },
            )
            if (onDelete != null) DeleteMenuItem(onClick = { menu = false; onDelete() })
        }
        Column {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(112.dp)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(tint.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center,
            ) {
                FileBadge(doc.type, size = 48.dp)
                val shown by animateFloatAsState(if (thumb != null) 1f else 0f, tween(300), label = "thumb")
                thumb?.let {
                    Image(
                        it.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = shown },
                    )
                }
            }
            Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 12.dp)) {
                Text(
                    doc.name.substringBeforeLast('.'),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 2,
                    minLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(6.dp).clip(RoundedCornerShape(3.dp)).background(tint))
                    Spacer(Modifier.width(6.dp))
                    Text(doc.type.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
