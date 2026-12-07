package com.example.gestorempresa.data.local

import android.content.Context
import android.util.Base64
import android.util.Log
import androidx.room.withTransaction
import com.example.gestorempresa.BuildConfig
import com.example.gestorempresa.data.local.entities.*
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.*
import java.security.MessageDigest
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
enum class HomeSyncStatus { CONNECTING, SYNCED, PENDING }

data class HomeSyncConflict(
    val id: String,
    val kind: String,
    val sourceRecordId: String,
    val payload: String
)

class HomeCloudSync(context: Context, private val companyUid: String) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("company_sync_$companyUid", Context.MODE_PRIVATE)
    private val deviceId = prefs.getString(KEY_DEVICE, null) ?: UUID.randomUUID().toString().also {
        prefs.edit().putString(KEY_DEVICE, it).apply()
    }
    private val firestore: FirebaseFirestore by lazy {
        val firebaseApp = if (BuildConfig.DEBUG && BuildConfig.AUTH_EMULATOR_HOST.isNotBlank()) {
            FirebaseApp.getApps(appContext).firstOrNull { it.name == "gestor-empresa-pruebas" }
        } else FirebaseApp.getInstance()
        FirebaseFirestore.getInstance(requireNotNull(firebaseApp) { "Firebase no está inicializado" })
    }
    private val records by lazy {
        firestore.collection("companyData").document(companyUid).collection("records")
    }
    private val conflicts by lazy {
        firestore.collection("companyData").document(companyUid).collection("conflicts")
    }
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
        val catalogs = combine(dao.suppliers(), dao.materials(), dao.workerMeta(), dao.assignments(), dao.obligations()) { _, _, _, _, _ -> Unit }
        val activity = combine(dao.tasks(), dao.materialUses(), dao.zoneLocations()) { _, _, _ -> Unit }
        val localChanges = combine(core, catalogs, activity) { _, _, _ -> Unit }.onStart { emit(Unit) }
        val remoteListener = launch {
            callbackFlow {
                val registration = records.addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                    if (error != null) {
                        mutableStatus.value = HomeSyncStatus.PENDING
                        Log.w(TAG, "No se pudo observar la sincronización remota; se reintentará al recuperar conexión", error)
                    } else if (snapshot != null && !snapshot.metadata.isFromCache) {
                        mutableStatus.value = HomeSyncStatus.CONNECTING
                        trySend(snapshot.documents.mapNotNull(::readRemote).associateBy { it.documentId })
                    }
                }
                awaitClose { registration.remove() }
            }.collect { remoteCache.value = it }
        }
        val conflictListener = launch {
            callbackFlow {
                val registration = conflicts.addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        Log.w(TAG, "No se pudieron consultar los conflictos", error)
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
            }.collect { mutableConflicts.value = it }
        }
        try {
            combine(localChanges, remoteCache.filterNotNull()) { _, remote -> remote }.debounce(350).collect { remote ->
                try {
                    synchronize(database, remote)
                    mutableStatus.value = HomeSyncStatus.SYNCED
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    mutableStatus.value = HomeSyncStatus.PENDING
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

    private suspend fun synchronize(database: HomeDatabase, remote: Map<String, RemoteRecord>) = mutex.withLock {
        val dao = database.homeDao()
        val authenticatedUid = FirebaseAuth.getInstance(firestore.app).currentUser?.uid
        check(authenticatedUid == companyUid) { "La sesión no corresponde a esta empresa" }
        val local = loadLocal(dao).associateBy { it.documentId }
        val baselines = readBaselines().toMutableMap()
        val import = mutableListOf<RemoteRecord>()
        val remove = mutableListOf<LocalRecord>()
        val keys = (remote.keys + local.keys + baselines.keys).toSet()

        for (key in keys) {
            val cloud = remote[key]
            val device = local[key]
            val baseline = baselines[key]
            when {
                cloud == null && device != null -> {
                    // Nunca estuvo en nube, o la última modificación local debe publicarse.
                    val written = writeIfRevision(device, expectedRevision = 0L)
                    if (written != null) {
                        baselines[key] = Baseline(device.hash, written.revision)
                        updateRemoteCache(key, written)
                    }
                }
                cloud == null && device == null -> baselines.remove(key)
                cloud != null && device == null -> {
                    if (cloud.deleted) {
                        baselines[key] = Baseline(TOMBSTONE_HASH, cloud.revision)
                    } else if (baseline == null) {
                        import += cloud
                        baselines[key] = Baseline(cloud.hash, cloud.revision)
                    } else {
                        // El registro se borró en este teléfono: publica una marca de borrado.
                        val deleted = writeTombstoneIfRevision(cloud, baseline.revision)
                        if (deleted != null) {
                            baselines[key] = Baseline(TOMBSTONE_HASH, deleted.revision)
                            updateRemoteCache(key, deleted)
                        }
                    }
                }
                cloud != null && device != null && cloud.deleted -> {
                    if (device.hash != baseline?.hash) archiveConflict(key, device, cloud.revision)
                    remove += device
                    baselines[key] = Baseline(TOMBSTONE_HASH, cloud.revision)
                }
                cloud != null && device != null && cloud.hash == device.hash -> {
                    baselines[key] = Baseline(cloud.hash, cloud.revision)
                }
                cloud != null && device != null -> {
                    val localChanged = baseline == null || device.hash != baseline.hash
                    val remoteChanged = baseline == null || cloud.hash != baseline.hash
                    when {
                        localChanged && !remoteChanged -> {
                            val written = writeIfRevision(device, cloud.revision)
                            if (written != null) {
                                baselines[key] = Baseline(device.hash, written.revision)
                                updateRemoteCache(key, written)
                            }
                        }
                        !localChanged && remoteChanged -> {
                            import += cloud
                            baselines[key] = Baseline(cloud.hash, cloud.revision)
                        }
                        else -> {
                            // Conflicto simultáneo: conservar una copia privada antes de aplicar
                            // la versión aceptada por Firestore. No se descarta silenciosamente.
                            archiveConflict(key, device, cloud.revision)
                            import += cloud
                            baselines[key] = Baseline(cloud.hash, cloud.revision)
                        }
                    }
                }
            }
        }
        if (import.isNotEmpty() || remove.isNotEmpty()) {
            database.withTransaction {
                import.forEach { applyRemote(dao, it) }
                remove.forEach { removeLocal(dao, it) }
            }
        }
        writeBaselines(baselines)
    }

    private suspend fun loadLocal(dao: HomeDao): List<LocalRecord> = buildList {
        dao.employees().first().forEach { add(local("employee", it.id.toString(), it)) }
        dao.projects().first().forEach { add(local("project", it.id.toString(), it)) }
        dao.hours().first().forEach { add(local("hours", it.id.toString(), it)) }
        dao.movements().first().forEach { add(local("movement", it.id.toString(), it)) }
        dao.subcontractors().first().forEach { add(local("subcontractor", it.id.toString(), it)) }
        dao.suppliers().first().forEach { add(local("supplier", it.id.toString(), it)) }
        dao.materials().first().forEach { add(local("material", it.id.toString(), it)) }
        dao.workerMeta().first().forEach { add(local("workerMeta", identity(it.workerKind, it.workerId.toString(), it.workZone), it)) }
        dao.assignments().first().forEach { add(local("assignment", identity(it.workerKind, it.workerId.toString(), it.projectId.toString()), it)) }
        dao.obligations().first().forEach { add(local("obligation", it.id.toString(), it)) }
        dao.tasks().first().forEach { add(local("task", it.id.toString(), it)) }
        dao.materialUses().first().forEach { add(local("materialUse", it.id.toString(), it)) }
        dao.zoneLocations().first().forEach { add(local("zoneLocation", identity(it.workerKind, it.workerId.toString(), it.workZone), it)) }
    }

    private suspend fun applyRemote(dao: HomeDao, value: RemoteRecord) {
        when (value.kind) {
            "employee" -> {
                val remote = JSON.decodeFromString<EmpleadoEntity>(value.payload)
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
            "materialUse" -> dao.putSyncedMaterialUse(JSON.decodeFromString(value.payload))
            "zoneLocation" -> dao.putSyncedZoneLocation(JSON.decodeFromString(value.payload))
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
            "workerMeta" -> identityParts(value.identity).let { dao.deleteWorkerZone(it[0], it[1].toLong(), it[2]) }
            "assignment" -> identityParts(value.identity).let { dao.unassign(it[0], it[1].toLong(), it[2].toLong()) }
            "obligation" -> dao.removeSyncedObligation(value.identity.toLong())
            "task" -> dao.removeSyncedTask(value.identity.toLong())
            "materialUse" -> dao.removeSyncedMaterialUse(value.identity.toLong())
            "zoneLocation" -> identityParts(value.identity).let { dao.deleteZoneLocation(it[0], it[1].toLong(), it[2]) }
        }
    }

    private suspend fun writeIfRevision(local: LocalRecord, expectedRevision: Long): RemoteRecord? {
        val ref = records.document(local.documentId)
        val next = firestore.runTransaction { transaction ->
            val current = transaction.get(ref)
            val revision = current.getLong("revision") ?: 0L
            if (revision != expectedRevision) return@runTransaction null
            val updated = revision + 1
            transaction.set(ref, mapOf(
                "kind" to local.kind, "identity" to local.identity, "payload" to local.payload,
                "hash" to local.hash, "revision" to updated, "deleted" to false,
                "updatedAt" to FieldValue.serverTimestamp(), "deviceId" to deviceId
            ))
            updated
        }.awaitTask()
        return next?.let { RemoteRecord(local.documentId, local.kind, local.identity, local.payload, local.hash, it, false) }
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
        return next?.let { current.copy(payload = "", hash = TOMBSTONE_HASH, revision = it, deleted = true) }
    }

    private suspend fun archiveConflict(key: String, local: LocalRecord, remoteRevision: Long) {
        val conflictId = sha256("$key|$remoteRevision|${local.hash}|$deviceId")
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
        val payload = document.getString("payload").orEmpty()
        val hash = document.getString("hash") ?: if (deleted) TOMBSTONE_HASH else sha256(payload)
        return RemoteRecord(document.id, kind, identity, payload, hash, document.getLong("revision") ?: 0L, deleted)
    }

    private fun readBaselines(): Map<String, Baseline> = try {
        JSON.decodeFromString(prefs.getString(KEY_BASELINES, "{}") ?: "{}")
    } catch (_: Exception) { emptyMap() }

    private fun writeBaselines(value: Map<String, Baseline>) {
        prefs.edit().putString(KEY_BASELINES, JSON.encodeToString(value)).apply()
    }

    private fun updateRemoteCache(key: String, value: RemoteRecord) {
        remoteCache.update { (it ?: emptyMap()) + (key to value) }
    }

    private inline fun <reified T> local(kind: String, identity: String, value: T): LocalRecord {
        val payload = JSON.encodeToString(value)
        val documentId = documentId(kind, identity)
        return LocalRecord(documentId, kind, identity, payload, sha256(payload))
    }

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
