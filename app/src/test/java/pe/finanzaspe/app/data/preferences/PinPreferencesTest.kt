package pe.finanzaspe.app.data.preferences

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PinPreferencesTest {
    private var now = 1_000_000L
    private val pins = PinPreferences(ApplicationProvider.getApplicationContext()) { now }

    @Test
    fun savesOnlyAHashAndVerifies() {
        assertFalse(pins.hasPin())
        pins.setPin("4821")
        assertTrue(pins.hasPin())
        assertTrue(pins.verify("4821"))
        assertFalse(pins.verify("1111"))
        val stored = ApplicationProvider.getApplicationContext<android.content.Context>()
            .getSharedPreferences("finanzaspe_security", 0).all.values.joinToString()
        assertFalse(stored.contains("4821"))
    }

    @Test
    fun fiveFailuresForceAWait() {
        pins.setPin("4821")
        repeat(5) { assertFalse(pins.verify("0000")) }
        assertEquals(30_000L, pins.waitMillis())
        assertFalse("Bloqueado aunque el PIN sea correcto", pins.verify("4821"))
        now += 30_001
        assertTrue(pins.verify("4821"))
    }

    @Test
    fun rejectsInvalidFormat() {
        assertFalse(PinPreferences.isValidFormat("12"))
        assertFalse(PinPreferences.isValidFormat("12a4"))
        assertTrue(PinPreferences.isValidFormat("123456"))
    }
}
