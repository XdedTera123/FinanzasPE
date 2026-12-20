package pe.finanzaspe.app

import pe.finanzaspe.app.ui.theme.resolveAppearance
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import android.content.ComponentName
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat
import pe.finanzaspe.app.notifications.PaymentNotificationListener
import androidx.compose.runtime.SideEffect
import androidx.core.view.WindowCompat
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import pe.finanzaspe.app.presentation.lock.LockScreen
import pe.finanzaspe.app.worker.GmailSyncWorker
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pe.finanzaspe.app.data.preferences.AppearanceMode
import pe.finanzaspe.app.presentation.navigation.AppNavigation
import pe.finanzaspe.app.ui.theme.FinanzasPETheme

class MainActivity : ComponentActivity() {
    private var unlocked by mutableStateOf(false)
    private var leftAt = 0L

    override fun onStop() {
        super.onStop()
        leftAt = SystemClock.elapsedRealtime()
    }

    override fun onStart() {
        super.onStart()
        // Al volver despues de un minuto fuera, se pide el PIN otra vez.
        if (unlocked && leftAt > 0 && SystemClock.elapsedRealtime() - leftAt > RELOCK_MILLIS) unlocked = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        GmailSyncWorker.schedule(applicationContext)
        // Si Xiaomi u otro sistema corto la lectura de avisos, se reconecta al abrir la app.
        if (packageName in NotificationManagerCompat.getEnabledListenerPackages(this)) {
            NotificationListenerService.requestRebind(ComponentName(this, PaymentNotificationListener::class.java))
        }
        setContent {
            val context = LocalContext.current
            val activity = this@MainActivity
            val container = remember { AppContainer(context.applicationContext) { activity } }
            val appearanceMode by container.appearancePreferences.mode.collectAsStateWithLifecycle()
            val appearance = resolveAppearance(appearanceMode, isSystemInDarkTheme())
            // Iconos de la barra superior claros sobre fondos oscuros (tema oscuro o pantalla de PIN).
            val lightIcons = appearance == AppearanceMode.LIGHT && unlocked
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = lightIcons
                    isAppearanceLightNavigationBars = lightIcons
                }
            }
            FinanzasPETheme(appearance) {
                if (unlocked) {
                    AppNavigation(container)
                } else {
                    LockScreen(container.pinPreferences) { unlocked = true }
                }
            }
        }
    }

    private companion object {
        const val RELOCK_MILLIS = 60_000L
    }
}
