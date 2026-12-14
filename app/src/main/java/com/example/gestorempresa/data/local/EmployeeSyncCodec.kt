package com.example.gestorempresa.data.local

import com.example.gestorempresa.data.local.entities.EmpleadoEntity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject

private val employeeSyncJson = Json {
    encodeDefaults = true
    explicitNulls = false
    ignoreUnknownKeys = true
}

/** Old cloud snapshots may omit DNI or serialize it as null. Keep the local model usable
 * without inventing a value; the employee form still applies its normal validation on save.
 */
internal fun decodeSyncedEmployee(payload: String): EmpleadoEntity {
    val source = employeeSyncJson.parseToJsonElement(payload).jsonObject
    val dni = source["dni"]
    val normalized = if (dni == null || dni == JsonNull) {
        JsonObject(source + ("dni" to JsonPrimitive("")))
    } else source
    return employeeSyncJson.decodeFromJsonElement(normalized)
}
