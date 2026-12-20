package pe.finanzaspe.app.presentation.lock

import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pe.finanzaspe.app.data.preferences.PinPreferences
import pe.finanzaspe.app.ui.theme.FinanzasTheme
import kotlinx.coroutines.delay

private enum class Step { WELCOME, CREATE, CONFIRM, UNLOCK }

/** Pantalla de entrada: presenta la app y pide el PIN antes de mostrar datos. */
@Composable
fun LockScreen(pins: PinPreferences, onUnlocked: () -> Unit) {
    var step by remember { mutableStateOf(if (pins.hasPin()) Step.UNLOCK else Step.WELCOME) }
    var pin by remember { mutableStateOf("") }
    var firstPin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var wait by remember { mutableStateOf(pins.waitMillis()) }

    LaunchedEffect(wait) {
        if (wait > 0) {
            delay(1_000)
            wait = pins.waitMillis()
        }
    }

    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }

    // El calculo del PIN es lento a proposito (seguridad); se hace fuera del hilo de la pantalla.
    fun submit() {
        if (checking) return
        when (step) {
            Step.CREATE -> { firstPin = pin; pin = ""; error = null; step = Step.CONFIRM }
            Step.CONFIRM -> if (pin == firstPin) {
                checking = true
                scope.launch {
                    withContext(Dispatchers.Default) { pins.setPin(firstPin) }
                    onUnlocked()
                }
            } else {
                pin = ""; firstPin = ""; error = "Los PIN no coinciden. Créalo otra vez."; step = Step.CREATE
            }
            Step.UNLOCK -> {
                checking = true
                val attempt = pin
                scope.launch {
                    val ok = withContext(Dispatchers.Default) { pins.verify(attempt) }
                    checking = false
                    if (ok) onUnlocked() else {
                        pin = ""
                        wait = pins.waitMillis()
                        error = if (wait > 0) "Demasiados intentos" else "PIN incorrecto"
                    }
                }
            }
            Step.WELCOME -> Unit
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(FinanzasTheme.colors.heroStart, FinanzasTheme.colors.heroEnd)))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp)
    ) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(0.6f))
            Box(
                Modifier.size(72.dp).background(Color.White.copy(alpha = 0.15f), RoundedCornerShape(20.dp)),
                contentAlignment = Alignment.Center
            ) { Text("S/", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.height(16.dp))
            Text("FinanzasPE", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(
                when (step) {
                    Step.WELCOME -> "Tus gastos e ingresos del BCP y Yape, ordenados solos. Todo se queda en este celular."
                    Step.CREATE -> "Crea un PIN de 4 a 6 números para proteger tus datos"
                    Step.CONFIRM -> "Repite tu PIN"
                    Step.UNLOCK -> "Ingresa tu PIN"
                },
                color = Color.White.copy(alpha = 0.85f),
                textAlign = TextAlign.Center
            )
            if (step == Step.WELCOME) {
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = { step = Step.CREATE },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = FinanzasTheme.colors.heroStart)
                ) { Text("Empezar", fontWeight = FontWeight.SemiBold) }
                return@Column
            }
            Spacer(Modifier.height(28.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                repeat(if (step == Step.UNLOCK) maxOf(4, pin.length) else 6) { index ->
                    Box(
                        Modifier.size(14.dp).background(
                            if (index < pin.length) Color.White else Color.White.copy(alpha = 0.25f),
                            CircleShape
                        )
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                when {
                    checking -> "Verificando..."
                    wait > 0 -> "Espera ${(wait + 999) / 1000} s"
                    else -> error.orEmpty()
                },
                color = Color(0xFFFFD1D1),
                modifier = Modifier.height(20.dp)
            )
            Spacer(Modifier.weight(1f))
            Keypad(
                enabled = wait == 0L && !checking,
                canSubmit = PinPreferences.isValidFormat(pin),
                onDigit = { if (pin.length < 6) { pin += it; error = null } },
                onDelete = { pin = pin.dropLast(1) },
                onSubmit = ::submit
            )
            if (step == Step.UNLOCK) {
                TextButton(onClick = {
                    error = "Si olvidaste tu PIN, borra los datos de la app en Ajustes de Android. Perderás lo guardado."
                }) { Text("Olvidé mi PIN", color = Color.White.copy(alpha = 0.8f)) }
            }
        }
    }
}

@Composable
private fun Keypad(
    enabled: Boolean,
    canSubmit: Boolean,
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    onSubmit: () -> Unit
) {
    val rows = listOf("123", "456", "789")
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                row.forEach { digit -> Key(digit.toString(), enabled) { onDigit(digit) } }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Key("⌫", enabled, onClick = onDelete)
            Key("0", enabled) { onDigit('0') }
            Key("✓", enabled && canSubmit, highlight = true, onClick = onSubmit)
        }
    }
}

@Composable
private fun Key(label: String, enabled: Boolean, highlight: Boolean = false, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = if (highlight) Color.White.copy(alpha = if (enabled) 0.9f else 0.2f) else Color.White.copy(alpha = 0.12f),
        modifier = Modifier.size(72.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                label,
                fontSize = 26.sp,
                fontWeight = FontWeight.Medium,
                color = if (highlight && enabled) FinanzasTheme.colors.heroStart else Color.White
            )
        }
    }
}
