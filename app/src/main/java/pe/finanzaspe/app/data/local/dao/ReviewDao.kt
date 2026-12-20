package pe.finanzaspe.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import pe.finanzaspe.app.data.local.entity.BalanceAnchorEntity
import pe.finanzaspe.app.data.local.entity.CategoryEntity
import pe.finanzaspe.app.data.local.entity.DistinctPairEntity
import pe.finanzaspe.app.data.local.entity.GmailProcessedMessageEntity
import pe.finanzaspe.app.data.local.entity.GmailTransactionSuggestionEntity
import pe.finanzaspe.app.data.local.entity.MerchantCategoryRuleEntity
import pe.finanzaspe.app.data.local.entity.MovementEntity
import pe.finanzaspe.app.data.mapper.toDomain
import pe.finanzaspe.app.domain.review.DuplicateDetector
import pe.finanzaspe.app.domain.review.PENDING_STATUSES
import pe.finanzaspe.app.domain.review.isReviewable
import pe.finanzaspe.app.domain.review.normalizeMerchant
import pe.finanzaspe.app.domain.review.pairKey
import pe.finanzaspe.app.domain.review.title
import kotlinx.coroutines.flow.Flow

const val UNCLASSIFIED_CATEGORY = "Sin clasificar"

@Dao
interface ReviewDao {
    @Query("SELECT * FROM gmail_transaction_suggestions ORDER BY transactionDate DESC, id DESC")
    fun observeSuggestions(): Flow<List<GmailTransactionSuggestionEntity>>

    @Query("SELECT * FROM gmail_transaction_suggestions")
    suspend fun suggestionsOnce(): List<GmailTransactionSuggestionEntity>

    @Query("SELECT * FROM gmail_transaction_suggestions WHERE id = :id")
    suspend fun suggestion(id: Long): GmailTransactionSuggestionEntity?

    @Query("SELECT * FROM movements WHERE accountId IN (SELECT id FROM accounts WHERE active = 1)")
    suspend fun movementsOnce(): List<MovementEntity>

    @Query("SELECT pairKey FROM distinct_pairs")
    fun observeDistinctPairs(): Flow<List<String>>

    @Query("SELECT pairKey FROM distinct_pairs")
    suspend fun distinctPairsOnce(): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDistinctPair(pair: DistinctPairEntity)

    @Query("SELECT id FROM accounts WHERE active = 1 ORDER BY (name = 'BCP débito') DESC, id LIMIT 1")
    suspend fun mainAccountId(): Long?

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun category(id: Long): CategoryEntity?

    @Query("SELECT id FROM categories WHERE name = '$UNCLASSIFIED_CATEGORY' AND type = 'BOTH' LIMIT 1")
    suspend fun unclassifiedId(): Long?

    @Insert
    suspend fun insertMovement(entity: MovementEntity): Long

    @Update
    suspend fun updateSuggestion(entity: GmailTransactionSuggestionEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertProcessed(entity: GmailProcessedMessageEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSuggestion(entity: GmailTransactionSuggestionEntity): Long

    @Query("SELECT * FROM merchant_category_rules WHERE normalizedMerchant = :merchant LIMIT 1")
    suspend fun rule(merchant: String): MerchantCategoryRuleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveRule(rule: MerchantCategoryRuleEntity)

    @Query("SELECT * FROM balance_anchor WHERE id = 1")
    fun observeAnchor(): Flow<BalanceAnchorEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveAnchor(anchor: BalanceAnchorEntity)

    @Query(
        """
        UPDATE gmail_transaction_suggestions SET note = :note
        WHERE id = :id AND status IN ('PENDING', 'NEEDS_REVIEW', 'POSSIBLE_DUPLICATE')
        """
    )
    suspend fun setNote(id: Long, note: String)

    @Transaction
    suspend fun assignCategory(ids: List<Long>, categoryId: Long) {
        val category = requireNotNull(category(categoryId)) { "Categoría inválida" }
        ids.forEach { id ->
            val item = requireNotNull(suggestion(id)) { "Aviso inexistente" }
            require(item.status in PENDING_STATUSES) { "Un aviso ya fue revisado" }
            require(category.type == "BOTH" || category.type == item.detectedType) {
                "La categoría no corresponde al tipo"
            }
            updateSuggestion(item.copy(suggestedCategoryId = categoryId, updatedAt = System.currentTimeMillis()))
        }
    }

    /**
     * Une solo los avisos repetidos: el mas nuevo queda como "unido" y se puede recuperar.
     * Devuelve cuantos unio.
     */
    @Transaction
    suspend fun autoMerge(): Int {
        var merged = 0
        while (true) {
            val pair = DuplicateDetector.find(
                suggestionsOnce().map { it.toDomain() },
                movementsOnce().map { it.toDomain() },
                distinctPairsOnce().toSet()
            ).firstOrNull() ?: return merged
            val item = suggestion(pair.suggestionId) ?: return merged
            updateSuggestion(
                item.copy(status = "MERGED", mergedWith = pair.other.key, updatedAt = System.currentTimeMillis())
            )
            merged++
        }
    }

    /** Aprueba todo el grupo o nada. Los repetidos se unen antes y no crean otro movimiento. */
    @Transaction
    suspend fun approve(ids: List<Long>) {
        require(ids.isNotEmpty()) { "Elige al menos un movimiento" }
        autoMerge()
        val account = requireNotNull(mainAccountId()) { "No existe la cuenta BCP débito" }
        val unclassified = unclassifiedId()
        ids.distinct().forEach { id ->
            val item = requireNotNull(suggestion(id)) { "Aviso inexistente" }
            if (item.status == "CONFIRMED" || item.status == "MERGED") return@forEach
            require(item.toDomain().isReviewable()) { "Un aviso ya no se puede aprobar" }
            val categoryId = requireNotNull(item.suggestedCategoryId ?: unclassified) { "Falta la categoría Sin clasificar" }
            val category = requireNotNull(category(categoryId)) { "Categoría inválida" }
            require(category.type == "BOTH" || category.type == item.detectedType) {
                "La categoría no corresponde al tipo"
            }
            val now = System.currentTimeMillis()
            val movementId = insertMovement(
                MovementEntity(
                    type = item.detectedType,
                    amountCents = requireNotNull(item.amountCents),
                    description = item.toDomain().title(),
                    categoryId = categoryId,
                    accountId = account,
                    paymentMethod = item.paymentMethod.orEmpty(),
                    origin = if (item.gmailMessageId.startsWith("yape:")) "NOTIFICATION" else "GMAIL",
                    movementDate = requireNotNull(item.transactionDate),
                    createdAt = now,
                    note = item.note
                )
            )
            updateSuggestion(
                item.copy(
                    status = "CONFIRMED",
                    generatedMovementId = movementId,
                    suggestedAccountId = account,
                    updatedAt = now
                )
            )
            val merchant = normalizeMerchant(item.merchant.orEmpty())
            if (merchant.isNotBlank() && categoryId != unclassified) {
                val old = rule(merchant)
                saveRule(
                    MerchantCategoryRuleEntity(
                        id = old?.id ?: 0,
                        normalizedMerchant = merchant,
                        categoryId = categoryId,
                        accountId = account,
                        timesConfirmed = (old?.timesConfirmed ?: 0) + 1,
                        updatedAt = now
                    )
                )
            }
        }
    }

    /** Descarta (recuperable) todo lo pendiente anterior a una fecha. */
    @Query(
        """
        UPDATE gmail_transaction_suggestions SET status = 'DISCARDED', updatedAt = :now
        WHERE status IN ('PENDING', 'NEEDS_REVIEW', 'POSSIBLE_DUPLICATE') AND transactionDate < :before
        """
    )
    suspend fun discardBefore(before: Long, now: Long = System.currentTimeMillis()): Int

    /**
     * Borra las sugerencias de correo pendientes para volver a buscarlas.
     * Lo aprobado, descartado o unido se conserva y no se vuelve a sugerir.
     * Los avisos de Yape no se tocan: no se pueden volver a leer.
     */
    @Query(
        """
        DELETE FROM gmail_processed_messages
        WHERE gmailMessageId NOT LIKE 'yape:%' AND gmailMessageId IN (
            SELECT gmailMessageId FROM gmail_transaction_suggestions
            WHERE status IN ('PENDING', 'NEEDS_REVIEW', 'POSSIBLE_DUPLICATE')
        )
        """
    )
    suspend fun resetPendingEmails(): Int

    @Transaction
    suspend fun discard(ids: List<Long>) {
        ids.forEach { id ->
            val item = suggestion(id) ?: return@forEach
            if (item.status in PENDING_STATUSES) {
                updateSuggestion(item.copy(status = "DISCARDED", updatedAt = System.currentTimeMillis()))
            }
        }
    }

    @Transaction
    suspend fun recover(id: Long) {
        val item = suggestion(id) ?: return
        if (item.status != "DISCARDED" && item.status != "MERGED") return
        // Recuperar significa "no era repetido": no se vuelve a unir con el mismo.
        item.mergedWith?.let { insertDistinctPair(DistinctPairEntity(pairKey("s:$id", it))) }
        updateSuggestion(item.copy(status = "PENDING", mergedWith = null, updatedAt = System.currentTimeMillis()))
    }

    @Transaction
    suspend fun addNotification(
        message: GmailProcessedMessageEntity,
        suggestion: GmailTransactionSuggestionEntity
    ): Boolean {
        if (insertProcessed(message) == -1L) return false
        val category = rule(normalizeMerchant(suggestion.merchant.orEmpty()))?.categoryId
        val added = insertSuggestion(
            suggestion.copy(suggestedCategoryId = category, suggestedAccountId = mainAccountId())
        ) != -1L
        if (added) autoMerge()
        return added
    }
}
