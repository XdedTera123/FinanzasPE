package pe.finanzaspe.app.data.preferences

import android.content.Context

/** Solo guarda si el usuario conecto Gmail. Nunca guarda tokens. */
class GmailPreferences(context: Context) {
    private val preferences = context.getSharedPreferences("finanzaspe_gmail", Context.MODE_PRIVATE)

    fun isConnected(): Boolean = preferences.getBoolean(KEY_CONNECTED, false)

    fun setConnected(connected: Boolean) {
        preferences.edit().putBoolean(KEY_CONNECTED, connected).apply()
    }

    private companion object {
        const val KEY_CONNECTED = "connected"
    }
}
