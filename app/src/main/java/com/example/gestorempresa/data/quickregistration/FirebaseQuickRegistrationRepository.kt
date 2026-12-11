package com.example.gestorempresa.data.quickregistration

import android.util.Log
import com.example.gestorempresa.BuildConfig
import com.example.gestorempresa.data.auth.FirebaseEmailAuthService
import com.example.gestorempresa.data.auth.FirebaseFirestoreProvider
import com.example.gestorempresa.domain.quickregistration.*
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Singleton
class FirebaseQuickRegistrationRepository @Inject constructor(
    private val identity: FirebaseEmailAuthService
) : QuickRegistrationRepository {
    // The committed create result is a direct observation target. The lock listener remains the
    // recovery source after process/screen recreation and when another device changes the lock.
    // Replay closes the race where an invite is created before the observation collector subscribes.
    private val createdInvitationIds = MutableSharedFlow<String>(replay = 1, extraBufferCapacity = 8)
    override val enabled: Boolean
        get() = (BuildConfig.DEBUG && BuildConfig.AUTH_EMULATOR_HOST.isNotBlank())
            || (!BuildConfig.DEBUG && BuildConfig.QUICK_REGISTRATION_ENABLED)
    private val usingEmulators: Boolean
        get() = BuildConfig.DEBUG && BuildConfig.AUTH_EMULATOR_HOST.isNotBlank()
    override val configuredWebBaseUrl: String
        get() = if (enabled) BuildConfig.QUICK_REGISTRATION_WEB_BASE_URL else ""
    override val authenticatedAdminEmail: String?
        get() = auth.currentUser?.email?.trim()?.takeIf(String::isNotEmpty)

    private val auth: FirebaseAuth
        get() {
            if (!enabled) throw QuickRegistrationFailure("El Registro rápido no está habilitado para esta variante.")
            val app = identity.firebaseApp() ?: throw QuickRegistrationFailure(if (usingEmulators)
                "No se pudo inicializar el entorno de pruebas." else "No se pudo inicializar Firebase para la empresa.")
            val expectedProject = if (usingEmulators) "demo-registro-rapido" else BuildConfig.FIREBASE_PROJECT_ID
            if (app.options.projectId != expectedProject) throw QuickRegistrationFailure("El proyecto Firebase no coincide con esta compilación.")
            return FirebaseAuth.getInstance(app)
        }
    private val db: FirebaseFirestore
        get() {
            return FirebaseFirestoreProvider.get(auth.app)
        }

    override fun observe(): Flow<QuickRegistrationState> = callbackFlow {
        if (!enabled) {
            trySend(QuickRegistrationState(phase = QuickRegistrationPhase.DISABLED,
                message = "El Registro rápido no está habilitado para esta variante. Usa la versión configurada para el entorno autorizado."))
            close()
            return@callbackFlow
        }
        val ownerUid = runCatching { verifiedOwnerUid() }.getOrElse {
            trySend(QuickRegistrationState(phase = QuickRegistrationPhase.ERROR, message = it.userMessage()))
            close()
            return@callbackFlow
        }
        val firestore = runCatching { db }.getOrElse {
            trySend(QuickRegistrationState(phase = QuickRegistrationPhase.ERROR, message = it.userMessage()))
            close()
            return@callbackFlow
        }
        var inviteListener: ListenerRegistration? = null
        var sessionListener: ListenerRegistration? = null
        var listeningTo: String? = null
        val targets = kotlinx.coroutines.channels.Channel<String?>(kotlinx.coroutines.channels.Channel.UNLIMITED)
        val createdCollector = launch { createdInvitationIds.collect { targets.trySend(it) } }
        val targetCollector = launch {
            for (inviteId in targets) {
                if (inviteId.isNullOrBlank()) {
                    inviteListener?.remove(); inviteListener = null
                    sessionListener?.remove(); sessionListener = null
                    listeningTo = null
                    trySend(QuickRegistrationState())
                    continue
                }
                if (listeningTo == inviteId) continue
                inviteListener?.remove(); inviteListener = null
                sessionListener?.remove(); sessionListener = null
                listeningTo = inviteId
                val inviteRef = firestore.document("quickInvitations/$inviteId")
                val sessionRef = firestore.document("companyData/$ownerUid/quickSessions/$inviteId")
                var latestInvite: DocumentSnapshot? = null
                var latestSession: DocumentSnapshot? = null
                fun publish(fromCache: Boolean) {
                    if (listeningTo != inviteId) return
                    if (fromCache) {
                        trySend(QuickRegistrationState(phase = QuickRegistrationPhase.OFFLINE, invitationId = inviteId,
                            message = "Sin conexión. La sesión no se puede confirmar ni ampliar sin conexión."))
                    } else if (latestInvite != null) trySend(latestInvite.toQuickState(inviteId, latestSession))
                }
                inviteListener = inviteRef.addSnapshotListener(MetadataChanges.INCLUDE) { invite, inviteError ->
                    if (listeningTo != inviteId) return@addSnapshotListener
                    if (inviteError != null) {
                        logFirestoreFailure("invitation listener", inviteError)
                        trySend(QuickRegistrationState(phase = inviteError.phase(), invitationId = inviteId, message = inviteError.userMessage()))
                        close(inviteError)
                    } else {
                        latestInvite = invite
                        publish(invite?.metadata?.isFromCache == true)
                    }
                }
                sessionListener = sessionRef.addSnapshotListener(MetadataChanges.INCLUDE) { session, sessionError ->
                    if (listeningTo != inviteId) return@addSnapshotListener
                    if (sessionError != null) {
                        logFirestoreFailure("session listener", sessionError)
                        if (sessionError.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                            trySend(QuickRegistrationState(phase = sessionError.phase(), invitationId = inviteId, message = sessionError.userMessage()))
                            close(sessionError)
                        }
                    } else {
                        latestSession = session
                        publish(session?.metadata?.isFromCache == true)
                    }
                }
            }
        }
        val lockListener = firestore.document("companyData/$ownerUid/quickInvitationLocks/active")
            .addSnapshotListener(MetadataChanges.INCLUDE) { lock, error ->
                if (error != null) {
                    logFirestoreFailure("active invitation listener", error)
                    trySend(QuickRegistrationState(phase = error.phase(), message = error.userMessage()))
                    close(error)
                    return@addSnapshotListener
                }
                if (lock?.metadata?.isFromCache == true) {
                    trySend(QuickRegistrationState(phase = QuickRegistrationPhase.OFFLINE, message = firestoreConnectionHelp()))
                    return@addSnapshotListener
                }
                // A missing/cache-only lock must not erase a freshly created target. Locks are
                // never deleted by the protocol; only a non-empty server value changes target.
                lock?.getString("invitationId")?.takeIf(String::isNotBlank)?.let { targets.trySend(it) }
            }
        awaitClose {
            lockListener.remove(); inviteListener?.remove(); sessionListener?.remove()
            targetCollector.cancel(); createdCollector.cancel(); targets.close()
        }
    }

    override fun observePendingSubmissions(companyUid: String): Flow<List<QuickRegistrationSubmission>> = callbackFlow {
        if (!enabled) { trySend(emptyList()); close(); return@callbackFlow }
        val ownerUid = runCatching { verifiedOwnerUid().also { if (it != companyUid) throw QuickRegistrationFailure("La cuenta activa no corresponde a esta empresa.") } }.getOrElse {
            close(it); return@callbackFlow
        }
        val registration = runCatching {
            db.collection("companyData").document(ownerUid).collection("quickInbox")
                .whereEqualTo("status", "PENDING")
                .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                    if (error != null) { logFirestoreFailure("pending inbox listener", error); close(error); return@addSnapshotListener }
                    val records = snapshot?.documents.orEmpty().mapNotNull { document ->
                        if (document.getString("companyUid") != ownerUid || document.getString("status") != "PENDING") return@mapNotNull null
                        val kind = QuickRegistrationKind.fromWire(document.getString("kind") ?: return@mapNotNull null) ?: return@mapNotNull null
                        val data = document.get("data") as? Map<*, *> ?: return@mapNotNull null
                        val fields = data.entries.mapNotNull { (key, value) -> (key as? String)?.let { it to value } }.toMap()
                        QuickRegistrationSubmission(document.id, kind, fields,
                            document.getTimestamp("submittedAt")?.toDate()?.time)
                    }.sortedByDescending { it.submittedAtMillis ?: 0L }
                    trySend(records)
                }
        }.getOrElse { close(it); return@callbackFlow }
        awaitClose { registration.remove() }
    }

    override suspend fun checkConnection(companyUid: String) {
        // Refresh persisted emulator credentials before the server-only Firestore check. Auth
        // Emulator may have been restarted while Android retained its old refresh token.
        identity.actualizarSesion()
        val uid = verifiedOwnerUid()
        if (uid != companyUid) throw QuickRegistrationFailure("La cuenta activa no corresponde a esta empresa.")
        // Una lectura al servidor fuerza una comprobación nueva y no confía en la caché local.
        db.document("companyData/$uid/quickInvitationLocks/active").get(Source.SERVER).await()
    }

    override suspend fun createInvitation(durationMinutes: Int): String {
        require(durationMinutes in listOf(30, 60, 120))
        val uid = verifiedOwnerUid()
        val firestore = db
        val invitationId = generateQuickRegistrationCode()
        // Margen de 10 s para que la regla de 5 min no dependa de la latencia cliente-servidor.
        val expiresAt = Timestamp(Date(System.currentTimeMillis() + 4 * 60_000L + 50_000L))
        val invitation = firestore.document("quickInvitations/$invitationId")
        val lock = firestore.document("companyData/$uid/quickInvitationLocks/active")
        firestore.batch().apply {
            set(invitation, mapOf(
                "companyUid" to uid, "ownerUid" to uid, "durationMinutes" to durationMinutes,
                "createdAt" to FieldValue.serverTimestamp(), "expiresAt" to expiresAt,
                "status" to "READY", "browserUid" to "", "claimedAt" to null,
                "confirmedBy" to "", "authorizedAt" to null
            ))
            set(lock, mapOf("invitationId" to invitationId, "expiresAt" to expiresAt))
        }.commit().await()
        createdInvitationIds.emit(invitationId)
        return invitationId
    }

    override suspend fun confirm(invitationId: String) {
        val uid = verifiedOwnerUid()
        val firestore = db
        val inviteRef = firestore.document("quickInvitations/$invitationId")
        val invitation = inviteRef.get(Source.SERVER).await()
        if (invitation.getString("ownerUid") != uid || invitation.getString("status") != "CLAIMED")
            throw QuickRegistrationFailure("La solicitud ya no está disponible. Actualiza el estado y, si caducó, crea otro acceso.")
        val browserUid = invitation.getString("browserUid")?.takeIf(String::isNotBlank)
            ?: throw QuickRegistrationFailure("No se ha podido identificar la solicitud del navegador.")
        val duration = invitation.getLong("durationMinutes")?.toInt()?.takeIf { it in listOf(30, 60, 120) }
            ?: throw QuickRegistrationFailure("La duración de la invitación no es válida.")
        val expiresAt = Timestamp(Date(System.currentTimeMillis() + duration * 60_000L - 5_000L))
        val sessionRef = firestore.document("companyData/$uid/quickSessions/$invitationId")
        firestore.batch().apply {
            update(inviteRef, mapOf("status" to "AUTHORIZED", "confirmedBy" to uid, "authorizedAt" to FieldValue.serverTimestamp()))
            set(sessionRef, mapOf(
                "companyUid" to uid, "ownerUid" to uid, "browserUid" to browserUid, "invitationId" to invitationId,
                "durationMinutes" to duration, "startedAt" to FieldValue.serverTimestamp(), "expiresAt" to expiresAt,
                "active" to true, "clientClosed" to false, "recordCount" to 0, "lastSubmissionId" to ""
            ))
        }.commit().await()
    }

    override suspend fun reject(invitationId: String) {
        val uid = verifiedOwnerUid()
        val inviteRef = db.document("quickInvitations/$invitationId")
        val invitation = inviteRef.get(Source.SERVER).await()
        if (invitation.getString("ownerUid") != uid || invitation.getString("status") !in listOf("READY", "CLAIMED"))
            throw QuickRegistrationFailure("La invitación ya no se puede cancelar. Actualiza el estado.")
        inviteRef.update("status", "REJECTED").await()
    }

    override suspend fun finish(invitationId: String) {
        val uid = verifiedOwnerUid()
        val firestore = db
        val inviteRef = firestore.document("quickInvitations/$invitationId")
        val sessionRef = firestore.document("companyData/$uid/quickSessions/$invitationId")
        firestore.batch().apply {
            update(inviteRef, "status", "REVOKED")
            update(sessionRef, mapOf("active" to false, "revokedAt" to FieldValue.serverTimestamp()))
        }.commit().await()
    }

    override suspend fun markSubmissionReviewed(companyUid: String, submissionId: String, imported: Boolean) {
        val uid = verifiedOwnerUid()
        if (uid != companyUid) throw QuickRegistrationFailure("La cuenta activa no corresponde a esta empresa.")
        require(submissionId.matches(Regex("[A-Za-z0-9_-]{1,128}"))) { "Identificador de registro no válido." }
        val reference = db.document("companyData/$uid/quickInbox/$submissionId")
        val snapshot = reference.get(Source.SERVER).await()
        if (!snapshot.exists() || snapshot.getString("companyUid") != uid)
            throw QuickRegistrationFailure("El registro no pertenece a esta empresa o ya no está disponible.")
        if (snapshot.getString("status") != "PENDING") {
            if (snapshot.getString("status") in listOf("IMPORTED", "REJECTED") && imported == (snapshot.getString("status") == "IMPORTED")) return
            throw QuickRegistrationFailure("El registro ya fue revisado desde otro dispositivo.")
        }
        reference.update(mapOf("status" to if (imported) "IMPORTED" else "REJECTED", "processedAt" to FieldValue.serverTimestamp())).await()
    }

    override suspend fun verifyCompanyAccess(companyUid: String) {
        if (verifiedOwnerUid() != companyUid) throw QuickRegistrationFailure("La cuenta activa no corresponde a esta empresa.")
    }

    private fun verifiedOwnerUid(): String {
        val user = auth.currentUser ?: error("Inicia sesión con una cuenta de prueba del emulador.")
        if (!user.isEmailVerified) throw QuickRegistrationFailure("Verifica el correo de la cuenta del emulador antes de generar accesos.")
        return user.uid
    }

    private fun DocumentSnapshot?.toQuickState(inviteId: String, session: DocumentSnapshot?): QuickRegistrationState {
        if (this == null || !exists()) return QuickRegistrationState(phase = QuickRegistrationPhase.ERROR,
            invitationId = inviteId, message = if (usingEmulators) "No se encuentra la invitación en el emulador." else "No se encuentra la invitación.")
        val duration = getLong("durationMinutes")?.toInt() ?: 120
        val inviteExpiry = getTimestamp("expiresAt")?.toDate()?.time
        val sessionExpiry = session?.getTimestamp("expiresAt")?.toDate()?.time
        val status = getString("status")
        val phase = when (status) {
            "READY" -> if (inviteExpiry != null && inviteExpiry <= System.currentTimeMillis()) QuickRegistrationPhase.EXPIRED else QuickRegistrationPhase.INVITATION_READY
            "CLAIMED" -> if (inviteExpiry != null && inviteExpiry <= System.currentTimeMillis()) QuickRegistrationPhase.EXPIRED else QuickRegistrationPhase.REQUEST_RECEIVED
            "AUTHORIZED" -> when {
                session == null || !session.exists() -> QuickRegistrationPhase.REQUEST_RECEIVED
                session?.getBoolean("clientClosed") == true -> QuickRegistrationPhase.CLOSED
                session?.getBoolean("active") != true -> QuickRegistrationPhase.REVOKED
                sessionExpiry != null && sessionExpiry <= System.currentTimeMillis() -> QuickRegistrationPhase.EXPIRED
                (session?.getLong("recordCount") ?: 0L) >= 200L -> QuickRegistrationPhase.LIMIT_REACHED
                else -> QuickRegistrationPhase.ACTIVE
            }
            "REJECTED" -> QuickRegistrationPhase.REJECTED
            "REVOKED" -> QuickRegistrationPhase.REVOKED
            else -> QuickRegistrationPhase.ERROR
        }
        return QuickRegistrationState(phase, inviteId, duration, inviteExpiry, sessionExpiry,
            (session?.getLong("recordCount") ?: 0L).toInt().coerceIn(0, 200))
    }

    private fun Throwable.phase() = if (this is FirebaseNetworkException || this is FirebaseFirestoreException &&
        code in listOf(FirebaseFirestoreException.Code.UNAVAILABLE, FirebaseFirestoreException.Code.DEADLINE_EXCEEDED))
        QuickRegistrationPhase.OFFLINE else QuickRegistrationPhase.ERROR

    private fun Throwable.userMessage(): String = when {
        this is QuickRegistrationFailure -> message.orEmpty()
        this is FirebaseNetworkException -> firestoreConnectionHelp()
        this is FirebaseFirestoreException && code == FirebaseFirestoreException.Code.PERMISSION_DENIED -> if (usingEmulators)
            "Firebase ha rechazado la operación. Comprueba la cuenta verificada y las reglas del emulador."
        else "Firebase ha rechazado la operación. Comprueba que la cuenta esté verificada y que la autorización siga activa."
        this is FirebaseFirestoreException && code in listOf(FirebaseFirestoreException.Code.UNAVAILABLE, FirebaseFirestoreException.Code.DEADLINE_EXCEEDED) -> firestoreConnectionHelp()
        this is FirebaseFirestoreException && code == FirebaseFirestoreException.Code.UNAUTHENTICATED -> if (usingEmulators)
            "La sesión de pruebas ya no está autenticada. Vuelve a iniciar sesión con la cuenta del emulador."
        else "La sesión ya no está autenticada. Vuelve a iniciar sesión con la cuenta de la empresa."
        else -> if (usingEmulators) "No se pudo completar la operación en Firestore Emulator. Comprueba los puertos 8080 y 9099 e inténtalo de nuevo."
            else "No se pudo completar la operación en Firebase. Comprueba la conexión y los permisos de la cuenta."
    }

    private fun firestoreConnectionHelp() = if (usingEmulators)
        "Sin respuesta de Firestore Emulator en ${BuildConfig.AUTH_EMULATOR_HOST}:8080. Comprueba que Firestore esté iniciado y ejecuta ADB reverse para 8080 y 9099."
    else "Firebase no responde. Comprueba la conexión a Internet e inténtalo de nuevo."

    private fun logFirestoreFailure(operation: String, error: FirebaseFirestoreException) {
        Log.e(TAG, "$operation failed: code=${error.code.name}, endpoint=${if (usingEmulators) "${BuildConfig.AUTH_EMULATOR_HOST}:8080" else "firestore.googleapis.com"}")
    }

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { continuation ->
        addOnCompleteListener { task ->
            if (!continuation.isActive) return@addOnCompleteListener
            if (task.isSuccessful) continuation.resume(task.result)
            else continuation.resumeWithException(task.exception ?: IllegalStateException("Firebase no disponible"))
        }
    }

    private companion object { const val TAG = "QuickRegistration" }
}
