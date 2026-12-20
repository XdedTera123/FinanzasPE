package pe.finanzaspe.app.domain.review

import pe.finanzaspe.app.domain.gmail.GmailTransactionSuggestion
import pe.finanzaspe.app.domain.model.Movement
import java.text.Normalizer
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.abs

/** Operacion comparable: un aviso por revisar o un movimiento ya guardado. */
data class Operation(
    val key: String,
    val title: String,
    val source: String,
    val manual: Boolean,
    val type: String,
    val amountCents: Long,
    val currency: String,
    val merchant: String,
    val date: Long
)

data class DuplicatePair(val suggestionId: Long, val first: Operation, val other: Operation) {
    val key: String get() = pairKey(first.key, other.key)
}

fun pairKey(a: String, b: String): String = listOf(a, b).sorted().joinToString("|")

val PENDING_STATUSES = setOf("PENDING", "NEEDS_REVIEW", "POSSIBLE_DUPLICATE")

fun GmailTransactionSuggestion.isReviewable(): Boolean =
    status in PENDING_STATUSES && (detectedType == "INCOME" || detectedType == "EXPENSE") &&
        currency == "PEN" && (amountCents ?: 0) > 0 && (transactionDate ?: 0) > 0

fun GmailTransactionSuggestion.title(): String = merchant?.takeIf { it.isNotBlank() }
    ?: when (description.orEmpty().substringBefore(" - ")) {
        "CARD_PURCHASE" -> "Consumo con tarjeta"
        "TRANSFER_RECEIVED" -> "Transferencia recibida"
        "DEPOSIT" -> "Depósito en cuenta"
        "SERVICE_PAYMENT" -> "Pago de servicio"
        "YAPE_RECEIVED" -> "Yape recibido"
        else -> if (detectedType == "INCOME") "Ingreso" else "Gasto"
    }

fun normalizeMerchant(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
    .replace(Regex("\\p{Mn}+"), "")
    .lowercase()
    .replace(Regex("[^a-z0-9]+"), " ")
    .trim()

object DuplicateDetector {
    private const val MINUTE = 60_000L

    private fun GmailTransactionSuggestion.toOperation() = Operation(
        key = "s:$id",
        title = title(),
        source = financialInstitution.orEmpty(),
        manual = false,
        type = detectedType,
        amountCents = amountCents ?: 0,
        currency = currency.orEmpty(),
        merchant = normalizeMerchant(merchant.orEmpty()),
        date = transactionDate ?: 0
    )

    fun find(
        suggestions: List<GmailTransactionSuggestion>,
        movements: List<Movement>,
        distinctPairs: Set<String>,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<DuplicatePair> {
        val pending = suggestions.filter { it.isReviewable() }.sortedByDescending { it.id }
        val origins = suggestions.filter { it.generatedMovementId != null }.associateBy { it.generatedMovementId }
        val saved = movements.map { movement ->
            val from = origins[movement.id]
            Operation(
                key = from?.let { "s:${it.id}" } ?: "m:${movement.id}",
                title = movement.description.ifBlank { if (movement.type == "INCOME") "Ingreso" else "Gasto" },
                source = from?.financialInstitution ?: if (movement.origin == "MANUAL") "Manual" else movement.origin,
                manual = movement.origin == "MANUAL",
                type = movement.type,
                amountCents = movement.amountCents,
                currency = movement.currency,
                merchant = normalizeMerchant(from?.merchant ?: movement.description),
                date = movement.movementDate
            )
        }
        // Agrupar por tipo, moneda y monto evita comparar todo contra todo.
        fun bucket(op: Operation) = "${op.type}|${op.currency}|${op.amountCents}"
        val pendingOps = pending.map { it.toOperation() }
        val savedByBucket = saved.groupBy(::bucket)
        val pendingByBucket = pendingOps.withIndex().groupBy({ bucket(it.value) }, { it })
        val result = mutableListOf<DuplicatePair>()
        pendingOps.forEachIndexed { index, own ->
            val key = bucket(own)
            val others = savedByBucket[key].orEmpty() +
                pendingByBucket[key].orEmpty().filter { it.index > index }.map { it.value }
            others.filter { isPossible(own, it, zone) && pairKey(own.key, it.key) !in distinctPairs }
                .forEach { result += DuplicatePair(pending[index].id, own, it) }
        }
        return result
    }

    fun isPossible(a: Operation, b: Operation, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        if (a.key == b.key || a.type != b.type || a.currency != b.currency || a.amountCents != b.amountCents) return false
        // Cada correo o aviso de una misma fuente es una operacion propia;
        // el mismo correo o numero de operacion se filtra al guardarlo.
        if (!a.manual && !b.manual && a.source == b.source) return false
        val first = Instant.ofEpochMilli(a.date).atZone(zone)
        val second = Instant.ofEpochMilli(b.date).atZone(zone)
        val dateOnly = first.toLocalTime() == LocalTime.MIDNIGHT || second.toLocalTime() == LocalTime.MIDNIGHT
        if (a.manual || b.manual || dateOnly) return first.toLocalDate() == second.toLocalDate()
        return abs(a.date - b.date) <= 10 * MINUTE
    }

    private val operationRegex =
        Regex("""(?i)(?:n[uú]mero|nro\.?|n[°º])\s*(?:de)?\s*operaci[oó]n\s*:?\s*([0-9]{4,})""")

    fun operationNumber(text: String): String? = operationRegex.find(text)?.groupValues?.get(1)
}
