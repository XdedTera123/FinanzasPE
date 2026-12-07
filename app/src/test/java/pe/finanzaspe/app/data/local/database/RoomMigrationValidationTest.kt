package pe.finanzaspe.app.data.local.database

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RoomMigrationValidationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), FinanzasDatabase::class.java)

    @Test
    fun version5OpensAsVersion7() {
        // La ruta completa evita un problema de la herramienta en Windows.
        val file = InstrumentationRegistry.getInstrumentation().targetContext.getDatabasePath("validacion")
        file.parentFile?.mkdirs()
        val name = file.absolutePath
        helper.createDatabase(name, 5).close()
        helper.runMigrationsAndValidate(
            name, 7, false, FinanzasDatabase.MIGRATION_5_6, FinanzasDatabase.MIGRATION_6_7
        ).close()
    }
}
