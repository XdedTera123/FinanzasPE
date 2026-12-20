package pe.finanzaspe.app.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import pe.finanzaspe.app.data.local.entity.AccountEntity
import pe.finanzaspe.app.data.local.entity.CategoryEntity
import pe.finanzaspe.app.data.local.entity.GmailProcessedMessageEntity
import pe.finanzaspe.app.data.local.entity.GmailTransactionSuggestionEntity
import pe.finanzaspe.app.data.local.entity.MerchantCategoryRuleEntity
import pe.finanzaspe.app.data.local.entity.MovementEntity
import kotlinx.coroutines.flow.Flow

data class AccountBalanceRow(
    val accountId: Long,
    val name: String,
    val type: String,
    val initialBalanceCents: Long,
    val currency: String,
    val active: Boolean,
    val incomeCents: Long,
    val expenseCents: Long,
    val movementCount: Int
)

data class GmailSuggestionRow(
    @Embedded val suggestion: GmailTransactionSuggestionEntity,
    val emailReceivedAt: Long
)

@Dao
interface MovementDao {
    @Query("SELECT * FROM movements WHERE accountId IN (SELECT id FROM accounts WHERE active = 1) ORDER BY movementDate DESC, id DESC")
    fun getAllMovements(): Flow<List<MovementEntity>>

    @Query("SELECT * FROM movements WHERE id = :id")
    fun getMovementById(id: Long): Flow<MovementEntity?>

    @Query("SELECT * FROM movements WHERE movementDate BETWEEN :startDate AND :endDate AND accountId IN (SELECT id FROM accounts WHERE active = 1) ORDER BY movementDate DESC")
    fun getMovementsByMonth(startDate: Long, endDate: Long): Flow<List<MovementEntity>>

    @Query("SELECT * FROM movements WHERE type = :type ORDER BY movementDate DESC, id DESC")
    fun getMovementsByType(type: String): Flow<List<MovementEntity>>

    @Query("SELECT * FROM movements WHERE categoryId = :categoryId ORDER BY movementDate DESC, id DESC")
    fun getMovementsByCategory(categoryId: Long): Flow<List<MovementEntity>>

    @Query("SELECT * FROM movements WHERE accountId = :accountId ORDER BY movementDate DESC, id DESC")
    fun getMovementsByAccount(accountId: Long): Flow<List<MovementEntity>>

    @Query(
        """
        SELECT m.* FROM movements m
        INNER JOIN categories c ON c.id = m.categoryId
        INNER JOIN accounts a ON a.id = m.accountId
        WHERE a.active = 1
          AND (:type IS NULL OR m.type = :type)
          AND (:accountId IS NULL OR m.accountId = :accountId)
          AND (:categoryId IS NULL OR m.categoryId = :categoryId)
          AND (:startDate IS NULL OR m.movementDate >= :startDate)
          AND (:endDate IS NULL OR m.movementDate <= :endDate)
          AND (
            :searchQuery = ''
            OR m.description LIKE '%' || :searchQuery || '%'
            OR m.paymentMethod LIKE '%' || :searchQuery || '%'
            OR c.name LIKE '%' || :searchQuery || '%'
            OR a.name LIKE '%' || :searchQuery || '%'
          )
        ORDER BY m.movementDate DESC, m.id DESC
        """
    )
    fun getFilteredMovements(
        type: String?,
        accountId: Long?,
        categoryId: Long?,
        startDate: Long?,
        endDate: Long?,
        searchQuery: String
    ): Flow<List<MovementEntity>>

    @Query("SELECT COUNT(*) FROM movements WHERE categoryId = :categoryId")
    suspend fun countMovementsByCategory(categoryId: Long): Int

    @Query("SELECT COUNT(*) FROM movements WHERE accountId = :accountId")
    suspend fun countMovementsByAccount(accountId: Long): Int

    @Insert
    suspend fun insertMovement(entity: MovementEntity): Long

    @Update
    suspend fun updateMovement(entity: MovementEntity)

    @Delete
    suspend fun deleteMovement(entity: MovementEntity)
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY active DESC, name")
    fun getAllCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE active = 1 ORDER BY name")
    fun getActiveCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE active = 1 AND (type = :type OR type = 'BOTH') ORDER BY name")
    fun getCategoriesByType(type: String): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE id = :categoryId LIMIT 1")
    suspend fun getCategoryById(categoryId: Long): CategoryEntity?

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun countCategories(): Int

    @Query("SELECT COUNT(*) FROM movements WHERE categoryId = :categoryId")
    suspend fun countMovementsByCategory(categoryId: Long): Int

    @Query(
        """
        SELECT COUNT(*) FROM gmail_transaction_suggestions
        WHERE suggestedCategoryId = :categoryId
        AND status IN ('PENDING', 'NEEDS_REVIEW', 'UNSUPPORTED_CURRENCY', 'POSSIBLE_DUPLICATE')
        """
    )
    suspend fun countPendingGmailSuggestionsByCategory(categoryId: Long): Int

    @Query("SELECT COUNT(*) FROM merchant_category_rules WHERE categoryId = :categoryId")
    suspend fun countMerchantRulesByCategory(categoryId: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCategory(entity: CategoryEntity): Long

    @Update
    suspend fun updateCategory(entity: CategoryEntity)

    @Delete
    suspend fun deleteCategory(entity: CategoryEntity)

    @Query("DELETE FROM categories WHERE id = :categoryId")
    suspend fun deleteCategoryById(categoryId: Long): Int

    @Transaction
    suspend fun deleteCategoryIfUnused(categoryId: Long): Boolean {
        getCategoryById(categoryId) ?: return false
        val hasDependencies =
            countMovementsByCategory(categoryId) > 0 ||
                countPendingGmailSuggestionsByCategory(categoryId) > 0 ||
                countMerchantRulesByCategory(categoryId) > 0
        if (hasDependencies) return false
        return deleteCategoryById(categoryId) == 1
    }
}

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts ORDER BY active DESC, name")
    fun getAllAccounts(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts WHERE active = 1 ORDER BY name")
    fun getActiveAccounts(): Flow<List<AccountEntity>>

    @Query("SELECT COUNT(*) FROM accounts")
    suspend fun countAccounts(): Int

    @Query("SELECT COUNT(*) FROM accounts WHERE active = 1")
    suspend fun countActiveAccounts(): Int

    @Query(
        """
        SELECT
            a.id AS accountId,
            a.name AS name,
            a.type AS type,
            a.initialBalanceCents AS initialBalanceCents,
            a.currency AS currency,
            a.active AS active,
            COALESCE(SUM(CASE WHEN m.confirmed = 1 AND m.type = 'INCOME' THEN m.amountCents ELSE 0 END), 0) AS incomeCents,
            COALESCE(SUM(CASE WHEN m.confirmed = 1 AND m.type = 'EXPENSE' THEN m.amountCents ELSE 0 END), 0) AS expenseCents,
            COUNT(m.id) AS movementCount
        FROM accounts a
        LEFT JOIN movements m ON m.accountId = a.id
        GROUP BY a.id
        ORDER BY a.active DESC, a.name
        """
    )
    fun getAccountBalances(): Flow<List<AccountBalanceRow>>

    @Query(
        """
        SELECT
            a.id AS accountId,
            a.name AS name,
            a.type AS type,
            a.initialBalanceCents AS initialBalanceCents,
            a.currency AS currency,
            a.active AS active,
            COALESCE(SUM(CASE WHEN m.confirmed = 1 AND m.type = 'INCOME' THEN m.amountCents ELSE 0 END), 0) AS incomeCents,
            COALESCE(SUM(CASE WHEN m.confirmed = 1 AND m.type = 'EXPENSE' THEN m.amountCents ELSE 0 END), 0) AS expenseCents,
            COUNT(m.id) AS movementCount
        FROM accounts a
        LEFT JOIN movements m ON m.accountId = a.id
        WHERE a.id = :accountId
        GROUP BY a.id
        """
    )
    fun getAccountBalanceById(accountId: Long): Flow<AccountBalanceRow?>

    @Query(
        """
        SELECT
            a.id AS accountId,
            a.name AS name,
            a.type AS type,
            a.initialBalanceCents AS initialBalanceCents,
            a.currency AS currency,
            a.active AS active,
            COALESCE(SUM(CASE WHEN m.confirmed = 1 AND m.type = 'INCOME' THEN m.amountCents ELSE 0 END), 0) AS incomeCents,
            COALESCE(SUM(CASE WHEN m.confirmed = 1 AND m.type = 'EXPENSE' THEN m.amountCents ELSE 0 END), 0) AS expenseCents,
            COUNT(m.id) AS movementCount
        FROM accounts a
        LEFT JOIN movements m ON m.accountId = a.id
        WHERE a.id = :accountId
        GROUP BY a.id
        """
    )
    suspend fun getAccountBalanceByIdOnce(accountId: Long): AccountBalanceRow?

    @Query("SELECT COUNT(*) FROM movements WHERE accountId = :accountId")
    suspend fun countMovementsByAccount(accountId: Long): Int

    @Query(
        """
        SELECT COUNT(*) FROM gmail_transaction_suggestions
        WHERE suggestedAccountId = :accountId
        AND status IN ('PENDING', 'NEEDS_REVIEW', 'UNSUPPORTED_CURRENCY', 'POSSIBLE_DUPLICATE')
        """
    )
    suspend fun countPendingGmailSuggestionsByAccount(accountId: Long): Int

    @Query("SELECT COUNT(*) FROM merchant_category_rules WHERE accountId = :accountId")
    suspend fun countMerchantRulesByAccount(accountId: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAccount(entity: AccountEntity): Long

    @Update
    suspend fun updateAccount(entity: AccountEntity)

    @Delete
    suspend fun deleteAccount(entity: AccountEntity)

    @Query("DELETE FROM accounts WHERE id = :accountId")
    suspend fun deleteAccountById(accountId: Long): Int

    @Transaction
    suspend fun deleteAccountIfUnused(accountId: Long): Boolean {
        val balance = getAccountBalanceByIdOnce(accountId) ?: return false
        val currentBalance = balance.initialBalanceCents + balance.incomeCents - balance.expenseCents
        val hasDependencies = currentBalance != 0L ||
            countMovementsByAccount(accountId) > 0 ||
            countPendingGmailSuggestionsByAccount(accountId) > 0 ||
            countMerchantRulesByAccount(accountId) > 0
        if (hasDependencies) return false
        return deleteAccountById(accountId) == 1
    }
}

@Dao
interface GmailDao {
    @Query("SELECT * FROM gmail_processed_messages WHERE gmailMessageId = :id")
    suspend fun getProcessedMessage(id: String): GmailProcessedMessageEntity?

    @Query("SELECT * FROM gmail_transaction_suggestions WHERE id = :id")
    suspend fun getSuggestionByIdOnce(id: Long): GmailTransactionSuggestionEntity?

    @Query("SELECT * FROM gmail_transaction_suggestions")
    suspend fun getSuggestionsOnce(): List<GmailTransactionSuggestionEntity>

    @Query("SELECT s.*, p.receivedAt AS emailReceivedAt FROM gmail_transaction_suggestions s INNER JOIN gmail_processed_messages p ON p.gmailMessageId = s.gmailMessageId WHERE s.status IN ('PENDING', 'NEEDS_REVIEW', 'UNSUPPORTED_CURRENCY', 'POSSIBLE_DUPLICATE') ORDER BY s.createdAt DESC, s.id DESC")
    fun getPendingSuggestions(): Flow<List<GmailSuggestionRow>>

    @Query("SELECT * FROM gmail_transaction_suggestions ORDER BY createdAt DESC, id DESC")
    fun getSuggestions(): Flow<List<GmailTransactionSuggestionEntity>>

    @Query("SELECT * FROM merchant_category_rules WHERE normalizedMerchant = :merchant LIMIT 1")
    suspend fun getRuleForMerchant(merchant: String): MerchantCategoryRuleEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertProcessedMessage(entity: GmailProcessedMessageEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSuggestion(entity: GmailTransactionSuggestionEntity): Long

    @Update
    suspend fun updateProcessedMessage(entity: GmailProcessedMessageEntity)

    @Update
    suspend fun updateSuggestion(entity: GmailTransactionSuggestionEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRule(entity: MerchantCategoryRuleEntity): Long

    @Update
    suspend fun updateRule(entity: MerchantCategoryRuleEntity)

    @Query("DELETE FROM gmail_transaction_suggestions WHERE status = 'DISCARDED'")
    suspend fun deleteDiscardedSuggestions(): Int

    @Query("DELETE FROM gmail_processed_messages")
    suspend fun deleteProcessedHistory(): Int

    @Query(
        """
        DELETE FROM gmail_processed_messages
        WHERE gmailMessageId IN (
            SELECT gmailMessageId FROM gmail_transaction_suggestions
            WHERE status IN ('PENDING', 'NEEDS_REVIEW', 'UNSUPPORTED_CURRENCY', 'POSSIBLE_DUPLICATE')
        )
        """
    )
    suspend fun deleteProcessedMessagesForPendingSuggestions(): Int

    @Transaction
    suspend fun confirmSuggestion(suggestionId: Long, movement: MovementEntity, merchantRule: MerchantCategoryRuleEntity?): Long {
        val suggestion = getSuggestionByIdOnce(suggestionId) ?: error("Sugerencia inexistente")
        suggestion.generatedMovementId?.let { return it }
        require(suggestion.status == "PENDING" || suggestion.status == "NEEDS_REVIEW") { "La sugerencia ya no esta pendiente" }
        val movementId = insertMovementForGmail(movement)
        updateSuggestion(
            suggestion.copy(
                status = "CONFIRMED",
                generatedMovementId = movementId,
                updatedAt = System.currentTimeMillis()
            )
        )
        if (merchantRule != null) {
            val existing = getRuleForMerchant(merchantRule.normalizedMerchant)
            if (existing == null) {
                insertRule(merchantRule)
            } else {
                updateRule(
                    existing.copy(
                        categoryId = merchantRule.categoryId,
                        accountId = merchantRule.accountId,
                        timesConfirmed = existing.timesConfirmed + 1,
                        updatedAt = merchantRule.updatedAt
                    )
                )
            }
        }
        return movementId
    }

    @Insert
    suspend fun insertMovementForGmail(entity: MovementEntity): Long
}
