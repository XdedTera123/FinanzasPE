package pe.finanzaspe.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "movements",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index("movementDate"),
        Index("type"),
        Index("categoryId"),
        Index("accountId"),
        Index("confirmed")
    ]
)
data class MovementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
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
    @ColumnInfo(defaultValue = "''") val note: String = ""
)

@Entity(
    tableName = "categories",
    indices = [Index(value = ["name", "type"], unique = true)]
)
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: String,
    val icon: String,
    val active: Boolean = true
)

@Entity(
    tableName = "accounts",
    indices = [Index(value = ["name", "type"], unique = true)]
)
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: String,
    val initialBalanceCents: Long,
    val currency: String = "PEN",
    val active: Boolean = true
)

@Entity(
    tableName = "gmail_processed_messages",
    indices = [
        Index("processingStatus"),
        Index("receivedAt"),
        Index("detectedSuggestionId")
    ]
)
data class GmailProcessedMessageEntity(
    @PrimaryKey val gmailMessageId: String,
    val threadId: String?,
    val sender: String?,
    val subject: String?,
    val receivedAt: Long,
    val processedAt: Long,
    val parserId: String?,
    val processingStatus: String,
    val contentFingerprint: String?,
    val detectedSuggestionId: Long?,
    val failureReason: String?
)

@Entity(
    tableName = "gmail_transaction_suggestions",
    foreignKeys = [
        ForeignKey(
            entity = GmailProcessedMessageEntity::class,
            parentColumns = ["gmailMessageId"],
            childColumns = ["gmailMessageId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["suggestedCategoryId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["suggestedAccountId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = MovementEntity::class,
            parentColumns = ["id"],
            childColumns = ["generatedMovementId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["gmailMessageId"], unique = true),
        Index("status"),
        Index("suggestedCategoryId"),
        Index("suggestedAccountId"),
        Index("generatedMovementId")
    ]
)
data class GmailTransactionSuggestionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val gmailMessageId: String,
    val detectedType: String,
    val amountCents: Long?,
    val currency: String?,
    val merchant: String?,
    val financialInstitution: String?,
    val description: String?,
    val transactionDate: Long?,
    val suggestedCategoryId: Long?,
    val suggestedAccountId: Long?,
    val paymentMethod: String?,
    val confidence: Int,
    val status: String,
    val generatedMovementId: Long?,
    val createdAt: Long,
    val updatedAt: Long?,
    @ColumnInfo(defaultValue = "''") val note: String = "",
    val operationNumber: String? = null,
    val mergedWith: String? = null
)

@Entity(
    tableName = "merchant_category_rules",
    indices = [Index(value = ["normalizedMerchant"], unique = true), Index("categoryId"), Index("accountId")]
)
data class MerchantCategoryRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val normalizedMerchant: String,
    val categoryId: Long,
    val accountId: Long?,
    val timesConfirmed: Int,
    val updatedAt: Long
)

/** Pares que el usuario marco como operaciones distintas. */
@Entity(tableName = "distinct_pairs")
data class DistinctPairEntity(@PrimaryKey val pairKey: String)

@Entity(tableName = "balance_anchor")
data class BalanceAnchorEntity(
    @PrimaryKey val id: Int = 1,
    val amountCents: Long,
    val anchoredAt: Long
)
