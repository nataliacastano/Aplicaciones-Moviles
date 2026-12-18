package com.example.gestorempresa.ui.quickregistration

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.widget.Toast

fun openQuickRegistrationWeb(context: Context) {
    val connectivity = context.getSystemService(ConnectivityManager::class.java)
    val network = connectivity?.activeNetwork
    val online = network != null && connectivity.getNetworkCapabilities(network)
        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    if (!online) {
        Toast.makeText(context, "Necesitas conexión a Internet para abrir Registro rápido.", Toast.LENGTH_LONG).show()
        return
    }
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(QuickRegistrationSharing.PUBLIC_WEB_URL)))
    }.onFailure {
        Toast.makeText(context, "No hay un navegador disponible para abrir Registro rápido.", Toast.LENGTH_LONG).show()
    }
}
