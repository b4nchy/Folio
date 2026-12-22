package app.folio.viewer.ui.viewer

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Numbers
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import app.folio.viewer.AppViewModel
import app.folio.viewer.data.DocFile
import app.folio.viewer.data.DocType
import app.folio.viewer.ui.LocalNavScope
import app.folio.viewer.ui.components.DeleteMenuItem
import app.folio.viewer.ui.components.FileBadge
import app.folio.viewer.ui.components.rememberDeleteFlow
import app.folio.viewer.ui.docContainer
import app.folio.viewer.ui.home.FileInfoSheet
import app.folio.viewer.ui.sharedPiece
import app.folio.viewer.ui.theme.Motion
import app.folio.viewer.util.formatSize
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private sealed interface Phase {
    data object Loading : Phase
    data object Ready : Phase
    data class Failed(val message: String) : Phase
}

private val BarHeight = 64.dp

@Composable
fun ViewerScreen(vm: AppViewModel, docKey: String, sharedKey: String?, onBack: () -> Unit) {
    val resolved by produceState<Pair<Boolean, DocFile?>>(false to vm.lookup(docKey), docKey) {
        value = true to (value.second ?: vm.resolve(docKey))
    }
    val doc = resolved.second

    Box(
        Modifier
            .fillMaxSize()
            .docContainer(sharedKey, cornerRadius = 24)
            .background(MaterialTheme.colorScheme.surfaceContainer),
    ) {
        when {
            doc != null -> ViewerContent(vm, doc, sharedKey, onBack)
            resolved.first -> Failure(
                message = "This file is no longer available.",
                onBack = onBack,
                onOpenWith = null,
            )
        }
    }
}

@Composable
private fun ViewerContent(vm: AppViewModel, doc: DocFile, sharedKey: String?, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val dark = isSystemInDarkTheme()

    LaunchedEffect(doc.key) { vm.markOpened(doc) }

    // Build the heavy content only after the opening transition settles, so the motion stays smooth.
    val nav = LocalNavScope.current
    var settled by remember { mutableStateOf(nav == null) }
    LaunchedEffect(nav) {
        if (nav != null) {
            snapshotFlow { nav.transition.currentState == EnterExitState.Visible && !nav.transition.isRunning }.first { it }
            settled = true
        }
    }

    var phase by remember { mutableStateOf<Phase>(if (doc.isLegacy) Phase.Failed(legacyMessage(doc)) else Phase.Loading) }
    var chrome by remember { mutableStateOf(true) }
    var page by remember { mutableIntStateOf(1) }
    var pages by remember { mutableIntStateOf(0) }
    var pagePulse by remember { mutableIntStateOf(0) }
    var searching by remember { mutableStateOf(false) }
    var gotoOpen by remember { mutableStateOf(false) }
    var infoOpen by remember { mutableStateOf(false) }
    // Back on the home screen the user sees the file leave the list, with Undo.
    val askDelete = rememberDeleteFlow(vm, onDeleted = onBack)
    val canDelete by produceState(false, doc.key) { value = vm.repo.canDelete(doc) }
    val web = remember { WebController() }
    val pdfList = rememberLazyListState()
    // Drag-to-page scroller state.
    var scrollFraction by remember { mutableFloatStateOf(0f) }
    var scrollLong by remember { mutableStateOf(false) }
    var scrollPulse by remember { mutableIntStateOf(0) }
    var scrubbing by remember { mutableStateOf(false) }

    val statusTop = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding()
    val topInset = statusTop + BarHeight

    ImmersiveMode(enabled = !chrome && !searching)
    BackHandler(enabled = searching) { searching = false; web.clearFind() }

    fun launch(intent: Intent) {
        try { context.startActivity(intent) } catch (_: ActivityNotFoundException) {}
    }

    // ---- PDF document lifetime
    val isPdf = doc.type == DocType.PDF && !doc.isLegacy
    val pdf by produceState<PdfDocument?>(null, doc.key, isPdf) {
        if (!isPdf) return@produceState
        try {
            val opened = PdfDocument.open(context, doc.uri)
            value = opened
            pages = opened.pageCount
            awaitDispose { opened.close() }
        } catch (e: PdfOpenException) {
            phase = Phase.Failed(e.message ?: "Couldn't open this PDF.")
        } catch (e: Exception) {
            phase = Phase.Failed("Couldn't open this PDF.")
        }
    }
    LaunchedEffect(pdf, settled) {
        if (pdf != null && settled) { delay(60); phase = Phase.Ready }
    }
    // PDF: scroll position as a 0..1 fraction of the whole document.
    LaunchedEffect(pdfList, isPdf) {
        if (!isPdf) return@LaunchedEffect
        snapshotFlow {
            val info = pdfList.layoutInfo
            val count = info.totalItemsCount
            if (count <= 1) 0f
            else if (!pdfList.canScrollForward) 1f
            else {
                val first = info.visibleItemsInfo.firstOrNull()
                val size = (first?.size ?: 1).coerceAtLeast(1)
                ((pdfList.firstVisibleItemIndex + pdfList.firstVisibleItemScrollOffset / size.toFloat()) / (count - 1)).coerceIn(0f, 1f)
            }
        }.collect { f ->
            if (f != scrollFraction) { scrollFraction = f; scrollPulse++ }
        }
    }
    LaunchedEffect(pages, isPdf) { if (isPdf) scrollLong = pages > 1 }

    fun scrubTo(f: Float) {
        if (isPdf) {
            val count = pdfList.layoutInfo.totalItemsCount
            if (count == 0) return
            val pos = f * (count - 1)
            val index = pos.toInt().coerceIn(0, count - 1)
            val size = pdfList.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 0
            scope.launch { pdfList.scrollToItem(index, ((pos - index) * size).toInt()) }
        } else {
            web.scrollTo(f)
        }
    }

    LaunchedEffect(chrome, searching, phase) {
        if (phase is Phase.Ready) web.setChromeVisible(chrome || searching)
    }
    // Reassure on slow opens (very large files, first WebView start).
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(phase) {
        slow = false
        if (phase is Phase.Loading) { delay(6000); slow = true }
    }

    Box(Modifier.fillMaxSize()) {
        // ---- Document
        if (settled && phase !is Phase.Failed) {
            if (isPdf) {
                pdf?.let {
                    PdfViewer(
                        pdf = it,
                        listState = pdfList,
                        contentPadding = PaddingValues(top = topInset + 8.dp, bottom = navBottom + 24.dp),
                        onTap = { chrome = !chrome },
                        onPageChanged = { page = it; pagePulse++ },
                    )
                }
            } else if (!doc.isLegacy) {
                WebDocViewer(
                    doc = doc,
                    renderer = doc.type.renderer,
                    colors = colors,
                    dark = dark,
                    topInsetDp = topInset.value,
                    bottomInsetDp = navBottom.value,
                    controller = web,
                    onEvent = { e ->
                        when (e) {
                            is WebEvent.Loaded -> { pages = e.pages; phase = Phase.Ready }
                            is WebEvent.Page -> { page = e.page; pages = e.total; pagePulse++ }
                            is WebEvent.Failed -> phase = Phase.Failed(friendly(e.message))
                            WebEvent.Tap -> if (!searching) chrome = !chrome
                            is WebEvent.Scroll -> {
                                if (e.fraction != scrollFraction) scrollPulse++
                                scrollFraction = e.fraction
                                scrollLong = e.long
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        // ---- Loading / error cover, cross-fading away when the document is ready
        AnimatedContent(
            targetState = phase,
            transitionSpec = { fadeIn(tween(Motion.Medium)) togetherWith fadeOut(tween(Motion.Medium, easing = Motion.EmphasizedAccelerate)) },
            contentKey = { it::class },
            label = "phase",
        ) { p ->
            when (p) {
                Phase.Loading -> Box(
                    Modifier.fillMaxSize().background(colors.surfaceContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        LoadingIndicator(Modifier.size(64.dp))
                        Spacer(Modifier.height(12.dp))
                        Text(
                            if (slow) "Still working on it — big files take a moment" else "Opening…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 32.dp),
                        )
                    }
                }
                Phase.Ready -> Box(Modifier)
                is Phase.Failed -> Failure(p.message, onBack = null, onOpenWith = { launch(vm.repo.openWithIntent(doc)) })
            }
        }

        // ---- Top bar
        AnimatedVisibility(
            visible = chrome || searching || phase !is Phase.Ready,
            enter = slideInVertically(tween(Motion.Medium, easing = Motion.EmphasizedDecelerate)) { -it } + fadeIn(tween(Motion.Short)),
            exit = slideOutVertically(tween(Motion.Short, easing = Motion.EmphasizedAccelerate)) { -it } + fadeOut(tween(Motion.Short)),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Surface(
                color = colors.surface.copy(alpha = 0.96f),
                shadowElevation = 2.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(Modifier.padding(top = statusTop).height(BarHeight)) {
                    AnimatedContent(
                        targetState = searching,
                        transitionSpec = { fadeIn(tween(Motion.Short)) togetherWith fadeOut(tween(Motion.Short)) },
                        label = "bar",
                    ) { isSearching ->
                        if (isSearching) {
                            SearchBar(web, onClose = { searching = false; web.clearFind() })
                        } else {
                            TitleBar(
                                doc = doc,
                                sharedKey = sharedKey,
                                pages = pages,
                                canSearch = !isPdf && phase is Phase.Ready,
                                canGoTo = pages > 1 && phase is Phase.Ready,
                                onBack = onBack,
                                onSearch = { searching = true },
                                onShare = { launch(vm.repo.shareIntent(doc)) },
                                onOpenWith = { launch(vm.repo.openWithIntent(doc)) },
                                onGoTo = { gotoOpen = true },
                                onInfo = { infoOpen = true },
                                onDelete = if (canDelete) ({ askDelete(listOf(doc)) }) else null,
                            )
                        }
                    }
                }
            }
        }

        // ---- Page counter
        PageIndicator(
            page = page,
            pages = pages,
            pulse = pagePulse,
            forceVisible = chrome && phase is Phase.Ready && !scrubbing,
            onClick = { gotoOpen = true },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = navBottom + 28.dp),
            hidden = scrubbing,
        )

        // ---- Drag-to-page scroller on the right edge
        if (phase is Phase.Ready && scrollLong && !searching) {
            val unit = if (doc.type == DocType.POWERPOINT) "Slide" else "Page"
            FastScroller(
                fraction = scrollFraction,
                activity = scrollPulse,
                label = if (pages > 1) "$unit ${page.coerceIn(1, pages)} of $pages" else null,
                forceVisible = chrome,
                onDrag = ::scrubTo,
                onDragStateChange = { scrubbing = it },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(
                        top = topInset + 8.dp,
                        bottom = navBottom + if (doc.type == DocType.EXCEL) 76.dp else 16.dp,
                    ),
            )
        }
    }

    if (gotoOpen) {
        GoToPageDialog(
            pages = pages,
            current = page,
            onDismiss = { gotoOpen = false },
            onGo = { n ->
                gotoOpen = false
                if (isPdf) scope.launch { pdfList.animateScrollToItem(n - 1) } else web.goToPage(n)
            },
        )
    }
    if (infoOpen) FileInfoSheet(doc, onDismiss = { infoOpen = false })
}

@Composable
private fun TitleBar(
    doc: DocFile,
    sharedKey: String?,
    pages: Int,
    canSearch: Boolean,
    canGoTo: Boolean,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    onShare: () -> Unit,
    onOpenWith: () -> Unit,
    onGoTo: () -> Unit,
    onInfo: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxSize().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
        FileBadge(doc.type, Modifier.sharedPiece(sharedKey?.let { "badge-$it" }), size = 36.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                doc.name.substringBeforeLast('.'),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val unit = when (doc.type) {
                DocType.POWERPOINT -> "slide"
                DocType.EXCEL, DocType.TEXT -> null
                else -> "page"
            }
            val sub = listOfNotNull(
                doc.type.label,
                if (unit != null && pages > 0) "$pages ${unit}${if (pages == 1) "" else "s"}" else null,
                formatSize(doc.size).ifBlank { null },
            ).joinToString(" · ")
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        AnimatedVisibility(canSearch, enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
            IconButton(onClick = onSearch) { Icon(Icons.Rounded.Search, "Find in document") }
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More options") }
            DropdownMenu(menu, onDismissRequest = { menu = false }, shape = RoundedCornerShape(16.dp)) {
                if (canGoTo) {
                    DropdownMenuItem(text = { Text("Go to page") }, leadingIcon = { Icon(Icons.Rounded.Numbers, null) }, onClick = { menu = false; onGoTo() })
                }
                DropdownMenuItem(text = { Text("Share") }, leadingIcon = { Icon(Icons.Rounded.Share, null) }, onClick = { menu = false; onShare() })
                DropdownMenuItem(text = { Text("Open with…") }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) }, onClick = { menu = false; onOpenWith() })
                DropdownMenuItem(text = { Text("File info") }, leadingIcon = { Icon(Icons.Rounded.Info, null) }, onClick = { menu = false; onInfo() })
                if (onDelete != null) DeleteMenuItem(onClick = { menu = false; onDelete() })
            }
        }
    }
}

@Composable
private fun SearchBar(web: WebController, onClose: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(Unit) {
        snapshotFlow { query }.debounce(250).collect { web.find(it) }
    }
    Row(Modifier.fillMaxSize().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Close search") }
        BasicTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { web.next(true) }),
            modifier = Modifier.weight(1f).focusRequester(focus),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) Text("Find in document", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    inner()
                }
            },
        )
        AnimatedVisibility(query.isNotBlank() && web.searchDone, enter = fadeIn(), exit = fadeOut()) {
            Text(
                if (web.matchCount == 0) "No results" else "${web.matchIndex} of ${web.matchCount}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
        }
        IconButton(onClick = { web.next(false) }, enabled = web.matchCount > 0) { Icon(Icons.Rounded.KeyboardArrowUp, "Previous match") }
        IconButton(onClick = { web.next(true) }, enabled = web.matchCount > 0) { Icon(Icons.Rounded.KeyboardArrowDown, "Next match") }
    }
}

@Composable
private fun PageIndicator(page: Int, pages: Int, pulse: Int, forceVisible: Boolean, onClick: () -> Unit, modifier: Modifier, hidden: Boolean = false) {
    var recent by remember { mutableStateOf(false) }
    LaunchedEffect(pulse) {
        if (pulse > 0) { recent = true; delay(1400); recent = false }
    }
    AnimatedVisibility(
        visible = pages > 1 && !hidden && (recent || forceVisible),
        enter = fadeIn(tween(Motion.Short)) + scaleIn(tween(Motion.Medium, easing = Motion.EmphasizedDecelerate), initialScale = 0.85f),
        exit = fadeOut(tween(Motion.Medium)) + scaleOut(tween(Motion.Medium), targetScale = 0.9f),
        modifier = modifier,
    ) {
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.88f),
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onClick),
        ) {
            Text(
                "${page.coerceIn(1, pages.coerceAtLeast(1))} / $pages",
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun GoToPageDialog(pages: Int, current: Int, onDismiss: () -> Unit, onGo: (Int) -> Unit) {
    var text by remember { mutableStateOf("") }
    val n = text.toIntOrNull()
    val valid = n != null && n in 1..pages
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Go to page") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { v -> text = v.filter { it.isDigit() }.take(6) },
                singleLine = true,
                placeholder = { Text("$current") },
                supportingText = { Text("1 – $pages") },
                isError = text.isNotEmpty() && !valid,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { if (valid) onGo(n!!) }),
                shape = RoundedCornerShape(14.dp),
            )
        },
        confirmButton = { TextButton(onClick = { onGo(n!!) }, enabled = valid) { Text("Go") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun Failure(message: String, onBack: (() -> Unit)?, onOpenWith: (() -> Unit)?) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainer), contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(horizontal = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                Modifier.size(72.dp).clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.errorContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.ErrorOutline, null, tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(36.dp))
            }
            Spacer(Modifier.height(20.dp))
            Text("Can't show this file", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            if (onOpenWith != null) {
                Button(onClick = onOpenWith, shape = RoundedCornerShape(24.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Open with another app")
                }
            }
            if (onBack != null) {
                TextButton(onClick = onBack) { Text("Go back") }
            }
        }
    }
}

/** Hides the system bars while reading with the toolbar tucked away. */
@Composable
private fun ImmersiveMode(enabled: Boolean) {
    val view = LocalView.current
    val window = (view.context as? Activity)?.window ?: return
    val controller = remember(window, view) { WindowCompat.getInsetsController(window, view) }
    LaunchedEffect(enabled) {
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (enabled) controller.hide(WindowInsetsCompat.Type.systemBars())
        else controller.show(WindowInsetsCompat.Type.systemBars())
    }
    DisposableEffect(controller) {
        onDispose { controller.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

private fun legacyMessage(doc: DocFile): String {
    val ext = doc.name.substringAfterLast('.', "").lowercase()
    val modern = if (ext == "doc") ".docx" else ".pptx"
    return "This is an older .$ext file. Folio shows the newer $modern format. You can still open it in another app."
}

private fun friendly(message: String): String = when {
    message.contains("zip", ignoreCase = true) || message.contains("central directory", ignoreCase = true) ->
        "The file looks damaged, or it is protected with a password."
    message.isBlank() -> "Something went wrong while opening it."
    else -> message
}
