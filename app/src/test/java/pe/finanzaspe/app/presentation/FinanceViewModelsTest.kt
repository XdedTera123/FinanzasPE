package pe.finanzaspe.app.presentation

import pe.finanzaspe.app.MainDispatcherRule
import pe.finanzaspe.app.domain.model.Account
import pe.finanzaspe.app.domain.model.AccountBalance
import pe.finanzaspe.app.domain.model.AccountDeletionEligibility
import pe.finanzaspe.app.domain.model.Category
import pe.finanzaspe.app.domain.model.CategoryDeletionEligibility
import pe.finanzaspe.app.domain.model.categoryTypeLabel
import pe.finanzaspe.app.domain.model.Movement
import pe.finanzaspe.app.domain.model.MovementFilter
import pe.finanzaspe.app.domain.repository.AccountRepository
import pe.finanzaspe.app.domain.repository.CategoryRepository
import pe.finanzaspe.app.domain.repository.MovementRepository
import pe.finanzaspe.app.domain.usecase.AddAccountUseCase
import pe.finanzaspe.app.domain.usecase.AddCategoryUseCase
import pe.finanzaspe.app.domain.usecase.CATEGORY_DELETE_BLOCKED_MESSAGE
import pe.finanzaspe.app.domain.usecase.CATEGORY_TYPE_CHANGE_BLOCKED_MESSAGE
import pe.finanzaspe.app.domain.usecase.DeleteAccountUseCase
import pe.finanzaspe.app.domain.usecase.DeleteCategoryUseCase
import pe.finanzaspe.app.domain.usecase.DeleteMovementUseCase
import pe.finanzaspe.app.domain.usecase.GetAccountBalancesUseCase
import pe.finanzaspe.app.domain.usecase.GetAccountMovementsUseCase
import pe.finanzaspe.app.domain.usecase.GetAccountsUseCase
import pe.finanzaspe.app.domain.usecase.GetCategoriesUseCase
import pe.finanzaspe.app.domain.usecase.GetFilteredMovementsUseCase
import pe.finanzaspe.app.domain.usecase.ToggleAccountStatusUseCase
import pe.finanzaspe.app.domain.usecase.UpdateAccountUseCase
import pe.finanzaspe.app.domain.usecase.UpdateCategoryUseCase
import pe.finanzaspe.app.presentation.categories.CategoriesViewModel
import pe.finanzaspe.app.presentation.movements.MovementsViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

class FinanceViewModelsTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun movementsViewModel_appliesAndClearsFilters() = runTest {
        val movementRepository = FakeMovementRepository(
            listOf(
                movement(id = 1, accountId = 1, categoryId = 1, type = "EXPENSE", description = "Menu"),
                movement(id = 2, accountId = 2, categoryId = 2, type = "INCOME", description = "Pago")
            )
        )
        val viewModel = MovementsViewModel(
            GetFilteredMovementsUseCase(movementRepository),
            GetCategoriesUseCase(FakeCategoryRepository()),
            GetAccountsUseCase(FakeAccountRepository(listOf(Account(id = 1, name = "Efectivo", type = "CASH")))),
            DeleteMovementUseCase(movementRepository)
        )

        viewModel.setType("EXPENSE")
        viewModel.setSearch("menu")
        assertEquals(1, viewModel.movements.first().size)

        viewModel.clearFilters()
        assertEquals(MovementFilter(), viewModel.uiState.value.filter)
        assertEquals(2, viewModel.movements.first().size)
    }

    @Test
    fun categoriesViewModelCancellingDeleteKeepsCategory() = runTest {
        val repository = FakeCategoryRepository(listOf(Category(id = 1, name = "Comida", type = "EXPENSE")))
        val viewModel = categoriesViewModel(repository, FakeMovementRepository(emptyList()))

        viewModel.requestDelete(repository.categories.value.first())
        viewModel.dismissDelete()
        advanceUntilIdle()

        assertEquals(1, repository.categories.value.size)
    }

    @Test
    fun categoriesViewModelDeletesOnlyUnusedCategory() = runTest {
        val repository = FakeCategoryRepository(
            listOf(
                Category(id = 1, name = "Error", type = "EXPENSE"),
                Category(id = 2, name = "Comida", type = "EXPENSE")
            )
        )
        val viewModel = categoriesViewModel(repository, FakeMovementRepository(emptyList()))

        viewModel.requestDelete(repository.categories.value.first())
        viewModel.confirmDelete()
        advanceUntilIdle()

        assertEquals(listOf(2L), repository.categories.value.map { it.id })
        assertEquals("Categoria eliminada", viewModel.uiState.value.message)
    }

    @Test
    fun categoriesViewModelBlocksDeleteWhenCategoryHasMovement() = runTest {
        val repository = FakeCategoryRepository(
            listOf(Category(id = 1, name = "Comida", type = "EXPENSE")),
            deletionEligibility = mapOf(1L to CategoryDeletionEligibility(1, 1, 0, 0))
        )
        val viewModel = categoriesViewModel(repository, FakeMovementRepository(emptyList()))

        viewModel.requestDelete(repository.categories.value.first())
        viewModel.confirmDelete()
        advanceUntilIdle()

        assertEquals(1, repository.categories.value.size)
        assertEquals(CATEGORY_DELETE_BLOCKED_MESSAGE, viewModel.uiState.value.error)
    }

    @Test
    fun categoriesViewModelDeactivateKeepsHistoricalCategory() = runTest {
        val repository = FakeCategoryRepository(listOf(Category(id = 1, name = "Comida", type = "EXPENSE")))
        val viewModel = categoriesViewModel(repository, FakeMovementRepository(listOf(movement(categoryId = 1))))

        viewModel.toggle(repository.categories.value.first())
        advanceUntilIdle()

        assertEquals(1, repository.categories.value.size)
        assertFalse(repository.categories.value.first().active)
    }

    @Test
    fun categoryRepositoryFiltersInactiveAndShowsReactivatedCategory() = runTest {
        val repository = FakeCategoryRepository(listOf(Category(id = 1, name = "Comida", type = "EXPENSE")))

        repository.updateCategory(repository.categories.value.first().copy(active = false))
        assertEquals(emptyList<Category>(), repository.getCategoriesByType("EXPENSE").first())

        repository.updateCategory(repository.categories.value.first().copy(active = true))
        assertEquals(listOf("Comida"), repository.getCategoriesByType("EXPENSE").first().map { it.name })
    }

    @Test
    fun categoryTypeChangeIsBlockedWhenCategoryHasDependencies() = runTest {
        val repository = FakeCategoryRepository(
            listOf(Category(id = 1, name = "Comida", type = "EXPENSE")),
            deletionEligibility = mapOf(1L to CategoryDeletionEligibility(1, 1, 0, 0))
        )
        val viewModel = categoriesViewModel(repository, FakeMovementRepository(emptyList()))

        viewModel.update(repository.categories.value.first().copy(type = "INCOME"))
        advanceUntilIdle()

        assertEquals("EXPENSE", repository.categories.value.first().type)
        assertEquals(CATEGORY_TYPE_CHANGE_BLOCKED_MESSAGE, viewModel.uiState.value.error)
    }

    @Test
    fun categoryLabelsAreFriendly() {
        assertEquals("Gasto", categoryTypeLabel("EXPENSE"))
        assertEquals("Ingreso", categoryTypeLabel("INCOME"))
        assertEquals("Ambos", categoryTypeLabel("BOTH"))
    }
}


private fun categoriesViewModel(
    categoryRepository: FakeCategoryRepository,
    movementRepository: FakeMovementRepository
): CategoriesViewModel {
    return CategoriesViewModel(
        GetCategoriesUseCase(categoryRepository),
        AddCategoryUseCase(categoryRepository),
        UpdateCategoryUseCase(categoryRepository, movementRepository),
        DeleteCategoryUseCase(categoryRepository)
    )
}

private class FakeMovementRepository(initial: List<Movement>) : MovementRepository {
    private val movements = MutableStateFlow(initial)
    override fun getAllMovements(): Flow<List<Movement>> = movements
    override fun getMovementById(id: Long): Flow<Movement?> = flowOf(movements.value.firstOrNull { it.id == id })
    override fun getMovementsByMonth(startDate: Long, endDate: Long): Flow<List<Movement>> = movements
    override fun getMovementsByType(type: String): Flow<List<Movement>> = flowOf(movements.value.filter { it.type == type })
    override fun getMovementsByCategory(categoryId: Long): Flow<List<Movement>> = flowOf(movements.value.filter { it.categoryId == categoryId })
    override fun getMovementsByAccount(accountId: Long): Flow<List<Movement>> = flowOf(movements.value.filter { it.accountId == accountId })
    override fun getFilteredMovements(filter: MovementFilter): Flow<List<Movement>> = flowOf(
        movements.value.filter {
            (filter.type == null || it.type == filter.type) &&
                (filter.accountId == null || it.accountId == filter.accountId) &&
                (filter.categoryId == null || it.categoryId == filter.categoryId) &&
                (filter.searchQuery.isBlank() || it.description.contains(filter.searchQuery, ignoreCase = true))
        }
    )
    override suspend fun countMovementsByCategory(categoryId: Long): Int = movements.value.count { it.categoryId == categoryId }
    override suspend fun countMovementsByAccount(accountId: Long): Int = movements.value.count { it.accountId == accountId }
    override suspend fun insertMovement(movement: Movement): Long = 1
    override suspend fun updateMovement(movement: Movement) = Unit
    override suspend fun deleteMovement(movement: Movement) {
        movements.value = movements.value.filterNot { it.id == movement.id }
    }
}

private class FakeAccountRepository(
    initial: List<Account>,
    private val deletionEligibility: Map<Long, AccountDeletionEligibility> = emptyMap(),
    private val forceDeleteFailure: Boolean = false
) : AccountRepository {
    val accounts = MutableStateFlow(initial)
    override fun getAllAccounts(): Flow<List<Account>> = accounts
    override fun getActiveAccounts(): Flow<List<Account>> = accounts.map { list -> list.filter { it.active } }
    override fun getAccountBalances(): Flow<List<AccountBalance>> = accounts.map { list ->
        list.map { AccountBalance(it, it.initialBalanceCents, if (it.id == 1L) 1000 else 0, 0, 1) }
    }
    override fun getAccountBalanceById(accountId: Long): Flow<AccountBalance?> = flowOf(
        accounts.value.firstOrNull { it.id == accountId }?.let { AccountBalance(it, it.initialBalanceCents, 0, 0, 0) }
    )
    override suspend fun getAccountDeletionEligibility(accountId: Long): AccountDeletionEligibility {
        return deletionEligibility[accountId] ?: AccountDeletionEligibility(accountId, 0, 0, 0, 0)
    }
    override suspend fun countActiveAccounts(): Int = accounts.value.count { it.active }
    override suspend fun insertAccount(account: Account): Long {
        accounts.value = accounts.value + account.copy(id = accounts.value.size + 1L)
        return accounts.value.last().id
    }
    override suspend fun updateAccount(account: Account) {
        accounts.value = accounts.value.map { if (it.id == account.id) account else it }
    }
    override suspend fun deleteAccountIfUnused(accountId: Long): Boolean {
        if (forceDeleteFailure) return false
        val eligibility = getAccountDeletionEligibility(accountId)
        if (!eligibility.canDelete) return false
        val before = accounts.value.size
        accounts.value = accounts.value.filterNot { it.id == accountId }
        return accounts.value.size == before - 1
    }
    override suspend fun deleteAccount(account: Account) = Unit
}

private class FakeCategoryRepository(
    initial: List<Category> = listOf(
        Category(id = 1, name = "Comida", type = "EXPENSE"),
        Category(id = 2, name = "Sueldo", type = "INCOME")
    ),
    private val deletionEligibility: Map<Long, CategoryDeletionEligibility> = emptyMap(),
    private val forceDeleteFailure: Boolean = false
) : CategoryRepository {
    val categories = MutableStateFlow(initial)
    override fun getAllCategories(): Flow<List<Category>> = categories
    override fun getActiveCategories(): Flow<List<Category>> = categories.map { list -> list.filter { it.active } }
    override fun getCategoriesByType(type: String): Flow<List<Category>> {
        return categories.map { list -> list.filter { it.active && (it.type == type || it.type == "BOTH") } }
    }
    override suspend fun getCategoryById(categoryId: Long): Category? = categories.value.firstOrNull { it.id == categoryId }
    override suspend fun getCategoryDeletionEligibility(categoryId: Long): CategoryDeletionEligibility {
        return deletionEligibility[categoryId] ?: CategoryDeletionEligibility(categoryId, 0, 0, 0)
    }
    override suspend fun insertCategory(category: Category): Long {
        categories.value = categories.value + category.copy(id = categories.value.size + 1L)
        return categories.value.last().id
    }
    override suspend fun updateCategory(category: Category) {
        categories.value = categories.value.map { if (it.id == category.id) category else it }
    }
    override suspend fun deleteCategoryIfUnused(categoryId: Long): Boolean {
        if (forceDeleteFailure) return false
        val eligibility = getCategoryDeletionEligibility(categoryId)
        if (!eligibility.canDelete) return false
        val before = categories.value.size
        categories.value = categories.value.filterNot { it.id == categoryId }
        return categories.value.size == before - 1
    }
    override suspend fun deleteCategory(category: Category) = Unit
}

private fun movement(
    id: Long = 1,
    accountId: Long = 1,
    categoryId: Long = 1,
    type: String = "EXPENSE",
    amountCents: Long = 100,
    description: String = ""
) = Movement(
    id = id,
    type = type,
    amountCents = amountCents,
    description = description,
    categoryId = categoryId,
    accountId = accountId,
    paymentMethod = "Manual",
    movementDate = id,
    createdAt = id
)
