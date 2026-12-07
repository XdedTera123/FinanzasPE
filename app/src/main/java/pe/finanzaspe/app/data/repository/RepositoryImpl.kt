package pe.finanzaspe.app.data.repository

import pe.finanzaspe.app.data.local.dao.AccountDao
import pe.finanzaspe.app.data.local.dao.CategoryDao
import pe.finanzaspe.app.data.local.dao.MovementDao
import pe.finanzaspe.app.data.mapper.toDomain
import pe.finanzaspe.app.data.mapper.toEntity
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class MovementRepositoryImpl(private val dao: MovementDao) : MovementRepository {
    override fun getAllMovements(): Flow<List<Movement>> = dao.getAllMovements().map { list ->
        list.map { it.toDomain() }
    }

    override fun getMovementById(id: Long): Flow<Movement?> = dao.getMovementById(id).map { it?.toDomain() }

    override fun getMovementsByMonth(startDate: Long, endDate: Long): Flow<List<Movement>> {
        return dao.getMovementsByMonth(startDate, endDate).map { list -> list.map { it.toDomain() } }
    }

    override fun getMovementsByType(type: String): Flow<List<Movement>> {
        return dao.getMovementsByType(type).map { list -> list.map { it.toDomain() } }
    }

    override fun getMovementsByCategory(categoryId: Long): Flow<List<Movement>> {
        return dao.getMovementsByCategory(categoryId).map { list -> list.map { it.toDomain() } }
    }

    override fun getMovementsByAccount(accountId: Long): Flow<List<Movement>> {
        return dao.getMovementsByAccount(accountId).map { list -> list.map { it.toDomain() } }
    }

    override fun getFilteredMovements(filter: MovementFilter): Flow<List<Movement>> {
        return dao.getFilteredMovements(
            type = filter.type,
            accountId = filter.accountId,
            categoryId = filter.categoryId,
            startDate = filter.startDate,
            endDate = filter.endDate,
            searchQuery = filter.searchQuery.trim()
        ).map { list -> list.map { it.toDomain() } }
    }

    override suspend fun countMovementsByCategory(categoryId: Long): Int = dao.countMovementsByCategory(categoryId)
    override suspend fun countMovementsByAccount(accountId: Long): Int = dao.countMovementsByAccount(accountId)

    override suspend fun insertMovement(movement: Movement): Long = dao.insertMovement(movement.toEntity())
    override suspend fun updateMovement(movement: Movement) = dao.updateMovement(movement.toEntity())
    override suspend fun deleteMovement(movement: Movement) = dao.deleteMovement(movement.toEntity())
}

class CategoryRepositoryImpl(private val dao: CategoryDao) : CategoryRepository {
    override fun getAllCategories(): Flow<List<Category>> = dao.getAllCategories().map { list ->
        list.map { it.toDomain() }
    }

    override fun getActiveCategories(): Flow<List<Category>> = dao.getActiveCategories().map { list ->
        list.map { it.toDomain() }
    }

    override fun getCategoriesByType(type: String): Flow<List<Category>> {
        return dao.getCategoriesByType(type).map { list -> list.map { it.toDomain() } }
    }

    override suspend fun getCategoryById(categoryId: Long): Category? = dao.getCategoryById(categoryId)?.toDomain()

    override suspend fun getCategoryDeletionEligibility(categoryId: Long): CategoryDeletionEligibility {
        return CategoryDeletionEligibility(
            categoryId = categoryId,
            movementCount = dao.countMovementsByCategory(categoryId),
            pendingGmailSuggestionCount = dao.countPendingGmailSuggestionsByCategory(categoryId),
            merchantRuleCount = dao.countMerchantRulesByCategory(categoryId)
        )
    }

    override suspend fun insertCategory(category: Category): Long = dao.insertCategory(category.toEntity())
    override suspend fun updateCategory(category: Category) = dao.updateCategory(category.toEntity())
    override suspend fun deleteCategoryIfUnused(categoryId: Long): Boolean = dao.deleteCategoryIfUnused(categoryId)
    override suspend fun deleteCategory(category: Category) = dao.deleteCategory(category.toEntity())
}

class AccountRepositoryImpl(private val dao: AccountDao) : AccountRepository {
    override fun getAllAccounts(): Flow<List<Account>> = dao.getAllAccounts().map { list ->
        list.map { it.toDomain() }
    }

    override fun getActiveAccounts(): Flow<List<Account>> = dao.getActiveAccounts().map { list ->
        list.map { it.toDomain() }
    }

    override fun getAccountBalances(): Flow<List<AccountBalance>> = dao.getAccountBalances().map { list ->
        list.map { it.toDomain() }
    }

    override fun getAccountBalanceById(accountId: Long): Flow<AccountBalance?> {
        return dao.getAccountBalanceById(accountId).map { it?.toDomain() }
    }

    override suspend fun getAccountDeletionEligibility(accountId: Long): AccountDeletionEligibility {
        val balance = dao.getAccountBalanceByIdOnce(accountId)
        val currentBalance = balance?.let { it.initialBalanceCents + it.incomeCents - it.expenseCents } ?: 0L
        return AccountDeletionEligibility(
            accountId = accountId,
            currentBalanceCents = currentBalance,
            movementCount = dao.countMovementsByAccount(accountId),
            pendingGmailSuggestionCount = dao.countPendingGmailSuggestionsByAccount(accountId),
            merchantRuleCount = dao.countMerchantRulesByAccount(accountId)
        )
    }

    override suspend fun countActiveAccounts(): Int = dao.countActiveAccounts()

    override suspend fun insertAccount(account: Account): Long = dao.insertAccount(account.toEntity())
    override suspend fun updateAccount(account: Account) = dao.updateAccount(account.toEntity())
    override suspend fun deleteAccountIfUnused(accountId: Long): Boolean = dao.deleteAccountIfUnused(accountId)
    override suspend fun deleteAccount(account: Account) = dao.deleteAccount(account.toEntity())
}
