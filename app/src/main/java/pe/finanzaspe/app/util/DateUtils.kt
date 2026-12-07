package pe.finanzaspe.app.util

import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
import kotlin.math.absoluteValue

object DateUtils {
    private val zone: ZoneId = ZoneId.systemDefault()
    private val formatter: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")

    fun currentMonthRange(): Pair<Long, Long> {
        val today = LocalDate.now(zone)
        val start = today.withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = today.plusMonths(1).withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
        return start to end
    }

    fun todayMillis(): Long = LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()

    fun formatDate(epochMillis: Long): String {
        return Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate().format(formatter)
    }

    fun parseDate(value: String): Long {
        return try {
            LocalDate.parse(value.trim(), formatter).atStartOfDay(zone).toInstant().toEpochMilli()
        } catch (_: DateTimeParseException) {
            throw IllegalArgumentException("Ingresa una fecha valida con formato dd/MM/yyyy")
        }
    }

    fun monthRange(year: Int, month: Int): Pair<Long, Long> {
        require(month in 1..12) { "Mes invalido" }
        val startDate = LocalDate.of(year, month, 1)
        val start = startDate.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = startDate.plusMonths(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
        return start to end
    }
}

object MoneyFormatter {
    private val formatter = NumberFormat.getCurrencyInstance(Locale.Builder().setLanguage("es").setRegion("PE").build()).apply {
        currency = java.util.Currency.getInstance("PEN")
        minimumFractionDigits = 2
        maximumFractionDigits = 2
    }

    fun parseSolesToCents(input: String): Long {
        val normalized = input.trim()
            .replace("S/", "", ignoreCase = true)
            .replace("PEN", "", ignoreCase = true)
            .replace(" ", "")
            .replace(",", "")
        require(normalized.isNotBlank()) { "Ingresa un monto valido" }
        require(!normalized.contains("-")) { "El monto debe ser mayor a 0" }
        val parts = normalized.split(".")
        require(parts.size <= 2 && parts[0].all { it.isDigit() }) { "Ingresa un monto valido" }
        val soles = parts[0].ifBlank { "0" }.toLongOrNull() ?: throw IllegalArgumentException("Ingresa un monto valido")
        val centsPart = parts.getOrNull(1).orEmpty()
        require(centsPart.length <= 2 && centsPart.all { it.isDigit() }) { "Usa maximo 2 decimales" }
        val cents = centsPart.padEnd(2, '0').ifBlank { "00" }.toLong()
        val total = Math.addExact(Math.multiplyExact(soles, 100), cents)
        require(total > 0) { "El monto debe ser mayor a 0" }
        return total
    }

    fun centsToSoles(cents: Long): String {
        val sign = if (cents < 0) "-" else ""
        val absolute = cents.absoluteValue
        return "$sign${absolute / 100}.${(absolute % 100).toString().padStart(2, '0')}"
    }

    fun pen(cents: Long): String = formatter.format(cents / 100.0)
}
