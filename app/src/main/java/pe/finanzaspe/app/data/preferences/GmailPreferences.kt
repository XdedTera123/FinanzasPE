package pe.finanzaspe.app.data.preferences

import android.content.Context
import java.time.LocalDate
import java.time.ZoneId

/** Solo guarda si el usuario conecto Gmail. Nunca guarda tokens. */
class GmailPreferences(context: Context) {
    private val preferences = context.getSharedPreferences("finanzaspe_gmail", Context.MODE_PRIVATE)

    fun isConnected(): Boolean = preferences.getBoolean(KEY_CONNECTED, false)

    /** Ultimos N dias (se mueve con el tiempo) o null si se usa una fecha fija. */
    fun rollingDays(): Int? = preferences.getInt(KEY_DAYS, 0).takeIf { it > 0 }

    /** Desde cuando se leen correos (inicio del dia); null = ultimos 90 dias. */
    fun startDate(today: LocalDate = LocalDate.now()): Long? {
        // "Ultimos 5 dias" = hoy y los 4 anteriores.
        rollingDays()?.let { return today.minusDays(it - 1L).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() }
        return preferences.getLong(KEY_START, 0L).takeIf { it > 0 }
    }

    fun setStartDate(millis: Long?) {
        preferences.edit().putLong(KEY_START, millis ?: 0L).putInt(KEY_DAYS, 0).apply()
    }

    fun setRollingDays(days: Int) {
        preferences.edit().putInt(KEY_DAYS, days).putLong(KEY_START, 0L).apply()
    }

    fun setConnected(connected: Boolean) {
        preferences.edit().putBoolean(KEY_CONNECTED, connected).apply()
    }

    private companion object {
        const val KEY_CONNECTED = "connected"
        const val KEY_START = "start_date"
        const val KEY_DAYS = "rolling_days"
    }
}
