package pe.finanzaspe.app.domain.gmail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BcpRealTemplateVariantsTest {
    private val parser = BcpEmailParser()

    @Test
    fun parsesTotalSeparatedByMultipleSpaces() {
        assertPurchase(realBody("Total del consumo        S/ 20.00", "Empresa Ok*Libros PE"), 2000, "OK*LIBROS PE")
    }

    @Test
    fun parsesTotalOnFollowingLine() {
        assertPurchase(realBody("Total del consumo\nS/ 20.00", "Empresa Ok*Libros PE"), 2000, "OK*LIBROS PE")
    }

    @Test
    fun parsesCompanyWithoutColon() {
        assertPurchase(realBody("Total del consumo S/ 20.00", "Empresa Ok*Libros PE"), 2000, "OK*LIBROS PE")
    }

    @Test
    fun parsesCompanyWithColon() {
        assertPurchase(realBody("Total del consumo: S/ 20.00", "Empresa: Ok*Libros PE"), 2000, "OK*LIBROS PE")
    }

    @Test
    fun parsesVendTiendaWithoutTreatingMerchantAsPromotion() {
        assertPurchase(realBody("Total del consumo S/ 1.70", "Empresa TIENDA PRUEBA", "1.70"), 170, "TIENDA PRUEBA")
    }

    @Test
    fun fallsBackToHeaderAmount() {
        assertPurchase(realBody("Monto confirmado", "Empresa TIENDA PRUEBA", "1.70"), 170, "TIENDA PRUEBA")
    }

    @Test
    fun doesNotUseOperationNumberAsAmount() {
        val result = parser.parse(message("""
            Realizaste un consumo de S/ con tu Tarjeta de Debito BCP en COMERCIO PRUEBA.
            Operacion realizada Consumo Tarjeta de Debito
            Empresa COMERCIO PRUEBA
            Numero de operacion 111222
        """))
        assertNull(result)
    }

    @Test
    fun doesNotUseCardNumberAsAmount() {
        val result = parser.parse(message("""
            Realizaste un consumo de S/ con tu Tarjeta de Debito BCP en COMERCIO PRUEBA.
            Numero de Tarjeta de Debito ************1234
            Operacion realizada Consumo Tarjeta de Debito
            Empresa COMERCIO PRUEBA
        """))
        assertNull(result)
    }

    @Test
    fun merchantContainingYapeRemainsBcpDebitPurchase() {
        assertPurchase(realBody("Total del consumo S/ 20.00", "Empresa MERCADO UNO YAPE"), 2000, "MERCADO UNO YAPE")
    }

    @Test
    fun mapsCreditCardPurchase() {
        val result = parser.parse(message(realBody(
            "Total del consumo S/ 20.00",
            "Empresa COMERCIO PRUEBA",
            card = "Credito"
        )))!!
        assertEquals("CREDIT_CARD", result.paymentMethod)
    }

    private fun assertPurchase(body: String, amount: Long, merchant: String) {
        val result = parser.parse(message(body))!!
        assertEquals("EXPENSE", result.type)
        assertEquals(amount, result.amountCents)
        assertEquals("PEN", result.currency)
        assertEquals(merchant, result.merchant)
        assertEquals("BCP", result.financialInstitution)
        assertEquals("DEBIT_CARD", result.paymentMethod)
        assertTrue(result.description.orEmpty().startsWith("CARD_PURCHASE"))
        assertTrue(result.confidence >= 90)
    }

    private fun realBody(
        total: String,
        company: String,
        amount: String = "20.00",
        card: String = "Debito"
    ) = """
        Realizaste un consumo de S/ $amount con tu Tarjeta de $card BCP en COMERCIO PRUEBA.
        $total
        Datos de la operacion
        Operacion realizada Consumo Tarjeta de $card
        Fecha y hora 20 de junio de 2026 - 11:52 AM
        Numero de Tarjeta de $card ************1234
        $company
        Numero de operacion 111222
    """

    private fun message(body: String) = NormalizedEmailMessage(
        gmailMessageId = "bcp-real-template",
        threadId = null,
        sender = "notificaciones@notificacionesbcp.com.pe",
        subject = "Realizaste un consumo con tu Tarjeta BCP",
        receivedAt = 1_750_000_000_000,
        normalizedText = body.trimIndent(),
        contentFingerprint = null
    )
}
