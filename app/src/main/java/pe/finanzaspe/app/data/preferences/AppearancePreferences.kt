package pe.finanzaspe.app.data.preferences

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AppearanceMode(val storageValue: String, val label: String) {
    SYSTEM("system", "Sistema"),
    LIGHT("light", "Claro"),
    DARK("dark", "Oscuro"),
    RED("red", "Rojo"),
    GREEN("green", "Verde");

    companion object {
        /** Opciones visibles. SYSTEM solo se usa hasta que la persona elige un tema. */
        val choices = listOf(LIGHT, DARK, RED, GREEN)

        fun fromStorage(value: String?): AppearanceMode {
            return entries.firstOrNull { it.storageValue == value } ?: SYSTEM
        }
    }
}

class AppearancePreferences(context: Context) {
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    private val _mode = MutableStateFlow(AppearanceMode.fromStorage(preferences.getString(KEY_APPEARANCE, null)))
    val mode: StateFlow<AppearanceMode> = _mode.asStateFlow()

    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { sharedPreferences, key ->
        if (key == KEY_APPEARANCE) {
            _mode.value = AppearanceMode.fromStorage(sharedPreferences.getString(KEY_APPEARANCE, null))
        }
    }

    init {
        preferences.registerOnSharedPreferenceChangeListener(listener)
    }

    fun setMode(mode: AppearanceMode) {
        preferences.edit().putString(KEY_APPEARANCE, mode.storageValue).apply()
        _mode.value = mode
    }

    companion object {
        const val PREFERENCES_NAME = "finanzaspe_preferences"
        const val KEY_APPEARANCE = "appearance_mode"
    }
}
