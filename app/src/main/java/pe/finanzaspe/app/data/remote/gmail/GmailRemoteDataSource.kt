package pe.finanzaspe.app.data.remote.gmail

import pe.finanzaspe.app.domain.gmail.NormalizedEmailMessage
import pe.finanzaspe.app.domain.gmail.GmailCandidateBatch
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

class GmailRemoteDataSource(
    private val apiClient: GmailApiClient,
    private val mapper: GmailMessageMapper,
    private val isAlreadyRead: suspend (String) -> Boolean = { false }
) {
    suspend fun fetchCandidateMessages(accessToken: String, days: Int): List<NormalizedEmailMessage> {
        return fetchCandidateBatch(accessToken, days).messages
    }

    suspend fun fetchCandidateBatch(accessToken: String, days: Int): GmailCandidateBatch {
        val bcpItems = apiClient.listMessages(accessToken, buildBcpCandidateQuery(days))
        val yapeItems = emptyList<GmailMessageListItemDto>()
        val items = (bcpItems + yapeItems)
            .distinctBy { it.id }
        val messages = mutableListOf<NormalizedEmailMessage>()
        for (item in items.distinctBy { it.id }) {
            coroutineContext.ensureActive()
            if (isAlreadyRead(item.id)) continue
            val detail = try {
                apiClient.getMessage(accessToken, item.id)
            } catch (e: GmailApiException.RateLimited) {
                // Se guarda lo avanzado; la siguiente revision sigue desde aqui.
                break
            }
            val message = mapper.toNormalized(detail)
            if (message.isCompatibleFinancialSource()) {
                messages += message
            }
        }
        return GmailCandidateBatch(
            candidatesListed = bcpItems.size + yapeItems.size,
            messages = messages.sortedByDescending { it.receivedAt },
            bcpCandidatesListed = bcpItems.size,
            yapeCandidatesListed = yapeItems.size,
            mergedCandidates = items.size
        )
    }

    internal fun buildBcpCandidateQuery(days: Int): String {
        return "${rangeQuery(days)} -in:spam -in:trash from:notificaciones@notificacionesbcp.com.pe"
    }

    internal fun buildYapeCandidateQuery(days: Int): String {
        return "${rangeQuery(days)} -in:spam -in:trash yape"
    }

    private fun rangeQuery(days: Int): String {
        val queryDays = when (days) {
            0, 1 -> 1
            2 -> 2
            7, 15, 30, 60, 90 -> days
            else -> 7
        }
        return "newer_than:${queryDays}d"
    }

    private fun NormalizedEmailMessage.isCompatibleFinancialSource(): Boolean {
        val sender = sender.orEmpty().lowercase()
        return sender.contains("@notificacionesbcp.com.pe") ||
            sender.contains("bcp") ||
            sender.contains("yape")
    }
}
