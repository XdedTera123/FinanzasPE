package pe.finanzaspe.app.data.remote.gmail

sealed class GmailApiException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class Unauthorized : GmailApiException("Autorizacion vencida o revocada")
    class Forbidden : GmailApiException("Acceso denegado a Gmail")
    class RateLimited : GmailApiException("Limite temporal de Gmail alcanzado")
    class ServerError(code: Int) : GmailApiException("Gmail respondio con error $code")
    class Network(cause: Throwable) : GmailApiException("No se pudo conectar con Gmail", cause)
    class Timeout(cause: Throwable) : GmailApiException("La consulta a Gmail excedio el tiempo limite", cause)
    class Permanent(message: String) : GmailApiException(message)
    class Cancelled : GmailApiException("Sincronizacion cancelada")
}

val GmailApiException.isRecoverable: Boolean
    get() = this is GmailApiException.RateLimited ||
        this is GmailApiException.ServerError ||
        this is GmailApiException.Network ||
        this is GmailApiException.Timeout ||
        this is GmailApiException.Unauthorized
