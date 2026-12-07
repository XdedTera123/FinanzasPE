package pe.finanzaspe.app.data.remote.gmail

import pe.finanzaspe.app.domain.gmail.NormalizedEmailMessage
import java.security.MessageDigest

class GmailMessageMapper(
    private val decoder: GmailMimeDecoder = GmailMimeDecoder()
) {
    fun toNormalized(dto: GmailMessageDto): NormalizedEmailMessage {
        val decoded = decoder.decode(dto.payload)
        val headers = dto.payload?.headers.orEmpty()
        return NormalizedEmailMessage(
            gmailMessageId = dto.id,
            threadId = dto.threadId,
            sender = headers.header("From"),
            subject = headers.header("Subject"),
            receivedAt = dto.internalDate,
            normalizedText = decoded.text,
            contentFingerprint = fingerprint("${headers.header("From")}|${headers.header("Subject")}|${decoded.text}"),
            decodedBodyLength = decoded.rawTextLength,
            decoderSource = when (decoded.sourceMimeType) {
                "text/plain" -> "TEXT_PLAIN"
                "text/html" -> "TEXT_HTML"
                "empty" -> "EMPTY"
                else -> "UNKNOWN"
            }
        )
    }

    private fun List<GmailHeaderDto>.header(name: String): String? {
        return firstOrNull { it.name.equals(name, ignoreCase = true) }?.value
    }

    private fun fingerprint(value: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
