package pe.finanzaspe.app.domain.usecase

import pe.finanzaspe.app.domain.model.Category
import pe.finanzaspe.app.domain.model.Movement
import pe.finanzaspe.app.util.DateUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class FinancialCalculationsTest {
    private val categories = listOf(
        Category(id = 1, name = "Comida", type = "EXPENSE"),
        Category(id = 2, name = "Sueldo", type = "INCOME")
    )

    @Test
    fun calculateMonthlySummary_sumsIncomeExpensesAndBalance() {
        val summary = calculateMonthlySummary(
            movements = listOf(
                movement(type = "INCOME", amountCents = 300000, categoryId = 2),
                movement(type = "EXPENSE", amountCents = 10000, categoryId = 1),
                movement(type = "EXPENSE", amountCents = 5000, categoryId = 1),
                movement(type = "INCOME", amountCents = 999999, categoryId = 2, confirmed = false)
            ),
            categories = categories
        )

        assertEquals(300000, summary.incomeCents)
        assertEquals(15000, summary.expensesCents)
        assertEquals(285000, summary.balanceCents)
        assertEquals("Comida", summary.topCategoryName)
        assertEquals(15000, summary.topCategoryAmountCents)
    }

    @Test
    fun calculateCategoryExpenseSummary_groupsOnlyExpenses() {
        val summary = calculateCategoryExpenseSummary(
            movements = listOf(
                movement(type = "EXPENSE", amountCents = 1000, categoryId = 1),
                movement(type = "EXPENSE", amountCents = 2500, categoryId = 1),
                movement(type = "INCOME", amountCents = 7000, categoryId = 2)
            ),
            categories = categories
        )

        assertEquals(1, summary.size)
        assertEquals(1, summary[0].categoryId)
        assertEquals(3500, summary[0].amountCents)
    }

    @Test
    fun validateMovement_rejectsInvalidData() {
        assertThrows(IllegalArgumentException::class.java) { validateMovement(movement(amountCents = 0)) }
        assertThrows(IllegalArgumentException::class.java) { validateMovement(movement(type = "TRANSFER")) }
        assertThrows(IllegalArgumentException::class.java) { validateMovement(movement(categoryId = 0)) }
        assertThrows(IllegalArgumentException::class.java) { validateMovement(movement(accountId = 0)) }
        assertThrows(IllegalArgumentException::class.java) { validateMovement(movement(origin = "IMPORT")) }
        assertThrows(IllegalArgumentException::class.java) { validateMovement(movement(confirmed = false)) }
    }

    @Test
    fun monthRange_usesFirstAndLastInstantOfMonthInLocalZone() {
        val range = DateUtils.monthRange(2026, 2)
        val zone = ZoneId.systemDefault()

        assertEquals(LocalDate.of(2026, 2, 1), Instant.ofEpochMilli(range.first).atZone(zone).toLocalDate())
        assertEquals(LocalDate.of(2026, 2, 28), Instant.ofEpochMilli(range.second).atZone(zone).toLocalDate())
    }

    private fun movement(
        type: String = "EXPENSE",
        amountCents: Long = 1000,
        categoryId: Long = 1,
        accountId: Long = 1,
        origin: String = "MANUAL",
        confirmed: Boolean = true
    ) = Movement(
        type = type,
        amountCents = amountCents,
        description = "",
        categoryId = categoryId,
        accountId = accountId,
        paymentMethod = "Manual",
        origin = origin,
        confirmed = confirmed,
        movementDate = 1,
        createdAt = 1
    )
}
