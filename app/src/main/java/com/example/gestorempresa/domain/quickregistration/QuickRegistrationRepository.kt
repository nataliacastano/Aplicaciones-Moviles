package com.example.gestorempresa.domain.quickregistration

import kotlinx.coroutines.flow.Flow
import java.security.SecureRandom

enum class QuickRegistrationPhase {
    DISABLED, EMPTY, INVITATION_READY, REQUEST_RECEIVED, ACTIVE, EXPIRED, REJECTED, REVOKED, CLOSED, LIMIT_REACHED, OFFLINE, ERROR
}

enum class QuickRegistrationKind(val wireValue: String, val label: String) {
    EMPLOYEE("employee", "Empleado"), SUBCONTRACTOR("subcontractor", "Subcontratado"),
    SUPPLIER("supplier", "Proveedor"), MATERIAL("material", "Material"),
    SERVICE("service", "Servicio"), PROJECT("project", "Proyecto");

    companion object { fun fromWire(value: String) = entries.firstOrNull { it.wireValue == value } }
}

data class QuickRegistrationSubmission(
    val id: String,
    val kind: QuickRegistrationKind,
    val data: Map<String, Any?>,
    val submittedAtMillis: Long?,
    val localError: String? = null
)

class QuickRegistrationFailure(message: String) : Exception(message)

data class QuickRegistrationState(
    val phase: QuickRegistrationPhase = QuickRegistrationPhase.EMPTY,
    val invitationId: String? = null,
    val durationMinutes: Int = 120,
    val invitationExpiresAtMillis: Long? = null,
    val sessionExpiresAtMillis: Long? = null,
    val recordCount: Int = 0,
    val message: String? = null,
    val busy: Boolean = false,
    val pendingSubmissions: List<QuickRegistrationSubmission> = emptyList(),
    val inboxError: String? = null,
    val inboxLoading: Boolean = false
)

interface QuickRegistrationRepository {
    val enabled: Boolean
    val configuredWebBaseUrl: String
    val authenticatedAdminEmail: String?
    fun observe(): Flow<QuickRegistrationState>
    fun observePendingSubmissions(companyUid: String): Flow<List<QuickRegistrationSubmission>>
    suspend fun checkConnection(companyUid: String)
    suspend fun createInvitation(durationMinutes: Int): String
    suspend fun confirm(invitationId: String)
    suspend fun reject(invitationId: String)
    suspend fun finish(invitationId: String)
    suspend fun markSubmissionReviewed(companyUid: String, submissionId: String, imported: Boolean)
    suspend fun verifyCompanyAccess(companyUid: String)
}

internal fun generateQuickRegistrationCode(random: SecureRandom = SecureRandom()): String {
    val bytes = ByteArray(16).also(random::nextBytes)
    val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    var buffer = 0
    var bits = 0
    return buildString(26) {
        bytes.forEach { byte ->
            buffer = (buffer shl 8) or (byte.toInt() and 0xff)
            bits += 8
            while (bits >= 5) { bits -= 5; append(alphabet[(buffer shr bits) and 31]) }
        }
        if (bits > 0) append(alphabet[(buffer shl (5 - bits)) and 31])
    }
}
