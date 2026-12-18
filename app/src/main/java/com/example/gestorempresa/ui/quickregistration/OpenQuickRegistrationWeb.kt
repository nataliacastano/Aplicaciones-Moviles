package com.example.gestorempresa.ui.quickregistration

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast

private fun browserMessage(context: Context, message: String) {
    Handler(Looper.getMainLooper()).post {
        Toast.makeText(context.applicationContext, message, Toast.LENGTH_LONG).show()
    }
}

/** Opens the public site or an active invitation without putting the token in query parameters. */
fun openQuickRegistrationWeb(context: Context, invitationId: String? = null) {
    val url = runCatching {
        invitationId?.let(QuickRegistrationSharing::invitationUrl) ?: QuickRegistrationSharing.PUBLIC_WEB_URL
    }.getOrElse {
        browserMessage(context, "La invitación no tiene un formato válido.")
        return
    }
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
    val opened = runCatching { context.startActivity(intent) }.isSuccess
    if (!opened) browserMessage(context, "No se pudo abrir un navegador. Copia el enlace de invitación para abrirlo en el ordenador.")
}
