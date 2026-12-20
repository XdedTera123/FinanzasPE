package pe.finanzaspe.app.domain.gmail

import pe.finanzaspe.app.data.remote.gmail.GmailBodyDto
import pe.finanzaspe.app.data.remote.gmail.GmailHeaderDto
import pe.finanzaspe.app.data.remote.gmail.GmailMessageDto
import pe.finanzaspe.app.data.remote.gmail.GmailMessageMapper
import pe.finanzaspe.app.data.remote.gmail.GmailPayloadDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class GmailParserPipelineTest {
    private val mapper = GmailMessageMapper()
    private val engine = EmailParserEngine()

    @Test
    fun bcpAmountInPlainBodyIsParsedWhenSubjectHasNoAmount() {
        val body = """
            Realizaste un consumo de S/ 12.00 con tu Tarjeta de Debito BCP en COMERCIO DE PRUEBA.
            Total del consumo S/ 12.00
            Operacion realizada: Consumo Tarjeta de Debito
            Empresa COMERCIO DE PRUEBA
            Fecha y hora: 11 de junio de 2026 - 08:47 PM
            Numero de operacion: 123456
        """.trimIndent()
        val message = mapper.toNormalized(messageDto("Aviso de operacion", "text/plain", body))

        assertFalse(message.subject.orEmpty().contains("12.00"))
        assertTrue(message.normalizedText.contains("Total del consumo S/ 12.00"))
        val diagnostics = message.inputDiagnostics()
        assertEquals("TEXT_PLAIN", diagnostics.decoderSource)
        assertTrue(diagnostics.hasSubject)
        assertTrue(diagnostics.bodyTextLength > 0)
        assertTrue(diagnostics.containsCurrencyPattern)
        assertTrue(diagnostics.containsBcpConsumptionPattern)

        val parsed = engine.parse(message)!!.second
        assertEquals("EXPENSE", parsed.type)
        assertEquals(1200L, parsed.amountCents)
        assertEquals("COMERCIO DE PRUEBA", parsed.merchant)
        assertTrue(parsed.confidence >= 90)
    }

    @Test
    fun bcpAmountAndMerchantInHtmlTableReachParser() {
        val html = """
            <p>Realizaste un consumo de <strong>S/ 12.00</strong> con tu Tarjeta de Debito BCP.</p>
            <table>
              <tr><td>Total del consumo</td><td>S/ 12.00</td></tr>
              <tr><td>Operacion realizada</td><td>Consumo Tarjeta de Debito</td></tr>
              <tr><td>Empresa</td><td>COMERCIO DE PRUEBA</td></tr>
              <tr><td>Fecha y hora</td><td>11 de junio de 2026 - 08:47 PM</td></tr>
              <tr><td>Numero de operacion</td><td>123456</td></tr>
            </table>
        """.trimIndent()
        val message = mapper.toNormalized(messageDto("Confirmacion BCP", "text/html", html))

        assertEquals("TEXT_HTML", message.inputDiagnostics().decoderSource)
        assertTrue(message.normalizedText.contains("Total del consumo: S/ 12.00"))
        assertTrue(message.normalizedText.contains("Empresa: COMERCIO DE PRUEBA"))

        val parsed = engine.parse(message)!!.second
        assertEquals(1200L, parsed.amountCents)
        assertEquals("COMERCIO DE PRUEBA", parsed.merchant)
    }

    private fun messageDto(subject: String, mimeType: String, body: String): GmailMessageDto {
        val payload = GmailPayloadDto(
            mimeType = mimeType,
            filename = null,
            headers = listOf(
                GmailHeaderDto("From", "notificaciones@bcp.example"),
                GmailHeaderDto("Subject", subject)
            ),
            body = GmailBodyDto(body.length, Base64.getUrlEncoder().encodeToString(body.toByteArray()), null),
            parts = emptyList()
        )
        return GmailMessageDto("synthetic-id", null, 1_000L, payload)
    }
}
