package com.example.gestorempresa.ui.quickregistration

import android.content.Intent
import android.net.Uri

/** Creates invitation URLs only from the existing high-entropy, short-lived token. */
internal object QuickRegistrationSharing {
    const val PUBLIC_WEB_URL = "https://gestor-empresa-74d8b.web.app"
    const val EMAIL_SUBJECT = "Acceso al Registro rápido de Gestipro"
    private val invitationPattern = Regex("^[A-Z2-7]{26}$")

    fun invitationUrl(invitationId: String): String {
        require(invitationPattern.matches(invitationId)) { "La invitación no tiene un formato válido." }
        return "$PUBLIC_WEB_URL/#$invitationId"
    }

    fun shareIntent(invitationId: String): Intent {
        val url = invitationUrl(invitationId)
        return Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "Te invito a solicitar acceso temporal al Registro rápido de Gestipro desde tu ordenador: $url")
        }
    }

    fun emailIntent(address: String, invitationId: String): Intent {
        val recipient = address.trim()
        require(recipient.isNotEmpty()) { "La cuenta administradora no tiene un correo electrónico disponible." }
        val url = invitationUrl(invitationId)
        val body = "Hola, te invito a solicitar acceso temporal al Registro rápido de Gestipro desde este enlace:\n\n$url"
        return Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
            putExtra(Intent.EXTRA_EMAIL, arrayOf(recipient))
            putExtra(Intent.EXTRA_SUBJECT, EMAIL_SUBJECT)
            putExtra(Intent.EXTRA_TEXT, body)
        }
    }
}
