package pe.finanzaspe.app.domain.usecase

import pe.finanzaspe.app.domain.model.Account
import pe.finanzaspe.app.domain.model.Category
import pe.finanzaspe.app.domain.model.Movement
import pe.finanzaspe.app.domain.model.MovementFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AccountBalanceAndFilterTest {
    private val cash = Account(id = 1, name = "Efectivo", type = "CASH", initialBalanceCents = 1000)
    private val bank = Account(id = 2, name = "Banco", type = "BANK", initialBalanceCents = 0)
    private val food = Category(id = 1, name = "Comida", type = "EXPENSE")
    private val salary = Category(id = 2, name = "Sueldo", type = "INCOME")

    @Test
    fun balance_withoutMovements_isInitialBalance() {
        val balance = calculateAccountBalances(listOf(cash), emptyList()).first()
        assertEquals(1000L, balance.currentBalanceCents)
    }

    @Test
    fun income_incrementsBalance() {
        val balance = calculateAccountBalances(listOf(cash), listOf(movement(type = "INCOME", amountCents = 2500))).first()
        assertEquals(3500L, balance.currentBalanceCents)
    }

    @Test
    fun expense_reducesBalance() {
        val balance = calculateAccountBalances(listOf(cash), listOf(movement(type = "EXPENSE", amountCents = 700))).first()
        assertEquals(300L, balance.currentBalanceCents)
    }

    @Test
    fun multipleIncomeAndExpenses_areCombined() {
        val balance = calculateAccountBalances(
            listOf(cash),
            listOf(
                movement(type = "INCOME", amountCents = 5000),
                movement(type = "INCOME", amountCents = 2500),
                movement(type = "EXPENSE", amountCents = 900)
            )
        ).first()
        assertEquals(7600L, balance.currentBalanceCents)
    }

    @Test
    fun unconfirmedMovement_doesNotAffectBalance() {
        val balance = calculateAccountBalances(
            listOf(cash),
            listOf(movement(type = "INCOME", amountCents = 100000, confirmed = false))
        ).first()
        assertEquals(1000L, balance.currentBalanceCents)
    }

    @Test
    fun editingMovementAmount_recalculatesBalance() {
        val original = movement(id = 1, type = "EXPENSE", amountCents = 500)
        val edited = original.copy(amountCents = 900)
        assertEquals(100L, calculateAccountBalances(listOf(cash), listOf(edited)).first().currentBalanceCents)
    }

    @Test
    fun changingMovementAccount_updatesBothAccounts() {
        val moved = movement(type = "INCOME", amountCents = 1000, accountId = 2)
        val balances = calculateAccountBalances(listOf(cash, bank), listOf(moved)).associateBy { it.account.id }
        assertEquals(1000L, balances[1]?.currentBalanceCents)
        assertEquals(1000L, balances[2]?.currentBalanceCents)
    }

    @Test
    fun deletingMovement_revertsBalance() {
        val balance = calculateAccountBalances(listOf(cash), emptyList()).first()
        assertEquals(1000L, balance.currentBalanceCents)
    }

    @Test
    fun account_canHaveNegativeBalance() {
        val balance = calculateAccountBalances(listOf(bank), listOf(movement(type = "EXPENSE", amountCents = 1500, accountId = 2))).first()
        assertEquals(-1500L, balance.currentBalanceCents)
    }

    @Test
    fun totalAccounts_sumsCurrentBalances() {
        val total = calculateAccountBalances(
            listOf(cash, bank),
            listOf(
                movement(type = "INCOME", amountCents = 500, accountId = 1),
                movement(type = "EXPENSE", amountCents = 200, accountId = 2)
            )
        ).sumOf { it.currentBalanceCents }
        assertEquals(1300L, total)
    }

    @Test
    fun filters_canBeCombinedAndCleared() {
        val filter = MovementFilter(type = "EXPENSE", accountId = 1, categoryId = 1, searchQuery = "menu")
        val result = applyMovementFilter(sampleMovements(), listOf(food, salary), listOf(cash, bank), filter)
        assertEquals(1, result.size)
        assertFalse(MovementFilter().hasFilters)
    }

    @Test
    fun search_matchesDescriptionCategoryAndAccount() {
        val movements = sampleMovements()
        assertEquals(1, applyMovementFilter(movements, listOf(food, salary), listOf(cash, bank), MovementFilter(searchQuery = "menu")).size)
        assertEquals(1, applyMovementFilter(movements, listOf(food, salary), listOf(cash, bank), MovementFilter(searchQuery = "comida")).size)
        assertEquals(1, applyMovementFilter(movements, listOf(food, salary), listOf(cash, bank), MovementFilter(searchQuery = "banco")).size)
    }

    private fun sampleMovements() = listOf(
        movement(id = 1, type = "EXPENSE", amountCents = 1200, categoryId = 1, accountId = 1, description = "Menu"),
        movement(id = 2, type = "INCOME", amountCents = 3000, categoryId = 2, accountId = 2, description = "Pago")
    )

    private fun movement(
        id: Long = 1,
        type: String = "EXPENSE",
        amountCents: Long = 1000,
        categoryId: Long = 1,
        accountId: Long = 1,
        description: String = "",
        confirmed: Boolean = true
    ) = Movement(
        id = id,
        type = type,
        amountCents = amountCents,
        description = description,
        categoryId = categoryId,
        accountId = accountId,
        paymentMethod = "Manual",
        confirmed = confirmed,
        movementDate = id,
        createdAt = id
    )
}
