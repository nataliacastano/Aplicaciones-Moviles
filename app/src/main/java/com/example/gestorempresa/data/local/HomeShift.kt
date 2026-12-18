package com.example.gestorempresa.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.ColumnInfo
import kotlinx.serialization.Serializable

/** Turno planificado. No representa horas trabajadas: esas siguen guardándose en RegistroHorasEntity. */
@Entity(tableName = "home_shifts")
@Serializable
data class HomeShift(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val workerKind: String,
    val workerId: Long,
    val projectId: Long,
    val startDate: String,
    val endDate: String,
    /** Días ISO 1..7 separados por comas. Vacío significa una única fecha. */
    val weekdays: String = "",
    val startTime: String,
    val endTime: String,
    @ColumnInfo(defaultValue = "''") val templateName: String = "",
    @ColumnInfo(defaultValue = "''") val exceptionKind: String = ""
) {
    fun occursOn(date: java.time.LocalDate): Boolean {
        val text = date.toString()
        if (text < startDate || text > endDate) return false
        return weekdays.isBlank() || date.dayOfWeek.value in weekdays.split(',').mapNotNull(String::toIntOrNull)
    }
}

/** Tramo de horario semanal habitual del trabajador o de apertura de un servicio/establecimiento. */
@Entity(tableName = "home_weekly_times")
@Serializable
data class HomeWeeklyTime(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** HABITUAL o APERTURA */
    val scheduleKind: String,
    val workerKind: String = "",
    val workerId: Long = 0,
    val projectId: Long = 0,
    /** Día ISO: lunes=1 … domingo=7. */
    val dayOfWeek: Int,
    val startTime: String,
    val endTime: String
)
