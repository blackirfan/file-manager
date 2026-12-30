package com.filemanager.app.data

import java.io.File

object FileNames {
    private const val ILLEGAL = "/\\:*?\"<>|"

    fun isValid(name: String): Boolean =
        name.isNotBlank() && name != "." && name != ".." && name.toByteArray().size <= 255 &&
            name.none { it in ILLEGAL || it.isISOControl() }

    /** Returns [name] inside [parent], or "name (1)", "name (2)"… if it is already taken. */
    fun unique(parent: File, name: String): File {
        val direct = File(parent, name)
        if (!direct.exists()) return direct
        val dot = name.lastIndexOf('.')
        val (base, suffix) = if (dot > 0) name.substring(0, dot) to name.substring(dot) else name to ""
        return generateSequence(1) { it + 1 }.map { File(parent, "$base ($it)$suffix") }.first { !it.exists() }
    }
}
