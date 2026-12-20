package pe.finanzaspe.app.domain.usecase

import android.content.Intent
import pe.finanzaspe.app.domain.gmail.EmailParserEngine
import pe.finanzaspe.app.domain.gmail.EmailParseResult
import pe.finanzaspe.app.domain.gmail.BcpTemplateDiagnostics
import pe.finanzaspe.app.domain.gmail.GmailAuthorizationResult
import pe.finanzaspe.app.domain.gmail.GmailConnectionState
import pe.finanzaspe.app.domain.gmail.ParserDecision
import pe.finanzaspe.app.domain.gmail.GmailProcessedMessage
import pe.finanzaspe.app.domain.gmail.GmailSyncSummary
import pe.finanzaspe.app.domain.gmail.GmailTransactionSuggestion
import pe.finanzaspe.app.domain.gmail.MerchantCategoryRule
import pe.finanzaspe.app.domain.gmail.NormalizedEmailMessage
import pe.finanzaspe.app.domain.gmail.inputDiagnostics
import pe.finanzaspe.app.data.remote.gmail.GmailApiException
import pe.finanzaspe.app.domain.repository.GmailAuthorizationRepository
import pe.finanzaspe.app.domain.repository.GmailLocalRepository
import pe.finanzaspe.app.domain.repository.GmailRemoteRepository
import pe.finanzaspe.app.domain.repository.GmailSyncSummaryRepository
import pe.finanzaspe.app.domain.review.DuplicateDetector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.util.Locale

class AuthorizeGmailUseCase(private val repository: GmailAuthorizationRepository) {
    suspend operator fun invoke(): GmailAuthorizationResult = repository.requestAuthorization()
    suspend fun handleResult(data: Intent?): GmailAuthorizationResult = repository.handleAuthorizationResult(data)
}

class RevokeGmailAccessUseCase(private val repository: GmailAuthorizationRepository) {
    suspend operator fun invoke() = repository.revokeAccess()
}

class GetGmailConnectionStateUseCase(private val repository: GmailAuthorizationRepository) {
    operator fun invoke(): Flow<GmailConnectionState> = repository.connectionState
}

class ParseGmailMessageUseCase(
    private val parserEngine: EmailParserEngine
) {
    operator fun invoke(message: NormalizedEmailMessage): Pair<String, EmailParseResult>? = parserEngine.parse(message)
    fun decision(message: NormalizedEmailMessage): ParserDecision = parserEngine.decision(message)
    fun bcpDiagnostics(message: NormalizedEmailMessage): BcpTemplateDiagnostics? = parserEngine.bcpDiagnostics(message)
}

class SyncGmailUseCase(
    private val authorizationRepository: GmailAuthorizationRepository,
    private val remoteRepository: GmailRemoteRepository,
    private val localRepository: GmailLocalRepository,
    private val parseGmailMessageUseCase: ParseGmailMessageUseCase,
    private val summaryRepository: GmailSyncSummaryRepository,
    private val nowProvider: () -> Long = System::currentTimeMillis
) {
    /** Una sola revision a la vez (la automatica y la del boton comparten este candado). */
    suspend operator fun invoke(days: Int): GmailAuthorizationResult = SYNC_LOCK.withLock { runSync(days) }

    private suspend fun runSync(days: Int): GmailAuthorizationResult {
        val rangeDays = BCP_INBOX_QUERY_DAYS
        val syncStartedAt = nowProvider()
        val activeWindowStartAt = recentInboxWindowStart(syncStartedAt)
        val auth = authorizationRepository.requestAuthorization()
        if (auth !is GmailAuthorizationResult.Authorized) return auth
        val batch = try {
            remoteRepository.fetchCandidateBatch(auth.token.accessToken, rangeDays)
        } catch (e: GmailApiException.Unauthorized) {
            authorizationRepository.clearInvalidToken()
            return GmailAuthorizationResult.Denied
        }
        var reviewed = 0
        var suggestions = 0
        var duplicates = 0
        var unrecognized = 0
        var compatible = 0
        var compatibleBcp = 0
        var compatibleYape = 0
        var compatibleRecent = 0
        var shownMessages = 0
        var financialDetected = 0
        var unclassifiedEmails = 0
        var currencyExchanges = 0
        var securityPromotionalIgnored = 0
        var unsupportedSource = 0
        var unmatchedTemplate = 0
        var recoveredByBcpFallback = 0
        var recoveredByYapeFallback = 0
        val bcpTemplateRejections = mutableListOf<BcpTemplateDiagnostics>()
        var partialErrors = 0
        var outOfRangeIgnored = 0
        for (message in batch.messages) {
            coroutineContext.ensureActive()
            reviewed++
            try {
                val previous = localRepository.getProcessedMessage(message.gmailMessageId)
                val decision = parseGmailMessageUseCase.decision(message)
                if (decision.source != "BCP") {
                    unsupportedSource++
                    unrecognized++
                    val ignored = message.toProcessed(
                        processedAt = System.currentTimeMillis(),
                        parserId = null,
                        status = "IGNORED",
                        suggestionId = null,
                        failure = "SOURCE_NOT_SUPPORTED"
                    )
                    if (previous == null) localRepository.insertProcessedMessage(ignored)
                    else localRepository.updateProcessedMessage(ignored)
                    continue
                }
                compatible++
                when (decision.source) {
                    "BCP" -> compatibleBcp++
                    "YAPE" -> compatibleYape++
                }
                compatibleRecent++
                if (previous != null && previous.failureReason !in REPROCESSABLE_INBOX_FAILURES) {
                    duplicates++
                    localRepository.updateProcessedMessage(
                        previous.copy(processedAt = System.currentTimeMillis(), failureReason = "DUPLICATE")
                    )
                    continue
                }
                val now = System.currentTimeMillis()
                val parsed = parseGmailMessageUseCase(message)
                if (parsed == null) {
                    val safeReason = decision.safeFailureReason(message)
                    val isNonActionable = safeReason in NON_ACTIONABLE_COMPATIBLE_REASONS
                    if (isNonActionable) {
                        securityPromotionalIgnored++
                    }
                    if (decision.source == "BCP" && safeReason == "TEMPLATE_NOT_MATCHED") {
                        parseGmailMessageUseCase.bcpDiagnostics(message)?.let { diagnostic ->
                            if (bcpTemplateRejections.size < MAX_VISIBLE_BCP_REJECTIONS) {
                                bcpTemplateRejections += diagnostic
                            }
                        }
                    }
                    val ignored = message.toProcessed(
                        processedAt = now,
                        parserId = null,
                        status = "IGNORED",
                        suggestionId = null,
                        failure = safeReason
                    )
                    if (previous == null) localRepository.insertProcessedMessage(ignored)
                    else localRepository.updateProcessedMessage(ignored)
                    if (!isNonActionable) unmatchedTemplate++
                    continue
                }
                val (parserId, result) = parsed
                if (!result.isVisibleBcpBankOperation()) {
                    val ignored = message.toProcessed(
                        processedAt = now,
                        parserId = parserId,
                        status = "IGNORED",
                        suggestionId = null,
                        failure = "NOT_BCP_BANK_OPERATION"
                    )
                    if (previous == null) localRepository.insertProcessedMessage(ignored)
                    else localRepository.updateProcessedMessage(ignored)
                    unrecognized++
                    continue
                }
                if (result.isGeneralFallback()) {
                    when (result.financialInstitution) {
                        "BCP" -> recoveredByBcpFallback++
                        "YAPE" -> recoveredByYapeFallback++
                    }
                }
                val suggestion = result.toSuggestion(
                    gmailMessageId = message.gmailMessageId,
                    now = now,
                    rule = localRepository.getRuleForMerchant(result.merchant.orEmpty())
                ).copy(operationNumber = DuplicateDetector.operationNumber(message.normalizedText))
                localRepository.insertProcessedMessage(
                    message.toProcessed(
                        processedAt = now,
                        parserId = parserId,
                        status = "DETECTED",
                        suggestionId = null,
                        failure = null
                    )
                )
                val sameOperation = suggestion.operationNumber != null &&
                    localRepository.getSuggestionsOnce().any {
                        it.operationNumber == suggestion.operationNumber &&
                            it.financialInstitution == suggestion.financialInstitution &&
                            it.amountCents == suggestion.amountCents &&
                            it.currency == suggestion.currency &&
                            it.detectedType == suggestion.detectedType
                    }
                val suggestionId = if (sameOperation) -1L else localRepository.insertSuggestion(suggestion)
                if (suggestionId == -1L) {
                    duplicates++
                    localRepository.updateProcessedMessage(
                        message.toProcessed(
                            processedAt = now,
                            parserId = parserId,
                            status = "IGNORED",
                            suggestionId = null,
                            failure = "DUPLICATE"
                        )
                    )
                } else {
                    suggestions++
                    shownMessages++
                    financialDetected++
                    localRepository.updateProcessedMessage(
                        message.toProcessed(
                            processedAt = now,
                            parserId = parserId,
                            status = "DETECTED",
                            suggestionId = suggestionId,
                            failure = null
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                partialErrors++
                localRepository.insertProcessedMessage(
                    message.toProcessed(
                        processedAt = System.currentTimeMillis(),
                        parserId = null,
                        status = "PARSE_ERROR",
                        suggestionId = null,
                        failure = "No se pudo procesar este mensaje"
                    )
                )
            }
        }
        summaryRepository.update(
            GmailSyncSummary(
                rangeDays = rangeDays,
                startedAt = syncStartedAt,
                activeWindowStartAt = activeWindowStartAt,
                activeWindowEndAt = syncStartedAt,
                candidatesListed = batch.candidatesListed,
                bcpCandidatesListed = batch.bcpCandidatesListed,
                yapeCandidatesListed = batch.yapeCandidatesListed,
                mergedCandidates = batch.mergedCandidates,
                messagesDownloaded = batch.messages.size,
                compatibleMessages = compatible,
                compatibleBcpMessages = compatibleBcp,
                compatibleYapeMessages = compatibleYape,
                compatibleRecentMessages = compatibleRecent,
                shownMessages = shownMessages,
                financialSuggestionsDetected = financialDetected,
                unclassifiedEmails = unclassifiedEmails,
                currencyExchanges = currencyExchanges,
                securityPromotionalIgnored = securityPromotionalIgnored,
                unsupportedSourceIgnored = unsupportedSource,
                unmatchedTemplateIgnored = unmatchedTemplate,
                recoveredByBcpFallback = recoveredByBcpFallback,
                recoveredByYapeFallback = recoveredByYapeFallback,
                bcpTemplateRejections = bcpTemplateRejections.sortedByDescending { it.receivedAt },
                outOfRangeIgnored = outOfRangeIgnored,
                reviewedMessages = reviewed,
                newSuggestions = suggestions,
                duplicatesIgnored = duplicates,
                unrecognizedMessages = unrecognized,
                partialErrors = partialErrors,
                lastSyncAt = nowProvider()
            )
        )
        return auth
    }
}

private fun ParserDecision.safeFailureReason(message: NormalizedEmailMessage): String {
    return when (classification) {
        "PROMOTIONAL" -> "PROMOTIONAL"
        "SECURITY" -> "SECURITY"
        "INFORMATIONAL", "SUPPORT" -> "INFORMATIONAL"
        else -> if (!message.inputDiagnostics().containsCurrencyPattern) "NO_AMOUNT" else "TEMPLATE_NOT_MATCHED"
    }
}

private fun NormalizedEmailMessage.toUnclassifiedSuggestion(
    source: String?,
    now: Long,
    possibleAmountCents: Long?,
    nonActionableReason: String? = null
): GmailTransactionSuggestion {
    val institution = source?.takeIf { it in EmailParserEngine.SUPPORTED_FINANCIAL_SOURCES }
    val subtype = if (nonActionableReason == null) "UNCLASSIFIED_EMAIL" else "NON_ACTIONABLE_EMAIL"
    val label = if (nonActionableReason == null) {
        "Correo compatible sin clasificar"
    } else {
        "Correo compatible no accionable"
    }
    return GmailTransactionSuggestion(
        gmailMessageId = gmailMessageId,
        detectedType = "UNKNOWN",
        amountCents = possibleAmountCents,
        currency = possibleAmountCents?.let { "PEN" },
        merchant = null,
        financialInstitution = institution,
        description = "$subtype - $label - ${safeSubject()}",
        transactionDate = possibleOperationDateMillis(),
        suggestedCategoryId = null,
        suggestedAccountId = null,
        paymentMethod = null,
        confidence = 0,
        status = "NEEDS_REVIEW",
        generatedMovementId = null,
        createdAt = now,
        updatedAt = null
    )
}

private fun NormalizedEmailMessage.possibleOperationDateMillis(): Long? {
    val text = normalizedText
    extractLongBcpDateTime(text)?.let { return it }
    extractNumericDateWithOptionalTime(text)?.let { return it }
    return null
}

private fun extractLongBcpDateTime(text: String): Long? {
    val raw = Regex(
        """(?i)fecha(?:\s+(?:y\s+hora|de\s+operacion|operacion))?\s*:?\s*([0-9]{1,2}(?:\s+de)?\s+[a-záéíóúñ]{3,12}\.?(?:\s+de)?\s+[0-9]{4}\s*-\s*[0-9]{1,2}:[0-9]{2}\s*(?:am|pm))"""
    ).find(text)?.groupValues?.getOrNull(1) ?: return null
    val normalized = java.text.Normalizer.normalize(raw, java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .replace(" de ", " ")
        .replace(".", "")
        .replace(Regex("\\s+"), " ")
        .trim()
    val formatter = DateTimeFormatterBuilder()
        .parseCaseInsensitive()
        .appendPattern("d MMMM yyyy - hh:mm a")
        .toFormatter(Locale.forLanguageTag("es-PE"))
    return runCatching {
        LocalDateTime.parse(normalized, formatter)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
    }.getOrNull()
}

private fun extractNumericDateWithOptionalTime(text: String): Long? {
    val date = Regex("""(?i)fecha(?:\s+(?:de\s+operacion|operacion))?\s*:?\s*([0-9]{1,2}/[0-9]{1,2}/[0-9]{4})""")
        .find(text)
        ?.groupValues
        ?.getOrNull(1)
        ?: return null
    val time = Regex("""(?i)\bhora\s*:?\s*([0-9]{1,2}:[0-9]{2})""")
        .find(text)
        ?.groupValues
        ?.getOrNull(1)
    return runCatching {
        val parsedDate = LocalDate.parse(date, DateTimeFormatter.ofPattern("d/M/yyyy"))
        val parsedDateTime = if (time == null) {
            parsedDate.atStartOfDay()
        } else {
            LocalDateTime.parse("$date $time", DateTimeFormatter.ofPattern("d/M/yyyy H:mm"))
        }
        parsedDateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }.getOrNull()
}

private fun NormalizedEmailMessage.safeSubject(): String {
    return subject.orEmpty()
        .replace(Regex("""\b\d{4,}\b"""), "***")
        .replace(Regex("""\*{2,}\d{2,}"""), "****")
        .take(90)
        .ifBlank { "Sin asunto" }
}

private fun possiblePenAmountCents(message: NormalizedEmailMessage): Long? {
    val text = message.normalizedText.lowercase()
    val match = Regex("""(?:s/\.?|pen)\s*([0-9][0-9\s.,]{0,14})""")
        .findAll(text)
        .firstOrNull { result ->
            val contextStart = (result.range.first - 24).coerceAtLeast(0)
            val contextEnd = (result.range.last + 24).coerceAtMost(text.length)
            val context = text.substring(contextStart, contextEnd)
            listOf(
                "hasta",
                "desde",
                "tipo de cambio",
                "codigo",
                "operacion",
                "telefono",
                "tarjeta"
            ).none { context.contains(it) }
        }
        ?: return null
    val raw = match.groupValues[1].replace(" ", "")
    val normalized = when {
        raw.contains(",") && raw.contains(".") -> raw.replace(",", "")
        raw.contains(",") -> raw.replace(".", "").replace(",", ".")
        else -> raw.replace(",", "")
    }
    return runCatching { kotlin.math.round(normalized.toDouble() * 100).toLong() }
        .getOrNull()
        ?.takeIf { it > 0 }
}

internal fun isEmailWithinGmailRange(receivedAt: Long, syncStartedAt: Long, rangeDays: Int): Boolean {
    if (receivedAt <= 0L) return false
    val now = Instant.ofEpochMilli(syncStartedAt).atZone(ZoneId.systemDefault())
    val startInstant = when (rangeDays) {
        0 -> now.toLocalDate().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        1 -> now.minusHours(24).toInstant().toEpochMilli()
        else -> now.minusDays(rangeDays.takeIf { it in GMAIL_RANGE_OPTIONS }?.toLong() ?: 7L).toInstant().toEpochMilli()
    }
    return receivedAt >= startInstant && receivedAt <= syncStartedAt
}

internal fun recentInboxWindowStart(syncStartedAt: Long): Long {
    val now = Instant.ofEpochMilli(syncStartedAt).atZone(ZoneId.systemDefault())
    return now.toLocalDate().minusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
}

internal fun isEmailWithinRecentInboxWindow(receivedAt: Long, startAt: Long, endAt: Long): Boolean {
    return receivedAt >= startAt && receivedAt <= endAt
}

private val GMAIL_RANGE_OPTIONS = setOf(0, 1, 7, 15, 30, 60, 90)
private const val RECENT_INBOX_QUERY_DAYS = 2
private const val BCP_INBOX_QUERY_DAYS = 90
private val SYNC_LOCK = Mutex()
private const val MAX_VISIBLE_BCP_REJECTIONS = 5
internal val NON_ACTIONABLE_COMPATIBLE_REASONS = setOf("PROMOTIONAL", "SECURITY", "INFORMATIONAL")
internal val REPROCESSABLE_INBOX_FAILURES = setOf("OUT_OF_RANGE", "TEMPLATE_NOT_MATCHED", "NO_AMOUNT") +
    NON_ACTIONABLE_COMPATIBLE_REASONS

class GetPendingGmailSuggestionsUseCase(private val repository: GmailLocalRepository) {
    operator fun invoke(): Flow<List<GmailTransactionSuggestion>> = repository.getPendingSuggestions()
}

class GetGmailSyncSummaryUseCase(private val repository: GmailSyncSummaryRepository) {
    operator fun invoke(): Flow<GmailSyncSummary> = repository.summary
}

private fun NormalizedEmailMessage.toProcessed(
    processedAt: Long,
    parserId: String?,
    status: String,
    suggestionId: Long?,
    failure: String?
) = GmailProcessedMessage(
    gmailMessageId = gmailMessageId,
    threadId = threadId,
    sender = sender,
    subject = subject,
    receivedAt = receivedAt,
    processedAt = processedAt,
    parserId = parserId,
    processingStatus = status,
    contentFingerprint = contentFingerprint,
    detectedSuggestionId = suggestionId,
    failureReason = failure
)

private fun EmailParseResult.toSuggestion(
    gmailMessageId: String,
    now: Long,
    rule: MerchantCategoryRule?
): GmailTransactionSuggestion {
    val normalizedCurrency = currency ?: "PEN"
    val baseStatus = when {
        normalizedCurrency != "PEN" -> "UNSUPPORTED_CURRENCY"
        type == "UNKNOWN" || type == "TRANSFER" -> "NEEDS_REVIEW"
        transactionDate == null -> "NEEDS_REVIEW"
        isGeneralFallback() && merchant.isNullOrBlank() -> "NEEDS_REVIEW"
        amountCents == null || confidence < 70 -> "NEEDS_REVIEW"
        else -> "PENDING"
    }
    return GmailTransactionSuggestion(
        gmailMessageId = gmailMessageId,
        detectedType = type,
        amountCents = amountCents,
        currency = normalizedCurrency,
        merchant = merchant,
        financialInstitution = financialInstitution,
        description = description ?: matchedEvidence,
        transactionDate = transactionDate,
        suggestedCategoryId = rule?.categoryId,
        suggestedAccountId = rule?.accountId,
        paymentMethod = paymentMethod,
        confidence = confidence.coerceIn(0, 100),
        status = baseStatus,
        generatedMovementId = null,
        createdAt = now,
        updatedAt = null
    )
}

private fun EmailParseResult.isGeneralFallback(): Boolean {
    return description.orEmpty().contains("Detectado por regla general")
}

private fun EmailParseResult.isVisibleBcpBankOperation(): Boolean {
    return financialInstitution == "BCP" &&
        type in setOf("EXPENSE", "INCOME") &&
        currency == "PEN" &&
        (amountCents ?: 0L) > 0L &&
        matchedEvidence != "CURRENCY_EXCHANGE"
}
