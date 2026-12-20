package pe.finanzaspe.app.presentation.movements

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import pe.finanzaspe.app.domain.model.Account
import pe.finanzaspe.app.domain.model.Category
import pe.finanzaspe.app.domain.model.Movement
import pe.finanzaspe.app.domain.model.MovementFilter
import pe.finanzaspe.app.domain.model.paymentMethodLabel
import pe.finanzaspe.app.domain.usecase.DeleteMovementUseCase
import pe.finanzaspe.app.domain.usecase.GetAccountsUseCase
import pe.finanzaspe.app.domain.usecase.GetCategoriesUseCase
import pe.finanzaspe.app.domain.usecase.GetFilteredMovementsUseCase
import pe.finanzaspe.app.presentation.common.CategoryAvatar
import pe.finanzaspe.app.presentation.common.FinanzasSpacing
import pe.finanzaspe.app.presentation.common.GroupLabel
import pe.finanzaspe.app.presentation.common.InformationRow
import pe.finanzaspe.app.presentation.common.MoneyRow
import pe.finanzaspe.app.presentation.common.ScreenHeader
import pe.finanzaspe.app.presentation.common.SignedAmount
import pe.finanzaspe.app.presentation.common.categoryEmoji
import pe.finanzaspe.app.util.DateUtils
import pe.finanzaspe.app.util.MoneyFormatter
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch

data class MovementsUiState(
    val filter: MovementFilter = MovementFilter(),
    val selectedMovement: Movement? = null,
    val pendingDelete: Movement? = null,
    val error: String? = null
)

internal fun movementAmountMaxLines(): Int = 1

internal fun movementAmountSoftWrap(): Boolean = false

internal fun movementAdvancedFiltersUseBottomSheet(): Boolean = true

internal fun movementFriendlyDescription(description: String): String {
    // Movimientos antiguos guardaron el asunto del correo como titulo.
    val lower = description.substringAfter(" - ").trim().lowercase()
    if (lower.startsWith("realizaste un consumo")) return "Consumo con tarjeta"
    if (lower.startsWith("constancia de transferencia")) return "Transferencia"
    if (lower.startsWith("recibiste un deposito") || lower.startsWith("recibiste un depósito")) return "Depósito en cuenta"
    val cleanText = description.substringAfter(" - ").trim()
    val subtype = description.substringBefore(" - ")
    val fallback = movementSubtypeLabel(subtype)
    return cleanText
        .takeUnless { it.isBlank() || isGenericBcpNotifier(it) || movementSubtypeLabel(it) != null }
        ?: fallback
        ?: description
}

internal fun movementFriendlyPaymentMethod(method: String): String = paymentMethodLabel(method)

private fun movementSubtypeLabel(subtype: String): String? = when (subtype) {
    "CARD_PURCHASE" -> "Consumo con tarjeta"
    "TRANSFER_RECEIVED" -> "Ingreso recibido"
    "SERVICE_PAYMENT" -> "Pago de servicio"
    "CASH_WITHDRAWAL" -> "Retiro de efectivo"
    "REFUND" -> "Devolucion"
    else -> null
}

private fun isGenericBcpNotifier(value: String): Boolean {
    val normalized = value.lowercase()
        .replace(Regex("[^a-z0-9]+"), " ")
        .trim()
    return normalized == "servicio de notificaciones bcp" ||
        normalized == "notificaciones bcp" ||
        normalized == "bcp notificaciones"
}

@OptIn(ExperimentalCoroutinesApi::class)
class MovementsViewModel(
    getFilteredMovementsUseCase: GetFilteredMovementsUseCase,
    getCategoriesUseCase: GetCategoriesUseCase,
    getAccountsUseCase: GetAccountsUseCase,
    private val deleteMovementUseCase: DeleteMovementUseCase
) : ViewModel() {
    private val _uiState = MutableStateFlow(MovementsUiState())
    val uiState: StateFlow<MovementsUiState> = _uiState.asStateFlow()
    val movements: Flow<List<Movement>> = _uiState.flatMapLatest { getFilteredMovementsUseCase(it.filter) }
    val categories: Flow<List<Category>> = getCategoriesUseCase()
    val accounts: Flow<List<Account>> = getAccountsUseCase()

    fun setType(type: String?) = updateFilter { it.copy(type = type) }
    fun setAccount(accountId: Long?) = updateFilter { it.copy(accountId = accountId) }
    fun setCategory(categoryId: Long?) = updateFilter { it.copy(categoryId = categoryId) }
    fun setSearch(query: String) = updateFilter { it.copy(searchQuery = query) }

    fun setDateRange(startText: String, endText: String) {
        runCatching {
            val start = startText.takeIf { it.isNotBlank() }?.let { DateUtils.parseDate(it) }
            val end = endText.takeIf { it.isNotBlank() }?.let { DateUtils.parseDate(it) }
            require(start == null || end == null || start <= end) { "El rango de fechas es invalido" }
            updateFilter { it.copy(startDate = start, endDate = end) }
        }.onFailure {
            _uiState.value = _uiState.value.copy(error = it.message ?: "No se pudo aplicar el rango")
        }
    }

    fun setCurrentMonth() {
        val range = DateUtils.currentMonthRange()
        updateFilter { it.copy(startDate = range.first, endDate = range.second) }
    }

    fun clearFilters() {
        _uiState.value = _uiState.value.copy(filter = MovementFilter(), error = null)
    }

    fun showDetails(movement: Movement) {
        _uiState.value = _uiState.value.copy(selectedMovement = movement, error = null)
    }

    fun dismissDetails() {
        _uiState.value = _uiState.value.copy(selectedMovement = null)
    }

    fun requestDelete(movement: Movement) {
        _uiState.value = _uiState.value.copy(pendingDelete = movement, error = null)
    }

    fun dismissDelete() {
        _uiState.value = _uiState.value.copy(pendingDelete = null)
    }

    fun confirmDelete() {
        val movement = _uiState.value.pendingDelete ?: return
        viewModelScope.launch {
            runCatching { deleteMovementUseCase(movement) }
                .onSuccess { _uiState.value = _uiState.value.copy(pendingDelete = null, selectedMovement = null) }
                .onFailure {
                    _uiState.value = _uiState.value.copy(
                        pendingDelete = null,
                        error = it.message ?: "No se pudo eliminar el movimiento"
                    )
                }
        }
    }

    private fun updateFilter(block: (MovementFilter) -> MovementFilter) {
        _uiState.value = _uiState.value.copy(filter = block(_uiState.value.filter), error = null)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MovementsScreen(
    viewModel: MovementsViewModel,
    onAdd: () -> Unit,
    onEdit: (Long) -> Unit,
    showFab: Boolean = true
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val movements by viewModel.movements.collectAsStateWithLifecycle(initialValue = emptyList())
    val categories by viewModel.categories.collectAsStateWithLifecycle(initialValue = emptyList())
    val categoryNames = categories.associate { it.id to it.name }
    val filter = uiState.filter
    val days = movements.groupBy { java.time.Instant.ofEpochMilli(it.movementDate).atZone(java.time.ZoneId.systemDefault()).toLocalDate() }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        floatingActionButton = {
            if (showFab) {
                ExtendedFloatingActionButton(onClick = onAdd, modifier = Modifier.semantics { contentDescription = "Crear nuevo movimiento" }) {
                    Text("Nuevo")
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = FinanzasSpacing.adaptiveScreenPadding()),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            contentPadding = PaddingValues(top = FinanzasSpacing.medium, bottom = 96.dp)
        ) {
            item { ScreenHeader("Movimientos", "${movements.size} registros") }
            item {
                OutlinedTextField(
                    value = filter.searchQuery,
                    onValueChange = viewModel::setSearch,
                    placeholder = { Text("Buscar comercio, nota o categoría") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                )
            }
            item {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(filter.type == null, { viewModel.setType(null) }, { Text("Todos") })
                    FilterChip(filter.type == "EXPENSE", { viewModel.setType("EXPENSE") }, { Text("Gastos") })
                    FilterChip(filter.type == "INCOME", { viewModel.setType("INCOME") }, { Text("Ingresos") })
                    FilterChip(filter.startDate != null, {
                        if (filter.startDate == null) viewModel.setCurrentMonth() else viewModel.setDateRange("", "")
                    }, { Text("Este mes") })
                    CategoryFilter(categories, filter.categoryId, viewModel::setCategory)
                    if (filter.hasFilters) TextButton(onClick = viewModel::clearFilters) { Text("Limpiar") }
                }
            }
            uiState.error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
            if (movements.isEmpty()) {
                item {
                    Text(
                        if (filter.hasFilters) "No hay movimientos con estos filtros." else "Aún no hay movimientos.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                }
            }
            days.forEach { (day, list) ->
                item(key = "day-$day") {
                    GroupLabel(
                        dayLabel(day),
                        trailing = list.filter { it.type == "EXPENSE" }.sumOf { it.amountCents }
                            .takeIf { it > 0 }?.let { "-" + MoneyFormatter.pen(it) }
                    )
                }
                items(list, key = { it.id }) { movement ->
                    val category = categoryNames[movement.categoryId]
                    MoneyRow(
                        category = category,
                        title = movementFriendlyDescription(movement.description).ifBlank { "Sin descripción" },
                        subtitle = listOfNotNull(
                            category ?: "Sin categoría",
                            movement.note.takeIf { it.isNotBlank() }
                        ).joinToString(" · "),
                        type = movement.type,
                        cents = movement.amountCents,
                        modifier = Modifier.clickable { viewModel.showDetails(movement) }
                    )
                }
            }
        }
    }

    uiState.selectedMovement?.let { movement ->
        ModalBottomSheet(onDismissRequest = viewModel::dismissDetails) {
            val category = categoryNames[movement.categoryId]
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CategoryAvatar(category, 56.dp)
                Text(movementFriendlyDescription(movement.description).ifBlank { "Sin descripción" }, style = MaterialTheme.typography.titleMedium)
                SignedAmount(movement.type, movement.amountCents, large = true)
                InformationRow("Categoría", category ?: "Sin categoría")
                InformationRow("Fecha", DateUtils.formatDate(movement.movementDate))
                InformationRow("Medio", movementFriendlyPaymentMethod(movement.paymentMethod))
                InformationRow("Origen", originLabel(movement.origin))
                if (movement.note.isNotBlank()) InformationRow("Nota", movement.note)
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = { viewModel.requestDelete(movement) }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.Delete, contentDescription = null)
                        Text(" Eliminar")
                    }
                    Button(onClick = { viewModel.dismissDetails(); onEdit(movement.id) }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.Edit, contentDescription = null)
                        Text(" Editar")
                    }
                }
            }
        }
    }

    uiState.pendingDelete?.let {
        AlertDialog(
            onDismissRequest = viewModel::dismissDelete,
            title = { Text("¿Eliminar movimiento?") },
            text = { Text("Se quitará de tu resumen y de tu saldo.") },
            confirmButton = { TextButton(onClick = viewModel::confirmDelete) { Text("Eliminar") } },
            dismissButton = { TextButton(onClick = viewModel::dismissDelete) { Text("Cancelar") } }
        )
    }
}

private val dayFormatter = java.time.format.DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", java.util.Locale.forLanguageTag("es-PE"))

private fun dayLabel(day: java.time.LocalDate): String {
    val today = java.time.LocalDate.now()
    return when (day) {
        today -> "Hoy"
        today.minusDays(1) -> "Ayer"
        else -> day.format(dayFormatter).replaceFirstChar { it.uppercase() }
    }
}

internal fun originLabel(origin: String): String = when (origin) {
    "GMAIL" -> "Correo BCP"
    "NOTIFICATION" -> "Aviso de Yape"
    "MANUAL" -> "Registrado a mano"
    else -> origin
}

@Composable
private fun CategoryFilter(categories: List<Category>, selected: Long?, onSelect: (Long?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected != null,
            { expanded = true },
            { Text(categories.firstOrNull { it.id == selected }?.name ?: "Categoría ▾") }
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text("Todas") }, onClick = { expanded = false; onSelect(null) })
            categories.filter { it.active }.forEach { category ->
                DropdownMenuItem(
                    text = { Text("${categoryEmoji(category.name)}  ${category.name}") },
                    onClick = { expanded = false; onSelect(category.id) }
                )
            }
        }
    }
}
