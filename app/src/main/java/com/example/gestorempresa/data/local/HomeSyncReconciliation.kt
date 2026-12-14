package com.example.gestorempresa.data.local

import kotlinx.serialization.encodeToString

/** Safe reconciliation decisions for one company-scoped record. */
internal enum class HomeSyncAction {
    UPLOAD_LOCAL,
    IMPORT_REMOTE,
    KEEP_BOTH_AS_CONFLICT,
    DELETE_REMOTE,
    REMOVE_LOCAL,
    NO_CHANGE,
    RETRY
}

internal data class HomeSyncDecisionInput(
    val localHash: String?,
    val remoteHash: String?,
    val baselineHash: String?,
    val remoteExists: Boolean,
    val remoteDeleted: Boolean = false,
    val explicitLocalDeletion: Boolean = false,
    val compareAndSetSucceeded: Boolean = true
)

/**
 * A missing row is not a deletion: only a durable local deletion intent may tombstone a cloud row.
 * With no baseline, divergent copies cannot be ordered safely and must be preserved for review.
 */
internal fun planHomeSync(input: HomeSyncDecisionInput): HomeSyncAction {
    if (!input.compareAndSetSucceeded) return HomeSyncAction.RETRY
    val local = input.localHash
    val remote = input.remoteHash
    val baseline = input.baselineHash
    if (!input.remoteExists) return if (local == null) HomeSyncAction.NO_CHANGE else HomeSyncAction.UPLOAD_LOCAL
    if (input.remoteDeleted) return if (local == null) HomeSyncAction.NO_CHANGE else HomeSyncAction.REMOVE_LOCAL
    if (local == null) {
        if (!input.explicitLocalDeletion) return HomeSyncAction.IMPORT_REMOTE
        if (baseline == null || remote != baseline) return HomeSyncAction.KEEP_BOTH_AS_CONFLICT
        return HomeSyncAction.DELETE_REMOTE
    }
    if (local == remote) return HomeSyncAction.NO_CHANGE
    if (baseline == null) return HomeSyncAction.KEEP_BOTH_AS_CONFLICT
    val localChanged = local != baseline
    val remoteChanged = remote != baseline
    return when {
        localChanged && !remoteChanged -> HomeSyncAction.UPLOAD_LOCAL
        !localChanged && remoteChanged -> HomeSyncAction.IMPORT_REMOTE
        else -> HomeSyncAction.KEEP_BOTH_AS_CONFLICT
    }
}

internal fun hasConfirmedSyncState(
    localHashes: Map<String, String>,
    baselineHashes: Map<String, String>,
    pendingDeletions: Set<String>,
    tombstoneHash: String
): Boolean = !hasUnsyncedRecordChanges(localHashes, baselineHashes, tombstoneHash) && pendingDeletions.isEmpty()

internal fun homeSyncDocumentId(kind: String, identity: String): String =
    java.util.Base64.getUrlEncoder().withoutPadding().encodeToString("$kind:$identity".toByteArray(Charsets.UTF_8))

internal fun homeSyncIdentity(vararg fields: String): String =
    java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
        kotlinx.serialization.json.Json.encodeToString(fields.toList()).toByteArray(Charsets.UTF_8)
    )

internal fun homeSyncPayloadHash(payload: String): String = java.security.MessageDigest.getInstance("SHA-256")
    .digest(payload.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

internal fun employeeForCloudSync(value: com.example.gestorempresa.data.local.entities.EmpleadoEntity) = value.copy(fotoUrl = null)
internal fun subcontractorForCloudSync(value: com.example.gestorempresa.data.local.entities.SubcontratadoEntity) = value.copy(fotoUrl = null)
