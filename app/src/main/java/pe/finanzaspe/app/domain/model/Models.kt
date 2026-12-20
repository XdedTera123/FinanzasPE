package pe.finanzaspe.app.domain.model

data class Movement(
    val id: Long = 0,
    val type: String,
    val amountCents: Long,
    val currency: String = "PEN",
    val description: String,
    val categoryId: Long,
    val accountId: Long,
    val paymentMethod: String,
    val origin: String = "MANUAL",
    val confirmed: Boolean = true,
    val movementDate: Long,
    val createdAt: Long,
    val updatedAt: Long? = null,
    val note: String = ""
)

data class Category(
    val id: Long = 0,
    val name: String,
    val type: String,
    val icon: String = "category",
    val active: Boolean = true
)

data class CategoryDeletionEligibility(
    val categoryId: Long,
    val movementCount: Int,
    val pendingGmailSuggestionCount: Int,
    val merchantRuleCount: Int
) {
    val dependencyCount: Int
        get() = movementCount +
            pendingGmailSuggestionCount +
            merchantRuleCount

    val canDelete: Boolean
        get() = dependencyCount == 0
}

data class Account(
    val id: Long = 0,
    val name: String,
    val type: String,
    val initialBalanceCents: Long = 0,
    val currency: String = "PEN",
    val active: Boolean = true
)

data class AccountBalance(
    val account: Account,
    val initialBalanceCents: Long,
    val incomeCents: Long,
    val expenseCents: Long,
    val movementCount: Int,
    val currentBalanceCents: Long = initialBalanceCents + incomeCents - expenseCents
)

data class AccountDeletionEligibility(
    val accountId: Long,
    val currentBalanceCents: Long,
    val movementCount: Int,
    val pendingGmailSuggestionCount: Int,
    val merchantRuleCount: Int
) {
    val canDelete: Boolean
        get() = currentBalanceCents == 0L &&
            movementCount == 0 &&
            pendingGmailSuggestionCount == 0 &&
            merchantRuleCount == 0
}

data class MovementFilter(
    val type: String? = null,
    val accountId: Long? = null,
    val categoryId: Long? = null,
    val startDate: Long? = null,
    val endDate: Long? = null,
    val searchQuery: String = ""
) {
    val hasFilters: Boolean
        get() = type != null ||
            accountId != null ||
            categoryId != null ||
            startDate != null ||
            endDate != null ||
            searchQuery.isNotBlank()
}

data class MonthlySummary(
    val incomeCents: Long = 0,
    val expensesCents: Long = 0,
    val balanceCents: Long = 0,
    val topCategoryName: String = "Sin gastos",
    val topCategoryAmountCents: Long = 0
)

data class CategoryExpenseSummary(
    val categoryId: Long,
    val categoryName: String,
    val amountCents: Long
)
