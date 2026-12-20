package pe.finanzaspe.app.notifications

import android.app.Notification
import android.content.ComponentName
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import pe.finanzaspe.app.data.local.database.FinanzasDatabase
import pe.finanzaspe.app.data.local.entity.GmailProcessedMessageEntity
import pe.finanzaspe.app.data.local.entity.GmailTransactionSuggestionEntity
import pe.finanzaspe.app.domain.review.YapeNotification
import pe.finanzaspe.app.domain.review.YapeNotificationParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Solo procesa avisos de Yape. El texto original no se guarda. */
class PaymentNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onListenerConnected() {
        runCatching { activeNotifications }.getOrNull()?.forEach(::handle)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) = handle(sbn)

    override fun onListenerDisconnected() {
        // Pide a Android volver a conectar la escucha; al reconectar se revisan los avisos en la barra.
        requestRebind(ComponentName(this, PaymentNotificationListener::class.java))
    }

    private fun handle(sbn: StatusBarNotification) {
        if (sbn.packageName != YapeNotificationParser.PACKAGE_NAME) return
        if (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val extras = sbn.notification.extras
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString() ?: return
        val parsed = YapeNotificationParser.parse(sbn.packageName, text, sbn.postTime) ?: return
        scope.launch {
            runCatching {
                FinanzasDatabase.getInstance(applicationContext).reviewDao()
                    .addNotification(parsed.toMessage(), parsed.toSuggestion())
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

internal fun YapeNotification.toMessage() = GmailProcessedMessageEntity(
    gmailMessageId = id,
    threadId = null,
    sender = null,
    subject = null,
    receivedAt = receivedAt,
    processedAt = System.currentTimeMillis(),
    parserId = "yape_notification",
    processingStatus = "DETECTED",
    contentFingerprint = null,
    detectedSuggestionId = null,
    failureReason = null
)

internal fun YapeNotification.toSuggestion() = GmailTransactionSuggestionEntity(
    gmailMessageId = id,
    detectedType = "INCOME",
    amountCents = amountCents,
    currency = "PEN",
    merchant = sender,
    financialInstitution = "YAPE",
    description = "YAPE_RECEIVED - Yape recibido",
    transactionDate = receivedAt,
    suggestedCategoryId = null,
    suggestedAccountId = null,
    paymentMethod = "YAPE",
    confidence = 95,
    status = "PENDING",
    generatedMovementId = null,
    createdAt = System.currentTimeMillis(),
    updatedAt = null
)
