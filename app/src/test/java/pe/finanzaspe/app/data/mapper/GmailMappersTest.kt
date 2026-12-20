package pe.finanzaspe.app.data.mapper

import pe.finanzaspe.app.data.local.entity.GmailTransactionSuggestionEntity
import pe.finanzaspe.app.domain.gmail.GmailTransactionSuggestion
import org.junit.Assert.assertEquals
import org.junit.Test

class GmailMappersTest {
    @Test
    fun entityAndDomainPreserveAmountCents() {
        val entity = GmailTransactionSuggestionEntity(
            id = 1,
            gmailMessageId = "gmail-1",
            detectedType = "EXPENSE",
            amountCents = 2590,
            currency = "PEN",
            merchant = "Comercio",
            financialInstitution = null,
            description = "Compra",
            transactionDate = 1000,
            suggestedCategoryId = 2,
            suggestedAccountId = 3,
            paymentMethod = "Tarjeta",
            confidence = 90,
            status = "PENDING",
            generatedMovementId = null,
            createdAt = 1000,
            updatedAt = null
        )
        val domain = entity.toDomain()
        assertEquals(2590L, domain.amountCents)
        assertEquals(2590L, domain.toEntity().amountCents)
    }

    @Test
    fun domainAndEntityPreserveAmountCents() {
        val domain = GmailTransactionSuggestion(
            id = 1,
            gmailMessageId = "gmail-1",
            detectedType = "EXPENSE",
            amountCents = 2590,
            currency = "PEN",
            merchant = "Comercio",
            financialInstitution = null,
            description = "Compra",
            transactionDate = 1000,
            suggestedCategoryId = 2,
            suggestedAccountId = 3,
            paymentMethod = "Tarjeta",
            confidence = 90,
            status = "PENDING",
            generatedMovementId = null,
            createdAt = 1000,
            updatedAt = null
        )
        assertEquals(2590L, domain.toEntity().toDomain().amountCents)
    }
}
