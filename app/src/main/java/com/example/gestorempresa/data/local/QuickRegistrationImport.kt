package com.example.gestorempresa.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Durable idempotency ledger, stored beside the company data in its Room database. */
@Entity(tableName = "quick_registration_imports")
data class QuickRegistrationImportEntity(
    @PrimaryKey val submissionId: String,
    val category: String,
    val localRecordId: Long,
    val importedAtMillis: Long
)
