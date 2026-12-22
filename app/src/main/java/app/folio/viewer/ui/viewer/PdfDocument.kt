package app.folio.viewer.ui.viewer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File

class PdfOpenException(message: String) : Exception(message)

/** A PDF opened with the platform renderer. Rendering is serialized; bitmaps are cached. */
class PdfDocument private constructor(
    private val pfd: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
    private val tempFile: File?,
    val pageSizes: List<Size>,
) : Closeable {

    val pageCount: Int get() = pageSizes.size
    private val mutex = Mutex()
    @Volatile private var closed = false

    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 5).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun cached(index: Int, widthPx: Int): Bitmap? = cache.get("$index@$widthPx")

    /** Any rendered version of the page, preferring the sharpest. */
    fun anyCached(index: Int): Bitmap? =
        cache.snapshot().entries.filter { it.key.startsWith("$index@") }.maxByOrNull { it.value.width }?.value

    suspend fun render(index: Int, widthPx: Int): Bitmap? {
        cached(index, widthPx)?.let { return it }
        return mutex.withLock {
            if (closed) return@withLock null
            cached(index, widthPx) ?: withContext(Dispatchers.IO) {
                runCatching {
                    renderer.openPage(index).use { page ->
                        val h = (widthPx.toFloat() * page.height / page.width).toInt().coerceAtLeast(1)
                        val bmp = Bitmap.createBitmap(widthPx, h, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp
                    }
                }.getOrNull()?.also { cache.put("$index@$widthPx", it) }
            }
        }
    }

    override fun close() {
        closed = true
        // Wait for any in-flight render before closing the native renderer.
        Thread {
            kotlinx.coroutines.runBlocking {
                mutex.withLock {
                    runCatching { renderer.close() }
                    runCatching { pfd.close() }
                    tempFile?.delete()
                }
            }
            cache.evictAll()
        }.start()
    }

    companion object {
        suspend fun open(context: Context, uri: Uri): PdfDocument = withContext(Dispatchers.IO) {
            try {
                openDirect(context, uri)
            } catch (e: SecurityException) {
                throw PdfOpenException("This PDF is protected with a password.")
            } catch (e: PdfOpenException) {
                throw e
            } catch (_: Exception) {
                // Some apps hand out non-seekable streams; copy to a private temp file and retry.
                openCopy(context, uri)
            }
        }

        private fun openDirect(context: Context, uri: Uri): PdfDocument {
            val pfd = if (uri.scheme == "file") {
                ParcelFileDescriptor.open(File(uri.path!!), ParcelFileDescriptor.MODE_READ_ONLY)
            } else {
                context.contentResolver.openFileDescriptor(uri, "r") ?: throw PdfOpenException("Couldn't read the file.")
            }
            return build(pfd, null)
        }

        private fun openCopy(context: Context, uri: Uri): PdfDocument {
            val tmp = File.createTempFile("open", ".pdf", context.cacheDir)
            try {
                val input = context.contentResolver.openInputStream(uri) ?: throw PdfOpenException("Couldn't read the file.")
                input.use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
                val pfd = ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY)
                return build(pfd, tmp)
            } catch (e: SecurityException) {
                tmp.delete(); throw PdfOpenException("This PDF is protected with a password.")
            } catch (e: PdfOpenException) {
                tmp.delete(); throw e
            } catch (e: Exception) {
                tmp.delete(); throw PdfOpenException("This PDF looks damaged or isn't a real PDF.")
            }
        }

        private fun build(pfd: ParcelFileDescriptor, tmp: File?): PdfDocument {
            val renderer = try {
                PdfRenderer(pfd)
            } catch (e: Exception) {
                pfd.close(); throw e
            }
            val n = renderer.pageCount
            if (n == 0) { renderer.close(); pfd.close(); throw PdfOpenException("This PDF has no pages.") }
            val sizes = ArrayList<Size>(n)
            for (i in 0 until n) {
                if (i < 1500) {
                    renderer.openPage(i).use { sizes += Size(it.width, it.height) }
                } else {
                    sizes += sizes[0]
                }
            }
            return PdfDocument(pfd, renderer, tmp, sizes)
        }
    }
}
