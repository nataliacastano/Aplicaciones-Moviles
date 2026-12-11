package com.example.gestorempresa.ui.quickregistration

import com.example.gestorempresa.BuildConfig
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.gestorempresa.data.local.HomeDatabase
import com.example.gestorempresa.data.quickregistration.QuickRegistrationRoomImporter
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.firestore.FirebaseFirestoreException
import com.example.gestorempresa.domain.quickregistration.*
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@HiltViewModel
class QuickRegistrationViewModel @Inject constructor(
    private val repository: QuickRegistrationRepository,
    private val importer: QuickRegistrationRoomImporter
) : ViewModel() {
    private val mutableState = MutableStateFlow(QuickRegistrationState())
    val state = mutableState.asStateFlow()
    private val mutableEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events = mutableEvents.asSharedFlow()
    val enabled: Boolean get() = repository.enabled
    val webBaseUrl: String get() = repository.configuredWebBaseUrl
    val authenticatedAdminEmail: String? get() = repository.authenticatedAdminEmail

    private var observation: Job? = null
    private var authorizedCompanyUid: String? = null

    fun setAuthorizedCompanyUid(uid: String?) {
        if (authorizedCompanyUid == uid) return
        stopObserving()
        authorizedCompanyUid = uid
        mutableState.value = mutableState.value.copy(
            phase = QuickRegistrationPhase.EMPTY,
            invitationId = null,
            invitationExpiresAtMillis = null,
            sessionExpiresAtMillis = null,
            recordCount = 0,
            pendingSubmissions = emptyList(), inboxError = null, inboxLoading = uid != null
        )
    }

    fun startObserving() {
        if (observation?.isActive == true) return
        if (!enabled) {
            mutableState.value = mutableState.value.copy(phase = QuickRegistrationPhase.DISABLED,
                message = "El Registro rápido no está habilitado para esta variante.")
            return
        }
        mutableState.value = mutableState.value.copy(inboxLoading = authorizedCompanyUid != null, inboxError = null)
        observation = viewModelScope.launch {
            launch { observeSessionContinuously() }
            launch { observeInboxContinuously() }
        }
    }

    fun stopObserving() { observation?.cancel(); observation = null }

    private suspend fun observeSessionContinuously() {
        while (currentCoroutineContext().isActive) {
            try {
                repository.observe().collect { incoming ->
                    mutableState.value = incoming.copy(busy = mutableState.value.busy,
                        pendingSubmissions = mutableState.value.pendingSubmissions,
                        inboxError = mutableState.value.inboxError,
                        inboxLoading = mutableState.value.inboxLoading,
                        message = if (incoming.phase in listOf(QuickRegistrationPhase.ERROR, QuickRegistrationPhase.OFFLINE)) incoming.message else null)
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (error: Throwable) {
                mutableState.value = mutableState.value.copy(phase = if (error is FirebaseNetworkException) QuickRegistrationPhase.OFFLINE else QuickRegistrationPhase.ERROR,
                    message = userFacingError(error))
            }
            // Firestore listeners can terminate after an authorization/network error. Recreate
            // them with a short backoff; the repository removes their registrations on cancel.
            delay(LISTENER_RETRY_DELAY_MILLIS)
        }
    }

    private suspend fun observeInboxContinuously() {
        val uid = authorizedCompanyUid
        if (uid == null) {
            mutableState.value = mutableState.value.copy(inboxLoading = false,
                inboxError = "No se pudo verificar que la empresa activa tenga una cuenta sincronizada.")
            return
        }
        while (currentCoroutineContext().isActive) {
            try {
                repository.observePendingSubmissions(uid).collect { records ->
                    mutableState.value = mutableState.value.copy(pendingSubmissions = records.map { item ->
                        item.copy(localError = mutableState.value.pendingSubmissions.firstOrNull { it.id == item.id }?.localError)
                    }, inboxError = null, inboxLoading = false)
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (error: Throwable) {
                mutableState.value = mutableState.value.copy(inboxLoading = false, inboxError = userFacingError(error))
            }
            mutableState.value = mutableState.value.copy(inboxLoading = true)
            delay(LISTENER_RETRY_DELAY_MILLIS)
        }
    }

    fun create(durationMinutes: Int) = runOperation("Invitación creada.") {
        repository.verifyCompanyAccess(requireNotNull(authorizedCompanyUid) { "No se pudo verificar la empresa activa." })
        repository.createInvitation(durationMinutes)
    }
    fun confirm(id: String) = runOperation("Ordenador vinculado correctamente.") { verifyCompany(); repository.confirm(id) }
    fun reject(id: String) = runOperation(if (mutableState.value.phase == QuickRegistrationPhase.INVITATION_READY) "Invitación cancelada." else "Solicitud rechazada.") { verifyCompany(); repository.reject(id) }
    fun finish(id: String) = runOperation("Sesión finalizada correctamente.") { verifyCompany(); repository.finish(id) }
    fun rejectSubmission(submissionId: String) = runOperation("Registro rechazado.") {
        repository.markSubmissionReviewed(requireNotNull(authorizedCompanyUid), submissionId, imported = false)
    }
    fun reviewAndSave(database: HomeDatabase, submission: QuickRegistrationSubmission, values: Map<String, String>) {
        if (mutableState.value.busy) return
        mutableState.value = mutableState.value.copy(busy = true, message = null)
        viewModelScope.launch {
            try {
                withTimeout(OPERATION_TIMEOUT_MILLIS) {
                    val uid = requireNotNull(authorizedCompanyUid) { "No se pudo verificar la empresa activa." }
                    repository.verifyCompanyAccess(uid)
                    importer.import(database, uid, submission, values)
                    // Room and its idempotency ledger commit first. A failed Firestore update is safe to retry.
                    repository.markSubmissionReviewed(uid, submission.id, imported = true)
                    mutableEvents.emit("Registro guardado en la empresa.")
                }
            } catch (_: TimeoutCancellationException) {
                val message = operationTimeoutMessage()
                mutableState.value = mutableState.value.copy(message = message,
                    pendingSubmissions = mutableState.value.pendingSubmissions.map { if (it.id == submission.id) it.copy(localError = message) else it })
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (error: Throwable) {
                val message = userFacingError(error)
                mutableState.value = mutableState.value.copy(message = message,
                    pendingSubmissions = mutableState.value.pendingSubmissions.map { if (it.id == submission.id) it.copy(localError = message) else it })
            } finally { mutableState.value = mutableState.value.copy(busy = false) }
        }
    }
    fun copiedCode() { mutableEvents.tryEmit("Código copiado.") }
    fun copiedLink() { mutableEvents.tryEmit("Enlace copiado.") }
    fun clearMessage() { mutableState.value = mutableState.value.copy(message = null) }
    fun retryObservation() {
        if (mutableState.value.busy) return
        stopObserving()
        mutableState.value = mutableState.value.copy(busy = true, message = if (usingEmulators())
            "Comprobando conexión con Firebase Emulator…" else "Comprobando conexión con Firebase…")
        startObserving()
        viewModelScope.launch {
            try {
                val uid = requireNotNull(authorizedCompanyUid) { "No se pudo verificar la empresa activa." }
                withTimeout(CONNECTION_CHECK_TIMEOUT_MILLIS) { repository.checkConnection(uid) }
                mutableState.value = mutableState.value.copy(
                    phase = if (mutableState.value.phase in listOf(QuickRegistrationPhase.OFFLINE, QuickRegistrationPhase.ERROR)) QuickRegistrationPhase.EMPTY else mutableState.value.phase,
                    message = null
                )
            } catch (_: TimeoutCancellationException) {
                mutableState.value = mutableState.value.copy(phase = QuickRegistrationPhase.OFFLINE, message = connectionCheckTimeoutMessage())
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (error: Throwable) {
                val message = userFacingError(error)
                mutableState.value = mutableState.value.copy(phase = QuickRegistrationPhase.ERROR, message = message)
            } finally { mutableState.value = mutableState.value.copy(busy = false) }
        }
    }


    private suspend fun verifyCompany() = repository.verifyCompanyAccess(
        requireNotNull(authorizedCompanyUid) { "No se pudo verificar la empresa activa." }
    )

    private fun runOperation(success: String, block: suspend () -> Any?) {
        if (mutableState.value.busy) return
        mutableState.value = mutableState.value.copy(busy = true, message = null)
        viewModelScope.launch {
            try { withTimeout(OPERATION_TIMEOUT_MILLIS) { block() }; mutableEvents.emit(success) }
            catch (_: TimeoutCancellationException) {
                mutableState.value = mutableState.value.copy(message = operationTimeoutMessage())
            }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Throwable) {
                mutableState.value = mutableState.value.copy(message = userFacingError(e))
            } finally { mutableState.value = mutableState.value.copy(busy = false) }
        }
    }

    private fun usingEmulators() = BuildConfig.DEBUG && BuildConfig.AUTH_EMULATOR_HOST.isNotBlank()
    private fun operationTimeoutMessage() = if (usingEmulators())
        "Firebase Emulator no respondió en 15 segundos. Comprueba Auth, Firestore y ADB reverse en 9099 y 8080; vuelve a intentarlo."
    else "Firebase no respondió en 15 segundos. Comprueba la conexión a Internet y vuelve a intentarlo."
    private fun connectionCheckTimeoutMessage() = if (usingEmulators())
        "No se pudo validar la sesión y Firestore en 20 segundos. Comprueba Auth, Firestore y ADB reverse en 9099 y 8080; vuelve a intentarlo."
    else "No se pudo validar la sesión con Firebase en 20 segundos. Comprueba la conexión a Internet y vuelve a intentarlo."

    private fun userFacingError(error: Throwable): String = when (error) {
        is QuickRegistrationFailure -> error.message ?: "La sesión de pruebas no está disponible."
        is IllegalArgumentException -> error.message ?: "Revisa los datos introducidos."
        is FirebaseNetworkException -> if (usingEmulators()) "No hay conexión con Firebase Emulator. Comprueba que los emuladores estén iniciados y que ADB reverse esté activo."
            else "No hay conexión con Firebase. Comprueba Internet e inténtalo de nuevo."
        is FirebaseFirestoreException -> when (error.code) {
            FirebaseFirestoreException.Code.UNAUTHENTICATED -> if (usingEmulators()) "La sesión de prueba ya no es válida. Inicia sesión de nuevo con la cuenta del emulador."
                else "La sesión ya no es válida. Vuelve a iniciar sesión con la cuenta de la empresa."
            FirebaseFirestoreException.Code.PERMISSION_DENIED -> if (usingEmulators()) "Firebase rechazó la operación. Comprueba la cuenta verificada y las reglas del emulador."
                else "Firebase rechazó la operación. Comprueba la cuenta verificada y el estado de autorización."
            FirebaseFirestoreException.Code.UNAVAILABLE, FirebaseFirestoreException.Code.DEADLINE_EXCEEDED -> if (usingEmulators()) "Firestore Emulator no responde. Comprueba el emulador y ADB reverse en el puerto 8080."
                else "Firebase no responde. Comprueba la conexión a Internet e inténtalo de nuevo."
            else -> "No se pudo completar la operación de Firestore. Vuelve a intentarlo."
        }
        else -> if (usingEmulators()) "No se pudo completar la operación. Comprueba los emuladores y vuelve a intentarlo."
            else "No se pudo completar la operación. Comprueba la conexión a Firebase e inténtalo de nuevo."
    }

    private companion object {
        const val OPERATION_TIMEOUT_MILLIS = 15_000L
        const val CONNECTION_CHECK_TIMEOUT_MILLIS = 20_000L
        const val LISTENER_RETRY_DELAY_MILLIS = 1_500L
    }
}
