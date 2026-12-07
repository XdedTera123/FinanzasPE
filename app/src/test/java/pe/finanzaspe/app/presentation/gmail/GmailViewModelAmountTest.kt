package pe.finanzaspe.app.presentation.gmail

import android.content.Intent
import pe.finanzaspe.app.MainDispatcherRule
import pe.finanzaspe.app.domain.gmail.GmailAuthorizationResult
import pe.finanzaspe.app.domain.gmail.GmailConnectionState
import pe.finanzaspe.app.domain.gmail.GmailProcessedMessage
import pe.finanzaspe.app.domain.gmail.GmailCandidateBatch
import pe.finanzaspe.app.domain.gmail.GmailSyncState
import pe.finanzaspe.app.domain.gmail.GmailSyncSummary
import pe.finanzaspe.app.domain.gmail.GmailTransactionSuggestion
import pe.finanzaspe.app.domain.gmail.GmailAuthorizationToken
import pe.finanzaspe.app.domain.gmail.MerchantCategoryRule
import pe.finanzaspe.app.domain.gmail.NormalizedEmailMessage
import pe.finanzaspe.app.domain.repository.GmailAuthorizationRepository
import pe.finanzaspe.app.domain.repository.GmailLocalRepository
import pe.finanzaspe.app.domain.repository.GmailRemoteRepository
import pe.finanzaspe.app.domain.repository.GmailSyncSummaryRepository
import pe.finanzaspe.app.domain.usecase.AuthorizeGmailUseCase
import pe.finanzaspe.app.domain.usecase.GetGmailConnectionStateUseCase
import pe.finanzaspe.app.domain.usecase.GetGmailSyncSummaryUseCase
import pe.finanzaspe.app.domain.usecase.ParseGmailMessageUseCase
import pe.finanzaspe.app.domain.usecase.RevokeGmailAccessUseCase
import pe.finanzaspe.app.domain.usecase.SyncGmailUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GmailViewModelAmountTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun refreshBcpInboxStartsOneSync() = runTest {
        val remote = FakeGmailRemoteRepository()
        val vm = viewModel(
            localRepository = FakeGmailLocalRepository(emptyList()),
            auth = FakeGmailAuthorizationRepository(GmailAuthorizationResult.Authorized(GmailAuthorizationToken("token"))),
            remote = remote
        )

        vm.refreshBcpInbox()
        advanceUntilIdle()

        assertEquals(1, remote.fetchCount)
    }

    @Test
    fun twoFastRefreshesDoNotStartSecondSyncOrLetOldJobOverwriteState() = runTest {
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val remote = FakeGmailRemoteRepository(onFetch = {
            started.complete(Unit)
            finish.await()
        })
        val vm = viewModel(
            localRepository = FakeGmailLocalRepository(emptyList()),
            auth = FakeGmailAuthorizationRepository(GmailAuthorizationResult.Authorized(GmailAuthorizationToken("token"))),
            remote = remote
        )

        vm.refreshBcpInbox()
        started.await()
        vm.refreshBcpInbox()
        finish.complete(Unit)
        advanceUntilIdle()
        val state = vm.uiState.first { it.syncState == GmailSyncState.SUCCESS }

        assertEquals(1, remote.fetchCount)
        assertEquals(GmailSyncState.SUCCESS, state.syncState)
    }

    @Test
    fun internalCancellationDoesNotLeaveUiCancelled() = runTest {
        val remote = FakeGmailRemoteRepository(onFetch = { throw CancellationException("internal replacement") })
        val vm = viewModel(
            localRepository = FakeGmailLocalRepository(listOf(suggestion())),
            auth = FakeGmailAuthorizationRepository(GmailAuthorizationResult.Authorized(GmailAuthorizationToken("token"))),
            remote = remote
        )

        vm.refreshBcpInbox()
        advanceUntilIdle()
        val state = vm.uiState.first()

        assertFalse(state.syncState == GmailSyncState.CANCELLED)
        assertFalse(state.message == "Sincronizacion cancelada")
    }

    @Test
    fun successfulRefreshUpdatesLocalListSummaryAndLastSync() = runTest {
        val vm = viewModel(
            localRepository = FakeGmailLocalRepository(emptyList()),
            auth = FakeGmailAuthorizationRepository(GmailAuthorizationResult.Authorized(GmailAuthorizationToken("token"))),
            remote = FakeGmailRemoteRepository(listOf(validBcpExpense("bcp-visible", receivedAt = 10_000L)))
        )

        vm.refreshBcpInbox()
        advanceUntilIdle()
        val state = vm.uiState.first { it.summary.lastSyncAt != null }

        assertEquals(1, state.summary.newSuggestions)
        assertTrue(state.summary.lastSyncAt != null)
    }

    private fun viewModel(
        localRepository: GmailLocalRepository,
        auth: GmailAuthorizationRepository = FakeGmailAuthorizationRepository(),
        remote: GmailRemoteRepository = FakeGmailRemoteRepository()
    ): GmailViewModel {
        val summary = FakeGmailSyncSummaryRepository()
        return GmailViewModel(
            AuthorizeGmailUseCase(auth),
            RevokeGmailAccessUseCase(auth),
            GetGmailConnectionStateUseCase(auth),
            SyncGmailUseCase(
                auth,
                remote,
                localRepository,
                ParseGmailMessageUseCase(pe.finanzaspe.app.domain.gmail.EmailParserEngine()),
                summary
            ),
            GetGmailSyncSummaryUseCase(summary)
        )
    }

    private fun suggestion(
        type: String = "EXPENSE",
        amountCents: Long? = 2590,
        description: String = "CARD_PURCHASE - Compra",
        status: String = "PENDING",
        financialInstitution: String? = "BCP"
    ) = GmailTransactionSuggestion(
        id = 1,
        gmailMessageId = "gmail-1",
        detectedType = type,
        amountCents = amountCents,
        currency = "PEN",
        merchant = "Comercio",
        financialInstitution = financialInstitution,
        description = description,
        transactionDate = 1000,
        suggestedCategoryId = 1,
        suggestedAccountId = 2,
        paymentMethod = "Tarjeta",
        confidence = 90,
        status = status,
        generatedMovementId = null,
        createdAt = 1000,
        updatedAt = null
    )
}

private class FakeGmailAuthorizationRepository(
    private val authorizationResult: GmailAuthorizationResult = GmailAuthorizationResult.Denied
) : GmailAuthorizationRepository {
    override val connectionState: Flow<GmailConnectionState> = MutableStateFlow(GmailConnectionState.CONNECTED)
    override suspend fun requestAuthorization(): GmailAuthorizationResult = authorizationResult
    override suspend fun handleAuthorizationResult(data: Intent?): GmailAuthorizationResult = GmailAuthorizationResult.Cancelled
    override suspend fun clearInvalidToken() = Unit
    override suspend fun revokeAccess() = Unit
    override suspend fun disconnect() = Unit
}

private class FakeGmailSyncSummaryRepository : GmailSyncSummaryRepository {
    private val state = MutableStateFlow(GmailSyncSummary())
    override val summary: Flow<GmailSyncSummary> = state
    override suspend fun update(summary: GmailSyncSummary) {
        state.value = summary
    }
}

private class FakeGmailLocalRepository(initial: List<GmailTransactionSuggestion>) : GmailLocalRepository {
    private val suggestions = initial.toMutableList()
    private val flow = MutableStateFlow(suggestions.toList())
    private val processedMessages = mutableMapOf<String, GmailProcessedMessage>()
    override fun getPendingSuggestions(): Flow<List<GmailTransactionSuggestion>> = flow
    override fun getSuggestions(): Flow<List<GmailTransactionSuggestion>> = flow
    override suspend fun getSuggestionByIdOnce(id: Long): GmailTransactionSuggestion? = suggestions.firstOrNull { it.id == id }
    override suspend fun getSuggestionsOnce(): List<GmailTransactionSuggestion> = suggestions
    override suspend fun getProcessedMessage(id: String): GmailProcessedMessage? = processedMessages[id]
    override suspend fun insertProcessedMessage(message: GmailProcessedMessage): Boolean {
        processedMessages[message.gmailMessageId] = message
        return true
    }
    override suspend fun updateProcessedMessage(message: GmailProcessedMessage) {
        processedMessages[message.gmailMessageId] = message
    }
    override suspend fun insertSuggestion(suggestion: GmailTransactionSuggestion): Long {
        if (suggestions.any { it.gmailMessageId == suggestion.gmailMessageId }) return -1L
        suggestions += suggestion.copy(
            id = (suggestions.maxOfOrNull { it.id } ?: 0L) + 1L,
            receivedAt = processedMessages[suggestion.gmailMessageId]?.receivedAt
        )
        flow.value = suggestions.toList()
        return suggestions.last().id
    }
    override suspend fun updateSuggestion(suggestion: GmailTransactionSuggestion) {
        val index = suggestions.indexOfFirst { it.id == suggestion.id }
        if (index >= 0) {
            suggestions[index] = suggestion
            flow.value = suggestions.toList()
        }
    }
    override suspend fun confirmSuggestion(suggestion: GmailTransactionSuggestion): Long = 1
    override suspend fun discardSuggestion(id: Long) = Unit
    override suspend fun getRuleForMerchant(merchant: String): MerchantCategoryRule? = null
    override suspend fun deleteDiscardedSuggestions(): Int = 0
    override suspend fun deleteProcessedHistory(): Int = 0
    override suspend fun deletePendingSuggestionsAndProcessedMessages(): Int = suggestions.size
}

private fun validBcpExpense(id: String, receivedAt: Long) = NormalizedEmailMessage(
    gmailMessageId = id,
    threadId = null,
    sender = "notificaciones@notificacionesbcp.com.pe",
    subject = "Consumo BCP",
    receivedAt = receivedAt,
    normalizedText = """
        Realizaste un consumo de S/ 25.90 con tu Tarjeta de Debito BCP en COMERCIO DE PRUEBA.
        Total del consumo S/ 25.90
        Operacion realizada Consumo Tarjeta de Debito
        Empresa: COMERCIO DE PRUEBA
    """.trimIndent(),
    contentFingerprint = null
)

private class FakeGmailRemoteRepository(
    private val messages: List<NormalizedEmailMessage> = emptyList(),
    private val onFetch: suspend () -> Unit = {}
) : GmailRemoteRepository {
    var fetchCount = 0
    override suspend fun fetchCandidateMessages(accessToken: String, days: Int): List<NormalizedEmailMessage> = messages
    override suspend fun fetchCandidateBatch(accessToken: String, days: Int): GmailCandidateBatch {
        fetchCount++
        onFetch()
        return GmailCandidateBatch(
            candidatesListed = messages.size,
            bcpCandidatesListed = messages.size,
            messages = messages
        )
    }
}


