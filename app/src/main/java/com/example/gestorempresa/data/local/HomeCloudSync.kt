package com.example.gestorempresa.data.local

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.util.Log
import androidx.room.withTransaction
import com.example.gestorempresa.BuildConfig
import com.example.gestorempresa.data.auth.FirebaseFirestoreProvider
import com.example.gestorempresa.data.local.entities.*
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.*
import com.google.firebase.storage.FirebaseStorage
import com.example.gestorempresa.data.media.AttachmentStorage
import java.io.File
import java.text.Normalizer
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

/**
 * Sincronización privada por empresa. Room sigue siendo la lectura inmediata y la cola durable:
 * una caída de red nunca bloquea los formularios; al reconectar, el flujo local vuelve a intentarlo.
 * Los documentos se versionan por registro, no como una copia completa de la base de datos.
 */
enum class HomeSyncStatus { CONNECTING, SYNCED, PENDING, ERROR, PERMISSION_DENIED }

private class SyncPermissionFailure(val operation: String, val kind: String) :
    Exception("Firestore rechazó $operation (tipo=$kind)")

data class HomeSyncConflict(
    val id: String,
    val kind: String,
    val sourceRecordId: String,
    val payload: String
)

internal fun quickCatalogCanonicalName(value: String): String = Normalizer
    .normalize(value.trim().replace(Regex("\\s+"), " "), Normalizer.Form.NFD)
    .replace(Regex("\\p{Mn}+"), "")
    .lowercase(Locale.ROOT)

internal fun quickCatalogDocumentId(canonicalName: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(quickCatalogCanonicalName(canonicalName).toByteArray(Charsets.UTF_8))
    val hex = "0123456789abcdef"
    return buildString(digest.size * 2) {
        digest.forEach { byte ->
            val value = byte.toInt() and 0xff
            append(hex[value ushr 4])
            append(hex[value and 0x0f])
        }
    }
}

internal data class QuickSupplierReferencePlan(
    val upserts: Map<String, String>,
    val staleIds: Set<String>
)

internal fun hasUnsyncedRecordChanges(localHashes: Map<String, String>, baselineHashes: Map<String, String>, tombstoneHash: String): Boolean =
    localHashes.any { (key, hash) -> baselineHashes[key] != hash } ||
        baselineHashes.any { (key, hash) -> key !in localHashes && hash != tombstoneHash }

internal fun syncConflictDocumentId(recordKey: String, remoteRevision: Long, localHash: String): String =
    MessageDigest.getInstance("SHA-256").digest("$recordKey|$remoteRevision|$localHash".toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

internal fun changedSinceRoomSnapshot(snapshotHash: String?, currentHash: String?): Boolean = snapshotHash != currentHash

/** Plans deterministic, minimal supplier references without touching supplier records in Room. */
internal fun quickSupplierReferencePlan(
    existingNames: Map<String, String?>,
    localNamesById: Map<String, String>
): QuickSupplierReferencePlan {
    val desired = localNamesById.mapNotNull { (id, name) ->
        val safeName = name.trim().take(120)
        if (id.isBlank() || safeName.isBlank()) null else id to safeName
    }.toMap()
    val changed = desired.filter { (id, name) -> existingNames[id] != name }
    val stale = existingNames.keys - desired.keys
    return QuickSupplierReferencePlan(upserts = changed, staleIds = stale)
}

/** Release uses Firebase real; local Debug sync is allowed only when its emulator was opted in. */
internal fun shouldSyncQuickReferences(isDebug: Boolean, emulatorHost: String): Boolean =
    !isDebug || emulatorHost.isNotBlank()

class HomeCloudSync(context: Context, private val localCompanyId: Long, private val companyUid: String) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("company_sync_$companyUid", Context.MODE_PRIVATE)
    private val deviceId = prefs.getString(KEY_DEVICE, null) ?: UUID.randomUUID().toString().also {
        prefs.edit().putString(KEY_DEVICE, it).apply()
    }
    private val firestore: FirebaseFirestore by lazy {
        val firebaseApp = if (BuildConfig.DEBUG && BuildConfig.AUTH_EMULATOR_HOST.isNotBlank()) {
            FirebaseApp.getApps(appContext).firstOrNull { it.name == "gestor-empresa-pruebas" }
        } else FirebaseApp.getInstance()
        FirebaseFirestoreProvider.get(requireNotNull(firebaseApp) { "Firebase no está inicializado" })
    }
    private val records by lazy {
        firestore.collection("companyData").document(companyUid).collection("records")
    }
    private val conflicts by lazy {
        firestore.collection("companyData").document(companyUid).collection("conflicts")
    }
    private val storage by lazy { FirebaseStorage.getInstance(firestore.app) }
    private val attachmentStorage by lazy { AttachmentStorage(appContext, localCompanyId) }
    private val mutex = Mutex()
    private val remoteCache = MutableStateFlow<Map<String, RemoteRecord>?>(null)
    private val mutableStatus = MutableStateFlow(HomeSyncStatus.CONNECTING)
    val status = mutableStatus.asStateFlow()
    private val mutableConflicts = MutableStateFlow<List<HomeSyncConflict>>(emptyList())
    val pendingConflicts = mutableConflicts.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    suspend fun run(database: HomeDatabase) = coroutineScope {
        val dao = database.homeDao()
        val core = combine(dao.employees(), dao.projects(), dao.hours(), dao.movements(), dao.subcontractors()) { _, _, _, _, _ -> Unit }
        val catalogBase = combine(dao.suppliers(), dao.materials(), dao.workerMeta(), dao.assignments(), dao.obligations()) { _, _, _, _, _ -> Unit }
        val catalogs = combine(catalogBase, dao.projectBudgets()) { _, _ -> Unit }
        val activityBase = combine(dao.tasks(), dao.materialUses(), dao.zoneLocations(), dao.shifts(), dao.weeklyTimes()) { _, _, _, _, _ -> Unit }
        val activity = if (ATTACHMENT_CLOUD_SYNC_ENABLED) {
            combine(activityBase, dao.attachments()) { _, _ -> Unit }
        } else activityBase
        val localChanges = merge(
            combine(core, catalogs, activity) { _, _, _ -> Unit }.onStart { emit(Unit) },
            flow { while (true) { delay(SYNC_RETRY_MILLIS); emit(Unit) } }
        )
        val remoteListener = launch {
            callbackFlow {
                val registration = records.addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                    if (error != null) {
                        remoteCache.value = null
                        launch {
                            mutableStatus.value = if (error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED)
                                HomeSyncStatus.PERMISSION_DENIED else failureStatus(database)
                        }
                        Log.w(TAG, "No se pudo observar la sincronización remota; se reintentará al recuperar conexión", error)
                        close(error)
                    } else if (snapshot != null && !snapshot.metadata.isFromCache) {
                        mutableStatus.value = HomeSyncStatus.CONNECTING
                        trySend(snapshot.documents.mapNotNull(::readRemote).associateBy { it.documentId })
                    } else if (snapshot != null) {
                        launch {
                            if (hasPendingLocalChanges(database)) mutableStatus.value = HomeSyncStatus.PENDING
                        }
                    }
                }
                awaitClose { registration.remove() }
            }.retryWhen { error, _ ->
                if (error is CancellationException) return@retryWhen false
                delay(SYNC_RETRY_MILLIS)
                true
            }.collect { remoteCache.value = it }
        }
        val conflictListener = launch {
            callbackFlow {
                val registration = conflicts.addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        Log.w(TAG, "No se pudieron consultar los conflictos", error)
                        close(error)
                    } else if (snapshot != null) {
                        val pending = snapshot.documents.mapNotNull { document ->
                            if (document.getBoolean("resolved") == true) return@mapNotNull null
                            val kind = document.getString("kind") ?: return@mapNotNull null
                            val source = document.getString("sourceRecordId") ?: return@mapNotNull null
                            val payload = document.getString("payload") ?: return@mapNotNull null
                            HomeSyncConflict(document.id, kind, source, payload)
                        }
                        trySend(pending)
                    }
                }
                awaitClose { registration.remove() }
            }.retryWhen { error, _ ->
                if (error is CancellationException) return@retryWhen false
                delay(SYNC_RETRY_MILLIS)
                true
            }.collect { mutableConflicts.value = it }
        }
        try {
            combine(localChanges, remoteCache) { _, remote -> remote }.debounce(350).collect { remote ->
                if (remote == null) return@collect
                try {
                    mutableStatus.value = if (synchronize(database, remote)) HomeSyncStatus.SYNCED else HomeSyncStatus.PENDING
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: SyncPermissionFailure) {
                    mutableStatus.value = HomeSyncStatus.PERMISSION_DENIED
                    Log.w(TAG, error.message.orEmpty())
                } catch (error: Exception) {
                    mutableStatus.value = failureStatus(database)
                    // Room conserva los datos y la escucha de Firestore vuelve a emitir al reconectar.
                    Log.w(TAG, "La sincronización quedó pendiente; se reintentará", error)
                }
            }
        } finally {
            remoteListener.cancel()
            conflictListener.cancel()
        }
    }

    /** Restaura la copia archivada como nueva revisión compartida y la marca como resuelta. */
    suspend fun restoreConflict(conflictId: String) {
        val authenticatedUid = FirebaseAuth.getInstance(firestore.app).currentUser?.uid
        check(authenticatedUid == companyUid) { "La sesión no corresponde a esta empresa" }
        val conflictRef = conflicts.document(conflictId)
        firestore.runTransaction { transaction ->
            val conflict = transaction.get(conflictRef)
            check(conflict.exists() && conflict.getBoolean("resolved") != true) { "El conflicto ya está resuelto o no existe" }
            val recordId = requireNotNull(conflict.getString("sourceRecordId"))
            val kind = requireNotNull(conflict.getString("kind"))
            val identity = requireNotNull(conflict.getString("identity"))
            val payload = requireNotNull(conflict.getString("payload"))
            val hash = requireNotNull(conflict.getString("hash"))
            val recordRef = records.document(recordId)
            val current = transaction.get(recordRef)
            val nextRevision = (current.getLong("revision") ?: 0L) + 1L
            transaction.set(recordRef, mapOf(
                "kind" to kind, "identity" to identity, "payload" to payload,
                "hash" to hash, "revision" to nextRevision, "deleted" to false,
                "updatedAt" to FieldValue.serverTimestamp(), "deviceId" to deviceId
            ))
            transaction.update(conflictRef, mapOf(
                "resolved" to true, "resolvedAt" to FieldValue.serverTimestamp()
            ))
        }.awaitTask()
    }

    /** Publishes only supplier ids and display names used by the quick-registration dropdown. */
    private suspend fun syncQuickSupplierReferences(dao: HomeDao) {
        val collection = firestore.collection("companyData").document(companyUid).collection("quickSupplierReferences")
        val suppliers = dao.suppliers().first().associate { it.id.toString() to it.nombreEmpresa }
        val existing = collection.get().awaitTask().documents.associate { it.id to it.getString("name") }
        val plan = quickSupplierReferencePlan(existing, suppliers)
        plan.upserts.entries.toList().chunked(400).forEach { chunk ->
            val batch = firestore.batch()
            chunk.forEach { (id, name) -> batch.set(collection.document(id), mapOf("name" to name)) }
            batch.commit().awaitTask()
        }
        plan.staleIds.toList().chunked(400).forEach { chunk ->
            val batch = firestore.batch()
            chunk.forEach { id -> batch.delete(collection.document(id)) }
            batch.commit().awaitTask()
        }
    }

    /** Publishes only distinct, non-sensitive form values; never employee/material records. */
    private suspend fun syncQuickCatalogReferences(dao: HomeDao) {
        val trades = dao.employees().first().map { it.oficio } + dao.subcontractors().first().map { it.oficio }
        val units = dao.materials().first().map { it.unidadMedida }
        syncQuickNameReferences("quickTradeReferences", trades)
        syncQuickNameReferences("quickUnitReferences", units)
    }

    private suspend fun syncQuickNameReferences(collectionName: String, rawNames: List<String>) {
        val collection = firestore.collection("companyData").document(companyUid).collection(collectionName)
        val values = rawNames.asSequence()
            .map { it.trim().replace(Regex("\\s+"), " ") }
            .filter(String::isNotBlank)
            .groupBy(::quickCatalogCanonicalName)
            .mapValues { (_, names) -> names.minByOrNull { it.lowercase(Locale.ROOT) }.orEmpty() }
            .filterKeys(String::isNotBlank)
            .mapKeys { (canonical, _) -> quickCatalogDocumentId(canonical) }
        val existing = collection.get().awaitTask().documents.associateBy { it.id }
        val changes = mutableListOf<Pair<com.google.firebase.firestore.DocumentReference, Map<String, Any>>>()
        values.forEach { (id, name) ->
            if (existing[id]?.getString("name") != name) changes += collection.document(id) to mapOf("name" to name.take(120))
        }
        changes.chunked(400).forEach { chunk ->
            val batch = firestore.batch()
            chunk.forEach { (reference, value) -> batch.set(reference, value) }
            batch.commit().awaitTask()
        }
    }

    private suspend fun synchronize(database: HomeDatabase, remote: Map<String, RemoteRecord>): Boolean = mutex.withLock {
        val dao = database.homeDao()
        val authenticatedUid = FirebaseAuth.getInstance(firestore.app).currentUser?.uid
        check(authenticatedUid == companyUid) { "La sesión no corresponde a esta empresa" }
        if (ATTACHMENT_CLOUD_SYNC_ENABLED) uploadPendingAttachments(dao)
        val local = loadLocal(dao).associateBy { it.documentId }
        val baselines = readBaselines().toMutableMap()
        val originalBaselines = baselines.toMap()
        val deletionIntents = dao.pendingSyncDeletions().associateBy { it.documentId }
        val import = mutableListOf<RemoteRecord>()
        val remove = mutableListOf<LocalRecord>()
        val acknowledgeDeletions = mutableSetOf<String>()
        var lostCompareAndSet = false
        var permissionFailure: SyncPermissionFailure? = null
        val keys = (remote.keys + local.keys + baselines.keys + deletionIntents.keys).toSet()

        for (key in keys) {
            val cloud = remote[key]
            val device = local[key]
            val baseline = baselines[key]
            val deletion = deletionIntents[key]
            val decision = planHomeSync(HomeSyncDecisionInput(
                localHash = device?.hash,
                remoteHash = cloud?.hash,
                baselineHash = baseline?.hash,
                remoteExists = cloud != null,
                remoteDeleted = cloud?.deleted == true,
                explicitLocalDeletion = deletion != null
            ))
            if (!ATTACHMENT_CLOUD_SYNC_ENABLED && cloud?.kind == "attachment") {
                // No importar ni cambiar el estado local mientras el equipo mantenga desactivado Storage.
                baselines.remove(key)
                continue
            }
            var operation = "comparación"
            try {
            when {
                cloud == null && device != null && decision == HomeSyncAction.UPLOAD_LOCAL -> {
                    operation = "crear registro"
                    // Nunca estuvo en nube, o la última modificación local debe publicarse.
                    val written = writeIfRevision(device, expectedRevision = 0L)
                    if (written != null) {
                        baselines[key] = Baseline(device.hash, written.revision)
                        updateRemoteCache(key, written)
                    } else lostCompareAndSet = true
                }
                cloud == null && device == null -> {
                    baselines.remove(key)
                    if (deletion != null) acknowledgeDeletions += key
                }
                cloud != null && device == null -> {
                    if (cloud.deleted) {
                        baselines[key] = Baseline(TOMBSTONE_HASH, cloud.revision)
                        if (deletion != null) acknowledgeDeletions += key
                    } else if (decision == HomeSyncAction.IMPORT_REMOTE) {
                        // Missing in Room without a durable deletion intent is not a user deletion.
                        import += cloud
                        baselines[key] = Baseline(cloud.hash, cloud.revision)
                    } else if (decision == HomeSyncAction.DELETE_REMOTE && baseline != null && baseline.revision == cloud.revision) {
                        operation = "confirmar eliminación"
                        val deleted = writeTombstoneIfRevision(cloud, baseline.revision)
                        if (deleted != null) {
                            baselines[key] = Baseline(TOMBSTONE_HASH, deleted.revision)
                            updateRemoteCache(key, deleted)
                            acknowledgeDeletions += key
                        } else lostCompareAndSet = true
                    } else if (decision == HomeSyncAction.KEEP_BOTH_AS_CONFLICT) {
                        operation = "archivar conflicto"
                        // Preserve the local deletion request as a resolvable conflict if cloud moved.
                        archiveConflict(key, requireNotNull(deletion).toLocalRecord(), cloud.revision)
                        import += cloud
                        baselines[key] = Baseline(cloud.hash, cloud.revision)
                        acknowledgeDeletions += key
                    }
                }
                cloud != null && device != null && cloud.deleted && decision == HomeSyncAction.REMOVE_LOCAL -> {
                    operation = "archivar conflicto"
                    if (device.hash != baseline?.hash) archiveConflict(key, device, cloud.revision)
                    remove += device
                    baselines[key] = Baseline(TOMBSTONE_HASH, cloud.revision)
                }
                cloud != null && device != null && decision == HomeSyncAction.NO_CHANGE -> {
                    if (deletion != null) acknowledgeDeletions += key
                    baselines[key] = Baseline(cloud.hash, cloud.revision)
                }
                cloud != null && device != null -> {
                    if (deletion != null) acknowledgeDeletions += key
                    when {
                        decision == HomeSyncAction.UPLOAD_LOCAL -> {
                            operation = "actualizar registro"
                            val written = writeIfRevision(device, cloud.revision)
                            if (written != null) {
                                baselines[key] = Baseline(device.hash, written.revision)
                                updateRemoteCache(key, written)
                            } else lostCompareAndSet = true
                        }
                        decision == HomeSyncAction.IMPORT_REMOTE -> {
                            import += cloud
                            baselines[key] = Baseline(cloud.hash, cloud.revision)
                        }
                        decision == HomeSyncAction.KEEP_BOTH_AS_CONFLICT -> {
                            operation = "archivar conflicto"
                            // Conflicto simultáneo: conservar una copia privada antes de aplicar
                            // la versión aceptada por Firestore. No se descarta silenciosamente.
                            archiveConflict(key, device, cloud.revision)
                            import += cloud
                            baselines[key] = Baseline(cloud.hash, cloud.revision)
                        }
                        else -> lostCompareAndSet = true
                    }
                }
            }
            } catch (error: FirebaseFirestoreException) {
                if (error.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) throw error
                // Keep this record and its baseline intact; other records can still be reconciled.
                val kind = device?.kind ?: cloud?.kind ?: deletion?.kind ?: "unknown"
                acknowledgeDeletions.remove(key)
                permissionFailure = SyncPermissionFailure(operation, kind)
                Log.w(TAG, "Firestore denegó $operation: tipo=$kind referencia=${sha256(key).take(10)}")
            }
        }
        if (import.isNotEmpty() || remove.isNotEmpty()) {
            // Descarga fuera de la transacción Room para no mantener bloqueada la base durante la red.
            val obsoleteAttachmentFiles = mutableListOf<String>()
            val preparedImports = import.map { value ->
                if (value.kind != "attachment") value
                else {
                    val attachment = JSON.decodeFromString<HomeAttachment>(value.payload)
                    val downloaded = downloadedAttachment(attachment)
                    dao.attachmentOnce(attachment.id)?.path?.takeIf { it != downloaded.path }?.let(obsoleteAttachmentFiles::add)
                    value.copy(payload = JSON.encodeToString(downloaded))
                }
            }
            val skippedAsChanged = mutableSetOf<String>()
            database.withTransaction {
                // Recheck Room while holding its write transaction. A form may have saved after
                // the sync snapshot; never replace or remove that newer local value from a stale plan.
                val latestLocal = loadLocal(dao).associateBy { it.documentId }
                preparedImports.forEach { value ->
                    if (changedSinceRoomSnapshot(local[value.documentId]?.hash, latestLocal[value.documentId]?.hash)) {
                        skippedAsChanged += value.documentId
                    } else applyRemote(dao, value)
                }
                remove.forEach { value ->
                    if (changedSinceRoomSnapshot(local[value.documentId]?.hash, latestLocal[value.documentId]?.hash)) {
                        skippedAsChanged += value.documentId
                    } else removeLocal(dao, value)
                }
            }
            // Let the next pass compare the preserved local edit against the same cloud revision.
            skippedAsChanged.forEach { key ->
                originalBaselines[key]?.let { baselines[key] = it } ?: baselines.remove(key)
            }
            (acknowledgeDeletions - skippedAsChanged).forEach { dao.acknowledgeSyncDeletion(it) }
            obsoleteAttachmentFiles.forEach { path -> runCatching { attachmentStorage.delete(path) } }
        } else {
            acknowledgeDeletions.forEach { dao.acknowledgeSyncDeletion(it) }
        }
        // Publish minimal form references after Room has reconciled remote records. This prevents
        // a newly installed, initially empty device from removing references before import.
        if (shouldSyncQuickReferences(BuildConfig.DEBUG, BuildConfig.AUTH_EMULATOR_HOST)) {
            try {
                syncQuickSupplierReferences(dao)
            } catch (error: FirebaseFirestoreException) {
                if (error.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) throw error
                permissionFailure = SyncPermissionFailure("las referencias de proveedores", "supplierReference")
            }
        }
        // Trade and unit catalogs remain emulator-only: Release publishes only supplier names
        // required by the material form, never a broader set of local catalog values.
        if (BuildConfig.DEBUG && BuildConfig.AUTH_EMULATOR_HOST.isNotBlank()) {
            syncQuickCatalogReferences(dao)
        }
        writeBaselines(baselines)
        permissionFailure?.let { throw it }
        if (lostCompareAndSet) return@withLock false
        val latestLocalHashes = loadLocal(dao).associate { it.documentId to it.hash }
        val latestPendingDeletions = dao.pendingSyncDeletions().mapTo(mutableSetOf()) { it.documentId }
        hasConfirmedSyncState(latestLocalHashes, baselines.mapValues { it.value.hash }, latestPendingDeletions, TOMBSTONE_HASH)
    }

    /** A local-vs-baseline comparison keeps offline status messages tied to actual unsynced data. */
    private suspend fun hasPendingLocalChanges(database: HomeDatabase): Boolean = mutex.withLock {
        val local = loadLocal(database.homeDao()).associateBy { it.documentId }
        val baselines = readBaselines()
        val deletionPending = database.homeDao().pendingSyncDeletions().isNotEmpty()
        deletionPending || hasUnsyncedRecordChanges(
            local.mapValues { it.value.hash }, baselines.mapValues { it.value.hash }, TOMBSTONE_HASH
        )
    }

    private suspend fun failureStatus(database: HomeDatabase): HomeSyncStatus = try {
        if (hasPendingLocalChanges(database)) HomeSyncStatus.PENDING else HomeSyncStatus.ERROR
    } catch (error: Exception) {
        Log.w(TAG, "No se pudo determinar si hay cambios locales pendientes", error)
        HomeSyncStatus.ERROR
    }

    private suspend fun loadLocal(dao: HomeDao): List<LocalRecord> = buildList {
        // Photos stay on each device without Firebase Storage; omit local paths from the shared hash.
        dao.employees().first().forEach { add(local("employee", it.id.toString(), employeeForCloudSync(it))) }
        dao.projects().first().forEach { add(local("project", it.id.toString(), it)) }
        dao.hours().first().forEach { add(local("hours", it.id.toString(), it)) }
        dao.movements().first().forEach { add(local("movement", it.id.toString(), it)) }
        dao.subcontractors().first().forEach { add(local("subcontractor", it.id.toString(), subcontractorForCloudSync(it))) }
        dao.suppliers().first().forEach { add(local("supplier", it.id.toString(), it)) }
        dao.materials().first().forEach { add(local("material", it.id.toString(), it)) }
        dao.workerMeta().first().forEach { add(local("workerMeta", identity(it.workerKind, it.workerId.toString(), it.workZone), it)) }
        dao.assignments().first().forEach { add(local("assignment", identity(it.workerKind, it.workerId.toString(), it.projectId.toString()), it)) }
        dao.obligations().first().forEach { add(local("obligation", it.id.toString(), it)) }
        dao.tasks().first().forEach { add(local("task", it.id.toString(), it)) }
        dao.events().first().forEach { add(local("event", it.id.toString(), it)) }
        dao.materialUses().first().forEach { add(local("materialUse", it.id.toString(), it)) }
        dao.zoneLocations().first().forEach { add(local("zoneLocation", identity(it.workerKind, it.workerId.toString(), it.workZone), it)) }
        dao.shifts().first().forEach { add(local("shift", it.id.toString(), it)) }
        dao.weeklyTimes().first().forEach { add(local("weeklyTime", it.id.toString(), it)) }
        dao.projectBudgets().first().forEach { add(local("projectBudget", it.projectId.toString(), it)) }
        if (ATTACHMENT_CLOUD_SYNC_ENABLED) {
            dao.attachments().first().forEach { attachment ->
                // La ruta absoluta solo es válida en este móvil y nunca debe subirse a Firestore.
                add(local("attachment", attachment.id.toString(), attachment.copy(path = "")))
            }
        }
    }

    private suspend fun uploadPendingAttachments(dao: HomeDao) {
        dao.attachments().first().filter { it.remotePath.isBlank() }.forEach { attachment ->
            val source = File(attachment.path)
            check(source.isFile && source.length() > 0) { "No se encuentra el archivo local ${attachment.name}" }
            // Una ruta nueva por versión conserva el archivo remoto anterior si hay edición/conflicto.
            val remotePath = "$companyUid/attachments/${attachment.id}/${UUID.randomUUID()}"
            val reference = attachmentReference(attachment.id, remotePath)
            reference.putFile(Uri.fromFile(source)).awaitTask()
            dao.updateAttachmentRemotePath(attachment.id, remotePath)
        }
    }

    private suspend fun downloadedAttachment(value: HomeAttachment): HomeAttachment {
        if (value.remotePath.isBlank()) return value.copy(path = "")
        val suffix = value.name.substringAfterLast('.', "bin").replace(Regex("[^A-Za-z0-9]"), "").take(8).ifBlank { "bin" }
        attachmentStorage.folder.mkdirs()
        val target = File.createTempFile("sync_${value.id}_", ".$suffix", attachmentStorage.folder)
        try {
            attachmentReference(value.id, value.remotePath).getFile(target).awaitTask()
        } catch (error: Exception) {
            target.delete()
            throw error
        }
        return value.copy(path = target.absolutePath)
    }

    private suspend fun applyRemote(dao: HomeDao, value: RemoteRecord) {
        when (value.kind) {
            "employee" -> {
                val remote = decodeSyncedEmployee(value.payload)
                val localPhoto = dao.employeeOnce(remote.id)?.fotoUrl
                dao.putSyncedEmployee(remote.copy(fotoUrl = localPhoto))
            }
            "project" -> dao.putSyncedProject(JSON.decodeFromString(value.payload))
            "hours" -> dao.putSyncedHours(JSON.decodeFromString(value.payload))
            "movement" -> dao.putSyncedMovement(JSON.decodeFromString(value.payload))
            "subcontractor" -> {
                val remote = JSON.decodeFromString<SubcontratadoEntity>(value.payload)
                val localPhoto = dao.subcontractorOnce(remote.id)?.fotoUrl
                dao.putSyncedSubcontractor(remote.copy(fotoUrl = localPhoto))
            }
            "supplier" -> dao.putSyncedSupplier(JSON.decodeFromString(value.payload))
            "material" -> dao.putSyncedMaterial(JSON.decodeFromString(value.payload))
            "workerMeta" -> dao.putSyncedWorkerMeta(JSON.decodeFromString(value.payload))
            "assignment" -> dao.putSyncedAssignment(JSON.decodeFromString(value.payload))
            "obligation" -> dao.putSyncedObligation(JSON.decodeFromString(value.payload))
            "task" -> dao.putSyncedTask(JSON.decodeFromString(value.payload))
            "event" -> dao.putSyncedEvent(JSON.decodeFromString(value.payload))
            "materialUse" -> dao.putSyncedMaterialUse(JSON.decodeFromString(value.payload))
            "zoneLocation" -> dao.putSyncedZoneLocation(JSON.decodeFromString(value.payload))
            "shift" -> dao.putSyncedShift(JSON.decodeFromString(value.payload))
            "weeklyTime" -> dao.putSyncedWeeklyTime(JSON.decodeFromString(value.payload))
            "projectBudget" -> dao.putSyncedProjectBudget(JSON.decodeFromString(value.payload))
            "attachment" -> {
                dao.putSyncedAttachment(JSON.decodeFromString(value.payload))
            }
        }
    }

    private suspend fun removeLocal(dao: HomeDao, value: LocalRecord) {
        when (value.kind) {
            "employee" -> dao.removeSyncedEmployee(value.identity.toLong())
            "project" -> dao.removeSyncedProject(value.identity.toLong())
            "hours" -> dao.removeSyncedHours(value.identity.toLong())
            "movement" -> dao.removeSyncedMovement(value.identity.toLong())
            "subcontractor" -> dao.removeSyncedSubcontractor(value.identity.toLong())
            "supplier" -> dao.removeSyncedSupplier(value.identity.toLong())
            "material" -> dao.removeSyncedMaterial(value.identity.toLong())
            "workerMeta" -> identityParts(value.identity).let { dao.removeSyncedWorkerZone(it[0], it[1].toLong(), it[2]) }
            "assignment" -> identityParts(value.identity).let { dao.removeSyncedAssignment(it[0], it[1].toLong(), it[2].toLong()) }
            "obligation" -> dao.removeSyncedObligation(value.identity.toLong())
            "task" -> dao.removeSyncedTask(value.identity.toLong())
            "event" -> dao.removeSyncedEvent(value.identity.toLong())
            "materialUse" -> dao.removeSyncedMaterialUse(value.identity.toLong())
            "zoneLocation" -> identityParts(value.identity).let { dao.removeSyncedZoneLocation(it[0], it[1].toLong(), it[2]) }
            "shift" -> dao.removeSyncedShift(value.identity.toLong())
            "weeklyTime" -> dao.removeSyncedWeeklyTime(value.identity.toLong())
            "projectBudget" -> dao.removeSyncedProjectBudget(value.identity.toLong())
            "attachment" -> {
                dao.attachmentOnce(value.identity.toLong())?.let { attachmentStorage.delete(it.path) }
                dao.removeSyncedAttachment(value.identity.toLong())
            }
        }
    }

    private suspend fun writeIfRevision(local: LocalRecord, expectedRevision: Long): RemoteRecord? {
        val ref = records.document(local.documentId)
        val next = firestore.runTransaction { transaction ->
            val current = transaction.get(ref)
            val revision = current.getLong("revision") ?: 0L
            if (revision != expectedRevision) return@runTransaction null
            val updated = revision + 1
            val previousPayload = current.getString("payload")
            transaction.set(ref, mapOf(
                "kind" to local.kind, "identity" to local.identity, "payload" to local.payload,
                "hash" to local.hash, "revision" to updated, "deleted" to false,
                "updatedAt" to FieldValue.serverTimestamp(), "deviceId" to deviceId
            ))
            updated to previousPayload
        }.awaitTask()
        if (next != null && local.kind == "attachment") {
            runCatching {
                val oldPath = next.second?.let { JSON.decodeFromString<HomeAttachment>(it).remotePath }
                val newPath = JSON.decodeFromString<HomeAttachment>(local.payload).remotePath
                if (!oldPath.isNullOrBlank() && oldPath != newPath) attachmentReference(local.identity.toLong(), oldPath).delete().awaitTask()
            }.onFailure { Log.w(TAG, "No se pudo limpiar la versión remota anterior del adjunto", it) }
        }
        return next?.let { RemoteRecord(local.documentId, local.kind, local.identity, local.payload, local.hash, it.first, false) }
    }

    private suspend fun writeTombstoneIfRevision(current: RemoteRecord, expectedRevision: Long): RemoteRecord? {
        val ref = records.document(current.documentId)
        val next = firestore.runTransaction { transaction ->
            val latest = transaction.get(ref)
            val revision = latest.getLong("revision") ?: 0L
            if (revision != expectedRevision) return@runTransaction null
            val updated = revision + 1
            transaction.set(ref, mapOf(
                "kind" to current.kind, "identity" to current.identity, "payload" to "",
                "hash" to TOMBSTONE_HASH, "revision" to updated, "deleted" to true,
                "updatedAt" to FieldValue.serverTimestamp(), "deviceId" to deviceId
            ))
            updated
        }.awaitTask()
        if (next != null && current.kind == "attachment") {
            runCatching {
                JSON.decodeFromString<HomeAttachment>(current.payload).let { attachment ->
                    attachment.remotePath.takeIf(String::isNotBlank)?.let {
                        attachmentReference(attachment.id, it).delete().awaitTask()
                    }
                }
            }.onFailure { Log.w(TAG, "No se pudo borrar el archivo remoto eliminado", it) }
        }
        return next?.let { current.copy(payload = "", hash = TOMBSTONE_HASH, revision = it, deleted = true) }
    }

    private suspend fun archiveConflict(key: String, local: LocalRecord, remoteRevision: Long) {
        // Same conflicting snapshot seen by two devices is one unresolved issue, not two warnings.
        val conflictId = syncConflictDocumentId(key, remoteRevision, local.hash)
        val ref = conflicts.document(conflictId)
        firestore.runTransaction { transaction ->
            if (!transaction.get(ref).exists()) transaction.set(ref, mapOf(
                "sourceRecordId" to key, "kind" to local.kind, "identity" to local.identity,
                "payload" to local.payload, "hash" to local.hash, "deviceId" to deviceId,
                "createdAt" to FieldValue.serverTimestamp(), "resolved" to false
            ))
        }.awaitTask()
    }

    private fun readRemote(document: DocumentSnapshot): RemoteRecord? {
        val kind = document.getString("kind") ?: return null
        val identity = document.getString("identity") ?: return null
        val deleted = document.getBoolean("deleted") ?: false
        val rawPayload = document.getString("payload").orEmpty()
        val payload = if (deleted) rawPayload else canonicalCloudPayload(kind, rawPayload) ?: rawPayload
        // Compare semantic records, not JSON omitted-default differences or device-only photo paths.
        val hash = if (deleted) TOMBSTONE_HASH else sha256(payload)
        return RemoteRecord(document.id, kind, identity, payload, hash, document.getLong("revision") ?: 0L, deleted)
    }

    private fun canonicalCloudPayload(kind: String, payload: String): String? = runCatching {
        when (kind) {
            "employee" -> JSON.encodeToString(decodeSyncedEmployee(payload).copy(fotoUrl = null))
            "project" -> JSON.encodeToString(JSON.decodeFromString<UnidadTrabajoEntity>(payload))
            "hours" -> JSON.encodeToString(JSON.decodeFromString<RegistroHorasEntity>(payload))
            "movement" -> JSON.encodeToString(JSON.decodeFromString<HomeMovement>(payload))
            "subcontractor" -> JSON.encodeToString(JSON.decodeFromString<SubcontratadoEntity>(payload).copy(fotoUrl = null))
            "supplier" -> JSON.encodeToString(JSON.decodeFromString<ProveedorEntity>(payload))
            "material" -> JSON.encodeToString(JSON.decodeFromString<MaterialEntity>(payload))
            "workerMeta" -> JSON.encodeToString(JSON.decodeFromString<HomeWorkerMeta>(payload))
            "assignment" -> JSON.encodeToString(JSON.decodeFromString<HomeAssignment>(payload))
            "obligation" -> JSON.encodeToString(JSON.decodeFromString<HomeObligation>(payload))
            "task" -> JSON.encodeToString(JSON.decodeFromString<HomeTask>(payload))
            "event" -> JSON.encodeToString(JSON.decodeFromString<HomeEvent>(payload))
            "materialUse" -> JSON.encodeToString(JSON.decodeFromString<ConsumoMaterialEntity>(payload))
            "zoneLocation" -> JSON.encodeToString(JSON.decodeFromString<HomeZoneLocation>(payload))
            "shift" -> JSON.encodeToString(JSON.decodeFromString<HomeShift>(payload))
            "weeklyTime" -> JSON.encodeToString(JSON.decodeFromString<HomeWeeklyTime>(payload))
            "projectBudget" -> JSON.encodeToString(JSON.decodeFromString<HomeProjectBudget>(payload))
            else -> null
        }
    }.getOrNull()

    private fun readBaselines(): Map<String, Baseline> = try {
        JSON.decodeFromString(prefs.getString(KEY_BASELINES, "{}") ?: "{}")
    } catch (_: Exception) { emptyMap() }

    private suspend fun writeBaselines(value: Map<String, Baseline>) = withContext(Dispatchers.IO) {
        check(prefs.edit().putString(KEY_BASELINES, JSON.encodeToString(value)).commit()) {
            "No se pudo guardar la confirmación local de sincronización"
        }
    }

    private fun updateRemoteCache(key: String, value: RemoteRecord) {
        remoteCache.update { (it ?: emptyMap()) + (key to value) }
    }

    private fun attachmentReference(id: Long, path: String) = storage.reference.child(path).also {
        val parts = path.split('/')
        require(parts.size == 4 && parts[0] == companyUid && parts[1] == "attachments"
            && parts[2] == id.toString() && parts[3].isNotBlank()) { "Ruta remota de adjunto no válida" }
    }

    private inline fun <reified T> local(kind: String, identity: String, value: T): LocalRecord {
        val payload = JSON.encodeToString(value)
        val documentId = documentId(kind, identity)
        return LocalRecord(documentId, kind, identity, payload, sha256(payload))
    }

    private fun HomeSyncDeletionEntity.toLocalRecord() = LocalRecord(documentId, kind, identity, payload, hash)

    private fun documentId(kind: String, identity: String): String =
        Base64.encodeToString("$kind:$identity".toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    private fun identity(vararg fields: String): String =
        Base64.encodeToString(JSON.encodeToString(fields.toList()).toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    private fun identityParts(value: String): List<String> =
        JSON.decodeFromString(Base64.decode(value, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING).decodeToString())

    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        .joinToString("") { "%02x".format(it) }

    private data class LocalRecord(val documentId: String, val kind: String, val identity: String, val payload: String, val hash: String)
    private data class RemoteRecord(val documentId: String, val kind: String, val identity: String, val payload: String,
        val hash: String, val revision: Long, val deleted: Boolean)

    @Serializable private data class Baseline(val hash: String, val revision: Long)

    companion object {
        private const val TAG = "HomeCloudSync"
        private const val KEY_DEVICE = "device_id"
        private const val KEY_BASELINES = "baseline_records_v1"
        private const val TOMBSTONE_HASH = "deleted"
        private const val SYNC_RETRY_MILLIS = 30_000L
        // El equipo decidió no activar Firebase Storage ni asumir los costes del plan Blaze.
        private const val ATTACHMENT_CLOUD_SYNC_ENABLED = false
        private val JSON = Json { encodeDefaults = true; explicitNulls = false; ignoreUnknownKeys = true }
    }
}

private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { continuation ->
    addOnCompleteListener { task ->
        if (continuation.isActive) {
            if (task.isSuccessful) continuation.resume(task.result)
            else continuation.resumeWithException(task.exception ?: IllegalStateException("Sin respuesta del servidor"))
        }
    }
}
