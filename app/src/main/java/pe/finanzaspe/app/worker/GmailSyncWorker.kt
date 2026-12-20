package pe.finanzaspe.app.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import pe.finanzaspe.app.AppContainer
import pe.finanzaspe.app.domain.gmail.GmailAuthorizationResult
import java.util.concurrent.TimeUnit

/**
 * Revisa Gmail sin abrir la app. Si Google pide volver a autorizar, no hace nada:
 * el permiso solo se puede dar desde la pantalla.
 */
class GmailSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = AppContainer(applicationContext)
        if (!container.gmailPreferences.isConnected()) return Result.success()
        return runCatching {
            when (container.syncGmailUseCase(BACKGROUND_DAYS)) {
                is GmailAuthorizationResult.Authorized -> {
                    container.reviewDao.autoMerge()
                    Result.success()
                }
                else -> Result.success()
            }
        }.getOrElse { Result.retry() }
    }

    companion object {
        private const val BACKGROUND_DAYS = 90
        private const val PERIODIC = "gmail_sync_periodic"
        private const val NOW = "gmail_sync_now"
        private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun schedule(context: Context) {
            val manager = WorkManager.getInstance(context)
            manager.enqueueUniquePeriodicWork(
                PERIODIC,
                ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<GmailSyncWorker>(3, TimeUnit.HOURS).setConstraints(network).build()
            )
            manager.enqueueUniqueWork(
                NOW,
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<GmailSyncWorker>().setConstraints(network).build()
            )
        }
    }
}
