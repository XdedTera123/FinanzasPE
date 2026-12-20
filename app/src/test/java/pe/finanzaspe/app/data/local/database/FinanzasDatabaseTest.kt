package pe.finanzaspe.app.data.local.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import pe.finanzaspe.app.data.local.entity.AccountEntity
import pe.finanzaspe.app.data.local.entity.CategoryEntity
import pe.finanzaspe.app.data.local.entity.GmailProcessedMessageEntity
import pe.finanzaspe.app.data.local.entity.GmailTransactionSuggestionEntity
import pe.finanzaspe.app.data.local.entity.MerchantCategoryRuleEntity
import pe.finanzaspe.app.data.local.entity.MovementEntity
import pe.finanzaspe.app.util.DateUtils
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FinanzasDatabaseTest {
    private lateinit var database: FinanzasDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, FinanzasDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun movementDao_insertsQueriesUpdatesAndDeletesMovement() = runTest {
        val categoryId = insertCategory()
        val accountId = insertAccount()
        val movement = movement(categoryId = categoryId, accountId = accountId)

        val id = database.movementDao().insertMovement(movement)
        assertEquals(1, database.movementDao().getAllMovements().first().size)

        database.movementDao().updateMovement(movement.copy(id = id, amountCents = 1500))
        assertEquals(1500L, database.movementDao().getMovementById(id).first()?.amountCents)

        database.movementDao().deleteMovement(movement.copy(id = id, amountCents = 1500))
        assertEquals(0, database.movementDao().getAllMovements().first().size)
    }

    @Test
    fun accountDao_deletesEmptyZeroBalanceAccount() = runTest {
        val accountId = database.accountDao().insertAccount(AccountEntity(name = "fwqfqw", type = "BANK", initialBalanceCents = 0))

        val deleted = database.accountDao().deleteAccountIfUnused(accountId)

        assertEquals(true, deleted)
        assertEquals(0, database.accountDao().countAccounts())
    }

    @Test
    fun accountDao_doesNotCascadeDeleteMovements() = runTest {
        val categoryId = insertCategory()
        val accountId = insertAccount()
        database.movementDao().insertMovement(movement(categoryId = categoryId, accountId = accountId))

        val deleted = database.accountDao().deleteAccountIfUnused(accountId)

        assertEquals(false, deleted)
        assertTrue(database.movementDao().getMovementsByAccount(accountId).first().isNotEmpty())
    }

    @Test
    fun categoryDao_deletesUnusedCategory() = runTest {
        val categoryId = insertCategory()

        val deleted = database.categoryDao().deleteCategoryIfUnused(categoryId)

        assertTrue(deleted)
        assertEquals(0, database.categoryDao().countCategories())
    }

    @Test
    fun categoryDao_doesNotCascadeDeleteMovements() = runTest {
        val categoryId = insertCategory()
        val accountId = insertAccount()
        database.movementDao().insertMovement(movement(categoryId = categoryId, accountId = accountId))

        val deleted = database.categoryDao().deleteCategoryIfUnused(categoryId)

        assertEquals(false, deleted)
        assertTrue(database.movementDao().getMovementsByCategory(categoryId).first().isNotEmpty())
    }

    @Test
    fun categoryDao_blocksDeleteWhenUsedByPendingGmailSuggestion() = runTest {
        val categoryId = insertCategory()
        insertGmailSuggestion("pending-category", "PENDING", suggestedCategoryId = categoryId)

        assertEquals(false, database.categoryDao().deleteCategoryIfUnused(categoryId))
    }

    @Test
    fun categoryDao_blocksDeleteWhenUsedByMerchantRule() = runTest {
        val categoryId = insertCategory()
        database.gmailDao().insertRule(
            MerchantCategoryRuleEntity(
                normalizedMerchant = "comercio",
                categoryId = categoryId,
                accountId = null,
                timesConfirmed = 1,
                updatedAt = 1
            )
        )

        assertEquals(false, database.categoryDao().deleteCategoryIfUnused(categoryId))
    }

    @Test
    fun movementDao_filtersByMonthTypeCategoryAndAccount() = runTest {
        val categoryId = insertCategory()
        val accountId = insertAccount()
        val february = DateUtils.monthRange(2026, 2)
        val march = DateUtils.monthRange(2026, 3)
        database.movementDao().insertMovement(
            movement(categoryId = categoryId, accountId = accountId, movementDate = february.first, type = "EXPENSE")
        )
        database.movementDao().insertMovement(
            movement(categoryId = categoryId, accountId = accountId, movementDate = march.first, type = "INCOME")
        )

        assertEquals(1, database.movementDao().getMovementsByMonth(february.first, february.second).first().size)
        assertEquals(1, database.movementDao().getMovementsByType("INCOME").first().size)
        assertEquals(2, database.movementDao().getMovementsByCategory(categoryId).first().size)
        assertEquals(2, database.movementDao().getMovementsByAccount(accountId).first().size)
    }

    @Test
    fun accountBalances_includeConfirmedTotalsAndMovementCounts() = runTest {
        val categoryId = insertCategory()
        val accountId = insertAccount()
        database.movementDao().insertMovement(movement(categoryId = categoryId, accountId = accountId, type = "INCOME"))
        database.movementDao().insertMovement(movement(categoryId = categoryId, accountId = accountId, type = "EXPENSE"))
        database.movementDao().insertMovement(
            movement(categoryId = categoryId, accountId = accountId, type = "INCOME").copy(confirmed = false, amountCents = 5000)
        )

        val balance = database.accountDao().getAccountBalances().first().first()
        assertEquals(1000L, balance.incomeCents)
        assertEquals(1000L, balance.expenseCents)
        assertEquals(3, balance.movementCount)
    }

    @Test
    fun movementDao_filtersByTextAndCombinations() = runTest {
        val foodId = insertCategory()
        val salaryId = database.categoryDao().insertCategory(CategoryEntity(name = "Sueldo", type = "INCOME", icon = "income"))
        val cashId = insertAccount()
        val bankId = database.accountDao().insertAccount(AccountEntity(name = "Banco", type = "BANK", initialBalanceCents = 0))
        val february = DateUtils.monthRange(2026, 2)
        database.movementDao().insertMovement(
            movement(categoryId = foodId, accountId = cashId, movementDate = february.first, type = "EXPENSE")
                .copy(description = "Menu", paymentMethod = "Tarjeta")
        )
        database.movementDao().insertMovement(
            movement(categoryId = salaryId, accountId = bankId, movementDate = february.second, type = "INCOME")
                .copy(description = "Pago mensual", paymentMethod = "Transferencia")
        )

        assertEquals(1, filtered(type = "EXPENSE").size)
        assertEquals(1, filtered(accountId = bankId).size)
        assertEquals(1, filtered(categoryId = foodId).size)
        assertEquals(2, filtered(startDate = february.first, endDate = february.second).size)
        assertEquals(1, filtered(searchQuery = "menu").size)
        assertEquals(1, filtered(searchQuery = "sueldo").size)
        assertEquals(1, filtered(searchQuery = "banco").size)
        assertEquals(1, filtered(type = "EXPENSE", accountId = cashId, categoryId = foodId, searchQuery = "tarjeta").size)
    }

    @Test
    fun defaultLikeData_usesUniqueKeysToAvoidDuplicates() = runTest {
        val first = database.categoryDao().insertCategory(CategoryEntity(name = "Comida", type = "EXPENSE", icon = "category"))
        val second = database.categoryDao().insertCategory(CategoryEntity(name = "Comida", type = "EXPENSE", icon = "category"))
        val accountFirst = database.accountDao().insertAccount(AccountEntity(name = "Efectivo", type = "CASH", initialBalanceCents = 0))
        val accountSecond = database.accountDao().insertAccount(AccountEntity(name = "Efectivo", type = "CASH", initialBalanceCents = 0))

        assertEquals(1, first)
        assertEquals(-1, second)
        assertEquals(1, accountFirst)
        assertEquals(-1, accountSecond)
    }

    @Test
    fun gmailDao_preservesSuggestionAmountCents() = runTest {
        database.gmailDao().insertProcessedMessage(
            GmailProcessedMessageEntity(
                gmailMessageId = "gmail-amount",
                threadId = null,
                sender = "sender@example.test",
                subject = "Compra sintetica",
                receivedAt = 1000,
                processedAt = 1000,
                parserId = "test",
                processingStatus = "DETECTED",
                contentFingerprint = "fingerprint",
                detectedSuggestionId = null,
                failureReason = null
            )
        )
        val id = database.gmailDao().insertSuggestion(
            GmailTransactionSuggestionEntity(
                gmailMessageId = "gmail-amount",
                detectedType = "EXPENSE",
                amountCents = 2590,
                currency = "PEN",
                merchant = "Comercio",
                financialInstitution = null,
                description = "Compra",
                transactionDate = 1000,
                suggestedCategoryId = null,
                suggestedAccountId = null,
                paymentMethod = "Tarjeta",
                confidence = 90,
                status = "PENDING",
                generatedMovementId = null,
                createdAt = 1000,
                updatedAt = null
            )
        )

        assertEquals(2590L, database.gmailDao().getSuggestionByIdOnce(id)?.amountCents)
    }

    @Test
    fun gmailDao_reprocessPendingDeletesOnlyPendingProcessedMessages() = runTest {
        insertGmailSuggestion("pending", "PENDING")
        insertGmailSuggestion("confirmed", "CONFIRMED")

        assertEquals(1, database.gmailDao().deleteProcessedMessagesForPendingSuggestions())

        assertEquals(null, database.gmailDao().getProcessedMessage("pending"))
        assertEquals(null, database.gmailDao().getSuggestionByIdOnce(1))
        assertEquals("CONFIRMED", database.gmailDao().getSuggestionByIdOnce(2)?.status)
    }

    private suspend fun insertCategory(): Long {
        return database.categoryDao().insertCategory(CategoryEntity(name = "Comida", type = "EXPENSE", icon = "category"))
    }

    private suspend fun insertAccount(): Long {
        return database.accountDao().insertAccount(AccountEntity(name = "Efectivo", type = "CASH", initialBalanceCents = 0))
    }

    private suspend fun filtered(
        type: String? = null,
        accountId: Long? = null,
        categoryId: Long? = null,
        startDate: Long? = null,
        endDate: Long? = null,
        searchQuery: String = ""
    ): List<MovementEntity> {
        return database.movementDao()
            .getFilteredMovements(type, accountId, categoryId, startDate, endDate, searchQuery)
            .first()
    }

    private fun movement(
        categoryId: Long,
        accountId: Long,
        movementDate: Long = 1,
        type: String = "EXPENSE"
    ) = MovementEntity(
        type = type,
        amountCents = 1000,
        description = "",
        categoryId = categoryId,
        accountId = accountId,
        paymentMethod = "Manual",
        origin = "MANUAL",
        confirmed = true,
        movementDate = movementDate,
        createdAt = 1
    )

    private suspend fun insertGmailSuggestion(
        messageId: String,
        status: String,
        suggestedCategoryId: Long? = null
    ) {
        database.gmailDao().insertProcessedMessage(
            GmailProcessedMessageEntity(
                gmailMessageId = messageId,
                threadId = null,
                sender = null,
                subject = null,
                receivedAt = 1000,
                processedAt = 1000,
                parserId = "test",
                processingStatus = "DETECTED",
                contentFingerprint = null,
                detectedSuggestionId = null,
                failureReason = null
            )
        )
        database.gmailDao().insertSuggestion(
            GmailTransactionSuggestionEntity(
                gmailMessageId = messageId,
                detectedType = "EXPENSE",
                amountCents = 2590,
                currency = "PEN",
                merchant = "Comercio",
                financialInstitution = null,
                description = "Compra",
                transactionDate = 1000,
                suggestedCategoryId = suggestedCategoryId,
                suggestedAccountId = null,
                paymentMethod = "Tarjeta",
                confidence = 90,
                status = status,
                generatedMovementId = null,
                createdAt = 1000,
                updatedAt = null
            )
        )
    }
}
