package pe.finanzaspe.app.data.mapper

import pe.finanzaspe.app.data.local.entity.GmailProcessedMessageEntity
import pe.finanzaspe.app.data.local.entity.GmailTransactionSuggestionEntity
import pe.finanzaspe.app.data.local.entity.MerchantCategoryRuleEntity
import pe.finanzaspe.app.domain.gmail.GmailProcessedMessage
import pe.finanzaspe.app.domain.gmail.GmailTransactionSuggestion
import pe.finanzaspe.app.domain.gmail.MerchantCategoryRule

fun GmailProcessedMessageEntity.toDomain() = GmailProcessedMessage(
    gmailMessageId = gmailMessageId,
    threadId = threadId,
    sender = sender,
    subject = subject,
    receivedAt = receivedAt,
    processedAt = processedAt,
    parserId = parserId,
    processingStatus = processingStatus,
    contentFingerprint = contentFingerprint,
    detectedSuggestionId = detectedSuggestionId,
    failureReason = failureReason
)

fun GmailProcessedMessage.toEntity() = GmailProcessedMessageEntity(
    gmailMessageId = gmailMessageId,
    threadId = threadId,
    sender = sender,
    subject = subject,
    receivedAt = receivedAt,
    processedAt = processedAt,
    parserId = parserId,
    processingStatus = processingStatus,
    contentFingerprint = contentFingerprint,
    detectedSuggestionId = detectedSuggestionId,
    failureReason = failureReason
)

fun GmailTransactionSuggestionEntity.toDomain() = GmailTransactionSuggestion(
    id = id,
    gmailMessageId = gmailMessageId,
    detectedType = detectedType,
    amountCents = amountCents,
    currency = currency,
    merchant = merchant,
    financialInstitution = financialInstitution,
    description = description,
    transactionDate = transactionDate,
    suggestedCategoryId = suggestedCategoryId,
    suggestedAccountId = suggestedAccountId,
    paymentMethod = paymentMethod,
    confidence = confidence,
    status = status,
    generatedMovementId = generatedMovementId,
    createdAt = createdAt,
    updatedAt = updatedAt,
    note = note,
    operationNumber = operationNumber,
    mergedWith = mergedWith
)

fun GmailTransactionSuggestion.toEntity() = GmailTransactionSuggestionEntity(
    id = id,
    gmailMessageId = gmailMessageId,
    detectedType = detectedType,
    amountCents = amountCents,
    currency = currency,
    merchant = merchant,
    financialInstitution = financialInstitution,
    description = description,
    transactionDate = transactionDate,
    suggestedCategoryId = suggestedCategoryId,
    suggestedAccountId = suggestedAccountId,
    paymentMethod = paymentMethod,
    confidence = confidence.coerceIn(0, 100),
    status = status,
    generatedMovementId = generatedMovementId,
    createdAt = createdAt,
    updatedAt = updatedAt,
    note = note,
    operationNumber = operationNumber,
    mergedWith = mergedWith
)

fun MerchantCategoryRuleEntity.toDomain() = MerchantCategoryRule(
    id = id,
    normalizedMerchant = normalizedMerchant,
    categoryId = categoryId,
    accountId = accountId,
    timesConfirmed = timesConfirmed,
    updatedAt = updatedAt
)

fun MerchantCategoryRule.toEntity() = MerchantCategoryRuleEntity(
    id = id,
    normalizedMerchant = normalizedMerchant,
    categoryId = categoryId,
    accountId = accountId,
    timesConfirmed = timesConfirmed,
    updatedAt = updatedAt
)
