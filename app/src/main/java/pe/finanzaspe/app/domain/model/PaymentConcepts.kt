package pe.finanzaspe.app.domain.model

data class PaymentMethodOption(val value: String, val label: String)

val DefaultPaymentMethodOptions = listOf(
    PaymentMethodOption("", "No detectado"),
    PaymentMethodOption("CASH", "Efectivo"),
    PaymentMethodOption("DEBIT_CARD", "Tarjeta de debito"),
    PaymentMethodOption("CREDIT_CARD", "Tarjeta de credito"),
    PaymentMethodOption("YAPE", "Yape"),
    PaymentMethodOption("PLIN", "Plin"),
    PaymentMethodOption("BANK_TRANSFER", "Transferencia bancaria")
)

fun paymentMethodLabel(method: String?): String = when (method) {
    "CASH" -> "Efectivo"
    "DEBIT_CARD" -> "Tarjeta de debito"
    "CREDIT_CARD" -> "Tarjeta de credito"
    "YAPE" -> "Yape"
    "PLIN" -> "Plin"
    "BANK_TRANSFER", "BANK_ACCOUNT" -> "Transferencia bancaria"
    "CARD" -> "Tarjeta"
    null, "" -> "No detectado"
    else -> method
}

fun accountTypeLabel(type: String): String = when (type) {
    "CASH" -> "Efectivo"
    "BANK" -> "Cuenta bancaria"
    "CARD" -> "Tarjeta"
    "YAPE" -> "Yape"
    "PLIN" -> "Plin"
    else -> type
}

fun isLegacyPaymentMethodAccount(account: Account): Boolean {
    val normalizedName = account.name.trim().lowercase()
    return normalizedName in setOf(
        "cuenta bancaria",
        "plin",
        "tarjeta credito",
        "tarjeta debito",
        "tarjeta de credito",
        "tarjeta de debito",
        "yape"
    )
}

fun selectableOperationalAccounts(accounts: List<Account>): List<Account> {
    return accounts.filterNot(::isLegacyPaymentMethodAccount)
}
