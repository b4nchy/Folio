package app.folio.viewer.data

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Process
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

class DocumentRepository(private val context: Context) {

    private val resolver: ContentResolver get() = context.contentResolver
    private val prefs = context.getSharedPreferences("folio", Context.MODE_PRIVATE)

    // ---------------------------------------------------------------- access

    fun hasStorageAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }

    // ---------------------------------------------------------------- scanning

    /** Every PDF / Word / Excel / PowerPoint file the system knows about, newest first. */
    suspend fun scan(): List<DocFile> = withContext(Dispatchers.IO) {
        if (!hasStorageAccess()) return@withContext emptyList()
        val collection = MediaStore.Files.getContentUri("external")
        val projection = buildList {
            add(MediaStore.Files.FileColumns._ID)
            add(MediaStore.Files.FileColumns.DISPLAY_NAME)
            add(MediaStore.Files.FileColumns.SIZE)
            add(MediaStore.Files.FileColumns.DATE_MODIFIED)
            @Suppress("DEPRECATION") add(MediaStore.Files.FileColumns.DATA)
        }.toTypedArray()
        val exts = DocType.indexedExtensions
        val selection = buildString {
            append("(")
            append(exts.joinToString(" OR ") { "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE ?" })
            append(") AND ${MediaStore.Files.FileColumns.SIZE} > 0")
        }
        val args = exts.map { "%.$it" }.toTypedArray()
        val out = ArrayList<DocFile>()
        val seen = HashSet<String>()
        runCatching {
            resolver.query(collection, projection, selection, args, "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC")
        }.getOrNull()?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
            val sizeCol = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
            val modCol = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_MODIFIED)
            @Suppress("DEPRECATION")
            val dataCol = c.getColumnIndex(MediaStore.Files.FileColumns.DATA)
            while (c.moveToNext()) {
                val name = c.getString(nameCol) ?: continue
                if (name.startsWith("~$") || name.startsWith(".")) continue // Office lock / hidden files
                val type = DocType.fromName(name) ?: continue
                val path = if (dataCol >= 0) c.getString(dataCol) else null
                if (path != null && (path.contains("/.") || path.contains("/Android/data/"))) continue
                if (path != null && !seen.add(path)) continue
                val id = c.getLong(idCol)
                out += DocFile(
                    uri = ContentUris.withAppendedId(collection, id),
                    name = name,
                    type = type,
                    size = c.getLong(sizeCol),
                    modified = c.getLong(modCol) * 1000L,
                    path = path,
                    folder = path?.let { File(it).parentFile?.name },
                )
            }
        }
        out
    }

    // ---------------------------------------------------------------- single files

    /** Builds a [DocFile] for a uri handed to us by another app or the system picker. */
    suspend fun describe(uri: Uri, mimeHint: String? = null): DocFile? = withContext(Dispatchers.IO) {
        var name: String? = null
        var size = -1L
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
            val f = File(uri.path ?: return@withContext null)
            return@withContext DocType.fromName(f.name)?.let {
                DocFile(uri, f.name, it, f.length(), f.lastModified(), f.absolutePath, f.parentFile?.name)
            }
        }
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
        }.getOrNull()?.use { c ->
            if (c.moveToFirst()) {
                val n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val s = c.getColumnIndex(OpenableColumns.SIZE)
                if (n >= 0) name = c.getString(n)
                if (s >= 0 && !c.isNull(s)) size = c.getLong(s)
            }
        }
        val mime = mimeHint ?: runCatching { resolver.getType(uri) }.getOrNull()
        val type = DocType.fromName(name) ?: DocType.fromMime(mime) ?: return@withContext null
        val finalName = name ?: (uri.lastPathSegment?.substringAfterLast('/') ?: "Document")
        val path = resolvePath(uri)
        val modified = path?.let { File(it).lastModified() }?.takeIf { it > 0 } ?: System.currentTimeMillis()
        DocFile(uri, finalName, type, size, modified, path, path?.let { File(it).parentFile?.name })
    }

    /** The real file behind a uri from the system picker or the media library, when we may touch it. */
    private fun resolvePath(uri: Uri): String? {
        if (!hasStorageAccess()) return null
        val path = when (uri.authority) {
            "com.android.externalstorage.documents" -> runCatching {
                val (volume, relative) = DocumentsContract.getDocumentId(uri).split(":", limit = 2)
                @Suppress("DEPRECATION")
                val root = if (volume == "primary") Environment.getExternalStorageDirectory() else File("/storage/$volume")
                File(root, relative).path
            }.getOrNull()
            // The picker's Documents and Downloads sections wrap a media library id: "document:20", "msf:20".
            "com.android.providers.media.documents", "com.android.providers.downloads.documents" -> runCatching {
                val (kind, id) = DocumentsContract.getDocumentId(uri).split(":", limit = 2)
                if (kind == "raw") id
                else mediaPath(ContentUris.withAppendedId(MediaStore.Files.getContentUri("external"), id.toLong()))
            }.getOrNull()
            MediaStore.AUTHORITY -> mediaPath(uri)
            else -> null
        }
        return path?.takeIf { File(it).isFile }
    }

    private fun mediaPath(uri: Uri): String? = runCatching {
        @Suppress("DEPRECATION")
        resolver.query(uri, arrayOf(MediaStore.Files.FileColumns.DATA), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    // ---------------------------------------------------------------- deleting

    /** Android 10 and older need the write permission as well; newer versions have all-files access. */
    fun needsWritePermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.R &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED

    /** Whether Folio is able to delete this file. False for e.g. mail attachments shown by another app. */
    suspend fun canDelete(doc: DocFile): Boolean = withContext(Dispatchers.IO) {
        if (doc.path != null) return@withContext File(doc.path).exists()
        runCatching {
            if (!DocumentsContract.isDocumentUri(context, doc.uri)) return@runCatching false
            val writable = context.checkUriPermission(
                doc.uri, Process.myPid(), Process.myUid(), Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            ) == PackageManager.PERMISSION_GRANTED
            writable && resolver.query(doc.uri, arrayOf(DocumentsContract.Document.COLUMN_FLAGS), null, null, null)
                ?.use { it.moveToFirst() && it.getInt(0) and DocumentsContract.Document.FLAG_SUPPORTS_DELETE != 0 } == true
        }.getOrDefault(false)
    }

    /** Permanently deletes the files. Returns the ones that are still there. */
    suspend fun delete(docs: List<DocFile>): List<DocFile> = withContext(Dispatchers.IO) {
        val failed = docs.filterNot(::deleteOne)
        // Bring the media library in line with the disk. That matters most after a failed delete: Android
        // drops the file from the library even then, and it would be missing from the list.
        rescan(docs.mapNotNull { it.path })
        failed
    }

    private fun deleteOne(doc: DocFile): Boolean {
        val path = doc.path
            ?: return runCatching { DocumentsContract.deleteDocument(resolver, doc.uri) }.getOrDefault(false)
        val file = File(path)
        // Android 10 and older can only reach SD cards through the media library.
        if (!file.delete() && file.exists() &&
            Build.VERSION.SDK_INT < Build.VERSION_CODES.R && doc.uri.authority == MediaStore.AUTHORITY
        ) {
            runCatching { resolver.delete(doc.uri, null, null) }
        }
        return !file.exists()
    }

    private suspend fun rescan(paths: List<String>) {
        if (paths.isEmpty()) return
        withTimeoutOrNull(5000) {
            suspendCancellableCoroutine { done ->
                val left = AtomicInteger(paths.size)
                MediaScannerConnection.scanFile(context, paths.toTypedArray(), null) { _, _ ->
                    if (left.decrementAndGet() == 0 && done.isActive) done.resume(Unit)
                }
            }
        }
    }

    /** A uri other apps can read, for Share and Open with. */
    fun shareableUri(doc: DocFile): Uri {
        val path = doc.path
        if (path != null) {
            runCatching {
                return FileProvider.getUriForFile(context, "${context.packageName}.files", File(path))
            }
        }
        return doc.uri
    }

    fun shareIntent(doc: DocFile): Intent {
        val send = Intent(Intent.ACTION_SEND)
            .setType(mimeFor(doc.name))
            .putExtra(Intent.EXTRA_STREAM, shareableUri(doc))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, doc.name)
    }

    fun openWithIntent(doc: DocFile): Intent {
        val view = Intent(Intent.ACTION_VIEW)
            .setDataAndType(shareableUri(doc), mimeFor(doc.name))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(view, "Open with")
    }

    // ---------------------------------------------------------------- recents

    fun recents(): List<DocFile> {
        val raw = prefs.getString(KEY_RECENTS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { DocFile.fromJson(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }

    fun addRecent(doc: DocFile) {
        val list = listOf(doc) + recents().filter { it.key != doc.key && (doc.path == null || it.path != doc.path) }
        saveRecents(list.take(MAX_RECENTS))
    }

    fun removeRecents(docs: List<DocFile>) {
        val gone = FileSet(docs)
        saveRecents(recents().filterNot { it in gone })
    }

    fun clearRecents() = saveRecents(emptyList())

    private fun saveRecents(list: List<DocFile>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs.edit().putString(KEY_RECENTS, arr.toString()).apply()
    }

    var sortOrder: SortOrder
        get() = runCatching { SortOrder.valueOf(prefs.getString(KEY_SORT, null) ?: "") }.getOrDefault(SortOrder.DATE)
        set(value) = prefs.edit().putString(KEY_SORT, value.name).apply()

    /** Tries to keep access to a file picked with the system picker across restarts. */
    fun persistAccess(uri: Uri) {
        val read = Intent.FLAG_GRANT_READ_URI_PERMISSION
        // Write access is only used for deleting, and not every provider offers it.
        runCatching { resolver.takePersistableUriPermission(uri, read or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
            .onFailure { runCatching { resolver.takePersistableUriPermission(uri, read) } }
    }

    companion object {
        private const val KEY_RECENTS = "recents"
        private const val KEY_SORT = "sort"
        private const val MAX_RECENTS = 20
    }
}

enum class SortOrder(val label: String) { DATE("Date modified"), NAME("Name"), SIZE("Size") }
