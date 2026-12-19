package com.example.gestorempresa.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Entity(tableName = "home_events")
@Serializable
data class HomeEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val date: String,
    val startTime: String = "",
    val endTime: String = "",
    val allDay: Boolean = true,
    val notes: String = "",
    val projectId: Long? = null,
    val workerKind: String = "",
    val workerId: Long? = null
)

/** Shared by the editor and persistence; existing historical rows are left untouched. */
fun eventTitleError(title: String): String? =
    if (title.isBlank()) "Introduce el título del evento" else null
