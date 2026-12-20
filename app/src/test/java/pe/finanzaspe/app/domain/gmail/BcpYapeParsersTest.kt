package pe.finanzaspe.app.domain.gmail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BcpYapeParsersTest {
    private val engine = EmailParserEngine()

    @Test
    fun realBcpConsumptionWithOkLibrosStaysBcpExpense() {
        val parsed = engine.parse(
            message(
                "notificaciones@notificacionesbcp.com.pe",
                "Realizaste un consumo con tu Tarjeta de Debito BCP",
                bcpConsumptionBody("Ok*Libros PE")
            )
        )!!

        assertEquals("bcp_email", parsed.first)
        with(parsed.second) {
            assertEquals("EXPENSE", type)
            assertEquals("CARD_PURCHASE", matchedEvidence)
            assertEquals(2000L, amountCents)
            assertEquals("PEN", currency)
            assertEquals("OK*LIBROS PE", merchant)
            assertEquals("BCP", financialInstitution)
            assertEquals("DEBIT_CARD", paymentMethod)
            assertTrue(confidence >= 90)
        }
    }

    @Test
    fun bcpMerchantContainingYapeDoesNotSwitchParserOrInstitution() {
        val parsed = engine.parse(
            message(
                "notificaciones@notificacionesbcp.com.pe",
                "Realizaste un consumo con tu Tarjeta de Debito BCP",
                bcpConsumptionBody("MERCADO UNO YAPE")
            )
        )!!

        assertEquals("bcp_email", parsed.first)
        assertEquals("EXPENSE", parsed.second.type)
        assertEquals("BCP", parsed.second.financialInstitution)
        assertEquals("DEBIT_CARD", parsed.second.paymentMethod)
    }

    @Test
    fun realYapeSentUsesYapeParserAndPaymentMethod() {
        val parsed = engine.parse(
            message(
                "notificaciones@yape.example",
                "Confirmacion Yape",
                "Yapeaste a COMERCIO DE PRUEBA. Monto enviado S/ 25.90. Fecha: 18 jun. 2026. Numero de operacion 123456."
            )
        )!!

        assertEquals("yape_email", parsed.first)
        assertEquals("EXPENSE", parsed.second.type)
        assertEquals("YAPE", parsed.second.financialInstitution)
        assertEquals("YAPE", parsed.second.paymentMethod)
    }

    @Test
    fun bcpDebitCardPurchaseUsesTotalConsumptionAndMerchant() {
        val result = parseBcp(
            """
            Realizaste un consumo de S/ 12.00 con tu Tarjeta de Debito BCP en COMERCIO DE PRUEBA.
            Monto
            Total del consumo S/ 12.00
            Datos de la operacion
            Operacion realizada: Consumo Tarjeta de Debito
            Fecha y hora: 11 de junio de 2026 - 08:47 PM
            Empresa: COMERCIO DE PRUEBA
            Numero de operacion: 123456
            """
        )

        assertEquals("bcp_email", result.first)
        with(result.second) {
            assertEquals("EXPENSE", type)
            assertEquals("CARD_PURCHASE", matchedEvidence)
            assertEquals(1200L, amountCents)
            assertEquals("PEN", currency)
            assertEquals("COMERCIO DE PRUEBA", merchant)
            assertEquals("BCP", financialInstitution)
            assertEquals("DEBIT_CARD", paymentMethod)
            assertTrue(confidence >= 90)
        }
    }

    @Test
    fun bcpTransferAndWithdrawalSubtypesAreTransfers() {
        assertBcpSubtype("Transferencia enviada. Monto enviado S/ 100.00. Fecha y hora: 13 de junio de 2026. Numero de operacion 123. Destinatario: Persona de prueba. BCP", "TRANSFER", "TRANSFER_SENT")
        assertBcpSubtype("Transferencia recibida. Monto recibido S/ 100.00. Fecha y hora: 13 de junio de 2026. Numero de operacion 123. Remitente: Persona de prueba. BCP", "INCOME", "TRANSFER_RECEIVED")
        assertBcpSubtype("Retiro de efectivo. Monto S/ 50.00. Fecha y hora: 13 de junio de 2026. Numero de operacion 123. Cajero BCP", "TRANSFER", "CASH_WITHDRAWAL")
        assertBcpSubtype("Pago de tarjeta. Monto S/ 70.00. Fecha y hora: 13 de junio de 2026. Numero de operacion 123. Tarjeta BCP", "TRANSFER", "CREDIT_CARD_PAYMENT")
    }

    @Test
    fun yapeSentReceivedAndCurrencyExchangeAreClassified() {
        val sent = parseYape("Yapeaste a COMERCIO DE PRUEBA. Monto enviado S/ 25.90. Fecha: 13 jun. 2026. Numero de operacion 123456.")
        assertEquals("EXPENSE", sent.second.type)
        assertEquals("YAPE_SENT", sent.second.matchedEvidence)
        assertEquals(2590L, sent.second.amountCents)
        assertEquals("YAPE", sent.second.paymentMethod)

        val received = parseYape("Recibiste de PERSONA DE PRUEBA. Monto recibido S/ 500.00. Fecha: 13 jun. 2026. Numero de operacion 123456. Yape.")
        assertEquals("INCOME", received.second.type)
        assertEquals("YAPE_RECEIVED", received.second.matchedEvidence)
        assertEquals(50000L, received.second.amountCents)

        val exchange = parseYape(
            """
            Recibiste S/ 20.00.
            Has hecho un cambio de moneda con Yape dolares.
            Tipo de cambio: S/ 3.352
            Monto cambiado: $ 5.97
            Fecha: 13 jun. 2026 - 08:59 PM
            """
        )
        assertEquals("TRANSFER", exchange.second.type)
        assertEquals("CURRENCY_EXCHANGE", exchange.second.matchedEvidence)
        assertEquals(2000L, exchange.second.amountCents)
        assertEquals("PEN", exchange.second.currency)
    }

    @Test
    fun informationalPromotionalSupportAndUnsupportedSourcesDoNotCreateSuggestions() {
        assertNull(parseNullable("avisos@bcp.example", "BCP", "Tu codigo de seguridad OTP es 123456"))
        assertNull(parseNullable("promos@bcp.example", "BCP", "Oferta BCP desde S/ 10.00 valido hasta fin de mes"))
        assertNull(parseNullable("hola@yape.example", "Yape", "Conoce beneficios Yape desde S/ 5.00"))
        assertNull(parseNullable("soporte@yape.example", "Yape", "Centro de ayuda Yape. Necesitas ayuda? Contactanos"))
        assertNull(parseNullable("banco@otra-entidad.example", "Otra entidad", "Compra por S/ 25.90"))
        assertNull(parseNullable("BCP <alertas@otra-entidad.example>", "BCP", "Compra por S/ 25.90"))
        assertNull(parseNullable("notifica@yape.example", "Yape", "Operacion completada correctamente"))
    }

    @Test
    fun observedSecurityAndPromotionalFalsePositivesAreRejectedWithDecision() {
        val security = message(
            "seguridad@yape.example",
            "Yape",
            "Nuestras comunicaciones nunca incluiremos enlaces para solicitar tus claves. Ejemplo S/ 7.00."
        )
        val securityDecision = engine.decision(security)
        assertNull(engine.parse(security))
        assertEquals("SECURITY", securityDecision.classification)
        assertTrue(securityDecision.rejectionReasons.contains("SECURITY"))

        val promo = message(
            "promos@yape.example",
            "Yape",
            "Yape tienda y paga despues. Compra ahora hasta S/ 999.00. Beneficio sujeto a terminos y condiciones."
        )
        val promoDecision = engine.decision(promo)
        assertNull(engine.parse(promo))
        assertEquals("PROMOTIONAL", promoDecision.classification)
        assertTrue(promoDecision.rejectionReasons.contains("PROMOTIONAL"))
    }

    @Test
    fun promotionalPricesAreNotFinancialAmounts() {
        assertNull(parseNullable("promos@yape.example", "Yape", "Publicidad con beneficio desde S/ 49.90 para compra ahora."))
    }

    @Test
    fun supportFooterIsNotUsedAsMerchant() {
        val result = parseBcp(
            """
            Retiro de efectivo. Monto S/ 12.00.
            Fecha y hora: 11 de junio de 2026 - 08:47 PM.
            Numero de operacion 123456.
            Cajero BCP.
            Necesitas ayuda? Contactanos en soporte.example
            """
        )

        assertNull(result.second.merchant)
    }

    @Test
    fun bcpSecurityWithExampleAmountIsRejected() {
        val decision = engine.decision(
            message(
                "alertas@bcp.example",
                "BCP",
                "Por tu seguridad nunca te pediremos claves. Ejemplo de consumo S/ 7.00. Reconoce nuestros mensajes."
            )
        )
        assertEquals("SECURITY", decision.classification)
        assertNull(parseNullable("alertas@bcp.example", "BCP", "Por tu seguridad nunca te pediremos claves. Ejemplo de consumo S/ 7.00."))
    }

    private fun assertBcpSubtype(text: String, type: String, subtype: String) {
        val result = parseBcp(text)
        assertEquals(type, result.second.type)
        assertEquals(subtype, result.second.matchedEvidence)
    }

    @Test
    fun cardPurchaseKeepsRealDateAfterSecurityPhrase() {
        val result = parseBcp(
            """
            Realizaste un consumo de S/ 44.00 con tu Tarjeta de Débito BCP en COMERCIO PRUEBA.
            Por tu seguridad, te enviamos los datos de tu operación.
            Total del consumo S/ 44.00
            Operación realizada Consumo Tarjeta de Débito
            Fecha y hora 14 de marzo de 2026 - 10:20 PM
            Empresa COMERCIO PRUEBA
            """
        )
        val expected = java.time.LocalDateTime.of(2026, 3, 14, 22, 20)
            .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertEquals(expected, result.second.transactionDate)
        assertEquals(4400L, result.second.amountCents)
    }

    @Test
    fun bcpAtmDepositIsIncome() {
        val result = parseBcp(
            """
            Recibiste un depósito en tu cuenta a través de un cajero automático BCP
            Hola Persona Prueba,
            Te realizaron un depósito de S/ 2500.00.
            Por tu seguridad, te enviamos los datos de tu depósito.
            Monto
            Total abonado S/ 2500.00
            Datos de la operación
            Operación realizada Depósito en cuenta
            Fecha y hora 10 de marzo de 2026 - 09:15 AM
            """
        )
        assertEquals("INCOME", result.second.type)
        assertEquals(250000L, result.second.amountCents)
        assertEquals("PEN", result.second.currency)
        assertTrue(result.second.description.orEmpty().startsWith("DEPOSIT"))
    }

    private fun parseBcp(text: String) = engine.parse(message("notificaciones@bcp.example", "BCP", text))!!
    private fun parseYape(text: String) = engine.parse(message("notificaciones@yape.example", "Yape", text))!!
    private fun parseNullable(sender: String, subject: String, text: String) = engine.parse(message(sender, subject, text))

    private fun bcpConsumptionBody(merchant: String) = """
        Realizaste un consumo de S/ 20.00 con tu Tarjeta de Debito BCP en $merchant.
        Total del consumo S/ 20.00
        Operacion realizada Consumo Tarjeta de Debito
        Fecha y hora 18 de junio de 2026 - 08:20 PM
        Empresa $merchant
    """.trimIndent()

    private fun message(sender: String, subject: String, text: String) = NormalizedEmailMessage(
        gmailMessageId = "$sender-$text".hashCode().toString(),
        threadId = null,
        sender = sender,
        subject = subject,
        receivedAt = 1_000L,
        normalizedText = text.trimIndent(),
        contentFingerprint = null
    )
}
