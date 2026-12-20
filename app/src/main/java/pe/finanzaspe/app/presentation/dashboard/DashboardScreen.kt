package pe.finanzaspe.app.presentation.dashboard

import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import pe.finanzaspe.app.data.local.dao.ReviewDao
import pe.finanzaspe.app.data.local.entity.BalanceAnchorEntity
import pe.finanzaspe.app.data.mapper.toDomain
import pe.finanzaspe.app.domain.model.CategoryExpenseSummary
import pe.finanzaspe.app.domain.model.Movement
import pe.finanzaspe.app.domain.review.BalanceAnchor
import pe.finanzaspe.app.domain.review.PeriodMode
import pe.finanzaspe.app.domain.review.PeriodSummary
import pe.finanzaspe.app.domain.review.SummaryBar
import pe.finanzaspe.app.domain.review.estimatedBalance
import pe.finanzaspe.app.domain.review.isReviewable
import pe.finanzaspe.app.domain.review.localDate
import pe.finanzaspe.app.domain.review.summarizePeriod
import pe.finanzaspe.app.domain.usecase.GetCategoriesUseCase
import pe.finanzaspe.app.domain.usecase.GetMovementsUseCase
import pe.finanzaspe.app.presentation.common.CategoryAvatar
import pe.finanzaspe.app.presentation.common.FinanzasCard
import pe.finanzaspe.app.presentation.common.FinanzasSpacing
import pe.finanzaspe.app.presentation.common.MoneyRow
import pe.finanzaspe.app.presentation.common.ScreenHeader
import pe.finanzaspe.app.presentation.common.categoryColor
import pe.finanzaspe.app.presentation.movements.movementFriendlyDescription
import pe.finanzaspe.app.ui.theme.FinanzasTheme
import pe.finanzaspe.app.util.DateUtils
import pe.finanzaspe.app.util.MoneyFormatter
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DashboardUiState(
    val mode: PeriodMode = PeriodMode.WEEK,
    val offset: Int = 0,
    val period: PeriodSummary = summarizePeriod(PeriodMode.WEEK, 0, emptyList(), emptyList()),
    val balanceCents: Long? = null,
    val pendingCount: Int = 0,
    val pendingCents: Long = 0,
    val movements: List<Movement> = emptyList(),
    val categoryNames: Map<Long, String> = emptyMap(),
    val anchorAt: Long? = null
)

class DashboardViewModel(
    private val dao: ReviewDao,
    getMovementsUseCase: GetMovementsUseCase,
    getCategoriesUseCase: GetCategoriesUseCase
) : ViewModel() {
    private val selection = MutableStateFlow(PeriodMode.WEEK to 0)

    val uiState: StateFlow<DashboardUiState> = combine(
        selection,
        getMovementsUseCase(),
        getCategoriesUseCase(),
        dao.observeSuggestions(),
        dao.observeAnchor()
    ) { (mode, offset), movements, categories, entities, anchor ->
        val pending = entities.map { it.toDomain() }.filter { it.isReviewable() }
        DashboardUiState(
            mode = mode,
            offset = offset,
            period = summarizePeriod(mode, offset, movements, categories),
            balanceCents = anchor?.let { estimatedBalance(BalanceAnchor(it.amountCents, it.anchoredAt), movements) },
            pendingCount = pending.size,
            pendingCents = pending.filter { it.detectedType == "EXPENSE" }.sumOf { it.amountCents ?: 0 },
            movements = movements,
            categoryNames = categories.associate { it.id to it.name },
            anchorAt = anchor?.anchoredAt
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardUiState())

    fun setMode(mode: PeriodMode) {
        selection.value = mode to 0
    }

    fun move(step: Int) {
        val (mode, offset) = selection.value
        selection.value = mode to minOf(0, offset + step)
    }

    /** Saldo a una fecha: si es hoy, desde este momento; si es otro dia, desde el inicio de ese dia. */
    fun saveBalance(cents: Long, dayMillis: Long) {
        val at = if (dayMillis == DateUtils.todayMillis()) System.currentTimeMillis() else dayMillis
        viewModelScope.launch { dao.saveAnchor(BalanceAnchorEntity(amountCents = cents, anchoredAt = at)) }
    }
}

/** A diferencia de un movimiento, un saldo puede ser cero. */
internal fun parseBalance(text: String): Long? {
    val clean = text.trim().replace("S/", "", ignoreCase = true).trim()
    if (clean.matches(Regex("0+(\\.0{1,2})?"))) return 0L
    return runCatching { MoneyFormatter.parseSolesToCents(text) }.getOrNull()
}

private val dayFormat = DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("es-PE"))
private val monthFormat = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.forLanguageTag("es-PE"))

@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    onMovements: () -> Unit,
    onReview: () -> Unit,
    onSettings: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var editBalance by remember { mutableStateOf(false) }
    var compare by remember { mutableStateOf(false) }
    var category by remember { mutableStateOf<CategoryExpenseSummary?>(null) }
    val period = state.period
    val isWeek = state.mode == PeriodMode.WEEK
    val names = state.categoryNames

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = FinanzasSpacing.adaptiveScreenPadding()),
        verticalArrangement = Arrangement.spacedBy(FinanzasSpacing.medium),
        contentPadding = PaddingValues(top = FinanzasSpacing.medium, bottom = 96.dp)
    ) {
        item {
            ScreenHeader("Hola 👋", "Así van tus finanzas") {
                IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, contentDescription = "Opciones") }
            }
        }
        item { BalanceCard(state.balanceCents, state.anchorAt, onEdit = { editBalance = true }, onCompare = { compare = true }) }
        if (state.pendingCount > 0) {
            item {
                Surface(
                    onClick = onReview,
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${state.pendingCount} por revisar", fontWeight = FontWeight.SemiBold)
                            Text("Gastos sin aprobar: ${MoneyFormatter.pen(state.pendingCents)}", style = MaterialTheme.typography.bodySmall)
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                    }
                }
            }
        }
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(isWeek, { viewModel.setMode(PeriodMode.WEEK) }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Semana") }
                SegmentedButton(!isWeek, { viewModel.setMode(PeriodMode.MONTH) }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Mes") }
            }
        }
        item {
            FinanzasCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { viewModel.move(-1) }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Anterior")
                    }
                    Text(
                        if (isWeek) "${period.start.format(dayFormat)} - ${period.end.format(dayFormat)}"
                        else period.start.format(monthFormat).replaceFirstChar { it.uppercase() },
                        Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        fontWeight = FontWeight.SemiBold
                    )
                    IconButton(onClick = { viewModel.move(1) }, enabled = state.offset < 0) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Siguiente")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Metric("Gastaste", period.expenseCents, MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                    Metric("Recibiste", period.incomeCents, FinanzasTheme.colors.positive, Modifier.weight(1f))
                }
                BarChart(period.bars)
                ComparisonText(period.expenseCents - period.previousExpenseCents, isWeek, state.offset == 0)
            }
        }
        item {
            FinanzasCard {
                Text("¿En qué gastaste?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (period.categories.isEmpty()) {
                    Text("Sin gastos en este periodo.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                period.categories.forEach { item ->
                    val percent = if (period.expenseCents > 0) (item.amountCents * 100 / period.expenseCents).toInt() else 0
                    Row(
                        Modifier.fillMaxWidth().clickable { category = item }.padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CategoryAvatar(item.categoryName, 36.dp)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row {
                                Text(item.categoryName, Modifier.weight(1f), fontWeight = FontWeight.Medium)
                                Text(MoneyFormatter.pen(item.amountCents), fontWeight = FontWeight.SemiBold)
                            }
                            LinearProgressIndicator(
                                progress = { percent / 100f },
                                modifier = Modifier.fillMaxWidth().height(6.dp),
                                color = categoryColor(item.categoryName),
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                drawStopIndicator = {}
                            )
                        }
                        Text("$percent%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item {
            FinanzasCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Últimos movimientos", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = onMovements) { Text("Ver todos") }
                }
                if (state.movements.isEmpty()) Text("Aún no hay movimientos.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                state.movements.take(5).forEach { MovementLine(it, names[it.categoryId]) }
            }
        }
    }

    if (compare && state.balanceCents != null) {
        var real by remember { mutableStateOf("") }
        val realCents = parseBalance(real)
        AlertDialog(
            onDismissRequest = { compare = false },
            title = { Text("Comparar con tu saldo real") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Escribe el saldo que ves hoy en la app del BCP.")
                    OutlinedTextField(
                        real, { real = it }, label = { Text("Saldo real") }, prefix = { Text("S/ ") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                    realCents?.let { BalanceDifference(state.balanceCents!!, it) }
                }
            },
            confirmButton = { TextButton(onClick = { compare = false }) { Text("Cerrar") } }
        )
    }
    if (editBalance) {
        var text by remember { mutableStateOf("") }
        var dayText by remember { mutableStateOf(DateUtils.formatDate(DateUtils.todayMillis())) }
        val day = runCatching { DateUtils.parseDate(dayText) }.getOrNull()?.takeIf { it <= DateUtils.todayMillis() }
        val cents = parseBalance(text)
        AlertDialog(
            onDismissRequest = { editBalance = false },
            title = { Text("Actualizar saldo") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Escribe tu saldo de una fecha. Desde ese día la app suma y resta lo que apruebes.")
                    OutlinedTextField(
                        dayText, { dayText = it }, label = { Text("Fecha del saldo (dd/mm/aaaa)") }, singleLine = true,
                        isError = day == null,
                        supportingText = if (day == null) { { Text("Fecha inválida o futura") } } else null
                    )
                    OutlinedTextField(
                        text, { text = it }, label = { Text("Saldo ese día") }, prefix = { Text("S/ ") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = cents != null && day != null, onClick = {
                    if (cents != null && day != null) viewModel.saveBalance(cents, day)
                    editBalance = false
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { editBalance = false }) { Text("Cancelar") } }
        )
    }
    category?.let { selected ->
        val list = state.movements.filter {
            it.type == "EXPENSE" && it.categoryId == selected.categoryId && it.localDate() in period.start..period.end
        }
        AlertDialog(
            onDismissRequest = { category = null },
            icon = { CategoryAvatar(selected.categoryName) },
            title = { Text("${selected.categoryName} · ${MoneyFormatter.pen(selected.amountCents)}") },
            text = { LazyColumn { items(list, key = { it.id }) { MovementLine(it, selected.categoryName) } } },
            confirmButton = { TextButton(onClick = { category = null }) { Text("Cerrar") } }
        )
    }
}

@Composable
private fun BalanceCard(balanceCents: Long?, anchorAt: Long?, onEdit: () -> Unit, onCompare: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .background(
                Brush.linearGradient(listOf(FinanzasTheme.colors.heroStart, FinanzasTheme.colors.heroEnd)),
                RoundedCornerShape(24.dp)
            )
            .padding(20.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Saldo BCP débito", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge)
            Text(
                balanceCents?.let(MoneyFormatter::pen) ?: "S/ --",
                color = Color.White,
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                when {
                    balanceCents == null -> "Escribe tu saldo una vez para empezar"
                    anchorAt != null -> "Estimado desde el ${DateUtils.formatDate(anchorAt)}"
                    else -> "Estimado con tus movimientos"
                },
                color = Color.White.copy(alpha = 0.85f),
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HeroButton(if (balanceCents == null) "Registrar saldo" else "Cambiar saldo", onEdit)
                if (balanceCents != null) HeroButton("Comparar", onCompare)
            }
        }
    }
}

@Composable
private fun HeroButton(text: String, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(50), color = Color.White.copy(alpha = 0.2f)) {
        Text(
            text,
            color = Color.White,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            style = MaterialTheme.typography.labelLarge
        )
    }
}

@Composable
private fun BalanceDifference(estimated: Long, real: Long) {
    val difference = real - estimated
    val (title, color) = when {
        difference == 0L -> "Todo cuadra" to FinanzasTheme.colors.positive
        difference < 0 -> "Faltan gastos por registrar: ${MoneyFormatter.pen(-difference)}" to FinanzasTheme.colors.negative
        else -> "Faltan ingresos por registrar: ${MoneyFormatter.pen(difference)}" to FinanzasTheme.colors.warning
    }
    Column {
        Text("Estimado: ${MoneyFormatter.pen(estimated)}")
        Text(title, color = color, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Metric(label: String, cents: Long, color: Color, modifier: Modifier) {
    Column(
        modifier.background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(14.dp)).padding(12.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(MoneyFormatter.pen(cents), color = color, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun BarChart(bars: List<SummaryBar>) {
    if (bars.all { it.expenseCents == 0L }) {
        Text(
            "Sin gastos en este periodo",
            Modifier.fillMaxWidth().padding(vertical = 16.dp),
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }
    val max = bars.maxOf { it.expenseCents }.coerceAtLeast(1)
    Row(
        Modifier.fillMaxWidth().height(150.dp).padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        bars.forEach { bar ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                if (bar.expenseCents > 0) {
                    Text(
                        MoneyFormatter.pen(bar.expenseCents).replace("S/", "").trim().substringBefore("."),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height((100f * bar.expenseCents / max).coerceAtLeast(4f).dp)
                        .background(
                            if (bar.expenseCents > 0) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant,
                            RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)
                        )
                )
                Text(bar.label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
    }
}

@Composable
private fun ComparisonText(change: Long, isWeek: Boolean, current: Boolean) {
    val previous = if (isWeek) "la semana anterior" else "el mes anterior"
    val sameDays = if (current) " (mismos días)" else ""
    val (text, color) = when {
        change == 0L -> "Igual que $previous$sameDays" to MaterialTheme.colorScheme.onSurfaceVariant
        change < 0 -> "▼ ${MoneyFormatter.pen(-change)} menos que $previous$sameDays" to FinanzasTheme.colors.positive
        else -> "▲ ${MoneyFormatter.pen(change)} más que $previous$sameDays" to FinanzasTheme.colors.negative
    }
    Text(text, color = color, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun MovementLine(movement: Movement, category: String?) {
    MoneyRow(
        category = category,
        title = movementFriendlyDescription(movement.description).ifBlank { "Sin descripción" },
        subtitle = "${category ?: "Sin categoría"} · ${DateUtils.formatDate(movement.movementDate)}",
        type = movement.type,
        cents = movement.amountCents
    )
}
