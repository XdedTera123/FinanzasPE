package pe.finanzaspe.app.domain.review

import pe.finanzaspe.app.util.MoneyFormatter
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId

data class YapeNotification(val id: String, val sender: String, val amountCents: Long, val receivedAt: Long)

object YapeNotificationParser {
    const val PACKAGE_NAME = "com.bcp.innovacxion.yapeapp"
    private val received = Regex(
        """^(?:yape!\s*)?(.{2,60}?)\s+te\s+envi[oó]\s+un\s+pago\s+por\s+S/\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)(?![0-9])""",
        RegexOption.IGNORE_CASE
    )

    fun parse(packageName: String, text: String, postedAt: Long): YapeNotification? {
        if (packageName != PACKAGE_NAME) return null
        val clean = text.trim().replace(Regex("\\s+"), " ")
        val match = received.find(clean) ?: return null
        val amount = runCatching { MoneyFormatter.parseSolesToCents(match.groupValues[2]) }.getOrNull() ?: return null
        // El texto completo, con su codigo, solo se usa para esta huella y no se guarda.
        val day = Instant.ofEpochMilli(postedAt).atZone(ZoneId.systemDefault()).toLocalDate()
        val hash = MessageDigest.getInstance("SHA-256").digest("$day|$clean".toByteArray())
            .joinToString("") { "%02x".format(it) }
        return YapeNotification("yape:$hash", match.groupValues[1].trim(), amount, postedAt)
    }
}
