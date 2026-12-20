package pe.finanzaspe.app.domain.review

import pe.finanzaspe.app.domain.gmail.GmailTransactionSuggestion
import pe.finanzaspe.app.domain.model.Category
import pe.finanzaspe.app.domain.model.Movement
import pe.finanzaspe.app.presentation.dashboard.parseBalance
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewRulesTest {
    private val zone = ZoneId.systemDefault()

    @Test
    fun yapeAndBcpWithinTenMinutesAreFlaggedOnce() {
        val pairs = find(suggestion(1, "YAPE", "13:27"), suggestion(2, "BCP", "13:36", merchant = null))
        assertEquals(1, pairs.size)
        assertEquals(2L, pairs.single().suggestionId)
        assertTrue(find(suggestion(1, "YAPE", "13:27"), suggestion(2, "BCP", "13:38")).isEmpty())
    }

    @Test
    fun twoNoticesFromTheSameSourceAreTwoOperations() {
        assertTrue(find(suggestion(1, "BCP", "10:00"), suggestion(2, "BCP", "10:01")).isEmpty())
        assertTrue(find(suggestion(1, "YAPE", "10:00"), suggestion(2, "YAPE", "10:00")).isEmpty())
    }

    @Test
    fun differentAmountOrTypeIsNotDuplicate() {
        assertTrue(find(suggestion(1, "YAPE", "10:00"), suggestion(2, "BCP", "10:01", cents = 999)).isEmpty())
        assertTrue(find(suggestion(1, "YAPE", "10:00"), suggestion(2, "BCP", "10:01", type = "EXPENSE")).isEmpty())
    }

    @Test
    fun manualMovementOnSameDayIsFlagged() {
        val manual = movement(5, "2026-12-03T00:00", "INCOME", 1240)
        assertEquals(1, DuplicateDetector.find(listOf(suggestion(1, "YAPE", "18:00")), listOf(manual), emptySet()).size)
    }

    @Test
    fun approvedMovementIsComparedAndDistinctPairIsRemembered() {
        val approved = suggestion(1, "YAPE", "10:00").copy(status = "CONFIRMED", generatedMovementId = 9)
        val saved = movement(9, "2026-12-03T10:00", "INCOME", 1240).copy(origin = "NOTIFICATION")
        val all = listOf(approved, suggestion(2, "BCP", "10:05"))
        val pair = DuplicateDetector.find(all, listOf(saved), emptySet()).single()
        assertEquals("s:1|s:2", pair.key)
        assertTrue(DuplicateDetector.find(all, listOf(saved), setOf(pair.key)).isEmpty())
    }

    @Test
    fun readsOperationNumber() {
        assertEquals("111222", DuplicateDetector.operationNumber("Número de operación 111222 Fecha"))
        assertEquals("333444", DuplicateDetector.operationNumber("Nro de operación: 333444"))
        assertNull(DuplicateDetector.operationNumber("WhatsApp 900000000"))
    }

    @Test
    fun readsYapeAmountsAndIgnoresOthers() {
        val text = "Ana Per* te envió un pago por S/ 12.4. El cód. de seguridad es: 111"
        val parsed = yape(text)!!
        assertEquals("Ana Per*", parsed.sender)
        assertEquals(1240L, parsed.amountCents)
        assertEquals(4700L, yape("Ana Per* te envió un pago por S/ 47. El cód. de seguridad es: 222")!!.amountCents)
        assertEquals(125050L, yape("Yape! Ana Per* te envió un pago por S/ 1,250.50")!!.amountCents)
        assertEquals(parsed.id, yape(text)!!.id)
        assertNotEquals(parsed.id, yape(text.replace("111", "222"))!!.id)
        assertNull(yape("50% de descuento por S/ 12"))
        assertNull(YapeNotificationParser.parse("otra.app", text, 1_000))
    }

    @Test
    fun weekComparesTheSameDays() {
        val today = LocalDate.parse("2026-12-03")
        val list = listOf(
            movement(1, "2026-11-30T10:00", "EXPENSE", 4000),
            movement(2, "2026-12-03T10:00", "EXPENSE", 1000),
            movement(3, "2026-11-23T10:00", "EXPENSE", 3000),
            movement(4, "2026-11-28T10:00", "EXPENSE", 9000),
            movement(5, "2026-12-01T10:00", "INCOME", 7000)
        )
        val week = summarizePeriod(PeriodMode.WEEK, 0, list, listOf(Category(1, "Comida", "EXPENSE")), today)
        assertEquals(LocalDate.parse("2026-11-30"), week.start)
        assertEquals(5000L, week.expenseCents)
        assertEquals(7000L, week.incomeCents)
        assertEquals(3000L, week.previousExpenseCents)
        assertEquals(4000L, week.bars.first().expenseCents)
        assertEquals("Comida", week.categories.single().categoryName)
        val past = summarizePeriod(PeriodMode.WEEK, -1, list, emptyList(), today)
        assertEquals(12000L, past.expenseCents)
    }

    @Test
    fun monthBarsCoverEveryExpense() {
        val list = listOf(
            movement(1, "2026-12-01T10:00", "EXPENSE", 100),
            movement(2, "2026-12-31T10:00", "EXPENSE", 200),
            movement(3, "2026-11-30T10:00", "EXPENSE", 900)
        )
        val month = summarizePeriod(PeriodMode.MONTH, 0, list, emptyList(), LocalDate.parse("2026-12-31"))
        assertEquals(300L, month.expenseCents)
        assertEquals(month.expenseCents, month.bars.sumOf { it.expenseCents })
        assertEquals(900L, month.previousExpenseCents)
    }

    @Test
    fun balanceOnlyUsesWhatHappenedLater() {
        val anchor = BalanceAnchor(10_000, millis("2026-12-03T12:00"))
        val list = listOf(
            movement(1, "2026-12-03T11:00", "EXPENSE", 500),
            movement(2, "2026-12-03T13:00", "EXPENSE", 700),
            movement(3, "2026-12-04T00:00", "INCOME", 2000),
            movement(4, "2026-12-03T00:00", "EXPENSE", 300).copy(createdAt = millis("2026-12-03T14:00")),
            movement(5, "2026-12-03T00:00", "EXPENSE", 900).copy(createdAt = millis("2026-12-03T09:00"))
        )
        assertEquals(11_000L, estimatedBalance(anchor, list))
    }

    @Test
    fun balanceFromStartOfDayCountsEverythingThatDay() {
        val anchor = BalanceAnchor(10_000, millis("2026-12-01T00:00"))
        val list = listOf(
            movement(1, "2026-11-30T22:00", "EXPENSE", 500),
            movement(2, "2026-12-01T08:00", "EXPENSE", 700),
            movement(3, "2026-12-01T00:00", "INCOME", 2000).copy(createdAt = millis("2026-12-19T10:00"))
        )
        assertEquals(11_300L, estimatedBalance(anchor, list))
    }

    @Test
    fun balanceCanBeZeroButNotText() {
        assertEquals(0L, parseBalance("0.00"))
        assertEquals(1050L, parseBalance("10.5"))
        assertNull(parseBalance("abc"))
        assertNull(parseBalance(""))
    }

    private fun yape(text: String) =
        YapeNotificationParser.parse(YapeNotificationParser.PACKAGE_NAME, text, millis("2026-12-03T10:00"))

    private fun find(vararg items: GmailTransactionSuggestion) =
        DuplicateDetector.find(items.toList(), emptyList(), emptySet())

    private fun millis(value: String) = LocalDateTime.parse(value).atZone(zone).toInstant().toEpochMilli()

    private fun suggestion(
        id: Long, source: String, time: String, merchant: String? = "Ana", cents: Long = 1240, type: String = "INCOME"
    ) = GmailTransactionSuggestion(
        id = id, gmailMessageId = "m$id", detectedType = type, amountCents = cents, currency = "PEN",
        merchant = merchant, financialInstitution = source, description = null,
        transactionDate = millis("2026-12-03T$time"), suggestedCategoryId = null, suggestedAccountId = null,
        paymentMethod = null, confidence = 90, status = "PENDING", generatedMovementId = null, createdAt = 1, updatedAt = null
    )

    private fun movement(id: Long, date: String, type: String, cents: Long) = Movement(
        id = id, type = type, amountCents = cents, description = "Prueba", categoryId = 1, accountId = 1,
        paymentMethod = "", movementDate = millis(date), createdAt = millis(date)
    )
}
