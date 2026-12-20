package pe.finanzaspe.app.domain.repository

import pe.finanzaspe.app.domain.gmail.GmailAuthorizationResult
import pe.finanzaspe.app.domain.gmail.GmailCandidateBatch
import pe.finanzaspe.app.domain.gmail.GmailConnectionState
import pe.finanzaspe.app.domain.gmail.GmailProcessedMessage
import pe.finanzaspe.app.domain.gmail.GmailSyncSummary
import pe.finanzaspe.app.domain.gmail.GmailTransactionSuggestion
import pe.finanzaspe.app.domain.gmail.MerchantCategoryRule
import pe.finanzaspe.app.domain.gmail.NormalizedEmailMessage
import kotlinx.coroutines.flow.Flow

interface GmailAuthorizationRepository {
    val connectionState: Flow<GmailConnectionState>
    suspend fun requestAuthorization(): GmailAuthorizationResult
    suspend fun handleAuthorizationResult(data: android.content.Intent?): GmailAuthorizationResult
    suspend fun clearInvalidToken()
    suspend fun revokeAccess()
    suspend fun disconnect()
}

interface GmailRemoteRepository {
    suspend fun fetchCandidateMessages(accessToken: String, days: Int): List<NormalizedEmailMessage>
    suspend fun fetchCandidateBatch(accessToken: String, days: Int): GmailCandidateBatch {
        val messages = fetchCandidateMessages(accessToken, days)
        return GmailCandidateBatch(candidatesListed = messages.size, messages = messages)
    }
}

interface GmailLocalRepository {
    fun getPendingSuggestions(): Flow<List<GmailTransactionSuggestion>>
    fun getSuggestions(): Flow<List<GmailTransactionSuggestion>>
    suspend fun getSuggestionByIdOnce(id: Long): GmailTransactionSuggestion?
    suspend fun getSuggestionsOnce(): List<GmailTransactionSuggestion>
    suspend fun getProcessedMessage(id: String): GmailProcessedMessage?
    suspend fun insertProcessedMessage(message: GmailProcessedMessage): Boolean
    suspend fun updateProcessedMessage(message: GmailProcessedMessage)
    suspend fun insertSuggestion(suggestion: GmailTransactionSuggestion): Long
    suspend fun updateSuggestion(suggestion: GmailTransactionSuggestion)
    suspend fun confirmSuggestion(suggestion: GmailTransactionSuggestion): Long
    suspend fun discardSuggestion(id: Long)
    suspend fun getRuleForMerchant(merchant: String): MerchantCategoryRule?
    suspend fun deleteDiscardedSuggestions(): Int
    suspend fun deleteProcessedHistory(): Int
    suspend fun deletePendingSuggestionsAndProcessedMessages(): Int
}

interface GmailSyncSummaryRepository {
    val summary: Flow<GmailSyncSummary>
    suspend fun update(summary: GmailSyncSummary)
}
