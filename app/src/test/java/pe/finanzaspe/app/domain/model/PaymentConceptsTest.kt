package pe.finanzaspe.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentConceptsTest {
    @Test
    fun operationalAccountSelectorKeepsRealAccountsAndHidesPaymentMethods() {
        val accounts = listOf(
            Account(id = 1, name = "Cuenta BCP Soles", type = "BANK", currency = "PEN"),
            Account(id = 2, name = "Cuenta BCP Dolares", type = "BANK", currency = "USD"),
            Account(id = 3, name = "Yape", type = "YAPE", currency = "PEN"),
            Account(id = 4, name = "Tarjeta debito", type = "CARD", currency = "PEN"),
            Account(id = 5, name = "Billetera en efectivo", type = "CASH", currency = "PEN")
        )

        val selectable = selectableOperationalAccounts(accounts)

        assertEquals(5, accounts.size)
        assertEquals(listOf("Cuenta BCP Soles", "Cuenta BCP Dolares", "Billetera en efectivo"), selectable.map { it.name })
        assertFalse(selectable.any { it.name == "Yape" || it.name == "Tarjeta debito" })
        assertEquals("USD", selectable.first { it.name == "Cuenta BCP Dolares" }.currency)
    }

    @Test
    fun fixedPaymentMethodsIncludeCardsYapePlinCashAndBankTransfer() {
        val labels = DefaultPaymentMethodOptions.map { it.label }

        assertTrue(labels.contains("Efectivo"))
        assertTrue(labels.contains("Tarjeta de debito"))
        assertTrue(labels.contains("Tarjeta de credito"))
        assertTrue(labels.contains("Yape"))
        assertTrue(labels.contains("Plin"))
        assertTrue(labels.contains("Transferencia bancaria"))
        assertEquals("Transferencia bancaria", paymentMethodLabel("BANK_ACCOUNT"))
    }

    @Test
    fun accountTypesUseFriendlySpanishLabels() {
        assertEquals("Efectivo", accountTypeLabel("CASH"))
        assertEquals("Cuenta bancaria", accountTypeLabel("BANK"))
        assertEquals("Tarjeta", accountTypeLabel("CARD"))
        assertEquals("Yape", accountTypeLabel("YAPE"))
    }
}
