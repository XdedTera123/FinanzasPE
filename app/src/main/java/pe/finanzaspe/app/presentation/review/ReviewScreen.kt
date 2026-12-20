package pe.finanzaspe.app.presentation.review

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.AssistChip
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import pe.finanzaspe.app.data.local.dao.ReviewDao
import pe.finanzaspe.app.data.mapper.toDomain
import pe.finanzaspe.app.domain.gmail.GmailConnectionState
import pe.finanzaspe.app.domain.gmail.GmailSyncState
import pe.finanzaspe.app.domain.gmail.GmailTransactionSuggestion
import pe.finanzaspe.app.domain.model.Category
import pe.finanzaspe.app.domain.review.DuplicateDetector
import pe.finanzaspe.app.domain.review.isReviewable
import pe.finanzaspe.app.domain.review.title
import pe.finanzaspe.app.domain.usecase.AddCategoryUseCase
import pe.finanzaspe.app.domain.usecase.GetCategoriesUseCase
import pe.finanzaspe.app.domain.usecase.GetMovementsUseCase
import pe.finanzaspe.app.presentation.common.FinanzasCard
import pe.finanzaspe.app.presentation.common.FinanzasSpacing
import pe.finanzaspe.app.presentation.common.MoneyRow
import pe.finanzaspe.app.presentation.common.ScreenHeader
import pe.finanzaspe.app.presentation.common.categoryEmoji
import pe.finanzaspe.app.presentation.gmail.GmailViewModel
import pe.finanzaspe.app.util.DateUtils
import pe.finanzaspe.app.util.MoneyFormatter
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ReviewUiState(
    val items: List<GmailTransactionSuggestion> = emptyList(),
    val categories: List<Category> = emptyList(),
    val selected: Set<Long> = emptySet(),
    val message: String? = null
)

class ReviewViewModel(
    private val dao: ReviewDao,
    getMovementsUseCase: GetMovementsUseCase,
    getCategoriesUseCase: GetCategoriesUseCase,
    private val addCategoryUseCase: AddCategoryUseCase
) : ViewModel() {
    private val local = MutableStateFlow(ReviewUiState())

    val uiState: StateFlow<ReviewUiState> = combine(
        dao.observeSuggestions(),
        getMovementsUseCase(),
        dao.observeDistinctPairs(),
        getCategoriesUseCase.active(),
        local
    ) { entities, movements, pairs, categories, current ->
        val all = entities.map { it.toDomain() }
        // Mientras se unen los repetidos, no se muestran.
        val blocked = DuplicateDetector.find(all, movements, pairs.toSet()).map { "s:${it.suggestionId}" }.toSet()
        val items = all.filter { it.isReviewable() && "s:${it.id}" !in blocked }
        current.copy(
            items = items,
            categories = categories,
            selected = current.selected.intersect(items.map { it.id }.toSet())
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReviewUiState())

    init {
        // Une solos los avisos repetidos cada vez que llega algo nuevo.
        viewModelScope.launch {
            dao.observeSuggestions().collect { runCatching { dao.autoMerge() } }
        }
    }

    fun toggle(id: Long) = select(setOf(id), id !in uiState.value.selected)

    fun select(ids: Set<Long>, checked: Boolean) {
        val now = uiState.value.selected
        local.value = local.value.copy(selected = if (checked) now + ids else now - ids)
    }

    fun clearMessage() {
        local.value = local.value.copy(message = null)
    }

    fun assign(ids: List<Long>, categoryId: Long) = run(null) { dao.assignCategory(ids, categoryId) }

    fun createCategory(name: String, type: String, ids: List<Long>) = run("Categoría creada") {
        val id = addCategoryUseCase(Category(name = name.trim(), type = type))
        require(id > 0) { "Ya existe esa categoría" }
        dao.assignCategory(ids, id)
    }

    fun setNote(id: Long, note: String) = run(null) { dao.setNote(id, note.trim()) }

    fun approve(ids: List<Long>) = run("${ids.size} aprobados") { dao.approve(ids) }

    fun discard(ids: List<Long>) = run("${ids.size} descartados") { dao.discard(ids) }

    private fun run(success: String?, block: suspend () -> Unit) {
        viewModelScope.launch {
            runCatching { block() }
                .onSuccess { if (success != null) local.value = local.value.copy(message = success) }
                .onFailure { local.value = local.value.copy(message = it.message ?: "No se pudo completar") }
        }
    }
}

internal fun weekStart(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
    .toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

private val shortDate = DateTimeFormatter.ofPattern("dd/MM")
private fun signed(type: String, cents: Long) = (if (type == "INCOME") "+" else "-") + MoneyFormatter.pen(cents)

@Composable
fun ReviewScreen(
    viewModel: ReviewViewModel,
    gmailViewModel: GmailViewModel,
    rangeLabel: String,
    onRescan: (days: Int?, dateMillis: Long?) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val gmail by gmailViewModel.uiState.collectAsStateWithLifecycle()
    var type by remember { mutableStateOf<String?>(null) }
    var approving by remember { mutableStateOf<List<Long>>(emptyList()) }
    var newCategory by remember { mutableStateOf<Pair<String, List<Long>>?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        gmailViewModel.handleResolutionResult(it.data)
    }
    LaunchedEffect(gmail.pendingIntent) {
        gmail.pendingIntent?.let {
            launcher.launch(IntentSenderRequest.Builder(it.intentSender).build())
            gmailViewModel.clearPendingIntent()
        }
    }
    val visible = state.items.filter { type == null || it.detectedType == type }
    // Solo se actua sobre lo que se ve en pantalla.
    val chosen = visible.filter { it.id in state.selected }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f).padding(horizontal = FinanzasSpacing.adaptiveScreenPadding()),
            verticalArrangement = Arrangement.spacedBy(FinanzasSpacing.medium),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = FinanzasSpacing.medium)
        ) {
            item { ScreenHeader("Por revisar", if (state.items.isEmpty()) "Todo al día" else "${state.items.size} movimientos nuevos") }
            item { GmailCard(gmail.connectionState, gmail.syncState, gmail.message, gmailViewModel) }
            if (gmail.connectionState == GmailConnectionState.CONNECTED) {
                item { RescanRow(rangeLabel, state.items.count { !it.gmailMessageId.startsWith("yape:") }, onRescan) }
            }
            state.message?.let { message ->
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(message, Modifier.weight(1f))
                        TextButton(onClick = viewModel::clearMessage) { Text("Cerrar") }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(FinanzasSpacing.small)) {
                    FilterChip(type == null, { type = null }, { Text("Todos") })
                    FilterChip(type == "EXPENSE", { type = "EXPENSE" }, { Text("Gastos") })
                    FilterChip(type == "INCOME", { type = "INCOME" }, { Text("Ingresos") })
                }
            }
            if (visible.isEmpty()) {
                item {
                    Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("✅", fontSize = 40.sp)
                        Text("No hay nada por revisar", fontWeight = FontWeight.SemiBold)
                        Text("Lo nuevo de Gmail y Yape aparecerá aquí.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            visible.groupBy { weekStart(it.transactionDate ?: 0) }.toSortedMap(reverseOrder()).forEach { (week, list) ->
                val ids = list.map { it.id }.toSet()
                item(key = "week-$week") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = state.selected.containsAll(ids),
                            onCheckedChange = { viewModel.select(ids, it) }
                        )
                        Text("Semana ${week.format(shortDate)} - ${week.plusDays(6).format(shortDate)}", fontWeight = FontWeight.SemiBold)
                    }
                }
                items(list, key = { "item-${it.id}" }) { item ->
                    ReviewCard(
                        item = item,
                        checked = item.id in state.selected,
                        categories = state.categories,
                        onToggle = { viewModel.toggle(item.id) },
                        onCategory = { viewModel.assign(listOf(item.id), it) },
                        onNewCategory = { newCategory = item.detectedType to listOf(item.id) },
                        onNote = { viewModel.setNote(item.id, it) },
                        onApprove = { approving = listOf(item.id) },
                        onDiscard = { viewModel.discard(listOf(item.id)) }
                    )
                }
            }
        }
        if (chosen.isNotEmpty()) {
            BulkBar(
                chosen = chosen,
                categories = state.categories,
                onCategory = viewModel::assign,
                onNewCategory = { kind, ids -> newCategory = kind to ids },
                onApprove = { approving = chosen.map { it.id } },
                onDiscard = { viewModel.discard(chosen.map { it.id }) }
            )
        }
    }

    if (approving.isNotEmpty()) {
        val list = state.items.filter { it.id in approving }
        val missing = list.count { it.suggestedCategoryId == null }
        AlertDialog(
            onDismissRequest = { approving = emptyList() },
            title = { Text("Aprobar ${list.size}") },
            text = {
                Column {
                    Text("Gastos: ${MoneyFormatter.pen(list.filter { it.detectedType == "EXPENSE" }.sumOf { it.amountCents ?: 0 })}")
                    Text("Ingresos: ${MoneyFormatter.pen(list.filter { it.detectedType == "INCOME" }.sumOf { it.amountCents ?: 0 })}")
                    if (missing > 0) Text("$missing quedarán como Sin clasificar.")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.approve(list.map { it.id })
                    approving = emptyList()
                }) { Text("Aprobar") }
            },
            dismissButton = { TextButton(onClick = { approving = emptyList() }) { Text("Cancelar") } }
        )
    }
    newCategory?.let { (kind, ids) ->
        var name by remember(kind, ids) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { newCategory = null },
            title = { Text("Nueva categoría") },
            text = { OutlinedTextField(name, { name = it }, label = { Text("Nombre") }) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    viewModel.createCategory(name, kind, ids)
                    newCategory = null
                }) { Text("Crear") }
            },
            dismissButton = { TextButton(onClick = { newCategory = null }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun RescanRow(rangeLabel: String, pendingEmails: Int, onRescan: (Int?, Long?) -> Unit) {
    var choice by remember { mutableStateOf<Pair<Int?, Long?>?>(null) }
    var dateText by remember { mutableStateOf("") }
    var askDate by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Buscar en: $rangeLabel", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(5, 10, 30).forEach { days ->
                AssistChip(onClick = { choice = days to null }, label = { Text("$days días") })
            }
            AssistChip(onClick = { askDate = true }, label = { Text("Desde fecha") })
        }
    }
    if (askDate) {
        val parsed = runCatching { DateUtils.parseDate(dateText) }.getOrNull()
        AlertDialog(
            onDismissRequest = { askDate = false },
            title = { Text("Buscar desde") },
            text = { OutlinedTextField(dateText, { dateText = it }, label = { Text("Fecha (dd/mm/aaaa)") }, singleLine = true) },
            confirmButton = {
                TextButton(enabled = parsed != null, onClick = { askDate = false; choice = null to parsed }) { Text("Siguiente") }
            },
            dismissButton = { TextButton(onClick = { askDate = false }) { Text("Cancelar") } }
        )
    }
    choice?.let { (days, date) ->
        val label = days?.let { "los últimos $it días" } ?: "el ${DateUtils.formatDate(date ?: 0)}"
        AlertDialog(
            onDismissRequest = { choice = null },
            title = { Text("¿Volver a buscar?") },
            text = {
                Text(
                    "Se borrarán $pendingEmails sugerencias de correo pendientes y se buscará de nuevo desde $label. " +
                        "Lo que ya aprobaste o descartaste no se vuelve a sugerir. Los avisos de Yape se mantienen."
                )
            },
            confirmButton = { TextButton(onClick = { choice = null; onRescan(days, date) }) { Text("Buscar") } },
            dismissButton = { TextButton(onClick = { choice = null }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun GmailCard(
    connection: GmailConnectionState,
    sync: GmailSyncState,
    message: String?,
    viewModel: GmailViewModel
) {
    val busy = sync in setOf(
        GmailSyncState.LISTING_MESSAGES, GmailSyncState.DOWNLOADING, GmailSyncState.PARSING, GmailSyncState.SAVING
    ) || (sync == GmailSyncState.AUTHORIZING && connection == GmailConnectionState.CONNECTED)
    FinanzasCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (connection == GmailConnectionState.CONNECTED) "Gmail conectado" else "Gmail sin conectar",
                Modifier.weight(1f)
            )
            when {
                busy -> TextButton(onClick = viewModel::cancelSync) { Text("Cancelar") }
                connection == GmailConnectionState.CONNECTED ->
                    TextButton(onClick = { viewModel.refreshBcpInbox() }) { Text("Actualizar") }
                else -> TextButton(onClick = viewModel::connect) { Text("Conectar") }
            }
        }
        message?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun ReviewCard(
    item: GmailTransactionSuggestion,
    checked: Boolean,
    categories: List<Category>,
    onToggle: () -> Unit,
    onCategory: (Long) -> Unit,
    onNewCategory: () -> Unit,
    onNote: (String) -> Unit,
    onApprove: () -> Unit,
    onDiscard: () -> Unit
) {
    var note by remember(item.id, item.note) { mutableStateOf(item.note) }
    var showNote by remember(item.id) { mutableStateOf(item.note.isNotBlank()) }
    val category = categories.firstOrNull { it.id == item.suggestedCategoryId }
    FinanzasCard {
        MoneyRow(
            category = category?.name,
            title = item.title(),
            subtitle = "${sourceLabel(item.financialInstitution)} · ${DateUtils.formatDate(item.transactionDate ?: 0)}",
            type = item.detectedType,
            cents = item.amountCents ?: 0,
            leading = { Checkbox(checked = checked, onCheckedChange = { onToggle() }) }
        )
        CategoryPicker(
            label = category?.let { "${categoryEmoji(it.name)}  ${it.name}" } ?: "Elegir categoría",
            type = item.detectedType,
            categories = categories,
            onSelect = onCategory,
            onNew = onNewCategory,
            modifier = Modifier.fillMaxWidth()
        )
        if (showNote) {
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("Nota") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                trailingIcon = {
                    if (note.trim() != item.note) {
                        IconButton(onClick = { onNote(note) }) { Icon(Icons.Filled.Check, contentDescription = "Guardar nota") }
                    }
                }
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (!showNote) TextButton(onClick = { showNote = true }) { Text("+ Nota") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onDiscard) { Text("Descartar") }
            Button(onClick = onApprove, enabled = note.trim() == item.note) { Text("Aprobar") }
        }
    }
}

private fun sourceLabel(source: String?): String = when (source) {
    "BCP" -> "Correo BCP"
    "YAPE" -> "Yape"
    else -> source.orEmpty()
}

@Composable
private fun CategoryPicker(
    label: String,
    type: String,
    categories: List<Category>,
    onSelect: (Long) -> Unit,
    onNew: () -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    Column(modifier) {
        OutlinedButton(onClick = { expanded = true }, modifier = modifier, shape = RoundedCornerShape(12.dp)) { Text("$label ▾", maxLines = 1) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            categories.filter { it.type == type || it.type == "BOTH" }.forEach { category ->
                DropdownMenuItem(
                    text = { Text("${categoryEmoji(category.name)}  ${category.name}") },
                    onClick = { expanded = false; onSelect(category.id) }
                )
            }
            DropdownMenuItem(text = { Text("+ Nueva categoría") }, onClick = { expanded = false; onNew() })
        }
    }
}

@Composable
private fun BulkBar(
    chosen: List<GmailTransactionSuggestion>,
    categories: List<Category>,
    onCategory: (List<Long>, Long) -> Unit,
    onNewCategory: (String, List<Long>) -> Unit,
    onApprove: () -> Unit,
    onDiscard: () -> Unit
) {
    FinanzasCard(modifier = Modifier.padding(FinanzasSpacing.small)) {
        Text("${chosen.size} elegidos", fontWeight = FontWeight.SemiBold)
        listOf("EXPENSE" to "Gastos", "INCOME" to "Ingresos").forEach { (type, label) ->
            val group = chosen.filter { it.detectedType == type }
            if (group.isNotEmpty()) {
                val ids = group.map { it.id }
                CategoryPicker(
                    label = "$label ${MoneyFormatter.pen(group.sumOf { it.amountCents ?: 0 })}: categoría",
                    type = type,
                    categories = categories,
                    onSelect = { onCategory(ids, it) },
                    onNew = { onNewCategory(type, ids) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(FinanzasSpacing.small)) {
            Button(onClick = onApprove) { Text("Aprobar") }
            TextButton(onClick = onDiscard) { Text("Descartar") }
        }
    }
}
