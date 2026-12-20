package pe.finanzaspe.app.domain.gmail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyCandidateExtractorTest {
    private val extractor = MoneyCandidateExtractor()

    @Test
    fun extractsSupportedMoneyFormats() {
        val cases = mapOf(
            "Compra S/ 25.90" to 2590L,
            "Compra S/25.90" to 2590L,
            "Compra S/. 25.90" to 2590L,
            "Compra S/.25,90" to 2590L,
            "Pago PEN 25.90" to 2590L,
            "Pago PEN 1,250.50" to 125050L,
            "Operacion S/ 1 250,50" to 125050L,
            "Operacion S/ 1.250,50" to 125050L,
            "Pago 25.90 soles" to 2590L,
            "Pago 25,90 soles" to 2590L,
            "Cambio USD 100.00" to 10000L,
            "Cambio US$ 100.00" to 10000L,
            "Cambio $100.00" to 10000L
        )
        cases.forEach { (text, cents) ->
            assertEquals(text, cents, extractor.extract(text).single().amountCents)
        }
    }

    @Test
    fun supportsUnicodeSpacesAndLineBreakBetweenSymbolAndAmount() {
        assertEquals(2590L, extractor.extract("Compra S/\u00A025.90").single().amountCents)
        assertEquals(2590L, extractor.extract("Compra S/\u202F25,90").single().amountCents)
        assertEquals(2590L, extractor.extract("Compra S/\n25.90").single().amountCents)
    }

    @Test
    fun choosesPurchaseAmountOverBalance() {
        val candidates = extractor.extract("Saldo disponible S/ 500.00. Compra realizada por S/ 25.90")
        assertEquals(2590L, extractor.selectPrimary(candidates)?.amountCents)
    }

    @Test
    fun ambiguousSimilarAmountsReturnNull() {
        val candidates = extractor.extract("Compra S/ 25.90 y cargo S/ 10.00")
        assertNull(extractor.selectPrimary(candidates))
    }
}
