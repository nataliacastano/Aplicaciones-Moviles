package com.example.gestorempresa.ui.quickregistration

import com.example.gestorempresa.data.quickregistration.QuickRegistrationRoomImporter
import com.example.gestorempresa.domain.quickregistration.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class QuickRegistrationViewModelObservationTest {
    @Test fun reflectsRemoteInvitationAndInboxChangesWithoutRestartingScreen() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val repository = FakeQuickRegistrationRepository()
        val viewModel = QuickRegistrationViewModel(repository, QuickRegistrationRoomImporter())
        try {
            viewModel.setAuthorizedCompanyUid("company-a")
            viewModel.startObserving()
            runCurrent()

            val invitationId = "INVITATION1"
            repository.session.value = QuickRegistrationState(
                phase = QuickRegistrationPhase.REQUEST_RECEIVED,
                invitationId = invitationId,
                recordCount = 0
            )
            val pending = QuickRegistrationSubmission("submission-a", QuickRegistrationKind.EMPLOYEE,
                mapOf("nombre" to "Ana"), 100L)
            repository.inbox.value = listOf(pending)
            runCurrent()

            assertEquals(QuickRegistrationPhase.REQUEST_RECEIVED, viewModel.state.value.phase)
            assertEquals(listOf(pending), viewModel.state.value.pendingSubmissions)

            repository.session.value = QuickRegistrationState(
                phase = QuickRegistrationPhase.ACTIVE,
                invitationId = invitationId,
                sessionExpiresAtMillis = 10_000L,
                recordCount = 1
            )
            runCurrent()
            assertEquals(QuickRegistrationPhase.ACTIVE, viewModel.state.value.phase)
            assertEquals(1, viewModel.state.value.recordCount)
        } finally {
            viewModel.stopObserving()
            runCurrent()
            Dispatchers.resetMain()
        }
    }

    @Test fun stopAndResumeRecreatesExactlyOneSetOfListeners() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val repository = FakeQuickRegistrationRepository()
        val viewModel = QuickRegistrationViewModel(repository, QuickRegistrationRoomImporter())
        try {
            viewModel.setAuthorizedCompanyUid("company-a")
            viewModel.startObserving()
            viewModel.startObserving()
            runCurrent()
            assertEquals(1, repository.sessionStarts)
            assertEquals(1, repository.inboxStarts)
            assertEquals(1, repository.activeSessionCollectors)
            assertEquals(1, repository.activeInboxCollectors)

            viewModel.stopObserving()
            runCurrent()
            assertEquals(0, repository.activeSessionCollectors)
            assertEquals(0, repository.activeInboxCollectors)

            viewModel.startObserving()
            runCurrent()
            assertEquals(2, repository.sessionStarts)
            assertEquals(2, repository.inboxStarts)
            assertEquals(1, repository.activeSessionCollectors)
            assertEquals(1, repository.activeInboxCollectors)
        } finally {
            viewModel.stopObserving()
            runCurrent()
            Dispatchers.resetMain()
        }
    }

    @Test fun retriesInboxListenerAfterNetworkErrorAndReceivesNewRecords() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val repository = FakeQuickRegistrationRepository().apply { inboxFailuresRemaining = 1 }
        val viewModel = QuickRegistrationViewModel(repository, QuickRegistrationRoomImporter())
        try {
            viewModel.setAuthorizedCompanyUid("company-a")
            viewModel.startObserving()
            runCurrent()
            assertNotNull(viewModel.state.value.inboxError)

            val pending = QuickRegistrationSubmission("submission-b", QuickRegistrationKind.SUPPLIER,
                mapOf("nombreEmpresa" to "Proveedor ficticio"), 200L)
            repository.inbox.value = listOf(pending)
            advanceTimeBy(1_500L)
            runCurrent()

            assertEquals(2, repository.inboxStarts)
            assertNull(viewModel.state.value.inboxError)
            assertEquals(listOf(pending), viewModel.state.value.pendingSubmissions)
        } finally {
            viewModel.stopObserving()
            runCurrent()
            Dispatchers.resetMain()
        }
    }
}

private class FakeQuickRegistrationRepository : QuickRegistrationRepository {
    override val enabled: Boolean = true
    override val configuredWebBaseUrl: String = "https://example.test"
    override val authenticatedAdminEmail: String? = "admin@example.test"
    val session = MutableStateFlow(QuickRegistrationState())
    val inbox = MutableStateFlow<List<QuickRegistrationSubmission>>(emptyList())
    var sessionStarts = 0
    var inboxStarts = 0
    var activeSessionCollectors = 0
    var activeInboxCollectors = 0
    var inboxFailuresRemaining = 0

    override fun observe(): Flow<QuickRegistrationState> = flow {
        sessionStarts++
        activeSessionCollectors++
        try { emitAll(session) } finally { activeSessionCollectors-- }
    }

    override fun observePendingSubmissions(companyUid: String): Flow<List<QuickRegistrationSubmission>> = flow {
        inboxStarts++
        if (inboxFailuresRemaining > 0) {
            inboxFailuresRemaining--
            throw IOException("simulated network loss")
        }
        activeInboxCollectors++
        try { emitAll(inbox) } finally { activeInboxCollectors-- }
    }

    override suspend fun checkConnection(companyUid: String) = Unit
    override suspend fun createInvitation(durationMinutes: Int) = "INVITATION1"
    override suspend fun confirm(invitationId: String) = Unit
    override suspend fun reject(invitationId: String) = Unit
    override suspend fun finish(invitationId: String) = Unit
    override suspend fun markSubmissionReviewed(companyUid: String, submissionId: String, imported: Boolean) = Unit
    override suspend fun verifyCompanyAccess(companyUid: String) = Unit
}
