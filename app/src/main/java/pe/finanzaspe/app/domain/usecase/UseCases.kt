package pe.finanzaspe.app.domain.usecase

import pe.finanzaspe.app.domain.model.Account
import pe.finanzaspe.app.domain.model.AccountBalance
import pe.finanzaspe.app.domain.model.Category
import pe.finanzaspe.app.domain.model.CategoryExpenseSummary
import pe.finanzaspe.app.domain.model.MonthlySummary
import pe.finanzaspe.app.domain.model.Movement
import pe.finanzaspe.app.domain.model.MovementFilter
import pe.finanzaspe.app.domain.repository.AccountRepository
import pe.finanzaspe.app.domain.repository.CategoryRepository
import pe.finanzaspe.app.domain.repository.MovementRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

fun validateMovement(movement: Movement) {
    require(movement.type == "INCOME" || movement.type == "EXPENSE") { "Tipo de movimiento invalido" }
    require(movement.amountCents > 0) { "El monto debe ser mayor a 0" }
    require(movement.currency.ifBlank { "PEN" } == "PEN") { "Solo se admite moneda PEN" }
    require(movement.categoryId > 0) { "Selecciona una categoria" }
    require(movement.accountId > 0) { "Selecciona una cuenta" }
    require(movement.origin in setOf("MANUAL", "GMAIL", "NOTIFICATION", "RECURRENT")) { "Origen invalido" }
    require(movement.confirmed) { "Los registros manuales deben quedar confirmados" }
    require(movement.movementDate > 0) { "Fecha invalida" }
}

fun calculateMonthlySummary(movements: List<Movement>, categories: List<Category>): MonthlySummary {
    val confirmedMovements = movements.filter { it.confirmed }
    val income = confirmedMovements.filter { it.type == "INCOME" }.sumOf { it.amountCents }
    val expenses = confirmedMovements.filter { it.type == "EXPENSE" }.sumOf { it.amountCents }
    val categoryNames = categories.associate { it.id to it.name }
    val top = confirmedMovements
        .filter { it.type == "EXPENSE" }
        .groupBy { it.categoryId }
        .mapValues { entry -> entry.value.sumOf { it.amountCents } }
        .maxByOrNull { it.value }

    return MonthlySummary(
        incomeCents = income,
        expensesCents = expenses,
        balanceCents = income - expenses,
        topCategoryName = top?.key?.let { categoryNames[it] } ?: "Sin gastos",
        topCategoryAmountCents = top?.value ?: 0
    )
}

fun calculateCategoryExpenseSummary(
    movements: List<Movement>,
    categories: List<Category>
): List<CategoryExpenseSummary> {
    val names = categories.associate { it.id to it.name }
    return movements
        .filter { it.confirmed && it.type == "EXPENSE" }
        .groupBy { it.categoryId }
        .map { (categoryId, items) ->
            CategoryExpenseSummary(
                categoryId = categoryId,
                categoryName = names[categoryId] ?: "Sin categoria",
                amountCents = items.sumOf { it.amountCents }
            )
        }
        .sortedByDescending { it.amountCents }
}

fun calculateAccountBalances(accounts: List<Account>, movements: List<Movement>): List<AccountBalance> {
    return accounts
        .sortedWith(compareByDescending<Account> { it.active }.thenBy { it.name })
        .map { account ->
            val accountMovements = movements.filter { it.accountId == account.id }
            val confirmed = accountMovements.filter { it.confirmed }
            AccountBalance(
                account = account,
                initialBalanceCents = account.initialBalanceCents,
                incomeCents = confirmed.filter { it.type == "INCOME" }.sumOf { it.amountCents },
                expenseCents = confirmed.filter { it.type == "EXPENSE" }.sumOf { it.amountCents },
                movementCount = accountMovements.size
            )
        }
}

fun applyMovementFilter(
    movements: List<Movement>,
    categories: List<Category>,
    accounts: List<Account>,
    filter: MovementFilter
): List<Movement> {
    val categoryNames = categories.associate { it.id to it.name.lowercase() }
    val accountNames = accounts.associate { it.id to it.name.lowercase() }
    val query = filter.searchQuery.trim().lowercase()
    return movements.filter { movement ->
        (filter.type == null || movement.type == filter.type) &&
            (filter.accountId == null || movement.accountId == filter.accountId) &&
            (filter.categoryId == null || movement.categoryId == filter.categoryId) &&
            (filter.startDate == null || movement.movementDate >= filter.startDate) &&
            (filter.endDate == null || movement.movementDate <= filter.endDate) &&
            (query.isBlank() ||
                movement.description.lowercase().contains(query) ||
                movement.paymentMethod.lowercase().contains(query) ||
                categoryNames[movement.categoryId].orEmpty().contains(query) ||
                accountNames[movement.accountId].orEmpty().contains(query))
    }.sortedWith(compareByDescending<Movement> { it.movementDate }.thenByDescending { it.id })
}

class AddMovementUseCase(private val repository: MovementRepository) {
    suspend operator fun invoke(movement: Movement): Long {
        validateMovement(movement)
        return repository.insertMovement(
            movement.copy(
                currency = movement.currency.ifBlank { "PEN" },
                origin = "MANUAL",
                confirmed = true
            )
        )
    }
}

class UpdateMovementUseCase(private val repository: MovementRepository) {
    suspend operator fun invoke(movement: Movement) {
        validateMovement(movement)
        repository.updateMovement(
            movement.copy(
                currency = movement.currency.ifBlank { "PEN" },
                confirmed = true,
                updatedAt = System.currentTimeMillis()
            )
        )
    }
}

class DeleteMovementUseCase(private val repository: MovementRepository) {
    suspend operator fun invoke(movement: Movement) = repository.deleteMovement(movement)
}

class GetMovementsUseCase(private val repository: MovementRepository) {
    operator fun invoke(): Flow<List<Movement>> = repository.getAllMovements()
}

class GetFilteredMovementsUseCase(private val repository: MovementRepository) {
    operator fun invoke(filter: MovementFilter): Flow<List<Movement>> {
        filter.type?.let { require(it == "INCOME" || it == "EXPENSE") { "Tipo de filtro invalido" } }
        return repository.getFilteredMovements(filter)
    }
}

class GetAccountMovementsUseCase(private val repository: MovementRepository) {
    operator fun invoke(accountId: Long): Flow<List<Movement>> {
        require(accountId > 0) { "Cuenta invalida" }
        return repository.getMovementsByAccount(accountId)
    }
}

class GetMonthlySummaryUseCase(
    private val movementRepository: MovementRepository,
    private val categoryRepository: CategoryRepository
) {
    operator fun invoke(startDate: Long, endDate: Long): Flow<MonthlySummary> {
        return movementRepository.getMovementsByMonth(startDate, endDate)
            .combine(categoryRepository.getActiveCategories()) { movements, categories ->
                calculateMonthlySummary(movements, categories)
            }
    }
}

class GetCategoryExpenseSummaryUseCase(
    private val movementRepository: MovementRepository,
    private val categoryRepository: CategoryRepository
) {
    operator fun invoke(startDate: Long, endDate: Long): Flow<List<CategoryExpenseSummary>> {
        return movementRepository.getMovementsByMonth(startDate, endDate)
            .combine(categoryRepository.getActiveCategories()) { movements, categories ->
                calculateCategoryExpenseSummary(movements, categories)
            }
    }
}

class AddCategoryUseCase(private val repository: CategoryRepository) {
    suspend operator fun invoke(category: Category): Long {
        require(category.name.isNotBlank()) { "Ingresa un nombre" }
        require(category.type in listOf("EXPENSE", "INCOME", "BOTH")) { "Tipo de categoria invalido" }
        return repository.insertCategory(category)
    }
}

class AddAccountUseCase(private val repository: AccountRepository) {
    suspend operator fun invoke(account: Account): Long {
        require(account.name.isNotBlank()) { "Ingresa un nombre" }
        return repository.insertAccount(account.copy(currency = account.currency.ifBlank { "PEN" }))
    }
}

class GetCategoriesUseCase(private val repository: CategoryRepository) {
    operator fun invoke(): Flow<List<Category>> = repository.getAllCategories()
    fun active(): Flow<List<Category>> = repository.getActiveCategories()
    fun byType(type: String): Flow<List<Category>> = repository.getCategoriesByType(type)
}

class UpdateCategoryUseCase(
    private val repository: CategoryRepository,
    private val movementRepository: MovementRepository
) {
    suspend operator fun invoke(category: Category) {
        require(category.name.isNotBlank()) { "Ingresa un nombre" }
        require(category.type in listOf("EXPENSE", "INCOME", "BOTH")) { "Tipo de categoria invalido" }
        val existing = repository.getCategoryById(category.id) ?: error("Categoria invalida")
        if (existing.type != category.type) {
            val eligibility = repository.getCategoryDeletionEligibility(category.id)
            require(eligibility.dependencyCount == 0) { CATEGORY_TYPE_CHANGE_BLOCKED_MESSAGE }
        }
        repository.updateCategory(category)
    }
}

class DeleteCategoryUseCase(private val repository: CategoryRepository) {
    suspend fun canDelete(category: Category): Boolean {
        return repository.getCategoryDeletionEligibility(category.id).canDelete
    }

    suspend operator fun invoke(category: Category) {
        val eligibility = repository.getCategoryDeletionEligibility(category.id)
        require(eligibility.canDelete) { CATEGORY_DELETE_BLOCKED_MESSAGE }
        val deleted = runCatching { repository.deleteCategoryIfUnused(category.id) }.getOrDefault(false)
        require(deleted) { CATEGORY_DELETE_BLOCKED_MESSAGE }
    }
}

const val CATEGORY_DELETE_BLOCKED_MESSAGE =
    "No puedes eliminar esta categoria porque contiene movimientos o informacion asociada. Puedes desactivarla para conservar tu historial y evitar usarla en nuevos registros."

const val CATEGORY_TYPE_CHANGE_BLOCKED_MESSAGE =
    "No puedes cambiar el tipo porque esta categoria ya tiene movimientos o informacion asociada."

class GetAccountsUseCase(private val repository: AccountRepository) {
    operator fun invoke(): Flow<List<Account>> = repository.getAllAccounts()
    fun active(): Flow<List<Account>> = repository.getActiveAccounts()
}

class GetAccountBalancesUseCase(private val repository: AccountRepository) {
    operator fun invoke(): Flow<List<AccountBalance>> = repository.getAccountBalances()
}

class GetAccountBalanceByIdUseCase(private val repository: AccountRepository) {
    operator fun invoke(accountId: Long): Flow<AccountBalance?> {
        require(accountId > 0) { "Cuenta invalida" }
        return repository.getAccountBalanceById(accountId)
    }
}

class GetTotalAvailableBalanceUseCase(private val repository: AccountRepository) {
    operator fun invoke(currency: String = "PEN"): Flow<Long> {
        return repository.getAccountBalances().map { balances ->
            balances
                .filter { it.account.active && it.account.currency == currency }
                .sumOf { it.currentBalanceCents }
        }
    }
}

class UpdateAccountUseCase(private val repository: AccountRepository) {
    suspend operator fun invoke(account: Account) {
        if (!account.active) {
            require(repository.countActiveAccounts() > 1) { "Debe existir al menos una cuenta activa" }
        }
        repository.updateAccount(account)
    }
}

class ToggleAccountStatusUseCase(private val repository: AccountRepository) {
    suspend operator fun invoke(account: Account) {
        if (account.active) {
            require(repository.countActiveAccounts() > 1) { "Debe existir al menos una cuenta activa" }
        }
        repository.updateAccount(account.copy(active = !account.active))
    }
}

class DeleteAccountUseCase(private val repository: AccountRepository) {
    suspend fun canDelete(account: Account): Boolean {
        return repository.getAccountDeletionEligibility(account.id).canDelete
    }

    suspend operator fun invoke(account: Account) {
        val eligibility = repository.getAccountDeletionEligibility(account.id)
        require(eligibility.canDelete) { ACCOUNT_DELETE_BLOCKED_MESSAGE }
        val deleted = runCatching { repository.deleteAccountIfUnused(account.id) }.getOrDefault(false)
        require(deleted) { ACCOUNT_DELETE_BLOCKED_MESSAGE }
    }
}

const val ACCOUNT_DELETE_BLOCKED_MESSAGE =
    "No puedes eliminar esta cuenta porque contiene movimientos o informacion asociada. Puedes desactivarla para conservar tu historial y evitar usarla en nuevos registros."

class GetMovementByIdUseCase(private val repository: MovementRepository) {
    operator fun invoke(id: Long): Flow<Movement?> = repository.getMovementById(id)
}
