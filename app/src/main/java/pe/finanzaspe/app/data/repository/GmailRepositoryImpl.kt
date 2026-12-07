package pe.finanzaspe.app.data.repository

import pe.finanzaspe.app.data.local.dao.GmailDao
import pe.finanzaspe.app.data.mapper.toDomain
import pe.finanzaspe.app.data.mapper.toEntity
import pe.finanzaspe.app.data.remote.gmail.GmailRemoteDataSource
import pe.finanzaspe.app.domain.gmail.GmailProcessedMessage
import pe.finanzaspe.app.domain.gmail.GmailCandidateBatch
import pe.finanzaspe.app.domain.gmail.GmailSyncSummary
import pe.finanzaspe.app.domain.gmail.GmailTransactionSuggestion
import pe.finanzaspe.app.domain.gmail.MerchantCategoryRule
import pe.finanzaspe.app.domain.gmail.NormalizedEmailMessage
import pe.finanzaspe.app.domain.model.Movement
import pe.finanzaspe.app.domain.model.paymentMethodLabel
import pe.finanzaspe.app.domain.repository.GmailLocalRepository
import pe.finanzaspe.app.domain.repository.GmailRemoteRepository
import pe.finanzaspe.app.domain.repository.GmailSyncSummaryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import java.text.Normalizer

class GmailRemoteRepositoryImpl(
    private val remoteDataSource: GmailRemoteDataSource
) : GmailRemoteRepository {
    override suspend fun fetchCandidateMessages(accessToken: String, days: Int): List<NormalizedEmailMessage> {
        return remoteDataSource.fetchCandidateMessages(accessToken, days)
    }

    override suspend fun fetchCandidateBatch(accessToken: String, days: Int): GmailCandidateBatch {
        return remoteDataSource.fetchCandidateBatch(accessToken, days)
    }
}

class GmailLocalRepositoryImpl(
    private val dao: GmailDao
) : GmailLocalRepository {
    override fun getPendingSuggestions(): Flow<List<GmailTransactionSuggestion>> = dao.getPendingSuggestions().map { list ->
        list.map { it.suggestion.toDomain().copy(receivedAt = it.emailReceivedAt) }
    }

    override fun getSuggestions(): Flow<List<GmailTransactionSuggestion>> = dao.getSuggestions().map { list ->
        list.map { it.toDomain() }
    }

    override suspend fun getSuggestionByIdOnce(id: Long): GmailTransactionSuggestion? = dao.getSuggestionByIdOnce(id)?.toDomain()
    override suspend fun getSuggestionsOnce(): List<GmailTransactionSuggestion> = dao.getSuggestionsOnce().map { it.toDomain() }
    override suspend fun getProcessedMessage(id: String): GmailProcessedMessage? = dao.getProcessedMessage(id)?.toDomain()
    override suspend fun insertProcessedMessage(message: GmailProcessedMessage): Boolean = dao.insertProcessedMessage(message.toEntity()) != -1L
    override suspend fun updateProcessedMessage(message: GmailProcessedMessage) = dao.updateProcessedMessage(message.toEntity())
    override suspend fun insertSuggestion(suggestion: GmailTransactionSuggestion): Long = dao.insertSuggestion(suggestion.toEntity())
    override suspend fun updateSuggestion(suggestion: GmailTransactionSuggestion) = dao.updateSuggestion(suggestion.toEntity())

    override suspend fun confirmSuggestion(suggestion: GmailTransactionSuggestion): Long {
        val movement = Movement(
            type = suggestion.detectedType,
            amountCents = suggestion.amountCents ?: 0,
            currency = "PEN",
            description = gmailMovementDescription(suggestion),
            categoryId = suggestion.suggestedCategoryId ?: 0,
            accountId = suggestion.suggestedAccountId ?: 0,
            paymentMethod = paymentMethodLabel(suggestion.paymentMethod).takeUnless { it == "No detectado" } ?: "Gmail",
            origin = "GMAIL",
            confirmed = true,
            movementDate = suggestion.transactionDate ?: 0,
            createdAt = System.currentTimeMillis()
        )
        val rule = suggestion.merchant?.let {
            if (suggestion.suggestedCategoryId != null) {
                MerchantCategoryRule(
                    normalizedMerchant = normalizeMerchant(it),
                    categoryId = suggestion.suggestedCategoryId,
                    accountId = suggestion.suggestedAccountId,
                    timesConfirmed = 1,
                    updatedAt = System.currentTimeMillis()
                )
            } else {
                null
            }
        }
        return dao.confirmSuggestion(suggestion.id, movement.toEntity(), rule?.toEntity())
    }

    override suspend fun discardSuggestion(id: Long) {
        val suggestion = dao.getSuggestionByIdOnce(id) ?: return
        dao.updateSuggestion(suggestion.copy(status = "DISCARDED", updatedAt = System.currentTimeMillis()))
    }

    override suspend fun getRuleForMerchant(merchant: String): MerchantCategoryRule? {
        return dao.getRuleForMerchant(normalizeMerchant(merchant))?.toDomain()
    }

    override suspend fun deleteDiscardedSuggestions(): Int = dao.deleteDiscardedSuggestions()
    override suspend fun deleteProcessedHistory(): Int = dao.deleteProcessedHistory()
    override suspend fun deletePendingSuggestionsAndProcessedMessages(): Int = dao.deleteProcessedMessagesForPendingSuggestions()

    private fun normalizeMerchant(value: String): String {
        return Normalizer.normalize(value, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
    }

    private fun gmailMovementDescription(suggestion: GmailTransactionSuggestion): String {
        val description = cleanBcpSuggestionText(suggestion.description)
        val merchant = cleanBcpSuggestionText(suggestion.merchant)
        val subtype = suggestion.description.orEmpty().substringBefore(" - ")
        return description
            ?: merchant
            ?: gmailSubtypeLabel(subtype)
            ?: "Movimiento desde Gmail"
    }

    private fun cleanBcpSuggestionText(value: String?): String? {
        val cleanValue = value
            ?.substringAfter(" - ")
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: return null
        return cleanValue.takeUnless { isGenericBcpNotifier(it) || gmailSubtypeLabel(it) != null }
    }

    private fun isGenericBcpNotifier(value: String): Boolean {
        val normalized = normalizeMerchant(value)
        return normalized == "servicio de notificaciones bcp" ||
            normalized == "notificaciones bcp" ||
            normalized == "bcp notificaciones"
    }

    private fun gmailSubtypeLabel(subtype: String?): String? = when (subtype) {
        "CARD_PURCHASE" -> "Consumo con tarjeta"
        "TRANSFER_RECEIVED" -> "Ingreso recibido"
        "SERVICE_PAYMENT" -> "Pago de servicio"
        "CASH_WITHDRAWAL" -> "Retiro de efectivo"
        "REFUND" -> "Devolucion"
        else -> null
    }

}

class InMemoryGmailSyncSummaryRepository : GmailSyncSummaryRepository {
    private val state = MutableStateFlow(GmailSyncSummary())
    override val summary: Flow<GmailSyncSummary> = state
    override suspend fun update(summary: GmailSyncSummary) {
        state.value = summary
    }
}
