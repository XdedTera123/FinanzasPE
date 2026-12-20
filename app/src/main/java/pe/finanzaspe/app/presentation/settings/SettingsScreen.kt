package pe.finanzaspe.app.presentation.settings

import pe.finanzaspe.app.util.MoneyFormatter
import pe.finanzaspe.app.ui.theme.resolveAppearance
import pe.finanzaspe.app.domain.review.title
import pe.finanzaspe.app.data.mapper.toDomain
import pe.finanzaspe.app.data.local.dao.ReviewDao
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.border
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pe.finanzaspe.app.data.preferences.AppearanceMode
import pe.finanzaspe.app.data.preferences.PinPreferences
import pe.finanzaspe.app.domain.gmail.GmailConnectionState
import pe.finanzaspe.app.presentation.common.FinanzasCard
import pe.finanzaspe.app.presentation.common.FinanzasSpacing
import pe.finanzaspe.app.presentation.common.GroupLabel
import pe.finanzaspe.app.presentation.common.ScreenHeader
import pe.finanzaspe.app.presentation.gmail.GmailViewModel
import pe.finanzaspe.app.ui.theme.FinanzasTheme
import pe.finanzaspe.app.util.DateUtils

@Composable
fun SettingsScreen(
    gmailViewModel: GmailViewModel,
    pins: PinPreferences,
    appearanceMode: AppearanceMode,
    onAppearanceModeChange: (AppearanceMode) -> Unit,
    onCategories: () -> Unit,
    versionName: String,
    reviewDao: ReviewDao,
    startDate: Long?,
    rollingDays: Int?,
    onStartDate: (Long) -> Unit,
    onRollingDays: (Int) -> Unit
) {
    val context = LocalContext.current
    val gmail by gmailViewModel.uiState.collectAsStateWithLifecycle()
    var listening by remember { mutableStateOf(false) }
    var changePin by remember { mutableStateOf(false) }
    var showDiscarded by remember { mutableStateOf(false) }
    var confirmDisconnect by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        listening = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)
        onPauseOrDispose { }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        gmailViewModel.handleResolutionResult(it.data)
    }
    LaunchedEffect(gmail.pendingIntent) {
        gmail.pendingIntent?.let {
            launcher.launch(IntentSenderRequest.Builder(it.intentSender).build())
            gmailViewModel.clearPendingIntent()
        }
    }
    val gmailConnected = gmail.connectionState == GmailConnectionState.CONNECTED

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = FinanzasSpacing.adaptiveScreenPadding(), vertical = FinanzasSpacing.medium),
        verticalArrangement = Arrangement.spacedBy(FinanzasSpacing.small)
    ) {
        ScreenHeader("Opciones")

        GroupLabel("CUENTA")
        FinanzasCard {
            StatusRow("BCP débito", "Cuenta principal en soles", ok = true, okText = "Activa")
            HorizontalDivider()
            StatusRow(
                "Gmail",
                when {
                    !gmailConnected -> "Lee los correos de consumo del BCP"
                    gmail.summary.lastSyncAt != null -> "Última revisión: ${DateUtils.formatDate(gmail.summary.lastSyncAt!!)}"
                    else -> "Revisa tus correos cada 3 horas"
                },
                ok = gmailConnected,
                okText = "Vinculado",
                noText = "Sin vincular",
                action = if (gmailConnected) "Desvincular" else "Vincular",
                onAction = { if (gmailConnected) confirmDisconnect = true else gmailViewModel.connect() }
            )
            gmail.message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            StartDateRow(startDate, rollingDays, onStartDate, onRollingDays)
            HorizontalDivider()
            StatusRow(
                "Avisos de Yape",
                "Registra los yapeos que recibes",
                ok = listening,
                okText = "Activos",
                noText = "Sin permiso",
                action = if (listening) "Revisar" else "Activar",
                onAction = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            )
            if (!listening) {
                Text(
                    "Android da acceso a todas las notificaciones; la app solo procesa Yape y no guarda el código. En Xiaomi activa también Inicio automático y Batería sin restricciones.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        GroupLabel("APARIENCIA")
        FinanzasCard {
            Text("Tema", fontWeight = FontWeight.Medium)
            val current = resolveAppearance(appearanceMode, isSystemInDarkTheme())
            Row(Modifier.fillMaxWidth()) {
                AppearanceMode.choices.forEach { mode ->
                    ThemeOption(mode, mode == current, Modifier.weight(1f)) { onAppearanceModeChange(mode) }
                }
            }
        }

        GroupLabel("ORGANIZACIÓN")
        FinanzasCard {
            LinkRow("Categorías", "Crear, editar o desactivar", onCategories)
            HorizontalDivider()
            LinkRow("Descartados y repetidos", "Recuperar uno si fue un error") { showDiscarded = true }
        }

        GroupLabel("SEGURIDAD")
        FinanzasCard {
            LinkRow("Cambiar PIN", "Se pide al abrir la app") { changePin = true }
        }

        Text(
            "FinanzasPE $versionName · Tus datos se guardan solo en este celular",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 16.dp)
        )
    }

    if (confirmDisconnect) {
        AlertDialog(
            onDismissRequest = { confirmDisconnect = false },
            title = { Text("¿Desvincular Gmail?") },
            text = { Text("La app dejará de leer tus correos. Lo ya registrado se mantiene.") },
            confirmButton = {
                TextButton(onClick = { gmailViewModel.disconnect(); confirmDisconnect = false }) { Text("Desvincular") }
            },
            dismissButton = { TextButton(onClick = { confirmDisconnect = false }) { Text("Cancelar") } }
        )
    }
    if (showDiscarded) DiscardedDialog(reviewDao) { showDiscarded = false }
    if (changePin) ChangePinDialog(pins) { changePin = false }
}

@Composable
private fun StartDateRow(startDate: Long?, rollingDays: Int?, onStartDate: (Long) -> Unit, onRollingDays: (Int) -> Unit) {
    var editing by remember { mutableStateOf(false) }
    var text by remember(startDate) { mutableStateOf(startDate?.let(DateUtils::formatDate).orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    LinkRow(
        "Buscar desde",
        when {
            rollingDays != null -> "Últimos $rollingDays días"
            startDate != null -> "Desde el ${DateUtils.formatDate(startDate)}"
            else -> "Últimos 90 días"
        }
    ) { editing = true }
    if (editing) {
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("Buscar desde") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Lo pendiente anterior se descartará; podrás recuperarlo en Opciones. Lo ya registrado no se vuelve a sugerir.")
                    Text("Últimos días", fontWeight = FontWeight.Medium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5, 10, 30).forEach { days ->
                            FilterChip(
                                selected = rollingDays == days,
                                onClick = { onRollingDays(days); editing = false },
                                label = { Text("$days días") }
                            )
                        }
                    }
                    Text("O desde una fecha fija", fontWeight = FontWeight.Medium)
                    OutlinedTextField(
                        text, { text = it; error = null }, label = { Text("Fecha (dd/mm/aaaa)") }, singleLine = true,
                        isError = error != null, supportingText = error?.let { message -> { Text(message) } }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    runCatching { DateUtils.parseDate(text) }
                        .onSuccess { onStartDate(it); editing = false }
                        .onFailure { error = it.message ?: "Fecha inválida" }
                }) { Text("Aplicar") }
            },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun StatusRow(
    title: String,
    subtitle: String,
    ok: Boolean,
    okText: String,
    noText: String = "",
    action: String? = null,
    onAction: () -> Unit = {}
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Box(
                    Modifier.padding(start = 8.dp).size(8.dp).background(
                        if (ok) FinanzasTheme.colors.positive else FinanzasTheme.colors.warning, CircleShape
                    )
                )
                Text(
                    if (ok) okText else noText,
                    Modifier.padding(start = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (ok) FinanzasTheme.colors.positive else FinanzasTheme.colors.warning
                )
            }
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        action?.let { TextButton(onClick = onAction) { Text(it) } }
    }
}

@Composable
private fun LinkRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("›", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ChangePinDialog(pins: PinPreferences, onDone: () -> Unit) {
    var current by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val field = @Composable { value: String, label: String, onChange: (String) -> Unit ->
        OutlinedTextField(
            value, { text -> onChange(text.filter(Char::isDigit).take(6)) }, label = { Text(label) }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
        )
    }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Cambiar PIN") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                field(current, "PIN actual") { current = it }
                field(next, "PIN nuevo (4 a 6 números)") { next = it }
                error?.let { Text(it, color = Color(0xFFD14343)) }
            }
        },
        confirmButton = {
            TextButton(enabled = PinPreferences.isValidFormat(next), onClick = {
                when {
                    pins.waitMillis() > 0 -> error = "Demasiados intentos. Espera un momento."
                    !pins.verify(current) -> error = "El PIN actual no es correcto"
                    else -> { pins.setPin(next); onDone() }
                }
            }) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancelar") } }
    )
}

@Composable
private fun ThemeOption(mode: AppearanceMode, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val color = when (mode) {
        AppearanceMode.DARK -> Color(0xFF0D2A57)
        AppearanceMode.RED -> Color(0xFF8C1D28)
        AppearanceMode.GREEN -> Color(0xFF0B6B50)
        else -> Color(0xFFF3F6FA)
    }
    Column(
        modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            Modifier.size(40.dp).background(color, CircleShape).border(
                if (selected) 3.dp else 1.dp,
                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                CircleShape
            )
        )
        Text(
            mode.label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
        )
    }
}

@Composable
private fun DiscardedDialog(reviewDao: ReviewDao, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val items by remember {
        reviewDao.observeSuggestions().map { list ->
            list.filter { it.status == "DISCARDED" || it.status == "MERGED" }.map { it.toDomain() }
        }.flowOn(Dispatchers.Default)
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Descartados y repetidos") },
        text = {
            if (items.isEmpty()) Text("No hay nada aquí.")
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(items, key = { it.id }) { item ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            val sign = if (item.detectedType == "INCOME") "+" else "-"
                            Text("${item.title()} $sign${MoneyFormatter.pen(item.amountCents ?: 0)}")
                            Text(
                                "${if (item.status == "MERGED") "Repetido" else "Descartado"} · ${DateUtils.formatDate(item.transactionDate ?: 0)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = { scope.launch { reviewDao.recover(item.id) } }) { Text("Recuperar") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Cerrar") } }
    )
}
