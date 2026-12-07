package pe.finanzaspe.app.data.mapper

import pe.finanzaspe.app.data.local.dao.AccountBalanceRow
import pe.finanzaspe.app.data.local.entity.AccountEntity
import pe.finanzaspe.app.data.local.entity.CategoryEntity
import pe.finanzaspe.app.data.local.entity.MovementEntity
import pe.finanzaspe.app.domain.model.Account
import pe.finanzaspe.app.domain.model.AccountBalance
import pe.finanzaspe.app.domain.model.Category
import pe.finanzaspe.app.domain.model.Movement

fun MovementEntity.toDomain() = Movement(
    id = id,
    type = type,
    amountCents = amountCents,
    currency = currency,
    description = description,
    categoryId = categoryId,
    accountId = accountId,
    paymentMethod = paymentMethod,
    origin = origin,
    confirmed = confirmed,
    movementDate = movementDate,
    createdAt = createdAt,
    updatedAt = updatedAt,
    note = note
)

fun Movement.toEntity() = MovementEntity(
    id = id,
    type = type,
    amountCents = amountCents,
    currency = currency,
    description = description,
    categoryId = categoryId,
    accountId = accountId,
    paymentMethod = paymentMethod,
    origin = origin,
    confirmed = confirmed,
    movementDate = movementDate,
    createdAt = createdAt,
    updatedAt = updatedAt,
    note = note
)

fun CategoryEntity.toDomain() = Category(id, name, type, icon, active)
fun Category.toEntity() = CategoryEntity(id, name, type, icon, active)

fun AccountEntity.toDomain() = Account(id, name, type, initialBalanceCents, currency, active)
fun Account.toEntity() = AccountEntity(id, name, type, initialBalanceCents, currency, active)

fun AccountBalanceRow.toDomain() = AccountBalance(
    account = Account(
        id = accountId,
        name = name,
        type = type,
        initialBalanceCents = initialBalanceCents,
        currency = currency,
        active = active
    ),
    initialBalanceCents = initialBalanceCents,
    incomeCents = incomeCents,
    expenseCents = expenseCents,
    movementCount = movementCount
)
