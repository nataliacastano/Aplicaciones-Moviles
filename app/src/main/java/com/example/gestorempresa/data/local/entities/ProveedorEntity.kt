package com.example.gestorempresa.data.local.entities

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Entity(tableName = "proveedores")
@Serializable
data class ProveedorEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val nombreEmpresa: String,
    val cif: String,
    val telefono: String,
    val email: String,
    val personaContacto: String
)
