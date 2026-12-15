package com.example.gestorempresa.data.media

import java.io.File

/** Estado de una referencia local. Una ruta remota por sí sola no acredita una copia local. */
enum class AttachmentAvailability { LOCAL, NOT_ON_DEVICE, UNREADABLE }

fun attachmentAvailability(path: String, allowedFolder: File): AttachmentAvailability {
    if (path.isBlank()) return AttachmentAvailability.NOT_ON_DEVICE
    return try {
        val file = File(path).canonicalFile
        val root = allowedFolder.canonicalFile
        if (file == root) AttachmentAvailability.UNREADABLE
        else if (!file.toPath().startsWith(root.toPath())) AttachmentAvailability.NOT_ON_DEVICE
        else if (!file.exists()) AttachmentAvailability.NOT_ON_DEVICE
        else if (!file.isFile || !file.canRead() || file.length() == 0L) AttachmentAvailability.UNREADABLE
        else AttachmentAvailability.LOCAL
    } catch (_: Exception) { AttachmentAvailability.UNREADABLE }
}

fun attachmentAvailabilityLabel(state: AttachmentAvailability): String = when (state) {
    AttachmentAvailability.LOCAL -> "Disponible en este dispositivo"
    AttachmentAvailability.NOT_ON_DEVICE -> "Registrado, sin copia en este dispositivo"
    AttachmentAvailability.UNREADABLE -> "Archivo vacío o inaccesible"
}
