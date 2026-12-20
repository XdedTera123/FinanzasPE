package pe.finanzaspe.app.domain.gmail

enum class MoneyCurrency {
    PEN, USD, UNKNOWN
}

data class MoneyCandidate(
    val amountCents: Long,
    val currency: MoneyCurrency,
    val originalMatch: String,
    val startIndex: Int,
    val endIndex: Int,
    val context: String,
    val score: Int
)

class MoneyCandidateExtractor {
    fun extract(text: String): List<MoneyCandidate> {
        val normalized = normalizeSpaces(text)
        return moneyPattern.findAll(normalized)
            .mapNotNull { match -> toCandidate(normalized, match) }
            .filter { it.amountCents > 0 }
            .distinctBy { "${it.amountCents}:${it.currency}:${it.startIndex}" }
            .toList()
    }

    fun selectPrimary(candidates: List<MoneyCandidate>): MoneyCandidate? {
        if (candidates.isEmpty()) return null
        val eligible = candidates.filter { isEligible(it) }
        if (eligible.isEmpty()) return null
        val sorted = eligible.sortedByDescending { it.score }
        val first = sorted.first()
        val second = sorted.getOrNull(1)
        return if (second != null && first.score - second.score <= AMBIGUOUS_DELTA && first.amountCents != second.amountCents) {
            null
        } else {
            first
        }
    }

    fun hasEligibleCandidate(candidates: List<MoneyCandidate>): Boolean = candidates.any { isEligible(it) }

    private fun isEligible(candidate: MoneyCandidate): Boolean = candidate.score > MIN_PRIMARY_SCORE

    private fun toCandidate(text: String, match: MatchResult): MoneyCandidate? {
        val value = match.value.trim()
        val groups = match.groupValues
        val currency = when {
            groups[1].isNotBlank() -> currencyFromToken(groups[1])
            groups[4].isNotBlank() -> currencyFromToken(groups[4])
            groups[5].isNotBlank() -> currencyFromToken(groups[5])
            else -> MoneyCurrency.UNKNOWN
        }
        val amountText = groups[2].ifBlank { groups[3].ifBlank { groups[6] } }
        val cents = parseAmountToCents(amountText) ?: return null
        val start = match.range.first
        val end = match.range.last + 1
        val contextStart = (start - CONTEXT_RADIUS).coerceAtLeast(0)
        val contextEnd = (end + CONTEXT_RADIUS).coerceAtMost(text.length)
        val context = text.substring(contextStart, contextEnd)
        return MoneyCandidate(
            amountCents = cents,
            currency = currency,
            originalMatch = value,
            startIndex = start,
            endIndex = end,
            context = context,
            score = score(context)
        )
    }

    private fun parseAmountToCents(raw: String): Long? {
        val compact = raw.replace(Regex("[\\s\\u00A0\\u202F]"), "")
        if (compact.isBlank() || !compact.any { it.isDigit() }) return null
        val decimalSeparator = decimalSeparator(compact)
        val integerPart: String
        val decimalPart: String
        if (decimalSeparator == null) {
            integerPart = compact.replace(Regex("[.,]"), "")
            decimalPart = "00"
        } else {
            val index = compact.lastIndexOf(decimalSeparator)
            integerPart = compact.substring(0, index).replace(Regex("[.,]"), "")
            decimalPart = compact.substring(index + 1).padEnd(2, '0').take(2)
        }
        if (integerPart.isBlank() || !integerPart.all { it.isDigit() } || !decimalPart.all { it.isDigit() }) return null
        return Math.addExact(Math.multiplyExact(integerPart.toLong(), 100), decimalPart.toLong())
    }

    private fun decimalSeparator(compact: String): Char? {
        val lastDot = compact.lastIndexOf('.')
        val lastComma = compact.lastIndexOf(',')
        val separator = when {
            lastDot >= 0 && lastComma >= 0 -> if (lastDot > lastComma) '.' else ','
            lastDot >= 0 -> '.'
            lastComma >= 0 -> ','
            else -> return null
        }
        val decimals = compact.length - compact.lastIndexOf(separator) - 1
        return if (decimals in 1..2) separator else null
    }

    private fun currencyFromToken(token: String): MoneyCurrency {
        val clean = token.lowercase().replace(".", "")
        return when {
            clean.startsWith("s/") || clean == "pen" || clean == "soles" -> MoneyCurrency.PEN
            clean == "usd" || clean == "us$" || clean == "$" || clean == "dolares" -> MoneyCurrency.USD
            else -> MoneyCurrency.UNKNOWN
        }
    }

    private fun score(context: String): Int {
        val lowered = context.lowercase()
        var score = 0
        positiveTerms.forEach { if (lowered.contains(it)) score += 10 }
        strongPositiveTerms.forEach { if (lowered.contains(it)) score += 16 }
        negativeTerms.forEach { if (lowered.contains(it)) score -= 18 }
        strongNegativeTerms.forEach { if (lowered.contains(it)) score -= 40 }
        return score
    }

    companion object {
        private const val CONTEXT_RADIUS = 35
        private const val AMBIGUOUS_DELTA = 8
        private const val MIN_PRIMARY_SCORE = 0
        private val moneyPattern = Regex(
            """(?i)(?:^|[^\p{L}\p{N}])((?:s/\.?)|pen|us\$|usd|\$)\s*([0-9][0-9\s\u00A0\u202F.,]*[0-9]|[0-9])|([0-9][0-9\s\u00A0\u202F.,]*[0-9]|[0-9])\s*(soles|dolares|usd)\b|(\$)\s*([0-9][0-9\s\u00A0\u202F.,]*[0-9]|[0-9])"""
        )
        private val positiveTerms = listOf(
            "compra", "consumo", "pagaste", "pago realizado", "operacion por",
            "transferiste", "recibiste", "abono", "importe", "total", "retiro", "reembolso",
            "pago", "operacion", "cargo", "yape", "plin", "tarjeta", "enviada", "enviado",
            "recibida", "recibido", "enviaste", "transferencia"
        )
        private val strongPositiveTerms = listOf("monto de la operacion", "cambiaste", "cambio de moneda")
        private val negativeTerms = listOf(
            "limite", "monto maximo", "promocion", "desde", "ahorra", "descuento",
            "cuota disponible", "publicidad", "ejemplo", "terminos y condiciones"
        )
        private val strongNegativeTerms = listOf("saldo disponible", "linea de credito")

        fun normalizeSpaces(value: String): String {
            return value
                .replace('\u00A0', ' ')
                .replace('\u202F', ' ')
                .replace(Regex("[\\t\\x0B\\f\\r]+"), " ")
                .replace(Regex(" {2,}"), " ")
                .trim()
        }
    }
}
