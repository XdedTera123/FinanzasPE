package pe.finanzaspe.app.domain.gmail

import java.text.Normalizer
import java.time.LocalDateTime
import java.time.ZoneId

enum class BcpEmailSubtype {
    CARD_PURCHASE,
    TRANSFER_SENT,
    TRANSFER_RECEIVED,
    SERVICE_PAYMENT,
    CASH_WITHDRAWAL,
    CREDIT_CARD_PAYMENT,
    INFORMATIONAL,
    SECURITY,
    PROMOTIONAL,
    UNKNOWN
}

enum class YapeEmailSubtype {
    YAPE_SENT,
    YAPE_RECEIVED,
    REFUND,
    CURRENCY_EXCHANGE,
    INFORMATIONAL,
    SUPPORT,
    PROMOTIONAL,
    UNKNOWN
}

private enum class SupportedSource {
    BCP,
    YAPE
}

private data class TemplateMatch(
    val template: String,
    val type: String,
    val amount: MoneyCandidate,
    val merchant: String?,
    val merchantSource: String?,
    val paymentMethod: String?,
    val evidence: Set<String>,
    val confidence: Int,
    val fallback: Boolean = false
)

data class BcpTemplateDiagnostics(
    val source: String,
    val receivedAt: Long,
    val containsRealizasteConsumo: Boolean,
    val containsConsumoTarjeta: Boolean,
    val containsTarjetaDebito: Boolean,
    val containsTarjetaCredito: Boolean,
    val containsTotalDelConsumo: Boolean,
    val containsOperacionRealizada: Boolean,
    val containsFechaHora: Boolean,
    val containsEmpresa: Boolean,
    val amountDetected: Boolean,
    val methodDetected: Boolean,
    val merchantDetected: Boolean,
    val rejectedAsPromotional: Boolean,
    val rejectedAsSecurity: Boolean,
    val extractedAmountFromTotal: Boolean,
    val extractedAmountFromHeader: Boolean,
    val extractedMerchantFromEmpresa: Boolean,
    val matchedTemplate: Boolean,
    val rejectionReasons: List<String>
)

data class GeneralFinancialParserDiagnostics(
    val sourceDetected: Boolean,
    val operationDetected: Boolean,
    val amountDetected: Boolean,
    val amountContext: String?,
    val rejectedAsPromotional: Boolean,
    val rejectedAsSecurity: Boolean,
    val rejectedAsSupport: Boolean,
    val rejectedBecauseNoAmount: Boolean,
    val rejectedBecauseNoOperation: Boolean,
    val matchedGeneralRule: Boolean,
    val detectedSubtype: String?
)

class BcpEmailParser : EmailTransactionParser {
    override val id: String = "bcp_email"
    private val moneyExtractor = MoneyCandidateExtractor()

    override fun canParse(message: NormalizedEmailMessage): Boolean {
        return SourceClassifier.detect(message) == SupportedSource.BCP
    }

    override fun decision(message: NormalizedEmailMessage): ParserDecision {
        return evaluate(message).first
    }

    override fun parse(message: NormalizedEmailMessage): EmailParseResult? {
        val (decision, match) = evaluate(message)
        if (decision.classification != "TRANSACTIONAL" || match == null) return null
        return EmailParseResult(
            type = match.type,
            amountCents = match.amount.amountCents,
            currency = match.amount.currency.name,
            merchant = match.merchant,
            financialInstitution = "BCP",
            transactionDate = parseTransactionDate(GmailParserText.actionableText(GmailParserText.fullText(message)))
                ?: message.receivedAt.takeIf { it > 0 },
            description = if (match.fallback) {
                "${match.template} - Detectado por regla general - ${message.subject ?: "Correo transaccional BCP"}"
            } else {
                "${match.template} - ${message.subject ?: "Correo transaccional BCP"}"
            },
            paymentMethod = match.paymentMethod,
            confidence = match.confidence,
            matchedEvidence = match.template
        )
    }

    fun diagnostics(message: NormalizedEmailMessage): BcpTemplateDiagnostics {
        val text = GmailParserText.actionableText(GmailParserText.fullText(message))
        val decision = decision(message)
        val totalAmount = extractBcpAmount(text, "total del consumo")
        val headerAmount = extractBcpAmount(text, "realizaste un consumo de")
        val nearbyAmount = extractBcpConsumptionAmount(text)
        val merchant = bcpCompany(text) ?: bcpMerchant(text).value
        val method = paymentMethodFromOperation(operationValue(text)) ?: paymentMethodFromCardHeader(text)
        return BcpTemplateDiagnostics(
            source = "BCP",
            receivedAt = message.receivedAt,
            containsRealizasteConsumo = text.contains("realizaste un consumo de"),
            containsConsumoTarjeta = text.contains("consumo tarjeta"),
            containsTarjetaDebito = text.contains("tarjeta de debito"),
            containsTarjetaCredito = text.contains("tarjeta de credito"),
            containsTotalDelConsumo = text.contains("total del consumo"),
            containsOperacionRealizada = text.contains("operacion realizada"),
            containsFechaHora = text.contains("fecha y hora"),
            containsEmpresa = Regex("""\bempresa\s*:?[\s\S]*""").containsMatchIn(text),
            amountDetected = totalAmount != null || headerAmount != null || nearbyAmount != null,
            methodDetected = method != null,
            merchantDetected = merchant != null,
            rejectedAsPromotional = decision.classification == "PROMOTIONAL",
            rejectedAsSecurity = decision.classification == "SECURITY",
            extractedAmountFromTotal = totalAmount != null,
            extractedAmountFromHeader = headerAmount != null,
            extractedMerchantFromEmpresa = bcpCompany(text) != null,
            matchedTemplate = decision.matchedTemplate == "CARD_PURCHASE",
            rejectionReasons = decision.rejectionReasons
        )
    }

    fun generalDiagnostics(message: NormalizedEmailMessage): GeneralFinancialParserDiagnostics {
        val text = GmailParserText.actionableText(GmailParserText.fullText(message))
        val decision = decision(message)
        val operation = hasBcpCardPurchaseHeader(text)
        val amount = extractBcpCardPurchaseAmount(text)
        return decision.toGeneralDiagnostics(
            operationDetected = operation,
            amountDetected = amount != null,
            detectedSubtype = decision.matchedTemplate
        )
    }

    private fun evaluate(message: NormalizedEmailMessage): Pair<ParserDecision, TemplateMatch?> {
        val fullText = GmailParserText.fullText(message)
        val body = GmailParserText.actionableText(fullText)
        val nonTransactional = GmailParserText.nonTransactionalClassification(fullText, body)
            ?.takeUnless { hasBcpStrongFinancialSignal(body) }
        val match = findMatch(body)
        val hasEnoughEvidence = match?.template == "CARD_PURCHASE" || (match?.evidence?.size ?: 0) >= MIN_EVIDENCE
        if (nonTransactional == null && match != null && hasEnoughEvidence) {
            return ParserDecision(
                source = "BCP",
                matchedTemplate = match.template,
                classification = "TRANSACTIONAL",
                evidenceCount = match.evidence.size,
                rejectionReasons = emptyList(),
                selectedAmountContext = amountContext(match.template),
                selectedMerchantSource = match.merchantSource
            ) to match
        }
        val reasons = mutableListOf<String>()
        if (nonTransactional != null) reasons += nonTransactional
        if (match == null) reasons += "NO_SUPPORTED_TEMPLATE"
        if (match != null && !hasEnoughEvidence) reasons += "INSUFFICIENT_EVIDENCE"
        return ParserDecision(
            source = "BCP",
            matchedTemplate = match?.template,
            classification = nonTransactional ?: "NOT_ACTIONABLE",
            evidenceCount = match?.evidence?.size ?: 0,
            rejectionReasons = reasons.distinct(),
            selectedAmountContext = match?.let { amountContext(it.template) },
            selectedMerchantSource = match?.merchantSource
        ) to null
    }

    private fun findMatch(text: String): TemplateMatch? {
        return cardPurchase(text)
            ?: generalCardPurchase(text)
            ?: deposit(text)
            ?: transfer(text, "TRANSFER_SENT", "TRANSFER", listOf("transferencia enviada", "enviaste una transferencia", "transferiste"))
            ?: transfer(text, "TRANSFER_RECEIVED", "INCOME", listOf("transferencia recibida", "recibiste una transferencia"))
            ?: servicePayment(text)
            ?: cashWithdrawal(text)
            ?: creditCardPayment(text)
    }

    private fun cardPurchase(text: String): TemplateMatch? {
        if (!hasBcpCardPurchaseHeader(text)) return null
        val total = extractBcpAmount(text, "total del consumo")
        val header = extractBcpAmount(text, "realizaste un consumo de")
        val amount = total ?: header ?: extractBcpConsumptionAmount(text) ?: return null
        if (amount.currency != MoneyCurrency.PEN) return null
        if (header != null && total != null && header.amountCents != total.amountCents) return null
        val merchant = bcpMerchant(text)
        val operation = operationValue(text)
        val paymentMethod = paymentMethodFromOperation(operation)
            ?: paymentMethodFromCardHeader(text)
        val evidence = mutableSetOf("OPERATION_PHRASE", "AMOUNT_LABEL")
        if (merchant.value != null) evidence += "MERCHANT"
        if (hasDate(text)) evidence += "DATE"
        if (hasOperationNumber(text)) evidence += "OPERATION_NUMBER"
        if (paymentMethod != null) evidence += "PAYMENT_METHOD"
        return TemplateMatch(
            template = "CARD_PURCHASE",
            type = "EXPENSE",
            amount = amount,
            merchant = merchant.value,
            merchantSource = merchant.source,
            paymentMethod = paymentMethod,
            evidence = evidence,
            confidence = if (total != null || merchant.value != null) 95 else 85
        ).takeIf { paymentMethod != null && (total != null || merchant.value != null || hasDate(text)) }
    }

    private fun generalCardPurchase(text: String): TemplateMatch? {
        if (!hasBcpCardPurchaseHeader(text)) return null
        val amount = extractBcpCardPurchaseAmount(text) ?: return null
        if (amount.currency != MoneyCurrency.PEN || amount.context.hasPromotionalAmountContext()) return null
        val merchant = bcpMerchant(text)
        val paymentMethod = paymentMethodFromOperation(operationValue(text))
            ?: paymentMethodFromCardHeader(text)
        val evidence = mutableSetOf("GENERAL_RULE", "OPERATION_PHRASE", "AMOUNT_LABEL")
        if (merchant.value != null) evidence += "MERCHANT"
        if (hasDate(text)) evidence += "DATE"
        if (paymentMethod != null) evidence += "PAYMENT_METHOD"
        return TemplateMatch(
            template = "CARD_PURCHASE",
            type = "EXPENSE",
            amount = amount,
            merchant = merchant.value,
            merchantSource = merchant.source,
            paymentMethod = paymentMethod ?: "CARD",
            evidence = evidence,
            confidence = when {
                merchant.value != null && hasDate(text) && paymentMethod != null -> 90
                merchant.value != null && paymentMethod != null -> 82
                paymentMethod != null -> 74
                else -> 70
            },
            fallback = true
        )
    }

    private fun hasBcpCardPurchaseHeader(text: String): Boolean {
        return (text.contains("realizaste un consumo") || text.contains("consumo tarjeta")) &&
            (text.contains("tarjeta de debito") || text.contains("tarjeta de credito"))
    }

    private fun hasBcpStrongFinancialSignal(text: String): Boolean {
        val hasAmount = Regex("""(?:s/\.?|pen)\s*[0-9]""").containsMatchIn(text)
        val hasConsumptionSignal = GmailParserText.hasAny(
            text,
            "realizaste un consumo",
            "consumo",
            "tarjeta de debito",
            "tarjeta de credito",
            "total del consumo",
            "operacion realizada",
            "total abonado",
            "deposito"
        )
        return hasAmount && hasConsumptionSignal
    }

    private fun extractBcpCardPurchaseAmount(text: String): MoneyCandidate? {
        return extractBcpAmount(text, "total del consumo")
            ?: extractBcpAmount(text, "realizaste un consumo de")
            ?: extractBcpConsumptionAmount(text)
    }

    private fun extractBcpAmount(text: String, label: String): MoneyCandidate? {
        val labelEnd = text.indexOf(label).takeIf { it >= 0 }?.plus(label.length) ?: return null
        val value = text.substring(labelEnd, (labelEnd + 35).coerceAtMost(text.length))
            .trimStart(' ', ':', '-')
        if (!Regex("""^(?:s/\.?|pen)\s*[0-9]""").containsMatchIn(value)) return null
        return moneyExtractor.extract(value)
            .firstOrNull { it.currency == MoneyCurrency.PEN }
    }

    private fun extractBcpConsumptionAmount(text: String): MoneyCandidate? {
        val actionIndex = text.indexOf("consumo").takeIf { it >= 0 } ?: return null
        val context = text.substring(actionIndex, (actionIndex + 100).coerceAtMost(text.length))
        return moneyExtractor.extract(context).firstOrNull {
            it.currency == MoneyCurrency.PEN && !it.context.hasPromotionalAmountContext()
        }
    }

    private fun transfer(text: String, template: String, type: String, phrases: List<String>): TemplateMatch? {
        if (phrases.none { text.contains(it) }) return null
        val amount = candidateAfterAny(text, listOf("monto de la operacion", "monto enviado", "monto recibido", "importe", "monto"))
            ?: return null
        val evidence = mutableSetOf("OPERATION_PHRASE", "AMOUNT_LABEL")
        if (hasDate(text)) evidence += "DATE"
        if (hasOperationNumber(text)) evidence += "OPERATION_NUMBER"
        if (GmailParserText.hasAny(text, "cuenta", "destinatario", "remitente")) evidence += "COUNTERPARTY_OR_METHOD"
        return TemplateMatch(template, type, amount, null, null, "BANK_ACCOUNT", evidence, 88)
            .takeIf { evidence.any { it == "DATE" || it == "OPERATION_NUMBER" } }
    }

    /** Deposito en cuenta (por ejemplo, en un cajero BCP): es un ingreso. */
    private fun deposit(text: String): TemplateMatch? {
        if (!GmailParserText.hasAny(text, "te realizaron un deposito", "recibiste un deposito", "deposito en cuenta")) return null
        val amount = candidateAfterAny(text, listOf("total abonado", "te realizaron un deposito de", "monto")) ?: return null
        if (amount.currency != MoneyCurrency.PEN) return null
        val evidence = mutableSetOf("OPERATION_PHRASE", "AMOUNT_LABEL")
        if (hasDate(text)) evidence += "DATE"
        if (hasOperationNumber(text)) evidence += "OPERATION_NUMBER"
        if (operationValue(text)?.contains("deposito") == true) evidence += "OPERATION_TYPE"
        return TemplateMatch("DEPOSIT", "INCOME", amount, null, null, "BANK_ACCOUNT", evidence, 90)
            .takeIf { "DATE" in evidence || "OPERATION_NUMBER" in evidence }
    }

    private fun servicePayment(text: String): TemplateMatch? {
        if (!GmailParserText.hasAny(text, "pago de servicio", "servicio pagado")) return null
        val amount = candidateAfterAny(text, listOf("monto de la operacion", "importe", "monto")) ?: return null
        val merchant = bcpMerchant(text)
        val evidence = mutableSetOf("OPERATION_PHRASE", "AMOUNT_LABEL")
        if (merchant.value != null) evidence += "MERCHANT"
        if (hasDate(text)) evidence += "DATE"
        if (hasOperationNumber(text)) evidence += "OPERATION_NUMBER"
        return TemplateMatch("SERVICE_PAYMENT", "EXPENSE", amount, merchant.value, merchant.source, "BANK_ACCOUNT", evidence, 86)
            .takeIf { evidence.size >= MIN_EVIDENCE }
    }

    private fun cashWithdrawal(text: String): TemplateMatch? {
        if (!GmailParserText.hasAny(text, "retiro de efectivo", "retiro en cajero")) return null
        val amount = candidateAfterAny(text, listOf("monto de la operacion", "importe", "monto", "retiro de efectivo")) ?: return null
        val evidence = mutableSetOf("OPERATION_PHRASE", "AMOUNT_LABEL")
        if (hasDate(text)) evidence += "DATE"
        if (hasOperationNumber(text)) evidence += "OPERATION_NUMBER"
        if (text.contains("cajero")) evidence += "PAYMENT_METHOD"
        return TemplateMatch("CASH_WITHDRAWAL", "TRANSFER", amount, null, null, "EFECTIVO", evidence, 88)
            .takeIf { evidence.size >= MIN_EVIDENCE }
    }

    private fun creditCardPayment(text: String): TemplateMatch? {
        if (!GmailParserText.hasAny(text, "pago de tarjeta", "pago a tu tarjeta")) return null
        val amount = candidateAfterAny(text, listOf("monto de la operacion", "importe", "monto", "pago de tarjeta")) ?: return null
        val evidence = mutableSetOf("OPERATION_PHRASE", "AMOUNT_LABEL")
        if (hasDate(text)) evidence += "DATE"
        if (hasOperationNumber(text)) evidence += "OPERATION_NUMBER"
        if (text.contains("tarjeta")) evidence += "PAYMENT_METHOD"
        return TemplateMatch("CREDIT_CARD_PAYMENT", "TRANSFER", amount, null, null, "CREDIT_CARD", evidence, 88)
            .takeIf { evidence.size >= MIN_EVIDENCE }
    }

    private fun bcpMerchant(text: String): MerchantValue {
        val labeled = bcpCompany(text)
        if (labeled != null) return MerchantValue(labeled, "LABELED_FIELD")
        val phrase = Regex("""realizaste un consumo de\s+(?:s/\.?|pen)?\s*[0-9][0-9\s.,]*\s+.*?\ben\s+([a-z0-9 .*&_-]{3,45}?)(?=\s+(monto|total del consumo|datos de la operacion|fecha|operacion realizada)\b|$)""")
            .find(text)
            ?.groupValues
            ?.getOrNull(1)
            ?.trim(' ', '.', ',', ';')
            ?.takeUnless(GmailParserText::isInvalidMerchant)
            ?.uppercase()
        return MerchantValue(phrase, phrase?.let { "TRANSACTION_PHRASE" })
    }

    private fun bcpCompany(text: String): String? {
        return Regex("""\bempresa\s*:?\s+([a-z0-9 *&._-]{3,60}?)(?=\s+(?:numero de operacion|fecha(?: y hora)?|operacion realizada|monto|importe|nuestras comunicaciones|necesitas ayuda)\b|$)""")
            .find(text)
            ?.groupValues
            ?.getOrNull(1)
            ?.trim(' ', '.', ',', ';')
            ?.takeUnless(GmailParserText::isInvalidMerchant)
            ?.uppercase()
    }

    private fun paymentMethodFromOperation(operation: String?): String? = when {
        operation == null -> null
        operation.contains("debito") -> "DEBIT_CARD"
        operation.contains("credito") -> "CREDIT_CARD"
        operation.contains("cuenta") -> "BANK_ACCOUNT"
        else -> null
    }

    private fun paymentMethodFromCardHeader(text: String): String? = when {
        text.contains("tarjeta de debito bcp") -> "DEBIT_CARD"
        text.contains("tarjeta de credito bcp") -> "CREDIT_CARD"
        else -> null
    }
}

class YapeEmailParser : EmailTransactionParser {
    override val id: String = "yape_email"

    override fun canParse(message: NormalizedEmailMessage): Boolean {
        return SourceClassifier.detect(message) == SupportedSource.YAPE
    }

    override fun decision(message: NormalizedEmailMessage): ParserDecision {
        return evaluate(message).first
    }

    override fun parse(message: NormalizedEmailMessage): EmailParseResult? {
        val (decision, match) = evaluate(message)
        if (decision.classification != "TRANSACTIONAL" || match == null) return null
        return EmailParseResult(
            type = match.type,
            amountCents = match.amount.amountCents,
            currency = match.amount.currency.name,
            merchant = match.merchant,
            financialInstitution = "YAPE",
            transactionDate = parseTransactionDate(GmailParserText.actionableText(GmailParserText.fullText(message)))
                ?: message.receivedAt.takeIf { it > 0 },
            description = if (match.fallback) {
                "${match.template} - Detectado por regla general - ${message.subject ?: "Correo transaccional Yape"}"
            } else {
                "${match.template} - ${message.subject ?: "Correo transaccional Yape"}"
            },
            paymentMethod = "YAPE",
            confidence = match.confidence,
            matchedEvidence = match.template
        )
    }

    fun generalDiagnostics(message: NormalizedEmailMessage): GeneralFinancialParserDiagnostics {
        val text = GmailParserText.actionableText(GmailParserText.fullText(message))
        val decision = decision(message)
        val operation = GmailParserText.hasAny(
            text,
            "yapeaste",
            "enviaste",
            "pagaste",
            "recibiste",
            "cambio de moneda",
            "yape dolares"
        )
        return decision.toGeneralDiagnostics(
            operationDetected = operation,
            amountDetected = moneyExtractor.extract(text).any {
                it.currency in setOf(MoneyCurrency.PEN, MoneyCurrency.USD) &&
                    !it.context.hasPromotionalAmountContext()
            },
            detectedSubtype = decision.matchedTemplate
        )
    }

    private fun evaluate(message: NormalizedEmailMessage): Pair<ParserDecision, TemplateMatch?> {
        val fullText = GmailParserText.fullText(message)
        val body = GmailParserText.actionableText(fullText)
        val nonTransactional = GmailParserText.nonTransactionalClassification(fullText, body)
        val match = findMatch(body)
        if (nonTransactional == null && match != null) {
            return ParserDecision(
                source = "YAPE",
                matchedTemplate = match.template,
                classification = "TRANSACTIONAL",
                evidenceCount = match.evidence.size,
                rejectionReasons = emptyList(),
                selectedAmountContext = amountContext(match.template),
                selectedMerchantSource = match.merchantSource
            ) to match
        }
        val reasons = mutableListOf<String>()
        if (nonTransactional != null) reasons += nonTransactional
        if (match == null) reasons += "NO_SUPPORTED_TEMPLATE"
        return ParserDecision(
            source = "YAPE",
            matchedTemplate = match?.template,
            classification = nonTransactional ?: "NOT_ACTIONABLE",
            evidenceCount = match?.evidence?.size ?: 0,
            rejectionReasons = reasons.distinct(),
            selectedAmountContext = match?.let { amountContext(it.template) },
            selectedMerchantSource = match?.merchantSource
        ) to null
    }

    private fun findMatch(text: String): TemplateMatch? {
        return currencyExchange(text)
            ?: yapeSent(text)
            ?: yapeReceived(text)
            ?: generalCurrencyExchange(text)
            ?: generalYapeSent(text)
            ?: generalYapeReceived(text)
    }

    private fun yapeSent(text: String): TemplateMatch? {
        if (!GmailParserText.hasAny(text, "yapeaste", "enviaste", "pagaste")) return null
        val amount = candidateAfterAny(text, listOf("yapeaste", "enviaste", "pagaste", "monto enviado")) ?: return null
        if (amount.currency != MoneyCurrency.PEN || amount.context.hasPromotionalAmountContext()) return null
        val merchant = yapeCounterparty(text, listOf("yapeaste a", "enviaste a", "pagaste a", "destinatario:", "comercio:"))
        val evidence = mutableSetOf("OPERATION_PHRASE")
        if (amount.context.hasTransactionalAmountContext()) evidence += "AMOUNT_LABEL"
        if (merchant.value != null) evidence += "COUNTERPARTY"
        if (hasDate(text)) evidence += "DATE"
        if (hasOperationNumber(text)) evidence += "OPERATION_NUMBER"
        return TemplateMatch(
            "YAPE_SENT",
            "EXPENSE",
            amount,
            merchant.value,
            merchant.source,
            "YAPE",
            evidence,
            if (merchant.value != null) 92 else 82
        ).takeIf { merchant.value != null || hasDate(text) || hasOperationNumber(text) }
    }

    private fun generalYapeSent(text: String): TemplateMatch? {
        if (!GmailParserText.hasAny(text, "yapeaste", "enviaste", "pagaste")) return null
        val amount = candidateAfterAny(text, listOf("yapeaste", "enviaste", "pagaste")) ?: return null
        if (amount.currency != MoneyCurrency.PEN || amount.context.hasPromotionalAmountContext()) return null
        val merchant = yapeCounterparty(text, listOf("yapeaste a", "enviaste a", "pagaste a"))
        val evidence = mutableSetOf("GENERAL_RULE", "OPERATION_PHRASE", "AMOUNT_LABEL")
        if (merchant.value != null) evidence += "COUNTERPARTY"
        if (hasDate(text)) evidence += "DATE"
        return TemplateMatch(
            "YAPE_SENT",
            "EXPENSE",
            amount,
            merchant.value,
            merchant.source,
            "YAPE",
            evidence,
            if (merchant.value != null) 84 else 74,
            fallback = true
        )
    }

    private fun yapeReceived(text: String): TemplateMatch? {
        if (!text.contains("recibiste") || GmailParserText.hasAny(text, "cambio de moneda", "yape dolares")) return null
        val amount = candidateAfterAny(text, listOf("recibiste", "te yapearon", "monto recibido")) ?: return null
        if (amount.currency != MoneyCurrency.PEN || amount.context.hasPromotionalAmountContext()) return null
        val merchant = yapeCounterparty(text, listOf("recibiste de", "remitente:", "de:"))
        val evidence = mutableSetOf("OPERATION_PHRASE")
        if (amount.context.hasTransactionalAmountContext()) evidence += "AMOUNT_LABEL"
        if (merchant.value != null) evidence += "COUNTERPARTY"
        if (hasDate(text)) evidence += "DATE"
        if (hasOperationNumber(text)) evidence += "OPERATION_NUMBER"
        return TemplateMatch(
            "YAPE_RECEIVED",
            "INCOME",
            amount,
            merchant.value,
            merchant.source,
            "YAPE",
            evidence,
            if (merchant.value != null) 92 else 82
        ).takeIf { merchant.value != null || hasDate(text) || hasOperationNumber(text) }
    }

    private fun generalYapeReceived(text: String): TemplateMatch? {
        if (!text.contains("recibiste") || GmailParserText.hasAny(text, "cambio de moneda", "yape dolares")) return null
        val amount = candidateAfterAny(text, listOf("recibiste", "te yapearon")) ?: return null
        if (amount.currency != MoneyCurrency.PEN || amount.context.hasPromotionalAmountContext()) return null
        val merchant = yapeCounterparty(text, listOf("recibiste de", "de:"))
        val evidence = mutableSetOf("GENERAL_RULE", "OPERATION_PHRASE", "AMOUNT_LABEL")
        if (merchant.value != null) evidence += "COUNTERPARTY"
        if (hasDate(text)) evidence += "DATE"
        return TemplateMatch(
            "YAPE_RECEIVED",
            "INCOME",
            amount,
            merchant.value,
            merchant.source,
            "YAPE",
            evidence,
            if (merchant.value != null) 84 else 74,
            fallback = true
        )
    }

    private fun currencyExchange(text: String): TemplateMatch? {
        if (!GmailParserText.hasAny(text, "cambio de moneda", "yape dolares")) return null
        val amount = candidateImmediatelyAfter(text, "recibiste", MoneyCurrency.PEN)
            ?: candidateImmediatelyAfter(text, "monto recibido", MoneyCurrency.PEN)
            ?: return null
        val evidence = mutableSetOf("OPERATION_PHRASE", "AMOUNT_LABEL")
        if (text.contains("tipo de cambio")) evidence += "EXCHANGE_RATE"
        if (candidateImmediatelyAfter(text, "monto cambiado", MoneyCurrency.USD) != null) evidence += "SECONDARY_AMOUNT"
        if (hasDate(text)) evidence += "DATE"
        if (hasOperationNumber(text)) evidence += "OPERATION_NUMBER"
        return TemplateMatch("CURRENCY_EXCHANGE", "TRANSFER", amount, null, null, "YAPE", evidence, 88)
    }

    private fun generalCurrencyExchange(text: String): TemplateMatch? {
        if (!GmailParserText.hasAny(text, "cambio de moneda", "yape dolares")) return null
        val amount = candidateImmediatelyAfter(text, "recibiste", MoneyCurrency.PEN) ?: return null
        if (candidateImmediatelyAfter(text, "monto cambiado", MoneyCurrency.USD) == null) return null
        val evidence = mutableSetOf("GENERAL_RULE", "OPERATION_PHRASE", "AMOUNT_LABEL", "SECONDARY_AMOUNT")
        if (text.contains("tipo de cambio")) evidence += "EXCHANGE_RATE"
        return TemplateMatch("CURRENCY_EXCHANGE", "TRANSFER", amount, null, null, "YAPE", evidence, 78, fallback = true)
    }

    private fun yapeCounterparty(text: String, labels: List<String>): MerchantValue {
        labels.forEach { label ->
            val escaped = Regex.escape(label)
            val value = Regex("""$escaped\s+([a-z0-9 .&_-]{3,50}?)(?=\s+(fecha|operacion|numero|monto|por)\b|$)""")
                .find(text)
                ?.groupValues
                ?.getOrNull(1)
                ?.trim(' ', '.', ',', ';')
                ?.takeUnless(GmailParserText::isInvalidMerchant)
                ?.uppercase()
            if (value != null) return MerchantValue(value, "COUNTERPARTY_FIELD")
        }
        return MerchantValue(null, null)
    }
}

private fun candidateImmediatelyAfter(text: String, label: String, currency: MoneyCurrency): MoneyCandidate? {
    val labelEnd = text.indexOf(label).takeIf { it >= 0 }?.plus(label.length) ?: return null
    val window = text.substring(labelEnd, (labelEnd + 35).coerceAtMost(text.length))
        .trimStart(' ', ':', '-')
    return moneyExtractor.extract(window).firstOrNull { it.startIndex <= 1 && it.currency == currency }
}

private data class MerchantValue(val value: String?, val source: String?)

private object SourceClassifier {
    fun detect(message: NormalizedEmailMessage): SupportedSource? {
        val sender = GmailParserText.normalize(message.sender.orEmpty())
        val address = Regex("""[a-z0-9._%+-]+@([a-z0-9.-]+)""").find(sender)
        val domain = address?.groupValues?.getOrNull(1).orEmpty()
        return when {
            domain.contains("bcp") -> SupportedSource.BCP
            domain.contains("yape") -> SupportedSource.YAPE
            else -> null
        }
    }
}

private object GmailParserText {
    fun fullText(message: NormalizedEmailMessage): String {
        val raw = "${message.sender.orEmpty()}\n${message.subject.orEmpty()}\n${message.normalizedText}"
        return normalize(raw)
    }

    fun normalize(value: String): String {
        val noMarks = Normalizer.normalize(value, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
        return MoneyCandidateExtractor.normalizeSpaces(noMarks)
            .lowercase()
            .replace(Regex("[\\t\\r\\n]+"), " ")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
    }

    fun actionableText(rawText: String): String {
        // "Por tu seguridad, te enviamos los datos de tu operacion" introduce los datos; no es el pie del correo.
        val text = rawText.replace(Regex("""por tu seguridad,?\s+te enviamos los datos"""), "te enviamos los datos")
        val footerIndex = footerTerms.map { text.indexOf(it) }.filter { it >= 0 }.minOrNull()
        return if (footerIndex == null) text else text.substring(0, footerIndex).trim()
    }

    fun hasAny(text: String, vararg terms: String): Boolean = terms.any { text.contains(it) }

    fun nonTransactionalClassification(fullText: String, actionableText: String): String? {
        val text = if (actionableText.isBlank()) fullText else actionableText
        val hasTransactionalStructure = transactionalStructureTerms.any { text.contains(it) }
        return when {
            securityTerms.any { text.contains(it) } -> "SECURITY"
            promotionalTerms.any { text.contains(it) } -> "PROMOTIONAL"
            !hasTransactionalStructure && securityTerms.any { fullText.contains(it) } -> "SECURITY"
            !hasTransactionalStructure && promotionalTerms.any { fullText.contains(it) } -> "PROMOTIONAL"
            supportTerms.any { text.contains(it) } -> "SUPPORT"
            informationalTerms.any { text.contains(it) } -> "INFORMATIONAL"
            else -> null
        }
    }

    fun isInvalidMerchant(candidate: String): Boolean {
        val value = normalize(candidate)
        return value.isBlank() ||
            value.contains("nuestras comunicaciones") ||
            value.contains("nunca incluiremos") ||
            value.contains("yape tienda") ||
            value.contains("paga despues") ||
            value.contains("compra ahora") ||
            value.contains("contact") ||
            value.contains("ayuda") ||
            value.contains("soporte") ||
            value.contains("privacidad") ||
            value.contains("whatsapp") ||
            Regex("""\b(www\.|[a-z0-9.-]+\.(com|pe|org|net))\b""").containsMatchIn(value) ||
            Regex("""[a-z0-9._%+-]+@[a-z0-9.-]+""").containsMatchIn(value) ||
            Regex("""\b\d{6,}\b""").containsMatchIn(value)
    }

    private val footerTerms = listOf(
        "necesitas ayuda",
        "contactanos",
        "centro de ayuda",
        "servicio al cliente",
        "nuestras comunicaciones",
        "nunca te pediremos",
        "por tu seguridad",
        "terminos y condiciones",
        "politica de privacidad",
        "saludos",
        "equipo",
        "siguenos",
        "whatsapp oficial",
        "chat en vivo",
        "cancelar suscripcion"
    )
}

private val moneyExtractor = MoneyCandidateExtractor()

private fun candidateAfter(text: String, label: String): MoneyCandidate? {
    val index = text.indexOf(label)
    if (index < 0) return null
    val end = (index + label.length + 90).coerceAtMost(text.length)
    return moneyExtractor.extract(text.substring(index, end))
        .filter { it.currency == MoneyCurrency.PEN || it.currency == MoneyCurrency.USD }
        .filterNot { it.context.hasPromotionalAmountContext() }
        .firstOrNull()
}

private fun candidateAfterAny(text: String, labels: List<String>): MoneyCandidate? {
    return labels.firstNotNullOfOrNull { candidateAfter(text, it) }
}

private fun hasDate(text: String): Boolean {
    return Regex("""\bfecha(?: y hora)?\b""").containsMatchIn(text) ||
        Regex("""\b\d{1,2}\s+(?:de\s+)?[a-z]{3,12}\.?\s+(?:de\s+)?\d{4}\b""").containsMatchIn(text)
}

private fun hasOperationNumber(text: String): Boolean {
    return Regex("""\b(numero|nro\.?|codigo)\s+de\s+operacion\b""").containsMatchIn(text) ||
        Regex("""\boperacion\s*(?:nro\.?|numero|#|:)\b""").containsMatchIn(text)
}

private fun operationValue(text: String): String? {
    return Regex("""operacion realizada\s*:?\s+([a-z0-9 .&_-]{3,60}?)(?=\s+(fecha(?: y hora)?|empresa|numero|monto)\b|$)""")
        .find(text)
        ?.groupValues
        ?.getOrNull(1)
}

private fun parseTransactionDate(text: String): Long? {
    parseLongSpanishDateTime(text)?.let { return it }
    parseNumericDateTime(text)?.let { return it }
    return null
}

private fun parseLongSpanishDateTime(text: String): Long? {
    val match = Regex(
        """fecha(?:\s+(?:y\s+hora|de\s+operacion|operacion))?\s*:?\s*([0-9]{1,2})(?:\s+de)?\s+([a-z]{3,12})\.?(?:\s+(?:de|del))?\s+([0-9]{4})(?:\s*-\s*|\s+)([0-9]{1,2}):([0-9]{2})\s*(am|pm)?"""
    ).find(text) ?: return null
    val day = match.groupValues[1].toIntOrNull() ?: return null
    val month = spanishMonthNumber(match.groupValues[2]) ?: return null
    val year = match.groupValues[3].toIntOrNull() ?: return null
    val hour = match.groupValues[4].toIntOrNull() ?: return null
    val minute = match.groupValues[5].toIntOrNull() ?: return null
    return toEpochMillis(year, month, day, hour, minute, match.groupValues.getOrNull(6).orEmpty())
}

private fun parseNumericDateTime(text: String): Long? {
    val match = Regex(
        """fecha(?:\s+(?:y\s+hora|de\s+operacion|operacion))?\s*:?\s*([0-9]{1,2})/([0-9]{1,2})/([0-9]{4})(?:\s+([0-9]{1,2}):([0-9]{2})\s*(am|pm)?)?"""
    ).find(text) ?: return null
    val day = match.groupValues[1].toIntOrNull() ?: return null
    val month = match.groupValues[2].toIntOrNull() ?: return null
    val year = match.groupValues[3].toIntOrNull() ?: return null
    val inlineHour = match.groupValues.getOrNull(4).orEmpty().toIntOrNull()
    val inlineMinute = match.groupValues.getOrNull(5).orEmpty().toIntOrNull()
    val hourMatch = Regex("""\bhora\s*:?\s*([0-9]{1,2}):([0-9]{2})\s*(am|pm)?""").find(text)
    val hour = inlineHour ?: hourMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
    val minute = inlineMinute ?: hourMatch?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 0
    val meridiem = match.groupValues.getOrNull(6).orEmpty()
        .ifBlank { hourMatch?.groupValues?.getOrNull(3).orEmpty() }
    return toEpochMillis(year, month, day, hour, minute, meridiem)
}

private fun spanishMonthNumber(month: String): Int? = when (month.trim('.')) {
    "enero" -> 1
    "febrero" -> 2
    "marzo" -> 3
    "abril" -> 4
    "mayo" -> 5
    "junio" -> 6
    "julio" -> 7
    "agosto" -> 8
    "septiembre", "setiembre" -> 9
    "octubre" -> 10
    "noviembre" -> 11
    "diciembre" -> 12
    else -> null
}

private fun toEpochMillis(year: Int, month: Int, day: Int, hour: Int, minute: Int, meridiem: String): Long? {
    val normalizedHour = when (meridiem) {
        "pm" -> if (hour == 12) 12 else hour + 12
        "am" -> if (hour == 12) 0 else hour
        else -> hour
    }
    return runCatching {
        LocalDateTime.of(year, month, day, normalizedHour, minute)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
    }.getOrNull()
}

private fun String.hasPromotionalAmountContext(): Boolean {
    return listOf(
        "hasta",
        "desde",
        "limite",
        "linea",
        "disponible",
        "promocion",
        "cuota",
        "beneficio",
        "ejemplo",
        "descuento",
        "tipo de cambio"
    ).any { contains(it) }
}

private fun String.hasTransactionalAmountContext(): Boolean {
    return listOf(
        "yapeaste",
        "enviaste",
        "pagaste",
        "recibiste",
        "monto",
        "importe",
        "total",
        "operacion"
    ).any { contains(it) } && !hasPromotionalAmountContext()
}

private fun amountContext(template: String): String = when (template) {
    "CARD_PURCHASE" -> "TOTAL_DEL_CONSUMO"
    "CURRENCY_EXCHANGE" -> "MONTO_RECIBIDO"
    "YAPE_SENT" -> "MONTO_ENVIADO"
    "YAPE_RECEIVED" -> "MONTO_RECIBIDO"
    else -> "MONTO_OPERACION"
}

private fun ParserDecision.toGeneralDiagnostics(
    operationDetected: Boolean,
    amountDetected: Boolean,
    detectedSubtype: String?
) = GeneralFinancialParserDiagnostics(
    sourceDetected = source in setOf("BCP", "YAPE"),
    operationDetected = operationDetected,
    amountDetected = amountDetected,
    amountContext = selectedAmountContext,
    rejectedAsPromotional = classification == "PROMOTIONAL",
    rejectedAsSecurity = classification == "SECURITY",
    rejectedAsSupport = classification == "SUPPORT",
    rejectedBecauseNoAmount = operationDetected && !amountDetected,
    rejectedBecauseNoOperation = !operationDetected,
    matchedGeneralRule = classification == "TRANSACTIONAL",
    detectedSubtype = detectedSubtype
)

private const val MIN_EVIDENCE = 4

private val promotionalTerms = listOf(
    "paga despues",
    "compra ahora",
    "promocion",
    "oferta",
    "descuento",
    "bono",
    "beneficio",
    "aprovecha",
    "desde s/",
    "hasta s/",
    "linea disponible",
    "cuotas",
    "campana",
    "participa",
    "gana",
    "valido hasta",
    "aplican restricciones",
    "terminos y condiciones"
)

private val securityTerms = listOf(
    "nuestras comunicaciones nunca",
    "nunca te pediremos",
    "por tu seguridad",
    "codigo de seguridad",
    "otp",
    "recomendaciones",
    "evita fraudes",
    "reconoce nuestros mensajes",
    "canales oficiales"
)

private val supportTerms = listOf(
    "soporte",
    "centro de ayuda",
    "necesitas ayuda",
    "contactanos",
    "servicio al cliente"
)

private val informationalTerms = listOf(
    "operacion completada correctamente",
    "informacion importante",
    "aviso importante"
)

private val transactionalStructureTerms = listOf(
    "total del consumo",
    "operacion realizada",
    "monto enviado",
    "monto recibido",
    "monto de la operacion",
    "numero de operacion",
    "fecha y hora"
)
