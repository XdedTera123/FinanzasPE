package pe.finanzaspe.app.data.local.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import pe.finanzaspe.app.data.local.entity.AccountEntity
import pe.finanzaspe.app.data.local.entity.MovementEntity
import pe.finanzaspe.app.domain.review.YapeNotification
import pe.finanzaspe.app.notifications.toMessage
import pe.finanzaspe.app.notifications.toSuggestion
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReviewDaoTest {
    private lateinit var db: FinanzasDatabase
    private val dao get() = db.reviewDao()

    @Before
    fun setUp() = runTest {
        val context: Context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, FinanzasDatabase::class.java).allowMainThreadQueries().build()
        FinanzasDatabase.defaultCategories().forEach { db.categoryDao().insertCategory(it) }
        db.accountDao().insertAccount(AccountEntity(name = "BCP débito", type = "BANK", initialBalanceCents = 0))
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun repeatedNotificationIsIgnored() = runTest {
        assertTrue(add("a", 100))
        assertFalse(add("a", 100))
        assertEquals(1, dao.suggestionsOnce().size)
    }

    @Test
    fun approvingTwiceCreatesOneMovementWithNoteAndUnclassified() = runTest {
        add("a", 100)
        val id = dao.suggestionsOnce().single().id
        dao.setNote(id, "almuerzo")
        dao.approve(listOf(id))
        dao.approve(listOf(id))
        val saved = dao.movementsOnce().single()
        assertEquals("almuerzo", saved.note)
        assertEquals("NOTIFICATION", saved.origin)
        assertEquals(dao.unclassifiedId(), saved.categoryId)
    }

    @Test
    fun groupIsAllOrNothing() = runTest {
        add("a", 100)
        add("b", 200, sender = "Luis")
        val ids = dao.suggestionsOnce().map { it.id }
        dao.discard(listOf(ids[1]))
        assertTrue(runCatching { dao.approve(ids) }.isFailure)
        assertEquals(0, dao.movementsOnce().size)
    }

    @Test
    fun incomeCannotUseExpenseCategory() = runTest {
        add("a", 100)
        val food = db.categoryDao().getAllCategories().first().first { it.name == "Comida" }.id
        val id = dao.suggestionsOnce().single().id
        assertTrue(runCatching { dao.assignCategory(listOf(id), food) }.isFailure)
    }

    @Test
    fun twoYapesOfSameAmountStayAsTwo() = runTest {
        add("a", 100)
        add("b", 100)
        dao.approve(dao.suggestionsOnce().map { it.id })
        assertEquals(2, dao.movementsOnce().size)
    }

    @Test
    fun yapeAndBcpForSameMoneyAreMergedAutomatically() = runTest {
        add("a", 100)
        addBcp("bcp-1", 100)
        assertEquals(1, dao.autoMerge())
        dao.approve(dao.suggestionsOnce().map { it.id })
        assertEquals(1, dao.movementsOnce().size)
    }

    @Test
    fun noticeEqualToManualMovementIsMergedWhenItArrives() = runTest {
        dao.insertMovement(
            MovementEntity(
                type = "INCOME", amountCents = 100, description = "A mano", categoryId = dao.unclassifiedId()!!,
                accountId = dao.mainAccountId()!!, paymentMethod = "", origin = "MANUAL",
                movementDate = 1_765_000_000_000, createdAt = 1
            )
        )
        add("a", 100)
        assertEquals("MERGED", dao.suggestionsOnce().single().status)
        assertEquals(1, dao.movementsOnce().size)
    }

    @Test
    fun recoveredNoticeIsNotMergedAgain() = runTest {
        add("a", 100)
        addBcp("bcp-1", 100)
        dao.autoMerge()
        dao.recover(dao.suggestionsOnce().single { it.status == "MERGED" }.id)
        assertEquals(0, dao.autoMerge())
        dao.approve(dao.suggestionsOnce().map { it.id })
        assertEquals(2, dao.movementsOnce().size)
    }

    @Test
    fun discardBeforeOnlyTouchesOlderPendingAndCanBeRecovered() = runTest {
        add("old", 100)
        val recent = YapeNotification("yape:new", "Luis", 200, 1_765_000_000_000 + 86_400_000L * 5)
        dao.addNotification(recent.toMessage(), recent.toSuggestion())
        assertEquals(1, dao.discardBefore(1_765_000_000_000 + 86_400_000L))
        val old = dao.suggestionsOnce().single { it.gmailMessageId == "yape:old" }
        assertEquals("DISCARDED", old.status)
        assertEquals("PENDING", dao.suggestionsOnce().single { it.gmailMessageId == "yape:new" }.status)
        dao.recover(old.id)
        assertEquals("PENDING", dao.suggestion(old.id)!!.status)
    }

    @Test
    fun resetPendingEmailsKeepsApprovedAndYape() = runTest {
        add("y1", 100)
        addBcp("bcp-pend", 500)
        addBcp("bcp-ok", 900)
        dao.approve(listOf(dao.suggestionsOnce().single { it.gmailMessageId == "bcp-ok" }.id))
        assertEquals(1, dao.resetPendingEmails())
        val left = dao.suggestionsOnce().map { it.gmailMessageId }.toSet()
        assertEquals(setOf("yape:y1", "bcp-ok"), left)
        assertEquals(1, dao.movementsOnce().size)
    }

    private suspend fun addBcp(id: String, cents: Long) {
        val notice = YapeNotification(id, "Transferencia", cents, 1_765_000_120_000)
        db.gmailDao().insertProcessedMessage(notice.toMessage())
        db.gmailDao().insertSuggestion(notice.toSuggestion().copy(financialInstitution = "BCP"))
    }

    @Test
    fun approvedCategoryIsSuggestedNextTime() = runTest {
        add("a", 100)
        val salary = db.categoryDao().getAllCategories().first().first { it.name == "Sueldo" }.id
        val id = dao.suggestionsOnce().single().id
        dao.assignCategory(listOf(id), salary)
        dao.approve(listOf(id))
        add("b", 900)
        assertEquals(salary, dao.suggestionsOnce().last().suggestedCategoryId)
    }

    private suspend fun add(id: String, cents: Long, sender: String = "Ana"): Boolean {
        val notice = YapeNotification("yape:$id", sender, cents, 1_765_000_000_000)
        return dao.addNotification(notice.toMessage(), notice.toSuggestion())
    }
}
