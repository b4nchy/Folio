package app.folio.viewer.ui.viewer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import app.folio.viewer.data.DocFile
import app.folio.viewer.data.DocType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** First-page previews for PDFs on the home screen. */
object PdfThumbnails {
    private val cache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val failed = HashSet<String>()
    private val lock = Mutex()

    suspend fun load(context: Context, doc: DocFile, widthPx: Int): Bitmap? {
        val key = doc.key + "@" + widthPx
        cache.get(key)?.let { return it }
        if (key in failed) return null
        return lock.withLock {
            cache.get(key) ?: withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openFileDescriptor(doc.uri, "r")!!.use { pfd ->
                        PdfRenderer(pfd).use { renderer ->
                            renderer.openPage(0).use { page ->
                                val h = (widthPx * page.height.toFloat() / page.width).toInt().coerceIn(1, widthPx * 3)
                                val bmp = Bitmap.createBitmap(widthPx, h, Bitmap.Config.ARGB_8888)
                                bmp.eraseColor(Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                bmp
                            }
                        }
                    }
                }.onFailure { failed += key }.getOrNull()?.also { cache.put(key, it) }
            }
        }
    }
}

@Composable
fun rememberPdfThumbnail(doc: DocFile, widthPx: Int): State<Bitmap?> {
    val context = LocalContext.current
    return produceState<Bitmap?>(null, doc.key, widthPx) {
        if (doc.type == DocType.PDF) value = PdfThumbnails.load(context, doc, widthPx)
    }
}
