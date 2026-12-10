package com.example.gestorempresa.data.auth

/** Local emulators are available only in debug and only with an explicit Gradle host. */
internal fun firebaseEmulatorHostForVariant(isDebug: Boolean, configuredHost: String): String? =
    configuredHost.trim().takeIf { isDebug && it.isNotEmpty() }
