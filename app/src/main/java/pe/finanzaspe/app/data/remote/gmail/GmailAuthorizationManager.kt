package pe.finanzaspe.app.data.remote.gmail

import android.app.Activity
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.RevokeAccessRequest
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import pe.finanzaspe.app.data.preferences.GmailPreferences
import pe.finanzaspe.app.domain.gmail.GmailAuthorizationResult
import pe.finanzaspe.app.domain.gmail.GmailAuthorizationToken
import pe.finanzaspe.app.domain.gmail.GmailConnectionState
import pe.finanzaspe.app.domain.repository.GmailAuthorizationRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class GmailAuthorizationManager(
    private val context: Context,
    private val activityProvider: () -> Activity?,
    private val preferences: GmailPreferences? = null
) : GmailAuthorizationRepository {
    private val scope = Scope(GMAIL_READONLY_SCOPE)
    private val state = MutableStateFlow(
        if (preferences?.isConnected() == true) GmailConnectionState.CONNECTED else GmailConnectionState.DISCONNECTED
    )
    override val connectionState: Flow<GmailConnectionState> = state

    override suspend fun requestAuthorization(): GmailAuthorizationResult {
        // Sin pantalla (en segundo plano) solo funciona si el permiso ya fue dado.
        val activity = activityProvider()
        if (activity != null) state.value = GmailConnectionState.AUTHORIZING
        return try {
            val request = AuthorizationRequest.builder()
                .setRequestedScopes(listOf(scope))
                .build()
            val result = (activity?.let(Identity::getAuthorizationClient) ?: Identity.getAuthorizationClient(context)).authorize(request).await()
            mapAuthorizationResult(result)
        } catch (e: ApiException) {
            state.value = if (e.statusCode == 16 || e.statusCode == 12501) GmailConnectionState.DENIED else GmailConnectionState.ERROR
            GmailAuthorizationResult.Denied
        } catch (e: Exception) {
            state.value = GmailConnectionState.ERROR
            GmailAuthorizationResult.Error("No se pudo autorizar Gmail")
        }
    }

    override suspend fun handleAuthorizationResult(data: Intent?): GmailAuthorizationResult {
        if (data == null) {
            state.value = GmailConnectionState.AUTHORIZATION_REQUIRED
            return GmailAuthorizationResult.Cancelled
        }
        return try {
            val result = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)
            mapAuthorizationResult(result)
        } catch (e: ApiException) {
            state.value = if (e.statusCode == 16 || e.statusCode == 12501) GmailConnectionState.DENIED else GmailConnectionState.ERROR
            if (e.statusCode == 12501) GmailAuthorizationResult.Cancelled else GmailAuthorizationResult.Denied
        } catch (e: Exception) {
            state.value = GmailConnectionState.ERROR
            GmailAuthorizationResult.Error("No se pudo leer la respuesta de autorizacion")
        }
    }

    override suspend fun clearInvalidToken() {
        state.value = GmailConnectionState.AUTHORIZATION_REQUIRED
    }

    override suspend fun revokeAccess() {
        val request = RevokeAccessRequest.builder()
            .setScopes(listOf(scope))
            .build()
        runCatching { Identity.getAuthorizationClient(context).revokeAccess(request).await() }
        preferences?.setConnected(false)
        state.value = GmailConnectionState.DISCONNECTED
    }

    override suspend fun disconnect() {
        revokeAccess()
    }

    private fun mapAuthorizationResult(result: AuthorizationResult): GmailAuthorizationResult {
        if (result.hasResolution()) {
            state.value = GmailConnectionState.AUTHORIZATION_REQUIRED
            return GmailAuthorizationResult.ResolutionRequired(result.pendingIntent!!)
        }
        val token = result.accessToken
        return if (token.isNullOrBlank()) {
            state.value = GmailConnectionState.AUTHORIZATION_REQUIRED
            GmailAuthorizationResult.Denied
        } else {
            preferences?.setConnected(true)
            state.value = GmailConnectionState.CONNECTED
            GmailAuthorizationResult.Authorized(GmailAuthorizationToken(token))
        }
    }

    companion object {
        const val GMAIL_READONLY_SCOPE = "https://www.googleapis.com/auth/gmail.readonly"
    }
}

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { continuation ->
    addOnSuccessListener { result -> continuation.resume(result) }
    addOnFailureListener { exception -> continuation.resumeWithException(exception) }
    addOnCanceledListener { continuation.cancel() }
}
