package pe.finanzaspe.app.data.local.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import pe.finanzaspe.app.data.local.dao.AccountDao
import pe.finanzaspe.app.data.local.dao.CategoryDao
import pe.finanzaspe.app.data.local.dao.GmailDao
import pe.finanzaspe.app.data.local.dao.MovementDao
import pe.finanzaspe.app.data.local.dao.ReviewDao
import pe.finanzaspe.app.data.local.dao.UNCLASSIFIED_CATEGORY
import pe.finanzaspe.app.data.local.entity.AccountEntity
import pe.finanzaspe.app.data.local.entity.BalanceAnchorEntity
import pe.finanzaspe.app.data.local.entity.CategoryEntity
import pe.finanzaspe.app.data.local.entity.DistinctPairEntity
import pe.finanzaspe.app.data.local.entity.GmailProcessedMessageEntity
import pe.finanzaspe.app.data.local.entity.GmailTransactionSuggestionEntity
import pe.finanzaspe.app.data.local.entity.MerchantCategoryRuleEntity
import pe.finanzaspe.app.data.local.entity.MovementEntity
import pe.finanzaspe.app.domain.review.normalizeMerchant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        MovementEntity::class,
        CategoryEntity::class,
        AccountEntity::class,
        GmailProcessedMessageEntity::class,
        GmailTransactionSuggestionEntity::class,
        MerchantCategoryRuleEntity::class,
        DistinctPairEntity::class,
        BalanceAnchorEntity::class
    ],
    version = 7,
    exportSchema = true
)
abstract class FinanzasDatabase : RoomDatabase() {
    abstract fun movementDao(): MovementDao
    abstract fun categoryDao(): CategoryDao
    abstract fun accountDao(): AccountDao
    abstract fun gmailDao(): GmailDao
    abstract fun reviewDao(): ReviewDao

    companion object {
        @Volatile
        private var INSTANCE: FinanzasDatabase? = null

        fun getInstance(context: Context): FinanzasDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    FinanzasDatabase::class.java,
                    "finanzas_pe.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
                    .addCallback(seedCallback)
                    .build()
                    .also { INSTANCE = it }
            }
        }

        private val seedCallback = object : Callback() {
            override fun onOpen(db: SupportSQLiteDatabase) {
                super.onOpen(db)
                INSTANCE?.let { database ->
                    CoroutineScope(Dispatchers.IO).launch {
                        seedDefaults(database)
                    }
                }
            }
        }

        private suspend fun seedDefaults(database: FinanzasDatabase) {
            val categoryDao = database.categoryDao()
            if (categoryDao.countCategories() == 0) {
                defaultCategories().forEach { categoryDao.insertCategory(it) }
            }
            if (database.accountDao().countAccounts() == 0) {
                database.accountDao().insertAccount(
                    AccountEntity(name = MAIN_ACCOUNT, type = "BANK", initialBalanceCents = 0)
                )
            }
        }

        internal const val MAIN_ACCOUNT = "BCP débito"

        internal fun defaultCategories(): List<CategoryEntity> {
            val expenses = listOf("Comida", "Transporte", "Compras", "Entretenimiento", "Servicios", "Salud", "Otros")
                .map { CategoryEntity(name = it, type = "EXPENSE", icon = "category") }
            val income = listOf("Sueldo", "Yape recibido", "Transferencia", "Otros")
                .map { CategoryEntity(name = it, type = "INCOME", icon = "income") }
            return expenses + income + CategoryEntity(name = UNCLASSIFIED_CATEGORY, type = "BOTH", icon = "category")
        }

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE categories_new (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        type TEXT NOT NULL,
                        icon TEXT NOT NULL,
                        active INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO categories_new (id, name, type, icon, active)
                    SELECT MIN(id), name, type, icon, active FROM categories GROUP BY name, type
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE categories")
                db.execSQL("ALTER TABLE categories_new RENAME TO categories")
                db.execSQL("CREATE UNIQUE INDEX index_categories_name_type ON categories(name, type)")

                db.execSQL(
                    """
                    CREATE TABLE accounts_new (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        type TEXT NOT NULL,
                        initialBalanceCents INTEGER NOT NULL,
                        currency TEXT NOT NULL,
                        active INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO accounts_new (id, name, type, initialBalanceCents, currency, active)
                    SELECT MIN(id), name, type, CAST(ROUND(initialBalance * 100) AS INTEGER), currency, active
                    FROM accounts GROUP BY name, type
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE accounts")
                db.execSQL("ALTER TABLE accounts_new RENAME TO accounts")
                db.execSQL("CREATE UNIQUE INDEX index_accounts_name_type ON accounts(name, type)")

                db.execSQL(
                    """
                    CREATE TABLE movements_new (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        type TEXT NOT NULL,
                        amountCents INTEGER NOT NULL,
                        currency TEXT NOT NULL,
                        description TEXT NOT NULL,
                        categoryId INTEGER NOT NULL,
                        accountId INTEGER NOT NULL,
                        paymentMethod TEXT NOT NULL,
                        origin TEXT NOT NULL,
                        confirmed INTEGER NOT NULL,
                        movementDate INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER,
                        FOREIGN KEY(categoryId) REFERENCES categories(id) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(accountId) REFERENCES accounts(id) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO movements_new (
                        id, type, amountCents, currency, description, categoryId, accountId,
                        paymentMethod, origin, confirmed, movementDate, createdAt, updatedAt
                    )
                    SELECT id, type, CAST(ROUND(amount * 100) AS INTEGER), currency, description, categoryId, accountId,
                        paymentMethod, origin, confirmed, movementDate, createdAt, updatedAt
                    FROM movements
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE movements")
                db.execSQL("ALTER TABLE movements_new RENAME TO movements")
                db.execSQL("CREATE INDEX index_movements_movementDate ON movements(movementDate)")
                db.execSQL("CREATE INDEX index_movements_type ON movements(type)")
                db.execSQL("CREATE INDEX index_movements_categoryId ON movements(categoryId)")
                db.execSQL("CREATE INDEX index_movements_accountId ON movements(accountId)")
                db.execSQL("CREATE INDEX index_movements_confirmed ON movements(confirmed)")

                db.execSQL(
                    """
                    CREATE TABLE budgets_new (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        categoryId INTEGER NOT NULL,
                        amountLimitCents INTEGER NOT NULL,
                        month INTEGER NOT NULL,
                        year INTEGER NOT NULL,
                        active INTEGER NOT NULL,
                        FOREIGN KEY(categoryId) REFERENCES categories(id) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO budgets_new (id, categoryId, amountLimitCents, month, year, active)
                    SELECT id, categoryId, CAST(ROUND(amountLimit * 100) AS INTEGER), month, year, active FROM budgets
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE budgets")
                db.execSQL("ALTER TABLE budgets_new RENAME TO budgets")
                db.execSQL("CREATE INDEX index_budgets_categoryId ON budgets(categoryId)")
                db.execSQL("CREATE UNIQUE INDEX index_budgets_categoryId_month_year ON budgets(categoryId, month, year)")

                db.execSQL(
                    """
                    CREATE TABLE saving_goals_new (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        targetAmountCents INTEGER NOT NULL,
                        currentAmountCents INTEGER NOT NULL,
                        targetDate INTEGER,
                        status TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO saving_goals_new (id, name, targetAmountCents, currentAmountCents, targetDate, status)
                    SELECT id, name, CAST(ROUND(targetAmount * 100) AS INTEGER),
                        CAST(ROUND(currentAmount * 100) AS INTEGER), targetDate, status
                    FROM saving_goals
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE saving_goals")
                db.execSQL("ALTER TABLE saving_goals_new RENAME TO saving_goals")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE budgets ADD COLUMN alertPercentage INTEGER NOT NULL DEFAULT 80")
                db.execSQL("ALTER TABLE budgets ADD COLUMN createdAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE budgets ADD COLUMN updatedAt INTEGER")

                db.execSQL(
                    """
                    CREATE TABLE saving_goals_new (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        targetAmountCents INTEGER NOT NULL,
                        targetDate INTEGER,
                        status TEXT NOT NULL,
                        icon TEXT,
                        createdAt INTEGER NOT NULL DEFAULT 0,
                        updatedAt INTEGER
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO saving_goals_new (id, name, targetAmountCents, targetDate, status, icon, createdAt, updatedAt)
                    SELECT id, name, targetAmountCents, targetDate, status, NULL, 0, NULL FROM saving_goals
                    """.trimIndent()
                )
                db.execSQL("CREATE TEMP TABLE legacy_goal_amounts AS SELECT id, currentAmountCents, targetDate FROM saving_goals")
                db.execSQL("DROP TABLE saving_goals")
                db.execSQL("ALTER TABLE saving_goals_new RENAME TO saving_goals")
                db.execSQL("CREATE INDEX index_saving_goals_status ON saving_goals(status)")
                db.execSQL(
                    """
                    CREATE TABLE saving_goal_transactions (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        savingGoalId INTEGER NOT NULL,
                        type TEXT NOT NULL,
                        amountCents INTEGER NOT NULL,
                        description TEXT NOT NULL,
                        transactionDate INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL,
                        FOREIGN KEY(savingGoalId) REFERENCES saving_goals(id) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO saving_goal_transactions (savingGoalId, type, amountCents, description, transactionDate, createdAt)
                    SELECT id, 'CONTRIBUTION', currentAmountCents, 'Saldo inicial migrado', COALESCE(targetDate, 0), 0
                    FROM legacy_goal_amounts WHERE currentAmountCents > 0
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE legacy_goal_amounts")
                db.execSQL("CREATE INDEX index_saving_goal_transactions_savingGoalId ON saving_goal_transactions(savingGoalId)")
                db.execSQL("CREATE INDEX index_saving_goal_transactions_type ON saving_goal_transactions(type)")
                db.execSQL("CREATE INDEX index_saving_goal_transactions_transactionDate ON saving_goal_transactions(transactionDate)")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE recurring_transactions (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        type TEXT NOT NULL,
                        amountCents INTEGER NOT NULL,
                        categoryId INTEGER NOT NULL,
                        accountId INTEGER NOT NULL,
                        description TEXT NOT NULL,
                        paymentMethod TEXT NOT NULL,
                        frequency TEXT NOT NULL,
                        intervalValue INTEGER NOT NULL,
                        startDate INTEGER NOT NULL,
                        nextOccurrenceDate INTEGER NOT NULL,
                        endDate INTEGER,
                        reminderEnabled INTEGER NOT NULL,
                        reminderHour INTEGER NOT NULL,
                        reminderMinute INTEGER NOT NULL,
                        active INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER,
                        FOREIGN KEY(categoryId) REFERENCES categories(id) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(accountId) REFERENCES accounts(id) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX index_recurring_transactions_categoryId ON recurring_transactions(categoryId)")
                db.execSQL("CREATE INDEX index_recurring_transactions_accountId ON recurring_transactions(accountId)")
                db.execSQL("CREATE INDEX index_recurring_transactions_nextOccurrenceDate ON recurring_transactions(nextOccurrenceDate)")
                db.execSQL("CREATE INDEX index_recurring_transactions_active ON recurring_transactions(active)")

                db.execSQL(
                    """
                    CREATE TABLE recurring_occurrences (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        recurringTransactionId INTEGER NOT NULL,
                        scheduledDate INTEGER NOT NULL,
                        status TEXT NOT NULL,
                        generatedMovementId INTEGER,
                        postponedUntil INTEGER,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER,
                        FOREIGN KEY(recurringTransactionId) REFERENCES recurring_transactions(id) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(generatedMovementId) REFERENCES movements(id) ON UPDATE NO ACTION ON DELETE SET NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX index_recurring_occurrences_recurringTransactionId_scheduledDate ON recurring_occurrences(recurringTransactionId, scheduledDate)")
                db.execSQL("CREATE INDEX index_recurring_occurrences_status ON recurring_occurrences(status)")
                db.execSQL("CREATE INDEX index_recurring_occurrences_scheduledDate ON recurring_occurrences(scheduledDate)")
                db.execSQL("CREATE INDEX index_recurring_occurrences_generatedMovementId ON recurring_occurrences(generatedMovementId)")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE gmail_processed_messages (
                        gmailMessageId TEXT NOT NULL PRIMARY KEY,
                        threadId TEXT,
                        sender TEXT,
                        subject TEXT,
                        receivedAt INTEGER NOT NULL,
                        processedAt INTEGER NOT NULL,
                        parserId TEXT,
                        processingStatus TEXT NOT NULL,
                        contentFingerprint TEXT,
                        detectedSuggestionId INTEGER,
                        failureReason TEXT
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX index_gmail_processed_messages_processingStatus ON gmail_processed_messages(processingStatus)")
                db.execSQL("CREATE INDEX index_gmail_processed_messages_receivedAt ON gmail_processed_messages(receivedAt)")
                db.execSQL("CREATE INDEX index_gmail_processed_messages_detectedSuggestionId ON gmail_processed_messages(detectedSuggestionId)")
                db.execSQL(
                    """
                    CREATE TABLE gmail_transaction_suggestions (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        gmailMessageId TEXT NOT NULL,
                        detectedType TEXT NOT NULL,
                        amountCents INTEGER,
                        currency TEXT,
                        merchant TEXT,
                        financialInstitution TEXT,
                        description TEXT,
                        transactionDate INTEGER,
                        suggestedCategoryId INTEGER,
                        suggestedAccountId INTEGER,
                        paymentMethod TEXT,
                        confidence INTEGER NOT NULL,
                        status TEXT NOT NULL,
                        generatedMovementId INTEGER,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER,
                        FOREIGN KEY(gmailMessageId) REFERENCES gmail_processed_messages(gmailMessageId) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(suggestedCategoryId) REFERENCES categories(id) ON UPDATE NO ACTION ON DELETE SET NULL,
                        FOREIGN KEY(suggestedAccountId) REFERENCES accounts(id) ON UPDATE NO ACTION ON DELETE SET NULL,
                        FOREIGN KEY(generatedMovementId) REFERENCES movements(id) ON UPDATE NO ACTION ON DELETE SET NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX index_gmail_transaction_suggestions_gmailMessageId ON gmail_transaction_suggestions(gmailMessageId)")
                db.execSQL("CREATE INDEX index_gmail_transaction_suggestions_status ON gmail_transaction_suggestions(status)")
                db.execSQL("CREATE INDEX index_gmail_transaction_suggestions_suggestedCategoryId ON gmail_transaction_suggestions(suggestedCategoryId)")
                db.execSQL("CREATE INDEX index_gmail_transaction_suggestions_suggestedAccountId ON gmail_transaction_suggestions(suggestedAccountId)")
                db.execSQL("CREATE INDEX index_gmail_transaction_suggestions_generatedMovementId ON gmail_transaction_suggestions(generatedMovementId)")
                db.execSQL(
                    """
                    CREATE TABLE merchant_category_rules (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        normalizedMerchant TEXT NOT NULL,
                        categoryId INTEGER NOT NULL,
                        accountId INTEGER,
                        timesConfirmed INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX index_merchant_category_rules_normalizedMerchant ON merchant_category_rules(normalizedMerchant)")
                db.execSQL("CREATE INDEX index_merchant_category_rules_categoryId ON merchant_category_rules(categoryId)")
                db.execSQL("CREATE INDEX index_merchant_category_rules_accountId ON merchant_category_rules(accountId)")
            }
        }

        // Funciones retiradas en 2.0.0. Las copias archive_ no tienen llaves foraneas,
        // asi los datos se pueden recuperar sin bloquear categorias ni cuentas.
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf(
                    "recurring_occurrences",
                    "recurring_transactions",
                    "saving_goal_transactions",
                    "saving_goals",
                    "budgets"
                ).forEach { table ->
                    db.execSQL("CREATE TABLE archive_$table AS SELECT * FROM $table")
                    db.execSQL("DROP TABLE $table")
                }
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE movements ADD COLUMN note TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE gmail_transaction_suggestions ADD COLUMN note TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE gmail_transaction_suggestions ADD COLUMN operationNumber TEXT")
                db.execSQL("ALTER TABLE gmail_transaction_suggestions ADD COLUMN mergedWith TEXT")
                db.execSQL("CREATE TABLE distinct_pairs (pairKey TEXT NOT NULL PRIMARY KEY)")
                db.execSQL(
                    "CREATE TABLE balance_anchor (id INTEGER NOT NULL PRIMARY KEY, " +
                        "amountCents INTEGER NOT NULL, anchoredAt INTEGER NOT NULL)"
                )
                db.execSQL("CREATE TABLE archive_accounts AS SELECT * FROM accounts")
                db.execSQL(
                    "CREATE TABLE archive_movement_accounts AS " +
                        "SELECT id AS movementId, accountId, description FROM movements"
                )
                mergeDebitAccounts(db)
                simplifyCategories(db)
                // El titulo pasa a ser el comercio en lugar del asunto del correo.
                val merchant = "FROM gmail_transaction_suggestions s WHERE s.generatedMovementId = movements.id " +
                    "AND s.merchant IS NOT NULL AND s.merchant != ''"
                db.execSQL(
                    "UPDATE movements SET description = (SELECT s.merchant $merchant LIMIT 1) " +
                        "WHERE origin = 'GMAIL' AND description LIKE 'Realizaste un consumo%' " +
                        "AND EXISTS (SELECT 1 $merchant)"
                )
            }
        }

        private fun mergeDebitAccounts(db: SupportSQLiteDatabase) {
            val debitNames = listOf("bcp debito", "cuenta bancaria", "tarjeta debito", "tarjeta de debito", "yape")
            val accounts = mutableListOf<Pair<Long, String>>()
            db.query("SELECT id, name FROM accounts ORDER BY id").use { cursor ->
                while (cursor.moveToNext()) {
                    accounts += cursor.getLong(0) to normalizeMerchant(cursor.getString(1))
                }
            }
            val debit = accounts.filter { it.second in debitNames }.sortedBy { debitNames.indexOf(it.second) }
            val target = debit.firstOrNull()?.first
            debit.drop(1).forEach { (id, _) ->
                db.execSQL("UPDATE movements SET accountId = $target WHERE accountId = $id")
                db.execSQL("UPDATE gmail_transaction_suggestions SET suggestedAccountId = $target WHERE suggestedAccountId = $id")
                db.execSQL("UPDATE merchant_category_rules SET accountId = $target WHERE accountId = $id")
                db.execSQL("DELETE FROM accounts WHERE id = $id")
            }
            if (target == null) {
                db.execSQL(
                    "INSERT INTO accounts (name, type, initialBalanceCents, currency, active) " +
                        "VALUES ('$MAIN_ACCOUNT', 'BANK', 0, 'PEN', 1)"
                )
            } else {
                db.execSQL(
                    "UPDATE accounts SET name = '$MAIN_ACCOUNT', type = 'BANK', " +
                        "initialBalanceCents = 0, active = 1 WHERE id = $target"
                )
            }
            val disposable = setOf("efectivo", "plin", "tarjeta credito", "tarjeta de credito")
            accounts.filter { it.second !in debitNames }.forEach { (id, name) ->
                db.execSQL("UPDATE merchant_category_rules SET accountId = NULL WHERE accountId = $id")
                db.execSQL("UPDATE gmail_transaction_suggestions SET suggestedAccountId = NULL WHERE suggestedAccountId = $id")
                if (name in disposable) {
                    db.execSQL(
                        "DELETE FROM accounts WHERE id = $id " +
                            "AND NOT EXISTS (SELECT 1 FROM movements WHERE accountId = $id)"
                    )
                }
                // Si queda, se oculta sin borrar sus movimientos.
                db.execSQL("UPDATE accounts SET active = 0 WHERE id = $id")
            }
        }

        private fun simplifyCategories(db: SupportSQLiteDatabase) {
            db.execSQL(
                "UPDATE categories SET active = 0 WHERE type = 'EXPENSE' " +
                    "AND name IN ('Educacion', 'Suscripciones', 'Deudas')"
            )
            db.execSQL(
                "UPDATE categories SET active = 0 WHERE type = 'INCOME' " +
                    "AND name IN ('Freelance', 'Ventas', 'Apoyo familiar', 'Devoluciones', 'Otros ingresos')"
            )
            defaultCategories().forEach {
                db.execSQL(
                    "INSERT OR IGNORE INTO categories (name, type, icon, active) VALUES (?, ?, ?, 1)",
                    arrayOf<Any>(it.name, it.type, it.icon)
                )
            }
        }
    }
}
