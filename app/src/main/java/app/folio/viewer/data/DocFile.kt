package app.folio.viewer.data

import android.net.Uri
import androidx.compose.runtime.Immutable
import org.json.JSONObject

/** Fast "is this one of them?" that also matches the same file reached through a different uri. */
class FileSet(docs: List<DocFile>) {
    private val keys = docs.mapTo(HashSet()) { it.key }
    private val paths = docs.mapNotNullTo(HashSet()) { it.path }

    operator fun contains(doc: DocFile): Boolean = doc.key in keys || (doc.path != null && doc.path in paths)
}

@Immutable
data class DocFile(
    val uri: Uri,
    val name: String,
    val type: DocType,
    val size: Long,
    /** Last modified, epoch millis. 0 when unknown. */
    val modified: Long,
    /** Absolute path when known (files found by scanning), else null. */
    val path: String? = null,
    /** Folder shown under the name, e.g. "Download". */
    val folder: String? = null,
) {
    /** Stable key for lists and shared-element transitions. */
    val key: String get() = uri.toString()

    val isLegacy: Boolean get() = name.extension() in DocType.legacyExtensions

    fun toJson(): JSONObject = JSONObject()
        .put("uri", uri.toString())
        .put("name", name)
        .put("type", type.name)
        .put("size", size)
        .put("modified", modified)
        .put("path", path ?: "")
        .put("folder", folder ?: "")

    companion object {
        fun fromJson(o: JSONObject): DocFile? = runCatching {
            DocFile(
                uri = Uri.parse(o.getString("uri")),
                name = o.getString("name"),
                type = DocType.valueOf(o.getString("type")),
                size = o.optLong("size"),
                modified = o.optLong("modified"),
                path = o.optString("path").ifBlank { null },
                folder = o.optString("folder").ifBlank { null },
            )
        }.getOrNull()
    }
}
