package pe.finanzaspe.app.domain.review

import pe.finanzaspe.app.domain.model.Category
import pe.finanzaspe.app.domain.model.CategoryExpenseSummary
import pe.finanzaspe.app.domain.model.Movement
import pe.finanzaspe.app.domain.usecase.calculateCategoryExpenseSummary
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

enum class PeriodMode { WEEK, MONTH }

data class BalanceAnchor(val amountCents: Long, val anchoredAt: Long)

data class SummaryBar(val label: String, val expenseCents: Long)

data class PeriodSummary(
    val start: LocalDate,
    val end: LocalDate,
    val incomeCents: Long,
    val expenseCents: Long,
    val previousExpenseCents: Long,
    val bars: List<SummaryBar>,
    val categories: List<CategoryExpenseSummary>
)

fun Movement.localDate(zone: ZoneId = ZoneId.systemDefault()): LocalDate =
    Instant.ofEpochMilli(movementDate).atZone(zone).toLocalDate()

fun summarizePeriod(
    mode: PeriodMode,
    offset: Int,
    movements: List<Movement>,
    categories: List<Category>,
    today: LocalDate = LocalDate.now(),
    zone: ZoneId = ZoneId.systemDefault()
): PeriodSummary {
    fun startOf(delta: Long): LocalDate = when (mode) {
        PeriodMode.WEEK -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).plusWeeks(delta)
        PeriodMode.MONTH -> today.withDayOfMonth(1).plusMonths(delta)
    }
    val start = startOf(offset.toLong())
    val end = startOf(offset + 1L).minusDays(1)
    val previousStart = startOf(offset - 1L)
    // En el periodo actual se comparan los mismos dias del periodo anterior.
    val previousEnd = if (today in start..end) {
        minOf(previousStart.plusDays(ChronoUnit.DAYS.between(start, today)), start.minusDays(1))
    } else {
        start.minusDays(1)
    }
    val confirmed = movements.filter { it.confirmed }
    val inside = confirmed.filter { it.localDate(zone) in start..end }
    val expenses = inside.filter { it.type == "EXPENSE" }
    fun spent(from: LocalDate, to: LocalDate) =
        expenses.filter { it.localDate(zone) in from..to }.sumOf { it.amountCents }
    val bars = when (mode) {
        PeriodMode.WEEK -> listOf("L", "M", "X", "J", "V", "S", "D").mapIndexed { index, label ->
            val day = start.plusDays(index.toLong())
            SummaryBar(label, spent(day, day))
        }
        PeriodMode.MONTH -> buildList {
            var from = start
            while (from <= end) {
                val to = minOf(from.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)), end)
                add(SummaryBar("${from.dayOfMonth}-${to.dayOfMonth}", spent(from, to)))
                from = to.plusDays(1)
            }
        }
    }
    return PeriodSummary(
        start = start,
        end = end,
        incomeCents = inside.filter { it.type == "INCOME" }.sumOf { it.amountCents },
        expenseCents = expenses.sumOf { it.amountCents },
        previousExpenseCents = confirmed
            .filter { it.type == "EXPENSE" && it.localDate(zone) in previousStart..previousEnd }
            .sumOf { it.amountCents },
        bars = bars,
        categories = calculateCategoryExpenseSummary(inside, categories)
    )
}

/** Saldo escrito por el usuario mas lo ocurrido despues de ese momento. */
fun estimatedBalance(
    anchor: BalanceAnchor,
    movements: List<Movement>,
    zone: ZoneId = ZoneId.systemDefault()
): Long {
    val anchorDay = Instant.ofEpochMilli(anchor.anchoredAt).atZone(zone).toLocalDate()
    val later = movements.filter { it.confirmed }.filter { movement ->
        val at = Instant.ofEpochMilli(movement.movementDate).atZone(zone)
        // Los registros manuales solo tienen fecha: el mismo dia decide la hora de registro.
        if (at.toLocalTime() == LocalTime.MIDNIGHT && at.toLocalDate() == anchorDay) {
            movement.createdAt > anchor.anchoredAt
        } else {
            movement.movementDate > anchor.anchoredAt
        }
    }
    return anchor.amountCents + later.sumOf { if (it.type == "INCOME") it.amountCents else -it.amountCents }
}
