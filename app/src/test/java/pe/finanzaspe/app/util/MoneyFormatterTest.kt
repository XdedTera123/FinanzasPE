package pe.finanzaspe.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class MoneyFormatterTest {
    @Test
    fun parseSolesToCents_acceptsValidAmounts() {
        assertEquals(2590, MoneyFormatter.parseSolesToCents("25.90"))
        assertEquals(125050, MoneyFormatter.parseSolesToCents("S/ 1,250.50"))
        assertEquals(1000, MoneyFormatter.parseSolesToCents("10"))
    }

    @Test
    fun parseSolesToCents_rejectsInvalidAmounts() {
        assertThrows(IllegalArgumentException::class.java) { MoneyFormatter.parseSolesToCents("0") }
        assertThrows(IllegalArgumentException::class.java) { MoneyFormatter.parseSolesToCents("-1") }
        assertThrows(IllegalArgumentException::class.java) { MoneyFormatter.parseSolesToCents("NaN") }
        assertThrows(IllegalArgumentException::class.java) { MoneyFormatter.parseSolesToCents("Infinity") }
        assertThrows(IllegalArgumentException::class.java) { MoneyFormatter.parseSolesToCents("1.999") }
    }

    @Test
    fun centsToSoles_formatsPlainDecimal() {
        assertEquals("25.90", MoneyFormatter.centsToSoles(2590))
        assertEquals("-1.25", MoneyFormatter.centsToSoles(-125))
    }

    @Test
    fun pen_formatsPeruvianCurrency() {
        val value = MoneyFormatter.pen(125050).replace("\u00A0", " ")
        assertTrue(value.startsWith("S/ "))
        assertTrue(value.endsWith("1,250.50"))
    }
}
