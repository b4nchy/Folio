package app.folio.viewer.ui.viewer

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import app.folio.viewer.data.DocFile
import app.folio.viewer.data.mimeFor
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream

sealed interface WebEvent {
    data class Loaded(val pages: Int) : WebEvent
    data class Page(val page: Int, val total: Int) : WebEvent
    data class Failed(val message: String) : WebEvent
    data object Tap : WebEvent
    data class Scroll(val fraction: Float, val long: Boolean) : WebEvent
}

/** Lets the screen drive the WebView: search and page jumps. */
@Stable
class WebController {
    internal var webView: WebView? = null
    var matchIndex by mutableIntStateOf(0)
        internal set
    var matchCount by mutableIntStateOf(0)
        internal set
    var searchDone by mutableStateOf(true)
        internal set

    fun find(query: String) {
        val wv = webView ?: return
        if (query.isBlank()) { clearFind(); return }
        searchDone = false
        wv.findAllAsync(query)
    }

    fun next(forward: Boolean) { webView?.findNext(forward) }

    fun clearFind() {
        webView?.clearMatches()
        matchIndex = 0
        matchCount = 0
        searchDone = true
    }

    fun setChromeVisible(visible: Boolean) {
        webView?.evaluateJavascript("window.folioChrome && window.folioChrome($visible)", null)
    }

    fun scrollTo(fraction: Float) {
        webView?.evaluateJavascript("window.folioScrollTo && window.folioScrollTo($fraction)", null)
    }

    fun goToPage(page: Int) {
        webView?.evaluateJavascript("window.folioGoTo && window.folioGoTo($page)", null)
    }
}

/** Receives messages from the page scripts. */
class WebBridge(private val onMessage: (String) -> Unit) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun post(json: String) {
        main.post { onMessage(json) }
    }
}

private const val HOST = "appassets.androidplatform.net"

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebDocViewer(
    doc: DocFile,
    renderer: String,
    colors: ColorScheme,
    dark: Boolean,
    topInsetDp: Float,
    bottomInsetDp: Float,
    controller: WebController,
    onEvent: (WebEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val handler by rememberUpdatedState(onEvent)
    val url = remember(doc.key, renderer, dark) {
        fun hex(c: Color) = String.format("%06X", c.toArgb() and 0xFFFFFF)
        Uri.Builder().scheme("https").authority(HOST).path("/assets/viewer/viewer.html")
            .appendQueryParameter("type", renderer)
            .appendQueryParameter("dark", if (dark) "1" else "0")
            .appendQueryParameter("bg", hex(colors.surfaceContainer))
            .appendQueryParameter("surface", hex(colors.surface))
            .appendQueryParameter("on-surface", hex(colors.onSurface))
            .appendQueryParameter("on-surface-variant", hex(colors.onSurfaceVariant))
            .appendQueryParameter("outline", hex(colors.outline))
            .appendQueryParameter("outline-variant", hex(colors.outlineVariant))
            .appendQueryParameter("primary", hex(colors.primary))
            .appendQueryParameter("on-primary", hex(colors.onPrimary))
            .appendQueryParameter("primary-container", hex(colors.primaryContainer))
            .appendQueryParameter("on-primary-container", hex(colors.onPrimaryContainer))
            .appendQueryParameter("surface-container", hex(colors.surfaceContainer))
            .appendQueryParameter("surface-container-high", hex(colors.surfaceContainerHigh))
            .appendQueryParameter("top", topInsetDp.toString())
            .appendQueryParameter("bottom", bottomInsetDp.toString())
            .build().toString()
    }
    val bg = colors.surfaceContainer.toArgb()

    AndroidView(
        modifier = modifier,
        factory = { context ->
            val loader = WebViewAssetLoader.Builder()
                .setDomain(HOST)
                .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
                .addPathHandler("/doc/", DocumentPathHandler(context, doc))
                .build()
            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                setBackgroundColor(bg)
                isVerticalScrollBarEnabled = true
                overScrollMode = WebView.OVER_SCROLL_IF_CONTENT_SCROLLS
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = false
                    allowFileAccess = false
                    allowContentAccess = false
                    blockNetworkLoads = true
                    setSupportZoom(true)
                    builtInZoomControls = true
                    displayZoomControls = false
                    useWideViewPort = true
                    loadWithOverviewMode = false
                    textZoom = 100
                    setGeolocationEnabled(false)
                    javaScriptCanOpenWindowsAutomatically = false
                }
                addJavascriptInterface(WebBridge { json -> parseEvent(json)?.let { handler(it) } }, "FolioBridge")
                setFindListener { active, count, done ->
                    controller.matchIndex = if (count == 0) 0 else active + 1
                    controller.matchCount = count
                    controller.searchDone = done
                }
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                        loader.shouldInterceptRequest(request.url)
                            ?: if (request.url.host == HOST) null else WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), null)

                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        // Links inside documents open in the user's browser.
                        val u = request.url
                        if (u.host != HOST && (u.scheme == "http" || u.scheme == "https" || u.scheme == "mailto")) {
                            try { view.context.startActivity(Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: ActivityNotFoundException) {}
                        }
                        return true
                    }

                    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                        // The screen switches to its error state, which releases this view.
                        controller.webView = null
                        handler(WebEvent.Failed("The document was too large to show."))
                        return true
                    }
                }
                webChromeClient = object : android.webkit.WebChromeClient() {
                    override fun onConsoleMessage(m: android.webkit.ConsoleMessage): Boolean {
                        android.util.Log.d("FolioWeb", "${m.messageLevel()} ${m.message()} @${m.sourceId()}:${m.lineNumber()}")
                        return true
                    }
                }
                controller.webView = this
                loadUrl(url)
            }
        },
        onRelease = { wv ->
            controller.webView = null
            wv.stopLoading()
            wv.destroy()
        },
    )

    DisposableEffect(Unit) { onDispose { controller.webView = null } }
}

private fun parseEvent(json: String): WebEvent? = runCatching {
    val o = JSONObject(json)
    when (o.getString("type")) {
        "loaded" -> WebEvent.Loaded(o.optInt("pages"))
        "page" -> WebEvent.Page(o.optInt("page"), o.optInt("total"))
        "error" -> WebEvent.Failed(o.optString("message"))
        "tap" -> WebEvent.Tap
        "scroll" -> WebEvent.Scroll(o.optDouble("f", 0.0).toFloat(), o.optBoolean("long"))
        else -> null
    }
}.getOrNull()

/** Serves the open document to the page at /doc/current without giving it file access. */
private class DocumentPathHandler(private val context: Context, private val doc: DocFile) : WebViewAssetLoader.PathHandler {
    override fun handle(path: String): WebResourceResponse? {
        val stream = runCatching {
            if (doc.uri.scheme == "file") FileInputStream(File(doc.uri.path!!))
            else context.contentResolver.openInputStream(doc.uri)
        }.getOrNull()
        return if (stream == null) {
            WebResourceResponse("text/plain", "utf-8", 404, "Not found", emptyMap(), null)
        } else {
            WebResourceResponse(mimeFor(doc.name), null, 200, "OK", mapOf("Cache-Control" to "no-store"), stream)
        }
    }
}
