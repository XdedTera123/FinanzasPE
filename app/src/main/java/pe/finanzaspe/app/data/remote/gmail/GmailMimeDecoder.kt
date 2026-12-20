package pe.finanzaspe.app.data.remote.gmail

import java.nio.charset.Charset
import java.util.Base64

data class DecodedEmailText(
    val text: String,
    val sourceMimeType: String,
    val truncated: Boolean,
    val rawTextLength: Int = text.length
)

class GmailMimeDecoder(
    private val maxChars: Int = 80_000
) {
    fun decode(payload: GmailPayloadDto?): DecodedEmailText {
        if (payload == null) return DecodedEmailText("", "empty", false, 0)
        val plain = mutableListOf<String>()
        val html = mutableListOf<String>()
        collect(payload, plain, html)
        val source = when {
            plain.any { it.isNotBlank() } -> "text/plain"
            html.any { it.isNotBlank() } -> "text/html"
            else -> "empty"
        }
        val raw = when (source) {
            "text/plain" -> plain.joinToString("\n")
            "text/html" -> html.joinToString("\n")
            else -> ""
        }
        val text = if (source == "text/html") htmlToText(raw) else raw
        val normalized = text
            .replace('\u00A0', ' ')
            .replace('\u202F', ' ')
            .replace(Regex("[\\t\\x0B\\f\\r]+"), " ")
            .replace(Regex(" {2,}"), " ")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
        return DecodedEmailText(normalized.take(maxChars), source, normalized.length > maxChars, normalized.length)
    }

    private fun collect(payload: GmailPayloadDto, plain: MutableList<String>, html: MutableList<String>) {
        val hasAttachment = payload.body?.attachmentId != null || payload.filename.orEmpty().isNotBlank()
        if (hasAttachment || payload.mimeType.orEmpty().startsWith("image/")) return
        payload.parts.forEach { collect(it, plain, html) }
        val data = payload.body?.data ?: return
        val decoded = decodeBody(data)
        when (payload.mimeType?.lowercase()) {
            "text/plain" -> plain += decoded
            "text/html" -> html += decoded
        }
    }

    private fun decodeBody(data: String): String {
        return runCatching {
            val bytes = Base64.getUrlDecoder().decode(data)
            bytes.toString(Charset.forName("UTF-8"))
        }.getOrDefault("")
    }

    private fun htmlToText(html: String): String {
        return html
            .replace(Regex("(?is)<(script|style).*?>.*?</\\1>"), " ")
            .replace(Regex("(?is)</(td|th)>\\s*<(td|th)[^>]*>"), ": ")
            .replace(Regex("(?i)</(td|th)>"), " ")
            .replace(Regex("(?i)</tr>"), "\n")
            .replace(Regex("(?i)</(div|span|strong)>"), " ")
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("(?i)</p>"), "\n")
            .replace(Regex("<[^>]+>"), " ")
            .replace("&nbsp;", " ")
            .replace("&#160;", " ")
            .replace("&#xA0;", " ")
            .replace("&#8239;", " ")
            .replace("&#x202F;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
    }
}
