package pe.finanzaspe.app.domain.repository

import pe.finanzaspe.app.domain.model.Account
import pe.finanzaspe.app.domain.model.AccountBalance
import pe.finanzaspe.app.domain.model.AccountDeletionEligibility
import pe.finanzaspe.app.domain.model.Category
import pe.finanzaspe.app.domain.model.CategoryDeletionEligibility
import pe.finanzaspe.app.domain.model.Movement
import pe.finanzaspe.app.domain.model.MovementFilter
import kotlinx.coroutines.flow.Flow

interface MovementRepository {
    fun getAllMovements(): Flow<List<Movement>>
    fun getMovementById(id: Long): Flow<Movement?>
    fun getMovementsByMonth(startDate: Long, endDate: Long): Flow<List<Movement>>
    fun getMovementsByType(type: String): Flow<List<Movement>>
    fun getMovementsByCategory(categoryId: Long): Flow<List<Movement>>
    fun getMovementsByAccount(accountId: Long): Flow<List<Movement>>
    fun getFilteredMovements(filter: MovementFilter): Flow<List<Movement>>
    suspend fun countMovementsByCategory(categoryId: Long): Int
    suspend fun countMovementsByAccount(accountId: Long): Int
    suspend fun insertMovement(movement: Movement): Long
    suspend fun updateMovement(movement: Movement)
    suspend fun deleteMovement(movement: Movement)
}

interface CategoryRepository {
    fun getAllCategories(): Flow<List<Category>>
    fun getActiveCategories(): Flow<List<Category>>
    fun getCategoriesByType(type: String): Flow<List<Category>>
    suspend fun getCategoryById(categoryId: Long): Category?
    suspend fun getCategoryDeletionEligibility(categoryId: Long): CategoryDeletionEligibility
    suspend fun insertCategory(category: Category): Long
    suspend fun updateCategory(category: Category)
    suspend fun deleteCategoryIfUnused(categoryId: Long): Boolean
    suspend fun deleteCategory(category: Category)
}

interface AccountRepository {
    fun getAllAccounts(): Flow<List<Account>>
    fun getActiveAccounts(): Flow<List<Account>>
    fun getAccountBalances(): Flow<List<AccountBalance>>
    fun getAccountBalanceById(accountId: Long): Flow<AccountBalance?>
    suspend fun getAccountDeletionEligibility(accountId: Long): AccountDeletionEligibility
    suspend fun countActiveAccounts(): Int
    suspend fun insertAccount(account: Account): Long
    suspend fun updateAccount(account: Account)
    suspend fun deleteAccountIfUnused(accountId: Long): Boolean
    suspend fun deleteAccount(account: Account)
}
