package com.filemanager.app.domain

/** Broad grouping used for icons, colours and the category shortcuts on the home screen. */
enum class FileCategory { FOLDER, IMAGE, VIDEO, AUDIO, DOCUMENT, ARCHIVE, APP, OTHER }

/** Which in-app viewer can display a file. */
enum class ViewerKind { IMAGE, MEDIA, PDF, WORD, SPREADSHEET, PRESENTATION, TEXT, ARCHIVE, APK, UNSUPPORTED }

/** Single source of truth for mapping file extensions to categories and viewers. */
object FileTypes {
    private val images = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif", "svg", "ico")
    private val videos = setOf("mp4", "mkv", "webm", "3gp", "mov", "avi", "m4v", "ts", "flv", "mpg", "mpeg")
    private val audio = setOf("mp3", "m4a", "wav", "ogg", "oga", "flac", "aac", "opus", "amr", "mid", "wma")
    private val archives = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "jar")
    private val apps = setOf("apk", "apks", "xapk", "apkm")

    private val word = setOf("docx", "docm", "dotx", "doc")
    private val spreadsheets = setOf("xlsx", "xlsm", "xls", "csv", "tsv")
    private val presentations = setOf("pptx", "pptm", "ppsx", "ppt", "pps")
    private val otherDocuments = setOf("pdf", "txt", "md", "rtf", "odt", "ods", "odp", "epub")
    private val plainText = setOf(
        "txt", "md", "log", "json", "xml", "html", "htm", "css", "js", "kt", "kts", "java", "py", "c", "cpp", "h",
        "cs", "go", "rs", "rb", "php", "sh", "bat", "ps1", "sql", "yml", "yaml", "toml", "ini", "cfg", "conf",
        "properties", "gradle", "tsx", "jsx", "srt", "vtt", "tex", "vcf", "ics",
    )

    fun categoryOf(extension: String): FileCategory = when (extension.lowercase()) {
        in images -> FileCategory.IMAGE
        in videos -> FileCategory.VIDEO
        in audio -> FileCategory.AUDIO
        in word, in spreadsheets, in presentations, in otherDocuments -> FileCategory.DOCUMENT
        in archives -> FileCategory.ARCHIVE
        in apps -> FileCategory.APP
        else -> FileCategory.OTHER
    }

    fun viewerOf(extension: String): ViewerKind = when (extension.lowercase()) {
        in images -> ViewerKind.IMAGE
        in videos, in audio -> ViewerKind.MEDIA
        "pdf" -> ViewerKind.PDF
        in word -> ViewerKind.WORD
        in spreadsheets -> ViewerKind.SPREADSHEET
        in presentations -> ViewerKind.PRESENTATION
        in plainText -> ViewerKind.TEXT
        "zip", "jar" -> ViewerKind.ARCHIVE
        "apk" -> ViewerKind.APK
        else -> ViewerKind.UNSUPPORTED
    }
}
