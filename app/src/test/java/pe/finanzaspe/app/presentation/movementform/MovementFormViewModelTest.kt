package pe.finanzaspe.app.presentation.movementform

import pe.finanzaspe.app.MainDispatcherRule
import pe.finanzaspe.app.domain.model.Account
import pe.finanzaspe.app.domain.model.AccountBalance
import pe.finanzaspe.app.domain.model.AccountDeletionEligibility
import pe.finanzaspe.app.domain.model.Category
import pe.finanzaspe.app.domain.model.CategoryDeletionEligibility
import pe.finanzaspe.app.domain.model.Movement
import pe.finanzaspe.app.domain.model.MovementFilter
import pe.finanzaspe.app.domain.repository.AccountRepository
import pe.finanzaspe.app.domain.repository.CategoryRepository
import pe.finanzaspe.app.domain.repository.MovementRepository
import pe.finanzaspe.app.domain.usecase.AddMovementUseCase
import pe.finanzaspe.app.domain.usecase.GetAccountsUseCase
import pe.finanzaspe.app.domain.usecase.GetCategoriesUseCase
import pe.finanzaspe.app.domain.usecase.GetMovementByIdUseCase
import pe.finanzaspe.app.domain.usecase.UpdateMovementUseCase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class MovementFormViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun save_validMovement_insertsAndCallsSaved() = runTest {
        val repository = FakeMovementRepository()
        val viewModel = viewModel(repository)
        var saved = false

        viewModel.save(
            id = 0,
            type = "EXPENSE",
            amountText = "12.50",
            description = "",
            categoryId = 1,
            accountId = 1,
            paymentMethod = "",
            dateText = "01/02/2026",
            onSaved = { saved = true }
        )

        assertTrue(saved)
        assertEquals(1, repository.movements.size)
        assertEquals(1250, repository.movements.first().amountCents)
        assertFalse(viewModel.uiState.value.isSaving)
    }

    @Test
    fun save_invalidMovement_exposesErrorAndDoesNotInsert() = runTest {
        val repository = FakeMovementRepository()
        val viewModel = viewModel(repository)

        viewModel.save(
            id = 0,
            type = "EXPENSE",
            amountText = "NaN",
            description = "",
            categoryId = 1,
            accountId = 1,
            paymentMethod = "Manual",
            dateText = "01/02/2026",
            onSaved = {}
        )

        assertEquals(0, repository.movements.size)
        assertEquals("Ingresa un monto valido", viewModel.uiState.value.error)
    }

    @Test
    fun save_invalidDate_exposesReadableError() = runTest {
        val viewModel = viewModel(FakeMovementRepository())

        viewModel.save(
            id = 0,
            type = "EXPENSE",
            amountText = "10",
            description = "",
            categoryId = 1,
            accountId = 1,
            paymentMethod = "Manual",
            dateText = "2026-02-01",
            onSaved = {}
        )

        assertEquals("Ingresa una fecha valida con formato dd/MM/yyyy", viewModel.uiState.value.error)
    }

    @Test
    fun editingKeepsOriginTimeAndCreationDate() = runTest {
        val repository = FakeMovementRepository()
        val noon = java.time.LocalDateTime.of(2026, 2, 1, 12, 30)
            .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        repository.movements += Movement(
            id = 1, type = "EXPENSE", amountCents = 100, description = "A", categoryId = 1, accountId = 1,
            paymentMethod = "", origin = "GMAIL", movementDate = noon, createdAt = 77
        )
        viewModel(repository, 1).save(
            id = 1, type = "EXPENSE", amountText = "5", description = "B", categoryId = 1, accountId = 1,
            paymentMethod = "", dateText = "01/02/2026", note = "nota", onSaved = {}
        )
        val saved = repository.movements.single()
        assertEquals("GMAIL", saved.origin)
        assertEquals(77L, saved.createdAt)
        assertEquals(noon, saved.movementDate)
        assertEquals("nota", saved.note)
    }

    private fun viewModel(repository: FakeMovementRepository, movementId: Long? = null): MovementFormViewModel {
        return MovementFormViewModel(
            movementId = movementId,
            type = "EXPENSE",
            getMovementByIdUseCase = GetMovementByIdUseCase(repository),
            addMovementUseCase = AddMovementUseCase(repository),
            updateMovementUseCase = UpdateMovementUseCase(repository),
            getCategoriesUseCase = GetCategoriesUseCase(FakeCategoryRepository()),
            getAccountsUseCase = GetAccountsUseCase(FakeAccountRepository())
        )
    }
}

private class FakeMovementRepository : MovementRepository {
    val movements = mutableListOf<Movement>()

    override fun getAllMovements(): Flow<List<Movement>> = flowOf(movements)
    override fun getMovementById(id: Long): Flow<Movement?> = flowOf(movements.firstOrNull { it.id == id })
    override fun getMovementsByMonth(startDate: Long, endDate: Long): Flow<List<Movement>> = flowOf(movements)
    override fun getMovementsByType(type: String): Flow<List<Movement>> = flowOf(movements.filter { it.type == type })
    override fun getMovementsByCategory(categoryId: Long): Flow<List<Movement>> = flowOf(movements.filter { it.categoryId == categoryId })
    override fun getMovementsByAccount(accountId: Long): Flow<List<Movement>> = flowOf(movements.filter { it.accountId == accountId })
    override fun getFilteredMovements(filter: MovementFilter): Flow<List<Movement>> = flowOf(movements)
    override suspend fun countMovementsByCategory(categoryId: Long): Int = movements.count { it.categoryId == categoryId }
    override suspend fun countMovementsByAccount(accountId: Long): Int = movements.count { it.accountId == accountId }
    override suspend fun insertMovement(movement: Movement): Long {
        movements += movement.copy(id = movements.size + 1L)
        return movements.last().id
    }
    override suspend fun updateMovement(movement: Movement) {
        movements.replaceAll { if (it.id == movement.id) movement else it }
    }
    override suspend fun deleteMovement(movement: Movement) {
        movements.removeAll { it.id == movement.id }
    }
}

private class FakeCategoryRepository : CategoryRepository {
    private val categories = listOf(Category(id = 1, name = "Comida", type = "EXPENSE"))
    override fun getAllCategories(): Flow<List<Category>> = flowOf(categories)
    override fun getActiveCategories(): Flow<List<Category>> = flowOf(categories)
    override fun getCategoriesByType(type: String): Flow<List<Category>> = flowOf(categories.filter { it.type == type })
    override suspend fun getCategoryById(categoryId: Long): Category? = categories.firstOrNull { it.id == categoryId }
    override suspend fun getCategoryDeletionEligibility(categoryId: Long) = CategoryDeletionEligibility(categoryId, 0, 0, 0)
    override suspend fun insertCategory(category: Category): Long = 1
    override suspend fun updateCategory(category: Category) = Unit
    override suspend fun deleteCategoryIfUnused(categoryId: Long): Boolean = true
    override suspend fun deleteCategory(category: Category) = Unit
}

private class FakeAccountRepository : AccountRepository {
    private val accounts = listOf(Account(id = 1, name = "Efectivo", type = "CASH"))
    override fun getAllAccounts(): Flow<List<Account>> = flowOf(accounts)
    override fun getActiveAccounts(): Flow<List<Account>> = flowOf(accounts)
    override fun getAccountBalances(): Flow<List<AccountBalance>> = flowOf(
        accounts.map { AccountBalance(it, it.initialBalanceCents, 0, 0, 0) }
    )
    override fun getAccountBalanceById(accountId: Long): Flow<AccountBalance?> = flowOf(
        accounts.firstOrNull { it.id == accountId }?.let { AccountBalance(it, it.initialBalanceCents, 0, 0, 0) }
    )
    override suspend fun getAccountDeletionEligibility(accountId: Long) = AccountDeletionEligibility(accountId, 0, 0, 0, 0)
    override suspend fun countActiveAccounts(): Int = accounts.count { it.active }
    override suspend fun insertAccount(account: Account): Long = 1
    override suspend fun updateAccount(account: Account) = Unit
    override suspend fun deleteAccountIfUnused(accountId: Long): Boolean = true
    override suspend fun deleteAccount(account: Account) = Unit
}
