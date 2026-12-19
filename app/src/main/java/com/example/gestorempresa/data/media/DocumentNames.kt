package com.example.gestorempresa.data.media

/** A display name, independent of the unique private storage path. */
fun safeDocumentName(input: String): String? {
    val base = input.trim().replace(Regex("(?i)(\\.pdf)+$"), "").trim()
        .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim(' ', '.').take(100)
    return base.takeIf { it.isNotBlank() && it.any { c -> c.isLetterOrDigit() } }
}
