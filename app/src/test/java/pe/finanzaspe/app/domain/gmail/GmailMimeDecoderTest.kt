package pe.finanzaspe.app.domain.gmail

import pe.finanzaspe.app.data.remote.gmail.GmailBodyDto
import pe.finanzaspe.app.data.remote.gmail.GmailHeaderDto
import pe.finanzaspe.app.data.remote.gmail.GmailMimeDecoder
import pe.finanzaspe.app.data.remote.gmail.GmailPayloadDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class GmailMimeDecoderTest {
    private val decoder = GmailMimeDecoder(maxChars = 80)

    @Test
    fun decodesTextPlainBase64Url() {
        val result = decoder.decode(part("text/plain", "Compra S/ 25.90"))
        assertEquals("Compra S/ 25.90", result.text)
        assertEquals("text/plain", result.sourceMimeType)
    }

    @Test
    fun prefersTextPlainOverHtmlInAlternative() {
        val payload = multipart(
            "multipart/alternative",
            part("text/html", "<b>HTML</b>"),
            part("text/plain", "Texto plano")
        )
        assertEquals("Texto plano", decoder.decode(payload).text)
    }

    @Test
    fun usesHtmlWhenPlainIsMissingAndConvertsToText() {
        val result = decoder.decode(part("text/html", "<p>Pago <b>S/ 10.00</b></p>"))
        assertTrue(result.text.contains("Pago"))
        assertTrue(result.text.contains("S/ 10.00"))
        assertFalse(result.text.contains("<b>"))
    }

    @Test
    fun htmlTablesAndNonBreakingSpacesKeepAmountsReadable() {
        val html = "<table><tr><td>Compra</td><td>S/&nbsp;25.90</td></tr></table>"
        val result = decoder.decode(part("text/html", html))
        assertTrue(result.text.contains("Compra"))
        assertTrue(result.text.contains("S/ 25.90"))
    }

    @Test
    fun unicodeSpacesAreConvertedToNormalSpaces() {
        val result = decoder.decode(part("text/plain", "Compra S/\u00A025.90 y pago S/\u202F10,00"))
        assertTrue(result.text.contains("S/ 25.90"))
        assertTrue(result.text.contains("S/ 10,00"))
    }

    @Test
    fun handlesNestedMixedAndIgnoresAttachments() {
        val payload = multipart(
            "multipart/mixed",
            multipart("multipart/alternative", part("text/plain", "Transferencia PEN 25.90")),
            GmailPayloadDto("application/pdf", "voucher.pdf", emptyList(), GmailBodyDto(10, encoded("secreto"), "att-1"), emptyList())
        )
        assertEquals("Transferencia PEN 25.90", decoder.decode(payload).text)
    }

    @Test
    fun emptyMalformedAndLargeBodiesAreSafe() {
        assertEquals("", decoder.decode(null).text)
        assertEquals("", decoder.decode(GmailPayloadDto("text/plain", null, emptyList(), GmailBodyDto(1, "***", null), emptyList())).text)
        val large = GmailMimeDecoder(maxChars = 20).decode(part("text/plain", "1234567890123456789012345"))
        assertEquals(20, large.text.length)
        assertTrue(large.truncated)
    }

    private fun part(mimeType: String, text: String): GmailPayloadDto {
        return GmailPayloadDto(mimeType, null, headers(), GmailBodyDto(text.length, encoded(text), null), emptyList())
    }

    private fun multipart(mimeType: String, vararg parts: GmailPayloadDto): GmailPayloadDto {
        return GmailPayloadDto(mimeType, null, headers(), null, parts.toList())
    }

    private fun headers() = listOf(GmailHeaderDto("Subject", "synthetic"))
    private fun encoded(text: String): String = Base64.getUrlEncoder().encodeToString(text.toByteArray())
}
