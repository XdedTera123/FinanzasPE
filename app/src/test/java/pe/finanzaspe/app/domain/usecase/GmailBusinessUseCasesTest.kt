package pe.finanzaspe.app.domain.usecase

import pe.finanzaspe.app.domain.gmail.GmailProcessedMessage
import pe.finanzaspe.app.domain.gmail.EmailParserEngine
import pe.finanzaspe.app.domain.gmail.GmailAuthorizationResult
import pe.finanzaspe.app.domain.gmail.GmailAuthorizationToken
import pe.finanzaspe.app.domain.gmail.GmailCandidateBatch
import pe.finanzaspe.app.domain.gmail.GmailConnectionState
import pe.finanzaspe.app.domain.gmail.GmailSyncSummary
import pe.finanzaspe.app.domain.gmail.GmailTransactionSuggestion
import pe.finanzaspe.app.domain.gmail.MerchantCategoryRule
import pe.finanzaspe.app.domain.gmail.NormalizedEmailMessage
import pe.finanzaspe.app.domain.repository.GmailAuthorizationRepository
import pe.finanzaspe.app.domain.repository.GmailLocalRepository
import pe.finanzaspe.app.domain.repository.GmailRemoteRepository
import pe.finanzaspe.app.domain.repository.GmailSyncSummaryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class GmailBusinessUseCasesTest {
    @Test
    fun syncDoesNotShowYapeInMainBcpInbox() = runTest {
        val repository = FakeGmailLocalRepository()
        val useCase = SyncGmailUseCase(
            authorizationRepository = FakeGmailAuthorizationRepository(),
            remoteRepository = FakeGmailRemoteRepository(
                listOf(
                    message(
                        "bcp-1",
                        "notificaciones@notificacionesbcp.com.pe",
                        """
                        Realizaste un consumo de S/ 25.90 con tu Tarjeta de Debito BCP en COMERCIO DE PRUEBA.
                        Realizaste un consumo con tu Tarjeta de Debito BCP.
                        Total del consumo S/ 25.90
                        Datos de la operacion
                        Operacion realizada: Consumo Tarjeta de Debito
                        Empresa: COMERCIO DE PRUEBA
                        """
                    ),
                    message(
                        "yape-1",
                        "notificaciones@yape.example",
                        "Yapeaste a COMERCIO DE PRUEBA. Monto enviado S/ 25.90. Yape."
                    )
                )
            ),
            localRepository = repository,
            parseGmailMessageUseCase = ParseGmailMessageUseCase(EmailParserEngine()),
            summaryRepository = FakeGmailSyncSummaryRepository(),
            nowProvider = { 2_000L }
        )

        useCase(7)

        assertEquals("Solo BCP debe alimentar la bandeja principal", 1, repository.suggestions.size)
        assertEquals("bcp-1", repository.suggestions.single().gmailMessageId)
        assertEquals("PENDING", repository.suggestions.single().status)
    }

    @Test
    fun syncBcpInboxDoesNotDependOnYesterdayWindow() = runTest {
        val now = ZonedDateTime.of(2026, 6, 20, 12, 0, 0, 0, ZoneId.systemDefault()).toInstant().toEpochMilli()
        val summary = FakeGmailSyncSummaryRepository()
        val local = FakeGmailLocalRepository()
        val oldValidOperation = message(
            id = "bcp-old-valid-operation",
            sender = "notificaciones@notificacionesbcp.com.pe",
            text = """
                Realizaste un consumo de S/ 20.00 con tu Tarjeta de Debito BCP en COMERCIO PRUEBA.
                Fecha y hora 14 de mayo de 2026 - 08:20 PM
            """,
            receivedAt = now - 10L * 24 * 60 * 60 * 1000
        )
        val unsupported = message(
            id = "unsupported",
            sender = "notificaciones@otro-banco.example",
            text = "Compra por S/ 10.00",
            receivedAt = now - 60_000L
        )
        val useCase = SyncGmailUseCase(
            FakeGmailAuthorizationRepository(),
            FakeGmailRemoteRepository(
                listOf(unsupported, oldValidOperation)
            ),
            local,
            ParseGmailMessageUseCase(EmailParserEngine()),
            summary,
            nowProvider = { now }
        )

        useCase(7)

        assertEquals("La bandeja debe poder mostrar operaciones BCP validas anteriores a ayer si estan entre las ultimas 20", 1, local.suggestions.size)
        assertTrue(
            "La operacion BCP antigua pero valida debe aparecer",
            local.suggestions.any { it.gmailMessageId == "bcp-old-valid-operation" }
        )
        assertFalse(
            "El correo no BCP/Yape no debe aparecer en la bandeja reciente",
            local.suggestions.any { it.gmailMessageId == "unsupported" }
        )
    }

    @Test
    fun syncRecentInboxHidesCompatibleEmailsWhenParserCannotClassify() = runTest {
        val now = ZonedDateTime.of(2026, 6, 20, 12, 0, 0, 0, ZoneId.systemDefault()).toInstant().toEpochMilli()
        val local = FakeGmailLocalRepository()
        val summary = FakeGmailSyncSummaryRepository()
        val useCase = SyncGmailUseCase(
            FakeGmailAuthorizationRepository(),
            FakeGmailRemoteRepository(
                listOf(
                    message("bcp-unclassified", "notificaciones@notificacionesbcp.com.pe", "Aviso BCP compatible sin operacion clara", now - 1_000L),
                    message("yape-unclassified", "notificaciones@yape.example", "Aviso Yape compatible sin operacion clara", now - 2_000L)
                )
            ),
            local,
            ParseGmailMessageUseCase(EmailParserEngine()),
            summary,
            nowProvider = { now }
        )

        useCase(2)

        assertEquals("Correos no clasificados no deben aparecer en la bandeja BCP principal", 0, summary.latest.shownMessages)
        assertEquals("No se deben persistir tarjetas UNKNOWN/UNCLASSIFIED", 0, local.suggestions.size)
    }

    @Test
    fun syncRecentInboxDoesNotCreateSuggestionFromExternalMerchantReceipt() = runTest {
        val now = ZonedDateTime.of(2026, 6, 20, 12, 0, 0, 0, ZoneId.systemDefault()).toInstant().toEpochMilli()
        val local = FakeGmailLocalRepository()
        val summary = FakeGmailSyncSummaryRepository()
        val useCase = SyncGmailUseCase(
            FakeGmailAuthorizationRepository(),
            FakeGmailRemoteRepository(
                listOf(
                    message(
                        "uber-receipt",
                        "recibos@uber.com",
                        "Recibo de viaje Uber. Total pagado S/ 25.90",
                        now - 1_000L
                    )
                )
            ),
            local,
            ParseGmailMessageUseCase(EmailParserEngine()),
            summary,
            nowProvider = { now }
        )

        useCase(2)

        assertEquals("Los recibos de comercio externos no deben crear tarjetas financieras", 0, local.suggestions.size)
        assertEquals("Los recibos externos no son correos compatibles recientes de la bandeja bancaria", 0, summary.latest.compatibleRecentMessages)
    }

    @Test
    fun syncBcpInboxHidesNonBcpAndNonFinancialMessages() = runTest {
        val now = ZonedDateTime.of(2026, 6, 20, 12, 0, 0, 0, ZoneId.systemDefault()).toInstant().toEpochMilli()
        val local = FakeGmailLocalRepository()
        val summary = FakeGmailSyncSummaryRepository()
        val useCase = SyncGmailUseCase(
            FakeGmailAuthorizationRepository(),
            FakeGmailRemoteRepository(
                listOf(
                    message("yape", "notificaciones@yape.example", "Yapeaste a COMERCIO S/ 10.00", now - 1_000L),
                    message("bcp-promo", "notificaciones@notificacionesbcp.com.pe", "Promocion hasta S/ 999.00. Terminos y condiciones.", now - 2_000L),
                    message("bcp-exchange", "notificaciones@notificacionesbcp.com.pe", "Cambio de moneda. Recibiste S/ 17.05. Monto cambiado $ 5.00. Tipo de cambio S/ 3.41", now - 3_000L),
                    message("receipt", "boleta@tienda.example", "Boleta electronica total S/ 40.00", now - 4_000L),
                    validBcpExpense("bcp-visible", now - 5_000L, "20.00")
                )
            ),
            local,
            ParseGmailMessageUseCase(EmailParserEngine()),
            summary,
            nowProvider = { now }
        )

        useCase(2)

        assertEquals("Solo la operacion BCP EXPENSE/INCOME debe mostrarse", listOf("bcp-visible"), local.suggestions.map { it.gmailMessageId })
    }

    @Test
    fun syncRecentInboxShowsBcpIncomeOperation() = runTest {
        val now = ZonedDateTime.of(2026, 6, 20, 12, 0, 0, 0, ZoneId.systemDefault()).toInstant().toEpochMilli()
        val local = FakeGmailLocalRepository()
        val summary = FakeGmailSyncSummaryRepository()
        val useCase = SyncGmailUseCase(
            FakeGmailAuthorizationRepository(),
            FakeGmailRemoteRepository(
                listOf(
                    message(
                        "bcp-income",
                        "notificaciones@notificacionesbcp.com.pe",
                        """
                        Transferencia recibida.
                        Monto recibido S/ 100.00.
                        Fecha y hora 22 de junio de 2026 - 04:28 PM.
                        Numero de operacion 123456.
                        Remitente Persona de prueba.
                        """,
                        now - 1_000L
                    )
                )
            ),
            local,
            ParseGmailMessageUseCase(EmailParserEngine()),
            summary,
            nowProvider = { now }
        )

        useCase(2)

        assertEquals("El abono BCP debe mostrarse en la bandeja principal", 1, local.suggestions.size)
        assertEquals("INCOME", local.suggestions.single().detectedType)
        assertEquals("BCP", local.suggestions.single().financialInstitution)
        assertEquals(10_000L, local.suggestions.single().amountCents)
    }


    @Test
    fun syncBcpInboxSavesEveryValidOperation() = runTest {
        val now = ZonedDateTime.of(2026, 6, 20, 12, 0, 0, 0, ZoneId.systemDefault()).toInstant().toEpochMilli()
        val local = FakeGmailLocalRepository()
        val summary = FakeGmailSyncSummaryRepository()
        val messages = (1..25).map { index ->
            message(
                id = "bcp-$index",
                sender = "notificaciones@notificacionesbcp.com.pe",
                text = """
                    Realizaste un consumo de S/ ${index}.00 con tu Tarjeta de Debito BCP en COMERCIO $index.
                    Total del consumo S/ ${index}.00
                    Operacion realizada Consumo Tarjeta de Debito
                """,
                receivedAt = now - (index * 1_000L)
            )
        }
        val useCase = SyncGmailUseCase(
            FakeGmailAuthorizationRepository(),
            FakeGmailRemoteRepository(messages),
            local,
            ParseGmailMessageUseCase(EmailParserEngine()),
            summary,
            nowProvider = { now }
        )

        useCase(2)

        assertEquals("Se guardan todas las operaciones BCP", 25, summary.latest.shownMessages)
        assertEquals(25, local.suggestions.size)
        assertEquals("El correo mas reciente debe aparecer primero", "bcp-1", local.suggestions.first().gmailMessageId)
        assertTrue(
            "Las tarjetas deben conservar orden receivedAt descendente",
            local.suggestions.zipWithNext().all { (left, right) ->
                (left.receivedAt ?: 0L) >= (right.receivedAt ?: 0L)
            }
        )
    }

    @Test
    fun syncBcpInboxFetchesMoreCandidatesThanVisibleLimit() = runTest {
        val now = ZonedDateTime.of(2026, 6, 20, 12, 0, 0, 0, ZoneId.systemDefault()).toInstant().toEpochMilli()
        val local = FakeGmailLocalRepository()
        val summary = FakeGmailSyncSummaryRepository()
        val invalidCandidates = (1..30).map { index ->
            message(
                id = "bcp-invalid-$index",
                sender = "notificaciones@notificacionesbcp.com.pe",
                text = "Aviso BCP informativo sin operacion financiera $index",
                receivedAt = now - (index * 1_000L)
            )
        }
        val validCandidates = (1..5).map { index ->
            message(
                id = "bcp-valid-$index",
                sender = "notificaciones@notificacionesbcp.com.pe",
                text = """
                    Realizaste un consumo de S/ ${index}.00 con tu Tarjeta de Debito BCP en COMERCIO VALIDO $index.
                    Total del consumo S/ ${index}.00
                    Operacion realizada Consumo Tarjeta de Debito
                """,
                receivedAt = now - ((30 + index) * 1_000L)
            )
        }
        val useCase = SyncGmailUseCase(
            FakeGmailAuthorizationRepository(),
            FakeGmailRemoteRepository(invalidCandidates + validCandidates),
            local,
            ParseGmailMessageUseCase(EmailParserEngine()),
            summary,
            nowProvider = { now }
        )

        useCase(2)

        assertEquals("El flujo debe revisar mas candidatos que el limite visible para encontrar operaciones BCP validas", 5, local.suggestions.size)
        assertTrue(local.suggestions.all { it.gmailMessageId.startsWith("bcp-valid-") })
    }

    @Test
    fun syncBcpInboxOrdersByReceivedAtDescending() = runTest {
        val now = ZonedDateTime.of(2026, 6, 20, 12, 0, 0, 0, ZoneId.systemDefault()).toInstant().toEpochMilli()
        val local = FakeGmailLocalRepository()
        val summary = FakeGmailSyncSummaryRepository()
        val messages = listOf(
            validBcpExpense("old", now - 3_000L, "10.00"),
            validBcpExpense("new", now - 1_000L, "11.00"),
            validBcpExpense("middle", now - 2_000L, "12.00")
        )
        val useCase = SyncGmailUseCase(
            FakeGmailAuthorizationRepository(),
            FakeGmailRemoteRepository(messages),
            local,
            ParseGmailMessageUseCase(EmailParserEngine()),
            summary,
            nowProvider = { now }
        )

        useCase(2)

        assertEquals(listOf("new", "middle", "old"), local.suggestions.map { it.gmailMessageId })
    }

    @Test
    fun syncShowsCompatibleSecurityAndPromotionalEmailsAsNonActionable() = runTest {
        val now = ZonedDateTime.of(2026, 6, 20, 12, 0, 0, 0, ZoneId.systemDefault()).toInstant().toEpochMilli()
        val summary = FakeGmailSyncSummaryRepository()
        val local = FakeGmailLocalRepository()
        val useCase = SyncGmailUseCase(
            FakeGmailAuthorizationRepository(),
            FakeGmailRemoteRepository(
                listOf(
                    message(
                        "bcp-security",
                        "notificaciones@notificacionesbcp.com.pe",
                        "Por tu seguridad nuestras comunicaciones nunca solicitaran codigo de seguridad OTP 123456",
                        now - 1_000L
                    ),
                    message(
                        "yape-promo",
                        "notificaciones@yape.example",
                        "Promocion Yape. Compra ahora hasta S/ 999.00. Terminos y condiciones.",
                        now - 2_000L
                    ),
                    message(
                        "unsupported-security",
                        "seguridad@otro-banco.example",
                        "Por tu seguridad codigo OTP 123456",
                        now - 3_000L
                    )
                )
            ),
            local,
            ParseGmailMessageUseCase(EmailParserEngine()),
            summary,
            nowProvider = { now }
        )

        useCase(2)

        assertEquals(1, summary.latest.compatibleRecentMessages)
        assertEquals(0, summary.latest.shownMessages)
        assertEquals(0, summary.latest.unclassifiedEmails)
        assertEquals(1, summary.latest.securityPromotionalIgnored)
        assertEquals(0, summary.latest.financialSuggestionsDetected)
        assertEquals(0, local.suggestions.size)
        assertFalse(local.suggestions.any { it.gmailMessageId == "unsupported-security" })
    }

    @Test
    fun recentInboxWindowExcludesEmailBeforeYesterdayStart() {
        val now = testNow()
        val nowMillis = now.toInstant().toEpochMilli()
        val windowStart = recentInboxWindowStart(nowMillis)
        val beforeWindow = windowStart - 1L

        assertFalse(isEmailWithinRecentInboxWindow(beforeWindow, windowStart, nowMillis))
    }

    @Test
    fun recentInboxWindowIncludesEmailReceivedYesterdayAtStartOfDay() {
        val now = testNow()
        val nowMillis = now.toInstant().toEpochMilli()
        val windowStart = recentInboxWindowStart(nowMillis)

        assertTrue(isEmailWithinRecentInboxWindow(windowStart, windowStart, nowMillis))
    }

    @Test
    fun recentInboxWindowIncludesEmailReceivedNow() {
        val now = testNow()
        val nowMillis = now.toInstant().toEpochMilli()
        val windowStart = recentInboxWindowStart(nowMillis)

        assertTrue(isEmailWithinRecentInboxWindow(nowMillis, windowStart, nowMillis))
    }

    @Test
    fun oldTransactionDateDoesNotExcludeRecentlyReceivedEmail() {
        val now = testNow()
        val nowMillis = now.toInstant().toEpochMilli()
        val windowStart = recentInboxWindowStart(nowMillis)
        val oldTransactionDate = now.minusMonths(2).toInstant().toEpochMilli()
        val receivedAt = now.minusHours(2).toInstant().toEpochMilli()

        assertTrue(oldTransactionDate < receivedAt)
        assertTrue(isEmailWithinRecentInboxWindow(receivedAt, windowStart, nowMillis))
    }

    @Test
    fun oldReceivedAtIsExcludedEvenWhenTransactionDateIsRecent() {
        val now = testNow()
        val nowMillis = now.toInstant().toEpochMilli()
        val windowStart = recentInboxWindowStart(nowMillis)
        val recentTransactionDate = now.minusHours(1).toInstant().toEpochMilli()
        val receivedAt = windowStart - 1L

        assertTrue(recentTransactionDate > receivedAt)
        assertFalse(isEmailWithinRecentInboxWindow(receivedAt, windowStart, nowMillis))
    }

    private fun testNow(): ZonedDateTime =
        ZonedDateTime.of(2026, 6, 20, 12, 0, 0, 0, ZoneId.systemDefault())

    private fun suggestion(
        categoryId: Long?,
        accountId: Long?,
        currency: String = "PEN",
        type: String = "EXPENSE",
        status: String = "PENDING",
        description: String = "CARD_PURCHASE - Compra sintetica"
    ) = GmailTransactionSuggestion(
        id = 1,
        gmailMessageId = "gmail-1",
        detectedType = type,
        amountCents = 2500,
        currency = currency,
        merchant = "Tienda Sintetica",
        financialInstitution = "BCP",
        description = description,
        transactionDate = 1000,
        suggestedCategoryId = categoryId,
        suggestedAccountId = accountId,
        paymentMethod = "Tarjeta",
        confidence = 90,
        status = status,
        generatedMovementId = null,
        createdAt = 1000,
        updatedAt = null
    )
}

private fun message(id: String, sender: String, text: String, receivedAt: Long = 1_000L) = NormalizedEmailMessage(
    gmailMessageId = id,
    threadId = null,
    sender = sender,
    subject = "Correo sintetico",
    receivedAt = receivedAt,
    normalizedText = text.trimIndent(),
    contentFingerprint = null
)

private fun validBcpExpense(id: String, receivedAt: Long, amount: String) = message(
    id = id,
    sender = "notificaciones@notificacionesbcp.com.pe",
    text = """
        Realizaste un consumo de S/ $amount con tu Tarjeta de Debito BCP en COMERCIO $id.
        Total del consumo S/ $amount
        Operacion realizada Consumo Tarjeta de Debito
    """,
    receivedAt = receivedAt
)

private suspend fun assertFails(block: suspend () -> Unit) {
    try {
        block()
        fail("Expected IllegalArgumentException")
    } catch (_: IllegalArgumentException) {
    }
}

private class FakeGmailLocalRepository : GmailLocalRepository {
    val suggestions = mutableListOf<GmailTransactionSuggestion>()
    val rules = mutableMapOf<String, MerchantCategoryRule>()
    var createdMovements = 0
    private val processedMessages = mutableMapOf<String, GmailProcessedMessage>()
    private val flow = MutableStateFlow(Unit)

    override fun getPendingSuggestions(): Flow<List<GmailTransactionSuggestion>> = flow.map { suggestions }
    override fun getSuggestions(): Flow<List<GmailTransactionSuggestion>> = flow.map { suggestions }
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
        if (suggestions.any { it.gmailMessageId == suggestion.gmailMessageId }) return -1
        suggestions += suggestion.copy(
            id = suggestions.size + 1L,
            receivedAt = processedMessages[suggestion.gmailMessageId]?.receivedAt
        )
        return suggestions.last().id
    }
    override suspend fun updateSuggestion(suggestion: GmailTransactionSuggestion) {
        suggestions[suggestions.indexOfFirst { it.id == suggestion.id }] = suggestion
    }
    override suspend fun confirmSuggestion(suggestion: GmailTransactionSuggestion): Long {
        suggestion.generatedMovementId?.let { return it }
        createdMovements++
        val movementId = createdMovements.toLong()
        updateSuggestion(suggestion.copy(status = "CONFIRMED", generatedMovementId = movementId))
        suggestion.merchant?.let {
            rules[it.lowercase()] = MerchantCategoryRule(1, it.lowercase(), suggestion.suggestedCategoryId ?: 0, suggestion.suggestedAccountId, 1, 1000)
        }
        return movementId
    }
    override suspend fun discardSuggestion(id: Long) {
        updateSuggestion(suggestions.first { it.id == id }.copy(status = "DISCARDED"))
    }
    override suspend fun getRuleForMerchant(merchant: String): MerchantCategoryRule? = rules[merchant.lowercase()]
    override suspend fun deleteDiscardedSuggestions(): Int = suggestions.count { it.status == "DISCARDED" }
    override suspend fun deleteProcessedHistory(): Int = 0
    override suspend fun deletePendingSuggestionsAndProcessedMessages(): Int {
        val pending = suggestions.filter { it.status in listOf("PENDING", "NEEDS_REVIEW", "UNSUPPORTED_CURRENCY", "POSSIBLE_DUPLICATE") }
        suggestions.removeAll(pending)
        return pending.size
    }
}

private class FakeGmailAuthorizationRepository : GmailAuthorizationRepository {
    override val connectionState: Flow<GmailConnectionState> = MutableStateFlow(GmailConnectionState.CONNECTED)
    override suspend fun requestAuthorization(): GmailAuthorizationResult = GmailAuthorizationResult.Authorized(GmailAuthorizationToken("token"))
    override suspend fun handleAuthorizationResult(data: android.content.Intent?): GmailAuthorizationResult = requestAuthorization()
    override suspend fun clearInvalidToken() = Unit
    override suspend fun revokeAccess() = Unit
    override suspend fun disconnect() = Unit
}

private class FakeGmailRemoteRepository(private val messages: List<NormalizedEmailMessage>) : GmailRemoteRepository {
    override suspend fun fetchCandidateMessages(accessToken: String, days: Int): List<NormalizedEmailMessage> = messages
    override suspend fun fetchCandidateBatch(accessToken: String, days: Int): GmailCandidateBatch {
        val compatible = messages
            .filter { it.sender.orEmpty().contains("bcp", ignoreCase = true) }
            .sortedByDescending { it.receivedAt }
            .take(100)
        return GmailCandidateBatch(
            candidatesListed = messages.size,
            messages = compatible,
            bcpCandidatesListed = messages.count { it.sender.orEmpty().contains("bcp", ignoreCase = true) },
            yapeCandidatesListed = messages.count { it.sender.orEmpty().contains("yape", ignoreCase = true) },
            mergedCandidates = messages.distinctBy { it.gmailMessageId }.size
        )
    }
}

private class FakeGmailSyncSummaryRepository : GmailSyncSummaryRepository {
    var latest = GmailSyncSummary()
    override val summary: Flow<GmailSyncSummary> = MutableStateFlow(GmailSyncSummary())
    override suspend fun update(summary: GmailSyncSummary) {
        latest = summary
    }
}
