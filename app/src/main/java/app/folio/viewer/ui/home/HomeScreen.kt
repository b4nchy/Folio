package app.folio.viewer.ui.home

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.folio.viewer.AppViewModel
import app.folio.viewer.data.DocFile
import app.folio.viewer.data.DocType
import app.folio.viewer.data.SortOrder
import app.folio.viewer.ui.components.FileBadge
import app.folio.viewer.ui.components.FileRow
import app.folio.viewer.ui.components.RecentCard
import app.folio.viewer.ui.components.rememberDeleteFlow
import app.folio.viewer.ui.theme.Motion
import app.folio.viewer.ui.theme.color
import app.folio.viewer.util.dateBucket
import kotlinx.coroutines.launch

private val PickerMimeTypes = arrayOf(
    "application/pdf",
    "application/msword",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.ms-excel",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "application/vnd.oasis.opendocument.spreadsheet",
    "text/csv",
    "text/comma-separated-values",
    "application/vnd.ms-powerpoint",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    "text/plain",
    "application/octet-stream",
)

@Composable
fun HomeScreen(vm: AppViewModel, onOpen: (DocFile, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var infoFor by remember { mutableStateOf<DocFile?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            vm.repo.persistAccess(uri)
            val doc = vm.repo.describe(uri)
            if (doc != null) onOpen(doc, null) else snackbar.showSnackbar("Folio can't open this kind of file")
        }
    }
    val legacyPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.onResume() }

    fun requestAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val pkg = Uri.parse("package:${context.packageName}")
            try {
                context.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, pkg))
            } catch (_: ActivityNotFoundException) {
                context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            legacyPermission.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
        }
    }

    fun launch(intent: Intent) {
        try { context.startActivity(intent) } catch (_: ActivityNotFoundException) {
            scope.launch { snackbar.showSnackbar("No app found for that") }
        }
    }

    val askDelete = rememberDeleteFlow(vm, onDeleted = vm::clearSelection)
    val selecting = vm.selected.isNotEmpty()
    BackHandler(enabled = selecting) { vm.clearSelection() }
    val pendingDelete = vm.pendingDelete
    LaunchedEffect(pendingDelete) {
        // Stays up for exactly as long as Undo works: the effect is cancelled once the delete is final.
        if (pendingDelete.isNotEmpty()) {
            val result = snackbar.showSnackbar(
                "Deleted ${pendingDelete.summary()}",
                actionLabel = "Undo",
                duration = SnackbarDuration.Indefinite,
            )
            if (result == SnackbarResult.ActionPerformed) vm.undoDelete()
        }
    }
    val deleteFailed = vm.deleteFailed
    LaunchedEffect(deleteFailed) {
        if (deleteFailed.isNotEmpty()) {
            snackbar.showSnackbar("Couldn't delete ${deleteFailed.summary()}", duration = SnackbarDuration.Long)
            vm.deleteFailed = emptyList()
        }
    }

    val listState = rememberLazyListState()
    val fabExpanded by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets(0),
        snackbarHost = {
            // Sits above the selection bar while that is showing.
            SnackbarHost(snackbar, Modifier.navigationBarsPadding().padding(bottom = if (selecting) 84.dp else 0.dp))
        },
        floatingActionButton = {
            AnimatedVisibility(
                visible = vm.hasAccess && !selecting,
                enter = scaleIn(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(),
                exit = scaleOut() + fadeOut(),
            ) {
                ExtendedFloatingActionButton(
                    onClick = { picker.launch(PickerMimeTypes) },
                    expanded = fabExpanded,
                    icon = { Icon(Icons.Rounded.FolderOpen, null) },
                    text = { Text("Browse") },
                    modifier = Modifier.navigationBarsPadding(),
                )
            }
        },
    ) { padding ->
        AnimatedContent(
            targetState = when {
                !vm.hasAccess -> HomeState.NoAccess
                vm.loading -> HomeState.Loading
                else -> HomeState.Ready
            },
            transitionSpec = {
                fadeIn(tween(Motion.Medium, easing = Motion.EmphasizedDecelerate)) togetherWith fadeOut(tween(Motion.Short))
            },
            label = "home",
            modifier = Modifier.padding(padding),
        ) { state ->
            when (state) {
                HomeState.NoAccess -> Onboarding(onAllow = ::requestAccess, onPick = { picker.launch(PickerMimeTypes) })
                HomeState.Loading -> LoadingList()
                HomeState.Ready -> PullToRefreshBox(
                    isRefreshing = vm.refreshing,
                    onRefresh = { vm.refresh() },
                    modifier = Modifier.fillMaxSize().statusBarsPadding(),
                ) {
                    FileList(
                        vm = vm,
                        selecting = selecting,
                        listState = listState,
                        onOpen = onOpen,
                        onShare = { launch(vm.repo.shareIntent(it)) },
                        onOpenWith = { launch(vm.repo.openWithIntent(it)) },
                        onInfo = { infoFor = it },
                        onDelete = { askDelete(listOf(it)) },
                    )
                    SelectionBar(
                        count = vm.selected.size,
                        onClose = vm::clearSelection,
                        onAll = vm::toggleAllVisible,
                        onDelete = { askDelete(vm.selected) },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }
    }

    infoFor?.let { doc -> FileInfoSheet(doc, onDismiss = { infoFor = null }) }
}

private fun List<DocFile>.summary(): String = if (size == 1) "“${first().name.shortened()}”" else "$size files"

/** Keeps long file names from filling the snackbar. */
private fun String.shortened(max: Int = 32): String = if (length <= max) this else take(max - 1).trimEnd() + "…"

private enum class HomeState { NoAccess, Loading, Ready }

@Composable
private fun FileList(
    vm: AppViewModel,
    selecting: Boolean,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onOpen: (DocFile, String?) -> Unit,
    onShare: (DocFile) -> Unit,
    onOpenWith: (DocFile) -> Unit,
    onInfo: (DocFile) -> Unit,
    onDelete: (DocFile) -> Unit,
) {
    val files = vm.visibleFiles
    val showRecents = vm.recents.isNotEmpty() && vm.query.isBlank() && vm.filter == null
    val focus = LocalFocusManager.current
    val selectedKeys = vm.selected.mapTo(HashSet()) { it.key }
    val row: @Composable (DocFile, Modifier) -> Unit = { doc, modifier ->
        val shared = "list-${doc.key}"
        FileRow(
            doc, shared,
            onClick = { onOpen(doc, shared) },
            onShare = { onShare(doc) },
            onOpenWith = { onOpenWith(doc) },
            onInfo = { onInfo(doc) },
            onDelete = { onDelete(doc) },
            onSelect = { focus.clearFocus(); vm.toggleSelected(doc) },
            selecting = selecting,
            selected = doc.key in selectedKeys,
            modifier = modifier,
        )
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(bottom = 112.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "header", contentType = "header") {
            Header(vm)
        }
        item(key = "search", contentType = "search") {
            SearchField(vm.query, onChange = { vm.query = it }, onDone = { focus.clearFocus() })
        }
        stickyHeader(key = "chips", contentType = "chips") {
            FilterChips(vm)
        }
        if (showRecents) {
            item(key = "recents-title", contentType = "section") {
                SectionTitle("Recent", action = "Clear", onAction = { vm.clearRecents() }, modifier = Modifier.animateItem())
            }
            item(key = "recents", contentType = "recents") {
                // Newly opened files go to the front: bring the row back to the start.
                val rowState = rememberLazyListState()
                val newest = vm.recents.firstOrNull()?.key
                LaunchedEffect(newest) { rowState.animateScrollToItem(0) }
                LazyRow(
                    state = rowState,
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.animateItem().padding(bottom = 8.dp),
                ) {
                    items(vm.recents, key = { it.key }) { doc ->
                        val shared = "recent-${doc.key}"
                        RecentCard(
                            doc, shared,
                            onClick = { onOpen(doc, shared) },
                            onForget = { vm.forgetRecent(doc) },
                            onDelete = if (doc.path != null) ({ onDelete(doc) }) else null,
                            modifier = Modifier.animateItem(),
                            enabled = !selecting,
                        )
                    }
                }
            }
        }

        if (files.isEmpty()) {
            item(key = "empty", contentType = "empty") {
                EmptyState(
                    searching = vm.query.isNotBlank(),
                    type = vm.filter,
                    modifier = Modifier.animateItem(),
                )
            }
        } else if (vm.sort == SortOrder.DATE) {
            var lastBucket: String? = null
            files.forEach { doc ->
                val bucket = dateBucket(doc.modified)
                if (bucket != lastBucket) {
                    lastBucket = bucket
                    item(key = "bucket-$bucket", contentType = "section") {
                        SectionTitle(bucket, modifier = Modifier.animateItem())
                    }
                }
                item(key = doc.key, contentType = "file") {
                    row(doc, Modifier.animateItem())
                }
            }
        } else {
            item(key = "all-title", contentType = "section") {
                SectionTitle("All documents", modifier = Modifier.animateItem())
            }
            items(files, key = { it.key }, contentType = { "file" }) { doc ->
                row(doc, Modifier.animateItem())
            }
        }
        item(key = "nav-space") { Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars)) }
    }
}

@Composable
private fun Header(vm: AppViewModel) {
    var sortMenu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 20.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Folio", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onSurface)
            val n = vm.files.size
            Text(
                if (n == 1) "1 document on this phone" else "$n documents on this phone",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box {
            IconButton(onClick = { sortMenu = true }) {
                Icon(Icons.AutoMirrored.Rounded.Sort, "Sort", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            DropdownMenu(sortMenu, onDismissRequest = { sortMenu = false }, shape = RoundedCornerShape(16.dp)) {
                Text(
                    "Sort by",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                SortOrder.entries.forEach { order ->
                    DropdownMenuItem(
                        text = { Text(order.label) },
                        trailingIcon = { if (vm.sort == order) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary) },
                        onClick = { vm.changeSort(order); sortMenu = false },
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit, onDone: () -> Unit) {
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { onDone() }),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        decorationBox = { inner ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(start = 18.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(14.dp))
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) {
                        Text("Search documents", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    inner()
                }
                AnimatedVisibility(value.isNotEmpty(), enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
                    IconButton(onClick = { onChange("") }) { Icon(Icons.Rounded.Close, "Clear search") }
                }
            }
        },
    )
}

@Composable
private fun FilterChips(vm: AppViewModel) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = vm.filter == null,
            onClick = { vm.filter = null },
            label = { Text("All") },
            shape = RoundedCornerShape(12.dp),
        )
        listOf(DocType.PDF, DocType.WORD, DocType.EXCEL, DocType.POWERPOINT).forEach { type ->
            val count = vm.counts[type] ?: 0
            val tint = type.color()
            FilterChip(
                selected = vm.filter == type,
                onClick = { vm.filter = if (vm.filter == type) null else type },
                label = { Text(if (count > 0) "${type.label}  $count" else type.label) },
                leadingIcon = {
                    Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(tint))
                },
                shape = RoundedCornerShape(12.dp),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = tint.copy(alpha = 0.16f),
                    selectedLabelColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 16.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        if (action != null && onAction != null) {
            TextButton(onClick = onAction, contentPadding = PaddingValues(horizontal = 12.dp)) { Text(action) }
        }
    }
}

@Composable
private fun EmptyState(searching: Boolean, type: DocType?, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (searching) {
            Icon(Icons.Rounded.SearchOff, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            FileBadge(type ?: DocType.PDF, size = 64.dp)
        }
        Spacer(Modifier.height(16.dp))
        Text(
            when {
                searching -> "No matches"
                type != null -> "No ${type.label} files yet"
                else -> "No documents found"
            },
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            if (searching) "Try a different name." else "Files you download or receive will show up here. Tap Browse to open one from anywhere.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
