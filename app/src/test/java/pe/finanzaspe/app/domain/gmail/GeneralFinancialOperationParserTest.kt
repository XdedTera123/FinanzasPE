package pe.finanzaspe.app.domain.gmail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class GeneralFinancialOperationParserTest {
    private val bcp = BcpEmailParser()
    private val yape = YapeEmailParser()

    @Test fun bcpParsesTwentySolesPurchase() = assertBcpPurchase("20.00", "Ok*Libros PE", 2000)

    @Test fun bcpParsesSmallPurchaseWithTiendaMerchant() =
        assertBcpPurchase("1.70", "TIENDA PRUEBA", 170)

    @Test fun bcpMerchantContainingYapeRemainsBcp() {
        val result = bcp.parse(bcpMessage(bcpPurchaseBody("12.00", "MERCADO UNO YAPE")))!!
        assertEquals("BCP", result.financialInstitution)
        assertEquals("CARD_PURCHASE", result.matchedEvidence)
        assertEquals("DEBIT_CARD", result.paymentMethod)
    }

    @Test fun bcpMainSentenceWithoutTableCreatesSuggestion() {
        val result = bcp.parse(bcpMessage(
            "Realizaste un consumo de S/ 20.00 con tu Tarjeta de Debito BCP en COMERCIO PRUEBA."
        ))!!
        assertEquals(2000L, result.amountCents)
        assertTrue(result.confidence >= 80)
    }

    @Test fun bcpSmallConsumptionWithoutTableCreatesExpense() {
        val result = bcp.parse(bcpMessage(
            "Realizaste un consumo de S/ 1.70 con tu Tarjeta de Debito BCP en TIENDA PRUEBA."
        ))!!
        assertEquals("EXPENSE", result.type)
        assertEquals(170L, result.amountCents)
        assertEquals("BCP", result.financialInstitution)
        assertEquals("DEBIT_CARD", result.paymentMethod)
    }

    @Test fun bcpConsumptionWithEmpresaCreatesMerchant() {
        val result = bcp.parse(bcpMessage("""
            Realizaste un consumo de S/ 20.00 con tu Tarjeta de Debito BCP.
            Empresa COMERCIO PRUEBA
        """))!!
        assertEquals("COMERCIO PRUEBA", result.merchant)
    }

    @Test fun bcpConsumptionWithoutMerchantUsesGeneralRule() {
        val result = bcp.parse(bcpMessage(
            "Realizaste un consumo de S/ 20.00 con tu Tarjeta de Debito BCP."
        ))!!
        assertNull(result.merchant)
        assertTrue(result.description.orEmpty().contains("Detectado por regla general"))
        assertTrue(result.confidence in 70..90)
    }

    @Test fun bcpCompleteTableHasHighConfidence() {
        val result = bcp.parse(bcpMessage(bcpPurchaseBody("20.00", "COMERCIO PRUEBA")))!!
        assertTrue(result.confidence >= 90)
    }

    @Test fun bcpCardPurchaseExtractsExpenseAmountAndOperationDateTime() {
        val receivedAt = 1_750_000_000_000
        val expectedDate = LocalDateTime.of(2026, 6, 22, 16, 28)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
        val result = bcp.parse(bcpMessage("""
            Realizaste un consumo de S/ 20.00 con tu Tarjeta de Debito BCP en COMERCIO PRUEBA.
            Fecha y hora 22 de junio de 2026 - 04:28 PM
            Total del consumo S/ 20.00
            Operacion realizada Consumo Tarjeta de Debito
        """, receivedAt = receivedAt))!!

        assertEquals("EXPENSE", result.type)
        assertEquals("CARD_PURCHASE", result.matchedEvidence)
        assertEquals(2000L, result.amountCents)
        assertEquals("PEN", result.currency)
        assertEquals("DEBIT_CARD", result.paymentMethod)
        assertEquals("Debe usar la fecha/hora de operacion cuando existe", expectedDate, result.transactionDate)
        assertTrue("No debe caer al receivedAt si hay fecha/hora valida", result.transactionDate != receivedAt)
    }

    @Test fun bcpCardPurchaseFallsBackToReceivedAtWhenOperationDateIsMissing() {
        val receivedAt = 1_782_000_000_000
        val result = bcp.parse(bcpMessage(
            "Realizaste un consumo de S/ 20.00 con tu Tarjeta de Debito BCP en COMERCIO PRUEBA.",
            receivedAt = receivedAt
        ))!!

        assertEquals("EXPENSE", result.type)
        assertEquals(2000L, result.amountCents)
        assertEquals(receivedAt, result.transactionDate)
    }

    @Test fun bcpPromotionalEmailWithAmountsDoesNotCreateExpense() {
        val result = bcp.parse(bcpMessage("""
            Aprovecha descuentos hasta S/ 999.00
            Promocion valida hasta el domingo
            Aplican terminos y condiciones
        """))

        assertNull(result)
    }

    @Test fun bcpSecurityFooterDoesNotBlockRealCardPurchase() {
        val result = bcp.parse(bcpMessage("""
            Realizaste un consumo de S/ 15.00 con tu Tarjeta de Debito BCP en TIENDA PRUEBA.
            Fecha y hora 22 de junio de 2026 - 05:10 PM
            Por tu seguridad, nuestras comunicaciones nunca solicitaran tu clave.
        """))!!

        assertEquals("EXPENSE", result.type)
        assertEquals(1500L, result.amountCents)
        assertEquals("BCP", result.financialInstitution)
    }

    @Test fun bcpCardPurchaseWithUberMerchantStillCreatesExpenseBecauseBcpIsSource() {
        val result = bcp.parse(bcpMessage("""
            Realizaste un consumo de S/ 18.50 con tu Tarjeta de Debito BCP en UBER TRIP.
            Total del consumo S/ 18.50
            Operacion realizada Consumo Tarjeta de Debito
        """))!!

        assertEquals("EXPENSE", result.type)
        assertEquals(1850L, result.amountCents)
        assertEquals("BCP", result.financialInstitution)
        assertEquals("DEBIT_CARD", result.paymentMethod)
    }

    @Test fun bcpDoesNotUseOperationNumberAsAmount() {
        assertNull(bcp.parse(bcpMessage("""
            Realizaste un consumo con tu Tarjeta de Debito BCP en COMERCIO PRUEBA.
            Numero de operacion 111222
        """)))
    }

    @Test fun bcpDoesNotUseCardNumberAsAmount() {
        assertNull(bcp.parse(bcpMessage("""
            Consumo Tarjeta de Debito BCP en COMERCIO PRUEBA
            Numero de tarjeta ************1234
        """)))
    }

    @Test fun yapeSentCreatesExpense() {
        val result = yape.parse(yapeMessage("Yapeaste a COMERCIO PRUEBA por S/ 25.90"))!!
        assertEquals("EXPENSE", result.type)
        assertEquals("YAPE_SENT", result.matchedEvidence)
        assertEquals("YAPE", result.paymentMethod)
    }

    @Test fun yapeSentExtractsExpenseAmountAndDateTime() {
        val result = yape.parse(yapeMessage("Yapeaste a COMERCIO PRUEBA por S/ 25.90. Fecha 22/06/2026 Hora 16:28"))!!

        assertEquals("EXPENSE", result.type)
        assertEquals("YAPE", result.financialInstitution)
        assertEquals(2590L, result.amountCents)
    }

    @Test fun yapeSentWithOnlyAmountCreatesExpenseByGeneralRule() {
        val result = yape.parse(yapeMessage("Yapeaste S/ 25.90"))!!
        assertEquals("EXPENSE", result.type)
        assertEquals(2590L, result.amountCents)
        assertTrue(result.description.orEmpty().contains("Detectado por regla general"))
    }

    @Test fun yapeReceivedCreatesIncome() {
        val result = yape.parse(yapeMessage("Recibiste de PERSONA PRUEBA S/ 50.00"))!!
        assertEquals("INCOME", result.type)
        assertEquals("YAPE_RECEIVED", result.matchedEvidence)
    }

    @Test fun yapeReceivedExtractsIncomeAmountAndDateTime() {
        val result = yape.parse(yapeMessage("Recibiste de PERSONA PRUEBA S/ 50.00. Fecha 22/06/2026 Hora 16:28"))!!

        assertEquals("INCOME", result.type)
        assertEquals("YAPE", result.financialInstitution)
        assertEquals(5000L, result.amountCents)
    }

    @Test fun yapeReceivedWithOnlyAmountCreatesIncomeByGeneralRule() {
        val result = yape.parse(yapeMessage("Recibiste S/ 50.00"))!!
        assertEquals("INCOME", result.type)
        assertEquals(5000L, result.amountCents)
        assertTrue(result.description.orEmpty().contains("Detectado por regla general"))
    }

    @Test fun currencyExchangeCreatesTransfer() {
        val result = yape.parse(yapeMessage("""
            Cambio de moneda en Yape dolares
            Recibiste S/ 20.46
            Monto cambiado $ 5.97
            Tipo de cambio S/ 3.41
        """))!!
        assertEquals("TRANSFER", result.type)
        assertEquals("CURRENCY_EXCHANGE", result.matchedEvidence)
    }

    @Test fun exchangeRateIsNotMainAmount() {
        val result = yape.parse(yapeMessage("""
            Cambio de moneda
            Recibiste S/ 20.46
            Monto cambiado $ 5.97
            Tipo de cambio S/ 3.41
        """))!!
        assertEquals(2046L, result.amountCents)
    }

    @Test fun yapeCurrencyExchangeDoesNotUseExchangeRateAsMainAmount() {
        val result = yape.parse(yapeMessage("""
            Cambio de moneda
            Monto cambiado $ 5.00
            Tipo de cambio S/ 3.41
            Recibiste S/ 17.05
        """))!!

        assertEquals("TRANSFER", result.type)
        assertEquals("CURRENCY_EXCHANGE", result.matchedEvidence)
        assertEquals(1705L, result.amountCents)
    }

    @Test fun parserDoesNotUseOperationNumberCardOrOtpAsAmount() {
        assertNull(bcp.parse(bcpMessage("""
            Consumo Tarjeta de Debito BCP en COMERCIO PRUEBA.
            Numero de operacion 111222
            Tarjeta ****1234
        """)))
        assertNull(yape.parse(yapeMessage("""
            Codigo OTP 123456
            Telefono 900000000
            Numero de operacion 7654321
        """)))
    }

    @Test fun advertisingUpperLimitIsRejected() {
        assertNull(yape.parse(yapeMessage("Aprovecha esta promocion hasta S/ 999.00")))
    }

    @Test fun advertisingStartingPriceIsRejected() {
        assertNull(yape.parse(yapeMessage("Compra en promocion desde S/ 7.00")))
    }

    @Test fun securityMessageIsRejected() {
        assertNull(yape.parse(yapeMessage("Nuestras comunicaciones nunca solicitaran tu codigo de seguridad OTP 123456")))
    }

    @Test fun supportMessageDoesNotCreateMerchantOrSuggestion() {
        assertNull(yape.parse(yapeMessage("Contacta a soporte por WhatsApp. Monto de ejemplo S/ 20.00")))
    }

    private fun assertBcpPurchase(amount: String, merchant: String, expectedCents: Long) {
        val result = bcp.parse(bcpMessage(bcpPurchaseBody(amount, merchant)))!!
        assertEquals("EXPENSE", result.type)
        assertEquals(expectedCents, result.amountCents)
        assertEquals(merchant.uppercase(), result.merchant)
        assertEquals("BCP", result.financialInstitution)
        assertEquals("DEBIT_CARD", result.paymentMethod)
        assertEquals("CARD_PURCHASE", result.matchedEvidence)
    }

    private fun bcpPurchaseBody(amount: String, merchant: String) = """
        Realizaste un consumo de S/ $amount con tu Tarjeta de Debito BCP en $merchant.
        Total del consumo S/ $amount
        Operacion realizada Consumo Tarjeta de Debito
        Fecha y hora 20 de junio de 2026 - 11:52 AM
        Empresa $merchant
    """

    private fun bcpMessage(
        body: String,
        subject: String = "Realizaste un consumo con tu Tarjeta BCP",
        receivedAt: Long = 1_750_000_000_000
    ) = normalizedMessage(BCP_SENDER, subject, body, receivedAt)

    private fun yapeMessage(
        body: String,
        subject: String = "Operacion Yape",
        receivedAt: Long = 1_750_000_000_000
    ) = normalizedMessage(YAPE_SENDER, subject, body, receivedAt)

    private fun normalizedMessage(sender: String, subject: String, body: String, receivedAt: Long) = NormalizedEmailMessage(
        gmailMessageId = "synthetic-${body.hashCode()}",
        threadId = null,
        sender = sender,
        subject = subject,
        receivedAt = receivedAt,
        normalizedText = body.trimIndent(),
        contentFingerprint = null
    )

    private companion object {
        const val BCP_SENDER = "notificaciones@notificacionesbcp.com.pe"
        const val YAPE_SENDER = "notificaciones@yape.com.pe"
    }
}
