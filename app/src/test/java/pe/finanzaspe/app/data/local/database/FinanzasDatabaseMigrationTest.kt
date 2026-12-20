package pe.finanzaspe.app.data.local.database

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FinanzasDatabaseMigrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun migration2To3_preservesDataAndCreatesInitialGoalTransaction() {
        createVersion2Database(TEST_DB_2_3).use { db ->
            insertVersion2Data(db)
            FinanzasDatabase.MIGRATION_2_3.migrate(db)
            assertEquals(1, db.count("categories"))
            assertEquals(1, db.count("accounts"))
            assertEquals(1, db.count("movements"))
            assertEquals(1, db.count("budgets"))
            assertEquals(1, db.count("saving_goals"))
            assertEquals(1, db.count("saving_goal_transactions"))
            assertEquals(12_345L, db.long("SELECT amountCents FROM movements WHERE id = 1"))
            assertEquals(20_000L, db.long("SELECT amountLimitCents FROM budgets WHERE id = 1"))
            assertEquals(5_500L, db.long("SELECT amountCents FROM saving_goal_transactions WHERE savingGoalId = 1"))
            assertEquals(
                "Saldo inicial migrado",
                db.string("SELECT description FROM saving_goal_transactions WHERE savingGoalId = 1")
            )
        }
    }

    @Test
    fun migration3To4_addsRecurringTablesWithoutLosingExistingData() {
        createVersion3Database(TEST_DB_3_4).use { db ->
            insertVersion3Data(db)
            FinanzasDatabase.MIGRATION_3_4.migrate(db)
            assertEquals(1, db.count("movements"))
            assertEquals(1, db.count("budgets"))
            assertEquals(1, db.count("saving_goals"))
            assertEquals(1, db.count("saving_goal_transactions"))
            assertNotNull(db.query("SELECT * FROM recurring_transactions").use { it.columnNames })
            assertNotNull(db.query("SELECT * FROM recurring_occurrences").use { it.columnNames })
        }
    }

    @Test
    fun migration2To4_runsFullMigrationChain() {
        createVersion2Database(TEST_DB_2_4).use { db ->
            insertVersion2Data(db)
            FinanzasDatabase.MIGRATION_2_3.migrate(db)
            FinanzasDatabase.MIGRATION_3_4.migrate(db)
            assertEquals(1, db.count("movements"))
            assertEquals(1, db.count("budgets"))
            assertEquals(1, db.count("saving_goals"))
            assertEquals(1, db.count("saving_goal_transactions"))
            assertEquals(5_500L, db.long("SELECT amountCents FROM saving_goal_transactions WHERE savingGoalId = 1"))
            assertEquals(0, db.count("recurring_transactions"))
            assertEquals(0, db.count("recurring_occurrences"))
        }
    }

    @Test
    fun migration4To5_addsGmailTablesAndUniqueIndexes() {
        createVersion4Database(TEST_DB_4_5).use { db ->
            insertVersion3Data(db)
            FinanzasDatabase.MIGRATION_4_5.migrate(db)
            assertEquals(1, db.count("movements"))
            assertNotNull(db.query("SELECT * FROM gmail_processed_messages").use { it.columnNames })
            assertNotNull(db.query("SELECT * FROM gmail_transaction_suggestions").use { it.columnNames })
            assertNotNull(db.query("SELECT * FROM merchant_category_rules").use { it.columnNames })
            db.execSQL(
                """
                INSERT INTO gmail_processed_messages (
                    gmailMessageId, threadId, sender, subject, receivedAt, processedAt,
                    parserId, processingStatus, contentFingerprint, detectedSuggestionId, failureReason
                ) VALUES ('m1', NULL, NULL, NULL, 1000, 1000, NULL, 'DETECTED', NULL, NULL, NULL)
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO gmail_transaction_suggestions (
                    id, gmailMessageId, detectedType, amountCents, currency, merchant,
                    financialInstitution, description, transactionDate, suggestedCategoryId,
                    suggestedAccountId, paymentMethod, confidence, status, generatedMovementId,
                    createdAt, updatedAt
                ) VALUES (1, 'm1', 'EXPENSE', 2500, 'PEN', 'Tienda', NULL, 'Compra',
                    1000, 1, 1, 'Tarjeta', 90, 'PENDING', NULL, 1000, NULL)
                """.trimIndent()
            )
            assertEquals(1, db.count("gmail_transaction_suggestions"))
        }
    }

    @Test
    fun migration2To5_runsFullMigrationChainAndPreservesExistingData() {
        createVersion2Database(TEST_DB_2_5).use { db ->
            insertVersion2Data(db)
            FinanzasDatabase.MIGRATION_2_3.migrate(db)
            FinanzasDatabase.MIGRATION_3_4.migrate(db)
            FinanzasDatabase.MIGRATION_4_5.migrate(db)
            assertEquals(1, db.count("movements"))
            assertEquals(1, db.count("budgets"))
            assertEquals(1, db.count("saving_goals"))
            assertEquals(0, db.count("gmail_processed_messages"))
            assertEquals(0, db.count("gmail_transaction_suggestions"))
            assertEquals(0, db.count("merchant_category_rules"))
        }
    }

    @Test
    fun migration5To6_archivesRemovedFeaturesAndUnblocksCategories() {
        createVersion4Database(TEST_DB_5_6).use { db ->
            insertVersion3Data(db)
            FinanzasDatabase.MIGRATION_4_5.migrate(db)
            FinanzasDatabase.MIGRATION_5_6.migrate(db)
            assertEquals(1, db.count("movements"))
            assertEquals(1, db.count("archive_budgets"))
            assertEquals(1, db.count("archive_saving_goals"))
            assertEquals(1, db.count("archive_saving_goal_transactions"))
            assertEquals(0, db.count("sqlite_master WHERE name = 'budgets'"))
            db.execSQL("PRAGMA foreign_keys = ON")
            db.execSQL("DELETE FROM movements")
            db.execSQL("DELETE FROM categories")
            assertEquals(0, db.count("categories"))
        }
    }

    @Test
    fun migration6To7_mergesDebitAccountsWithoutLosingMovements() {
        createVersion4Database(TEST_DB_5_6).use { db ->
            insertVersion3Data(db)
            FinanzasDatabase.MIGRATION_4_5.migrate(db)
            FinanzasDatabase.MIGRATION_5_6.migrate(db)
            db.execSQL("UPDATE accounts SET name = 'Tarjeta debito' WHERE id = 1")
            listOf(2 to "Cuenta bancaria", 3 to "Yape", 4 to "Plin", 5 to "Tarjeta credito", 6 to "Efectivo").forEach { (id, name) ->
                db.execSQL("INSERT INTO accounts (id, name, type, initialBalanceCents, currency, active) VALUES ($id, '$name', 'T$id', 500, 'PEN', 1)")
            }
            listOf(3, 5).forEach { account ->
                db.execSQL(
                    "INSERT INTO movements (type, amountCents, currency, description, categoryId, accountId, paymentMethod, " +
                        "origin, confirmed, movementDate, createdAt) SELECT type, amountCents, currency, description, " +
                        "categoryId, $account, paymentMethod, origin, confirmed, movementDate, createdAt FROM movements WHERE id = 1"
                )
            }
            val total = db.long("SELECT SUM(amountCents) FROM movements")
            FinanzasDatabase.MIGRATION_6_7.migrate(db)
            assertEquals(3, db.count("movements"))
            assertEquals(total, db.long("SELECT SUM(amountCents) FROM movements"))
            assertEquals(1, db.count("accounts WHERE active = 1"))
            assertEquals("BCP débito", db.string("SELECT name FROM accounts WHERE active = 1"))
            assertEquals(2, db.count("movements WHERE accountId = 2"))
            assertEquals(1, db.count("accounts WHERE name = 'Tarjeta credito' AND active = 0"))
            assertEquals(0, db.count("accounts WHERE name IN ('Plin', 'Efectivo', 'Yape')"))
            assertEquals(6, db.count("archive_accounts"))
            assertEquals(1, db.count("categories WHERE name = 'Sin clasificar'"))
        }
    }

    private fun createVersion2Database(name: String): SupportSQLiteDatabase {
        return openDatabase(name, 2) { db ->
            createVersion2Schema(db)
        }
    }

    private fun createVersion3Database(name: String): SupportSQLiteDatabase {
        return openDatabase(name, 3) { db ->
            createVersion2Schema(db)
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
            db.execSQL("CREATE INDEX index_saving_goal_transactions_savingGoalId ON saving_goal_transactions(savingGoalId)")
            db.execSQL("CREATE INDEX index_saving_goal_transactions_type ON saving_goal_transactions(type)")
            db.execSQL("CREATE INDEX index_saving_goal_transactions_transactionDate ON saving_goal_transactions(transactionDate)")
        }
    }

    private fun createVersion4Database(name: String): SupportSQLiteDatabase {
        return openDatabase(name, 4) { db ->
            createVersion3DatabaseSchema(db)
            FinanzasDatabase.MIGRATION_3_4.migrate(db)
        }
    }

    private fun createVersion3DatabaseSchema(db: SupportSQLiteDatabase) {
        createVersion2Schema(db)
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
        db.execSQL("CREATE INDEX index_saving_goal_transactions_savingGoalId ON saving_goal_transactions(savingGoalId)")
        db.execSQL("CREATE INDEX index_saving_goal_transactions_type ON saving_goal_transactions(type)")
        db.execSQL("CREATE INDEX index_saving_goal_transactions_transactionDate ON saving_goal_transactions(transactionDate)")
    }

    private fun createVersion2Schema(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE categories (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                name TEXT NOT NULL,
                type TEXT NOT NULL,
                icon TEXT NOT NULL,
                active INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX index_categories_name_type ON categories(name, type)")
        db.execSQL(
            """
            CREATE TABLE accounts (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                name TEXT NOT NULL,
                type TEXT NOT NULL,
                initialBalanceCents INTEGER NOT NULL,
                currency TEXT NOT NULL,
                active INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX index_accounts_name_type ON accounts(name, type)")
        db.execSQL(
            """
            CREATE TABLE movements (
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
        db.execSQL("CREATE INDEX index_movements_movementDate ON movements(movementDate)")
        db.execSQL("CREATE INDEX index_movements_type ON movements(type)")
        db.execSQL("CREATE INDEX index_movements_categoryId ON movements(categoryId)")
        db.execSQL("CREATE INDEX index_movements_accountId ON movements(accountId)")
        db.execSQL("CREATE INDEX index_movements_confirmed ON movements(confirmed)")
        db.execSQL(
            """
            CREATE TABLE budgets (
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
        db.execSQL("CREATE INDEX index_budgets_categoryId ON budgets(categoryId)")
        db.execSQL("CREATE UNIQUE INDEX index_budgets_categoryId_month_year ON budgets(categoryId, month, year)")
        db.execSQL(
            """
            CREATE TABLE saving_goals (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                name TEXT NOT NULL,
                targetAmountCents INTEGER NOT NULL,
                currentAmountCents INTEGER NOT NULL,
                targetDate INTEGER,
                status TEXT NOT NULL
            )
            """.trimIndent()
        )
    }

    private fun openDatabase(name: String, version: Int, onCreate: (SupportSQLiteDatabase) -> Unit): SupportSQLiteDatabase {
        context.deleteDatabase(name)
        val configuration = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(name)
            .callback(
                object : SupportSQLiteOpenHelper.Callback(version) {
                    override fun onCreate(db: SupportSQLiteDatabase) = onCreate(db)
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                }
            )
            .build()
        return FrameworkSQLiteOpenHelperFactory().create(configuration).writableDatabase
    }

    private fun insertVersion2Data(db: SupportSQLiteDatabase) {
        db.execSQL("INSERT INTO categories (id, name, type, icon, active) VALUES (1, 'Servicios', 'EXPENSE', 'category', 1)")
        db.execSQL("INSERT INTO accounts (id, name, type, initialBalanceCents, currency, active) VALUES (1, 'Efectivo', 'CASH', 100000, 'PEN', 1)")
        db.execSQL(
            """
            INSERT INTO movements (
                id, type, amountCents, currency, description, categoryId, accountId,
                paymentMethod, origin, confirmed, movementDate, createdAt, updatedAt
            ) VALUES (1, 'EXPENSE', 12345, 'PEN', 'Internet', 1, 1, 'Manual', 'MANUAL', 1, 1000, 1000, NULL)
            """.trimIndent()
        )
        db.execSQL("INSERT INTO budgets (id, categoryId, amountLimitCents, month, year, active) VALUES (1, 1, 20000, 6, 2026, 1)")
        db.execSQL("INSERT INTO saving_goals (id, name, targetAmountCents, currentAmountCents, targetDate, status) VALUES (1, 'Viaje', 100000, 5500, 2000, 'ACTIVE')")
    }

    private fun insertVersion3Data(db: SupportSQLiteDatabase) {
        db.execSQL("INSERT INTO categories (id, name, type, icon, active) VALUES (1, 'Servicios', 'EXPENSE', 'category', 1)")
        db.execSQL("INSERT INTO accounts (id, name, type, initialBalanceCents, currency, active) VALUES (1, 'Efectivo', 'CASH', 100000, 'PEN', 1)")
        db.execSQL(
            """
            INSERT INTO movements (
                id, type, amountCents, currency, description, categoryId, accountId,
                paymentMethod, origin, confirmed, movementDate, createdAt, updatedAt
            ) VALUES (1, 'EXPENSE', 12345, 'PEN', 'Internet', 1, 1, 'Manual', 'MANUAL', 1, 1000, 1000, NULL)
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO budgets (
                id, categoryId, amountLimitCents, month, year, active, alertPercentage, createdAt, updatedAt
            ) VALUES (1, 1, 20000, 6, 2026, 1, 80, 1000, NULL)
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO saving_goals (
                id, name, targetAmountCents, targetDate, status, icon, createdAt, updatedAt
            ) VALUES (1, 'Viaje', 100000, 2000, 'ACTIVE', NULL, 1000, NULL)
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO saving_goal_transactions (
                id, savingGoalId, type, amountCents, description, transactionDate, createdAt
            ) VALUES (1, 1, 'CONTRIBUTION', 5500, 'Saldo inicial migrado', 2000, 1000)
            """.trimIndent()
        )
    }

    private fun SupportSQLiteDatabase.count(table: String): Int {
        return query("SELECT COUNT(*) FROM $table").use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }
    }

    private fun SupportSQLiteDatabase.long(sql: String): Long {
        return query(sql).use { cursor ->
            cursor.moveToFirst()
            cursor.getLong(0)
        }
    }

    private fun SupportSQLiteDatabase.string(sql: String): String {
        return query(sql).use { cursor ->
            cursor.moveToFirst()
            cursor.getString(0)
        }
    }

    private companion object {
        const val TEST_DB_2_3 = "migration-2-3-test"
        const val TEST_DB_3_4 = "migration-3-4-test"
        const val TEST_DB_2_4 = "migration-2-4-test"
        const val TEST_DB_4_5 = "migration-4-5-test"
        const val TEST_DB_5_6 = "migration-5-6-test"
        const val TEST_DB_2_5 = "migration-2-5-test"
    }
}
