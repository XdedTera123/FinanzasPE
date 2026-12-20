package pe.finanzaspe.app.domain.gmail

data class NormalizedEmailMessage(
    val gmailMessageId: String,
    val threadId: String?,
    val sender: String?,
    val subject: String?,
    val receivedAt: Long,
    val normalizedText: String,
    val contentFingerprint: String?,
    val decodedBodyLength: Int = normalizedText.length,
    val decoderSource: String = "UNKNOWN"
)

data class GmailCandidateBatch(
    val candidatesListed: Int,
    val messages: List<NormalizedEmailMessage>,
    val bcpCandidatesListed: Int = 0,
    val yapeCandidatesListed: Int = 0,
    val mergedCandidates: Int = messages.size
)

data class ParserInputDiagnostics(
    val hasSubject: Boolean,
    val bodyTextLength: Int,
    val normalizedTextLength: Int,
    val containsCurrencyPattern: Boolean,
    val containsBcpConsumptionPattern: Boolean,
    val containsYapePattern: Boolean,
    val decoderSource: String
)

fun NormalizedEmailMessage.inputDiagnostics(): ParserInputDiagnostics {
    val text = normalizedText.lowercase()
    return ParserInputDiagnostics(
        hasSubject = !subject.isNullOrBlank(),
        bodyTextLength = decodedBodyLength,
        normalizedTextLength = normalizedText.length,
        containsCurrencyPattern = Regex("""(?i)(s/\.?|pen|usd|us\$|\$)\s*[0-9]""").containsMatchIn(normalizedText),
        containsBcpConsumptionPattern = text.contains("realizaste un consumo") || text.contains("total del consumo"),
        containsYapePattern = text.contains("yapeaste") || text.contains("recibiste") || text.contains("yape dolares"),
        decoderSource = decoderSource
    )
}

data class EmailParseResult(
    val type: String,
    val amountCents: Long?,
    val currency: String?,
    val merchant: String?,
    val financialInstitution: String?,
    val transactionDate: Long?,
    val description: String?,
    val paymentMethod: String?,
    val confidence: Int,
    val matchedEvidence: String
)

data class ParserDecision(
    val source: String?,
    val matchedTemplate: String?,
    val classification: String,
    val evidenceCount: Int,
    val rejectionReasons: List<String>,
    val selectedAmountContext: String?,
    val selectedMerchantSource: String?
)

data class GmailProcessedMessage(
    val gmailMessageId: String,
    val threadId: String?,
    val sender: String?,
    val subject: String?,
    val receivedAt: Long,
    val processedAt: Long,
    val parserId: String?,
    val processingStatus: String,
    val contentFingerprint: String?,
    val detectedSuggestionId: Long?,
    val failureReason: String?
)

data class GmailTransactionSuggestion(
    val id: Long = 0,
    val gmailMessageId: String,
    val detectedType: String,
    val amountCents: Long?,
    val currency: String?,
    val merchant: String?,
    val financialInstitution: String?,
    val description: String?,
    val transactionDate: Long?,
    val suggestedCategoryId: Long?,
    val suggestedAccountId: Long?,
    val paymentMethod: String?,
    val confidence: Int,
    val status: String,
    val generatedMovementId: Long?,
    val createdAt: Long,
    val updatedAt: Long?,
    val receivedAt: Long? = null,
    val note: String = "",
    val operationNumber: String? = null,
    val mergedWith: String? = null
)

data class MerchantCategoryRule(
    val id: Long = 0,
    val normalizedMerchant: String,
    val categoryId: Long,
    val accountId: Long?,
    val timesConfirmed: Int,
    val updatedAt: Long
)

data class GmailSyncSummary(
    val rangeDays: Int = 7,
    val startedAt: Long? = null,
    val activeWindowStartAt: Long? = null,
    val activeWindowEndAt: Long? = null,
    val candidatesListed: Int = 0,
    val bcpCandidatesListed: Int = 0,
    val yapeCandidatesListed: Int = 0,
    val mergedCandidates: Int = 0,
    val messagesDownloaded: Int = 0,
    val compatibleMessages: Int = 0,
    val compatibleBcpMessages: Int = 0,
    val compatibleYapeMessages: Int = 0,
    val compatibleRecentMessages: Int = 0,
    val shownMessages: Int = 0,
    val financialSuggestionsDetected: Int = 0,
    val unclassifiedEmails: Int = 0,
    val currencyExchanges: Int = 0,
    val securityPromotionalIgnored: Int = 0,
    val unsupportedSourceIgnored: Int = 0,
    val unmatchedTemplateIgnored: Int = 0,
    val recoveredByBcpFallback: Int = 0,
    val recoveredByYapeFallback: Int = 0,
    val bcpTemplateRejections: List<BcpTemplateDiagnostics> = emptyList(),
    val outOfRangeIgnored: Int = 0,
    val reviewedMessages: Int = 0,
    val newSuggestions: Int = 0,
    val duplicatesIgnored: Int = 0,
    val unrecognizedMessages: Int = 0,
    val partialErrors: Int = 0,
    val lastSyncAt: Long? = null
)

enum class GmailConnectionState {
    DISCONNECTED,
    AUTHORIZING,
    CONNECTED,
    AUTHORIZATION_REQUIRED,
    DENIED,
    ERROR
}

enum class GmailSyncState {
    IDLE,
    AUTHORIZING,
    LISTING_MESSAGES,
    DOWNLOADING,
    PARSING,
    SAVING,
    SUCCESS,
    PARTIAL_SUCCESS,
    ERROR,
    CANCELLED
}

data class GmailAuthorizationToken(
    val accessToken: String
)

sealed class GmailAuthorizationResult {
    data class Authorized(val token: GmailAuthorizationToken) : GmailAuthorizationResult()
    data class ResolutionRequired(val pendingIntent: android.app.PendingIntent) : GmailAuthorizationResult()
    object Cancelled : GmailAuthorizationResult()
    object Denied : GmailAuthorizationResult()
    data class Error(val message: String) : GmailAuthorizationResult()
}
