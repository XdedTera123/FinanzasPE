package pe.finanzaspe.app.data.preferences

import androidx.test.core.app.ApplicationProvider
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GmailPreferencesTest {
    private val prefs = GmailPreferences(ApplicationProvider.getApplicationContext())
    private fun day(value: String) = LocalDate.parse(value).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test
    fun rollingDaysMoveWithToday() {
        prefs.setRollingDays(5)
        // Hoy (19) y los 4 dias anteriores.
        assertEquals(day("2026-12-15"), prefs.startDate(LocalDate.parse("2026-12-19")))
        assertEquals(day("2026-12-16"), prefs.startDate(LocalDate.parse("2026-12-20")))
    }

    @Test
    fun fixedDateReplacesRollingDays() {
        prefs.setRollingDays(10)
        prefs.setStartDate(day("2026-12-01"))
        assertNull(prefs.rollingDays())
        assertEquals(day("2026-12-01"), prefs.startDate(LocalDate.parse("2026-12-19")))
    }
}
