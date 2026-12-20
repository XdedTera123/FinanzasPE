package pe.finanzaspe.app.presentation.gmail

import android.app.PendingIntent
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import pe.finanzaspe.app.domain.gmail.GmailAuthorizationResult
import pe.finanzaspe.app.domain.gmail.GmailConnectionState
import pe.finanzaspe.app.domain.gmail.GmailSyncState
import pe.finanzaspe.app.domain.gmail.GmailSyncSummary
import pe.finanzaspe.app.domain.usecase.AuthorizeGmailUseCase
import pe.finanzaspe.app.domain.usecase.GetGmailConnectionStateUseCase
import pe.finanzaspe.app.domain.usecase.GetGmailSyncSummaryUseCase
import pe.finanzaspe.app.domain.usecase.RevokeGmailAccessUseCase
import pe.finanzaspe.app.domain.usecase.SyncGmailUseCase
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException

data class GmailUiState(
    val connectionState: GmailConnectionState = GmailConnectionState.DISCONNECTED,
    val syncState: GmailSyncState = GmailSyncState.IDLE,
    val summary: GmailSyncSummary = GmailSyncSummary(),
    val message: String? = null,
    val pendingIntent: PendingIntent? = null
)

private const val RECENT_INBOX_QUERY_DAYS = 2

class GmailViewModel(
    private val authorizeGmailUseCase: AuthorizeGmailUseCase,
    private val revokeGmailAccessUseCase: RevokeGmailAccessUseCase,
    getGmailConnectionStateUseCase: GetGmailConnectionStateUseCase,
    private val syncGmailUseCase: SyncGmailUseCase,
    getGmailSyncSummaryUseCase: GetGmailSyncSummaryUseCase
) : ViewModel() {
    private val transientState = MutableStateFlow(GmailUiState())
    private var syncJob: Job? = null
    private var syncRequestId = 0L
    private var userCancelledSyncRequestId: Long? = null
    private var refreshAfterAuthorization = false

    val uiState: StateFlow<GmailUiState> = combine(
        getGmailConnectionStateUseCase(),
        getGmailSyncSummaryUseCase(),
        transientState
    ) { connection, summary, transient ->
        transient.copy(connectionState = connection, summary = summary)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GmailUiState())

    fun connect() {
        viewModelScope.launch {
            transientState.value = transientState.value.copy(syncState = GmailSyncState.AUTHORIZING, message = null)
            handleAuthorization(authorizeGmailUseCase())
        }
    }

    fun handleResolutionResult(data: Intent?) {
        viewModelScope.launch {
            handleAuthorization(authorizeGmailUseCase.handleResult(data), syncAfterAuthorized = refreshAfterAuthorization)
        }
    }

    fun sync(days: Int) {
        refreshBcpInbox(days)
    }

    fun refreshBcpInbox(days: Int = RECENT_INBOX_QUERY_DAYS) {
        if (syncJob?.isActive == true) return
        val requestId = ++syncRequestId
        userCancelledSyncRequestId = null
        syncJob = viewModelScope.launch {
            transientState.value = transientState.value.copy(syncState = GmailSyncState.AUTHORIZING, message = "Actualizando BCP...")
            try {
                val result = syncGmailUseCase(days)
                when (result) {
                    is GmailAuthorizationResult.Authorized -> {
                        if (requestId == syncRequestId) {
                            val summary = uiState.value.summary
                            transientState.value = transientState.value.copy(
                                syncState = if (summary.partialErrors > 0) GmailSyncState.PARTIAL_SUCCESS else GmailSyncState.SUCCESS,
                                message = if (summary.newSuggestions == 0) {
                                    "No se encontraron nuevas operaciones BCP"
                                } else {
                                    "Actualizacion completada"
                                },
                                pendingIntent = null
                            )
                        }
                    }
                    else -> if (requestId == syncRequestId) handleAuthorization(result, syncAfterAuthorized = true)
                }
            } catch (e: CancellationException) {
                if (requestId == syncRequestId && userCancelledSyncRequestId == requestId) {
                    transientState.value = transientState.value.copy(syncState = GmailSyncState.CANCELLED, message = "Sincronizacion cancelada")
                } else if (requestId == syncRequestId) {
                    transientState.value = transientState.value.copy(syncState = GmailSyncState.IDLE, message = null)
                }
            } catch (e: Exception) {
                // Solo el tipo de error: nunca contenido de correos ni tokens.
                android.util.Log.w("FinanzasGmail", "Sync fallo: ${e.javaClass.simpleName} / ${e.cause?.javaClass?.simpleName}")
                if (requestId == syncRequestId) {
                    val reason = (e as? pe.finanzaspe.app.data.remote.gmail.GmailApiException)?.message
                    transientState.value = transientState.value.copy(
                        syncState = GmailSyncState.ERROR,
                        message = reason?.let { "No fue posible actualizar: $it" } ?: "No fue posible actualizar BCP"
                    )
                }
            } finally {
                if (requestId == syncRequestId) {
                    syncJob = null
                    userCancelledSyncRequestId = null
                }
            }
        }
    }

    fun cancelSync() {
        userCancelledSyncRequestId = syncRequestId
        syncJob?.cancel()
    }

    fun disconnect() {
        viewModelScope.launch {
            revokeGmailAccessUseCase()
            transientState.value = transientState.value.copy(syncState = GmailSyncState.IDLE, message = "Gmail desconectado")
        }
    }

    /** Guarda la fecha, descarta lo pendiente anterior y vuelve a buscar. */
    fun applyStartDate(millis: Long, reviewDao: pe.finanzaspe.app.data.local.dao.ReviewDao) {
        viewModelScope.launch {
            val discarded = reviewDao.discardBefore(millis)
            transientState.value = transientState.value.copy(
                message = "Desde ${pe.finanzaspe.app.util.DateUtils.formatDate(millis)}. $discarded pendientes anteriores descartados."
            )
            refreshBcpInbox()
        }
    }

    /** Borra lo sugerido por correo y vuelve a buscar en el rango elegido. */
    fun rescan(reviewDao: pe.finanzaspe.app.data.local.dao.ReviewDao) {
        viewModelScope.launch {
            val removed = reviewDao.resetPendingEmails()
            transientState.value = transientState.value.copy(message = "$removed sugerencias borradas. Buscando de nuevo...")
            refreshBcpInbox()
        }
    }

    fun clearPendingIntent() {
        transientState.value = transientState.value.copy(pendingIntent = null)
    }

    private fun handleAuthorization(result: GmailAuthorizationResult, syncAfterAuthorized: Boolean = false) {
        when (result) {
            is GmailAuthorizationResult.Authorized -> {
                refreshAfterAuthorization = false
                transientState.value = transientState.value.copy(
                    syncState = GmailSyncState.IDLE,
                    message = "Gmail conectado",
                    pendingIntent = null
                )
                if (syncAfterAuthorized) refreshBcpInbox()
            }
            is GmailAuthorizationResult.ResolutionRequired -> {
                refreshAfterAuthorization = syncAfterAuthorized
                transientState.value = transientState.value.copy(
                    syncState = GmailSyncState.AUTHORIZING,
                    pendingIntent = result.pendingIntent,
                    message = if (syncAfterAuthorized) "Autoriza nuevamente Gmail para continuar" else null
                )
            }
            GmailAuthorizationResult.Cancelled -> {
                refreshAfterAuthorization = false
                transientState.value = transientState.value.copy(syncState = GmailSyncState.CANCELLED, message = "Autorizacion cancelada")
            }
            GmailAuthorizationResult.Denied -> {
                refreshAfterAuthorization = false
                transientState.value = transientState.value.copy(syncState = GmailSyncState.ERROR, message = "Autoriza nuevamente Gmail para continuar")
            }
            is GmailAuthorizationResult.Error -> {
                refreshAfterAuthorization = false
                transientState.value = transientState.value.copy(syncState = GmailSyncState.ERROR, message = result.message)
            }
        }
    }
}
