package app.folio.viewer.data

/** The kinds of documents Folio knows how to show. */
enum class DocType(
    val label: String,
    val extensions: List<String>,
    /** Which renderer handles it: "pdf" is native, the rest run in the web viewer. */
    val renderer: String,
) {
    PDF("PDF", listOf("pdf"), "pdf"),
    WORD("Word", listOf("docx", "docm", "dotx", "doc"), "docx"),
    EXCEL("Excel", listOf("xlsx", "xlsm", "xls", "xltx", "ods", "csv"), "xlsx"),
    POWERPOINT("PowerPoint", listOf("pptx", "pptm", "ppsx", "potx", "ppt"), "pptx"),
    TEXT("Text", listOf("txt", "md", "log", "json", "xml"), "text");

    companion object {
        /** Old binary formats we can list but not draw. */
        val legacyExtensions = setOf("doc", "ppt")

        fun fromName(name: String?): DocType? {
            val ext = name?.substringAfterLast('.', "")?.lowercase() ?: return null
            return entries.firstOrNull { ext in it.extensions }
        }

        fun fromMime(mime: String?): DocType? = when (mime?.lowercase()) {
            null -> null
            "application/pdf" -> PDF
            "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.ms-word.document.macroenabled.12" -> WORD
            "application/vnd.ms-excel",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.ms-excel.sheet.macroenabled.12",
            "application/vnd.oasis.opendocument.spreadsheet",
            "text/csv", "text/comma-separated-values" -> EXCEL
            "application/vnd.ms-powerpoint",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "application/vnd.ms-powerpoint.presentation.macroenabled.12" -> POWERPOINT
            "text/plain" -> TEXT
            else -> null
        }

        /** Extensions the home screen searches the phone for. */
        val indexedExtensions: List<String> =
            listOf(PDF, WORD, EXCEL, POWERPOINT).flatMap { it.extensions }
    }
}

fun String.extension(): String = substringAfterLast('.', "").lowercase()

fun mimeFor(name: String): String = when (name.extension()) {
    "pdf" -> "application/pdf"
    "doc" -> "application/msword"
    "docx", "dotx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    "docm" -> "application/vnd.ms-word.document.macroEnabled.12"
    "xls" -> "application/vnd.ms-excel"
    "xlsx", "xltx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    "xlsm" -> "application/vnd.ms-excel.sheet.macroEnabled.12"
    "ods" -> "application/vnd.oasis.opendocument.spreadsheet"
    "csv" -> "text/csv"
    "ppt" -> "application/vnd.ms-powerpoint"
    "pptx", "potx", "ppsx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
    "pptm" -> "application/vnd.ms-powerpoint.presentation.macroEnabled.12"
    "txt", "log", "md" -> "text/plain"
    "json" -> "application/json"
    "xml" -> "text/xml"
    else -> "application/octet-stream"
}
