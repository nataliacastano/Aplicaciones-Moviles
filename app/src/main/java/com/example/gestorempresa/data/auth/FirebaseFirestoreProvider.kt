package com.example.gestorempresa.data.auth

import com.example.gestorempresa.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MemoryCacheSettings

/** Obtiene una única instancia ya configurada antes de que ningún módulo empiece a usarla. */
internal object FirebaseFirestoreProvider {
    private val instances = mutableMapOf<String, FirebaseFirestore>()

    @Synchronized
    fun get(app: FirebaseApp): FirebaseFirestore {
        return instances[app.name] ?: FirebaseFirestore.getInstance(app).apply {
            firestoreSettings = FirebaseFirestoreSettings.Builder()
                .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build())
                .build()
            if (BuildConfig.DEBUG && BuildConfig.AUTH_EMULATOR_HOST.isNotBlank()) {
                useEmulator(BuildConfig.AUTH_EMULATOR_HOST, 8080)
            }
        }.also { instances[app.name] = it }
    }
}
