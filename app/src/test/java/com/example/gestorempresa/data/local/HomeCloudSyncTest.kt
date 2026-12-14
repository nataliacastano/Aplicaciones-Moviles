package com.example.gestorempresa.data.local

import com.example.gestorempresa.data.local.entities.EmpleadoEntity
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeCloudSyncTest {
    @Test fun legacyEmployeeWithMissingOrNullDniCanBeReadWithoutInventingAValue() {
        val common = """
            "id": 71, "nombre": "Ana", "apellidos": "Ruiz", "telefono": "", "email": "",
            "oficio": "Limpieza", "tipoEmpleado": "COMPLETO", "salarioBase": 0.0,
            "lugarResidencia": "Murcia", "direccionPersonal": ""
        """.trimIndent()

        assertEquals("", decodeSyncedEmployee("{$common}").dni)
        assertEquals("", decodeSyncedEmployee("{\"dni\":null,$common}").dni)
        assertEquals("12345678Z", decodeSyncedEmployee("{\"dni\":\"12345678Z\",$common}").dni)
    }

    @Test fun quickSupplierReferencesAreEnabledForReleaseButRequireOptInForDebug() {
        assertTrue(shouldSyncQuickReferences(isDebug = false, emulatorHost = ""))
        assertTrue(shouldSyncQuickReferences(isDebug = true, emulatorHost = "127.0.0.1"))
        assertFalse(shouldSyncQuickReferences(isDebug = true, emulatorHost = ""))
    }

    @Test fun supplierReferencePlanAddsUpdatesAndRemovesOnlyObsoleteReferenceIds() {
        val plan = quickSupplierReferencePlan(
            existingNames = mapOf(
                "10" to "Proveedor estable",
                "20" to "Nombre anterior",
                "30" to "Ya eliminado"
            ),
            localNamesById = mapOf(
                "10" to "Proveedor estable",
                "20" to "Nombre actualizado",
                "40" to "Proveedor nuevo",
                "50" to "   "
            )
        )

        assertEquals(mapOf("20" to "Nombre actualizado", "40" to "Proveedor nuevo"), plan.upserts)
        assertEquals(setOf("30"), plan.staleIds)
    }

    @Test fun supplierReferencePlanIsIdempotentAndDoesNotDuplicateSupplierIds() {
        val desired = mapOf("42" to "Suministros A")
        val first = quickSupplierReferencePlan(emptyMap(), desired)
        val second = quickSupplierReferencePlan(first.upserts, desired)

        assertEquals(mapOf("42" to "Suministros A"), first.upserts)
        assertTrue(first.staleIds.isEmpty())
        assertTrue(second.upserts.isEmpty())
        assertTrue(second.staleIds.isEmpty())
    }

    @Test fun supplierReferencePlanPublishesOnlyARequiredDisplayName() {
        val plan = quickSupplierReferencePlan(
            existingNames = emptyMap(),
            localNamesById = mapOf("7" to "  Empresa proveedora  ")
        )

        assertEquals(setOf("7"), plan.upserts.keys)
        assertEquals("Empresa proveedora", plan.upserts["7"])
        assertFalse(plan.upserts.values.any { it.contains("@") || it.contains("CIF") })
    }

    @Test fun quickCatalogNamesAreStableAndDeduplicatedWithoutAccentsOrCase() {
        val first = quickCatalogCanonicalName("  Electricísta   ")
        val duplicate = quickCatalogCanonicalName("electricista")

        assertEquals("electricista", first)
        assertEquals(first, duplicate)
        assertEquals(quickCatalogDocumentId(first), quickCatalogDocumentId(duplicate))
        assertNotEquals(quickCatalogDocumentId("electricista"), quickCatalogDocumentId("fontanero"))
    }

    @Test fun employeePhotoPathIsNeverUploadedAsBusinessData() {
        val employee = EmpleadoEntity(
            id = 42,
            nombre = "Ana",
            apellidos = "Pérez",
            dni = "12345678Z",
            telefono = "+34600111222",
            email = "ana@example.es",
            oficio = "Limpieza",
            tipoEmpleado = "PARCIAL",
            salarioBase = 12.5,
            lugarResidencia = "Murcia",
            direccionPersonal = "Calle 1",
            fotoUrl = "/data/user/0/app/files/ana.jpg"
        )
        val json = Json { encodeDefaults = true; explicitNulls = false }

        val payload = json.encodeToString(employee)
        val restored = json.decodeFromString<EmpleadoEntity>(payload)

        assertFalse(payload.contains("ana.jpg"))
        assertEquals(null, restored.fotoUrl)
        assertEquals(employee.dni, restored.dni)
        assertEquals(employee.salarioBase, restored.salarioBase, 0.0)
    }

    @Test fun pendingStatusRequiresARealLocalDifferenceOrUnsyncedDeletion() {
        assertFalse(hasUnsyncedRecordChanges(mapOf("employee/1" to "same"), mapOf("employee/1" to "same"), "deleted"))
        assertTrue(hasUnsyncedRecordChanges(mapOf("employee/1" to "new"), mapOf("employee/1" to "old"), "deleted"))
        assertTrue(hasUnsyncedRecordChanges(emptyMap(), mapOf("employee/1" to "old"), "deleted"))
        assertFalse(hasUnsyncedRecordChanges(emptyMap(), mapOf("employee/1" to "deleted"), "deleted"))
    }

    @Test fun identicalConflictSnapshotUsesOneIdAcrossDevicesAndRetries() {
        val first = syncConflictDocumentId("employee/1", 7L, "local-hash")
        val retry = syncConflictDocumentId("employee/1", 7L, "local-hash")
        val changedVersion = syncConflictDocumentId("employee/1", 8L, "local-hash")

        assertEquals(first, retry)
        assertNotEquals(first, changedVersion)
    }

    @Test fun staleRemoteApplyIsSkippedIfRoomChangedAfterSyncSnapshot() {
        assertFalse(changedSinceRoomSnapshot("same", "same"))
        assertTrue(changedSinceRoomSnapshot("before", "saved-while-syncing"))
        assertTrue(changedSinceRoomSnapshot(null, "new-local-record"))
    }

    @Test fun missingBaselineAloneDoesNotCreateAConflictButRealDivergenceIsPreservedForReview() {
        assertEquals(HomeSyncAction.NO_CHANGE, planHomeSync(HomeSyncDecisionInput(
            localHash = "same-record", remoteHash = "same-record", baselineHash = null, remoteExists = true
        )))
        assertEquals(HomeSyncAction.KEEP_BOTH_AS_CONFLICT, planHomeSync(HomeSyncDecisionInput(
            localHash = "local-v2", remoteHash = "remote-v1", baselineHash = null, remoteExists = true
        )))
        assertEquals(HomeSyncAction.UPLOAD_LOCAL, planHomeSync(HomeSyncDecisionInput(
            localHash = "local-v1", remoteHash = null, baselineHash = null, remoteExists = false
        )))
    }

    @Test fun absenceFromRoomIsNotADeletionWithoutDurableUserIntent() {
        // Reproduces the previous rule: a missing local row plus a baseline was treated as a delete.
        val oldBehavior = if ("employee/1" !in mapOf<String, String>() && "employee/1" in mapOf("employee/1" to "remote-v1")) {
            HomeSyncAction.DELETE_REMOTE
        } else HomeSyncAction.NO_CHANGE
        assertEquals(HomeSyncAction.DELETE_REMOTE, oldBehavior)
        assertEquals(HomeSyncAction.IMPORT_REMOTE, planHomeSync(HomeSyncDecisionInput(
            localHash = null, remoteHash = "remote-v1", baselineHash = "remote-v1", remoteExists = true
        )))
        assertEquals(HomeSyncAction.DELETE_REMOTE, planHomeSync(HomeSyncDecisionInput(
            localHash = null, remoteHash = "remote-v1", baselineHash = "remote-v1", remoteExists = true,
            explicitLocalDeletion = true
        )))
    }

    @Test fun staleLocalDeletionCannotEraseACloudRevisionChangedOnAnotherDevice() {
        assertEquals(HomeSyncAction.KEEP_BOTH_AS_CONFLICT, planHomeSync(HomeSyncDecisionInput(
            localHash = null, remoteHash = "remote-v2", baselineHash = "remote-v1", remoteExists = true,
            explicitLocalDeletion = true
        )))
    }

    @Test fun deviceOnlyEmployeePhotosDoNotCreateCrossDeviceConflicts() {
        val firstDevice = EmpleadoEntity(
            id = 9, nombre = "Luz", apellidos = "Paz", dni = "", telefono = "", email = "",
            oficio = "Limpieza", tipoEmpleado = "COMPLETO", salarioBase = 0.0,
            lugarResidencia = "", direccionPersonal = "", fotoUrl = "/local/device-a.jpg"
        )
        val secondDevice = firstDevice.copy(fotoUrl = "/local/device-b.jpg")
        val json = Json { encodeDefaults = true; explicitNulls = false }
        assertEquals(json.encodeToString(employeeForCloudSync(firstDevice)), json.encodeToString(employeeForCloudSync(secondDevice)))
    }

    @Test fun syncIsNotReportedConfirmedWhileWritesOrDeletionIntentsRemainPending() {
        assertTrue(hasConfirmedSyncState(mapOf("employee/1" to "v1"), mapOf("employee/1" to "v1"), emptySet(), "deleted"))
        assertFalse(hasConfirmedSyncState(mapOf("employee/1" to "v2"), mapOf("employee/1" to "v1"), emptySet(), "deleted"))
        assertFalse(hasConfirmedSyncState(emptyMap(), emptyMap(), setOf("employee/1"), "deleted"))
        assertEquals(HomeSyncAction.RETRY, planHomeSync(HomeSyncDecisionInput(
            localHash = "local-v2", remoteHash = "remote-v1", baselineHash = "remote-v1",
            remoteExists = true, compareAndSetSucceeded = false
        )))
    }
}
