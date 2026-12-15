package com.example.gestorempresa.ui.advanced.map

/** Rechaza valores incompletos y no finitos antes de enviarlos al mapa. */
fun hasValidCoordinates(latitude: Double?, longitude: Double?): Boolean =
    latitude != null && longitude != null && latitude.isFinite() && longitude.isFinite() &&
        latitude in -90.0..90.0 && longitude in -180.0..180.0
