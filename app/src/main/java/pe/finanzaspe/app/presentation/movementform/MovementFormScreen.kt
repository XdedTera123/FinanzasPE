package pe.finanzaspe.app.presentation.movementform

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.Modifier
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import pe.finanzaspe.app.domain.model.Account
import pe.finanzaspe.app.domain.model.Category
import pe.finanzaspe.app.domain.model.DefaultPaymentMethodOptions
import pe.finanzaspe.app.domain.model.Movement
import pe.finanzaspe.app.domain.model.paymentMethodLabel
import pe.finanzaspe.app.domain.usecase.AddMovementUseCase
import pe.finanzaspe.app.domain.usecase.GetAccountsUseCase
import pe.finanzaspe.app.domain.usecase.GetCategoriesUseCase
import pe.finanzaspe.app.domain.usecase.GetMovementByIdUseCase
import pe.finanzaspe.app.domain.usecase.UpdateMovementUseCase
import pe.finanzaspe.app.presentation.common.AppTopBar
import pe.finanzaspe.app.presentation.common.FinanzasCard
import pe.finanzaspe.app.presentation.common.FinanzasSpacing
import pe.finanzaspe.app.util.DateUtils
import pe.finanzaspe.app.util.MoneyFormatter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

data class MovementFormUiState(
    val isSaving: Boolean = false,
    val error: String? = null
)

class MovementFormViewModel(
    private val movementId: Long?,
    type: String?,
    getMovementByIdUseCase: GetMovementByIdUseCase,
    private val addMovementUseCase: AddMovementUseCase,
    private val updateMovementUseCase: UpdateMovementUseCase,
    private val getCategoriesUseCase: GetCategoriesUseCase,
    getAccountsUseCase: GetAccountsUseCase
) : ViewModel() {
    val initialType: String = type?.takeIf { it in listOf("INCOME", "EXPENSE") } ?: "EXPENSE"
    val movement: Flow<Movement?> = movementId?.let { getMovementByIdUseCase(it) } ?: flowOf(null)
    val accounts: Flow<List<Account>> = getAccountsUseCase.active()
    private val _uiState = MutableStateFlow(MovementFormUiState())
    val uiState: StateFlow<MovementFormUiState> = _uiState.asStateFlow()

    /** Incluye la categoria actual aunque ya no se ofrezca para registros nuevos. */
    fun categories(type: String, currentId: Long = 0): Flow<List<Category>> = getCategoriesUseCase().map { list ->
        list.filter { (it.active || it.id == currentId) && (it.type == type || it.type == "BOTH") }
    }

    fun save(
        id: Long,
        type: String,
        amountText: String,
        description: String,
        categoryId: Long,
        accountId: Long,
        paymentMethod: String,
        dateText: String,
        note: String = "",
        onSaved: () -> Unit
    ) {
        if (_uiState.value.isSaving) return

        viewModelScope.launch {
            _uiState.value = MovementFormUiState(isSaving = true)
            runCatching {
                val amountCents = MoneyFormatter.parseSolesToCents(amountText)
                val now = System.currentTimeMillis()
                val existing = movement.first()
                // Se conserva la hora original si no cambia el dia.
                val date = existing?.movementDate?.takeIf { DateUtils.formatDate(it) == dateText.trim() }
                    ?: DateUtils.parseDate(dateText)
                val updated = Movement(
                    id = id,
                    type = type,
                    amountCents = amountCents,
                    description = description.trim(),
                    categoryId = categoryId,
                    accountId = accountId,
                    paymentMethod = paymentMethod.ifBlank { "No detectado" },
                    origin = existing?.origin ?: "MANUAL",
                    confirmed = true,
                    movementDate = date,
                    createdAt = existing?.createdAt ?: now,
                    note = note.trim()
                )
                if (movementId == null) {
                    addMovementUseCase(updated)
                } else {
                    updateMovementUseCase(updated)
                }
            }.onSuccess {
                _uiState.value = MovementFormUiState()
                onSaved()
            }.onFailure {
                _uiState.value = MovementFormUiState(error = it.message ?: "No se pudo guardar")
            }
        }
    }
}

@Composable
fun MovementFormScreen(
    viewModel: MovementFormViewModel,
    onSaved: () -> Unit
) {
    val existing by viewModel.movement.collectAsStateWithLifecycle(initialValue = null)
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var type by remember { mutableStateOf(viewModel.initialType) }
    val categories by remember(type, existing?.categoryId) { viewModel.categories(type, existing?.categoryId ?: 0) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val accounts by viewModel.accounts.collectAsStateWithLifecycle(initialValue = emptyList())
    var amount by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var categoryId by remember { mutableStateOf(0L) }
    var note by remember { mutableStateOf("") }
    val accountId = existing?.accountId ?: accounts.firstOrNull()?.id ?: 0L
    var paymentMethod by remember { mutableStateOf("") }
    var dateText by remember { mutableStateOf(DateUtils.formatDate(DateUtils.todayMillis())) }
    var showMoreDetails by remember { mutableStateOf(false) }
    val paymentOptions = remember(paymentMethod) {
        if (paymentMethod.isBlank() || DefaultPaymentMethodOptions.any { it.value == paymentMethod }) {
            DefaultPaymentMethodOptions
        } else {
            DefaultPaymentMethodOptions + pe.finanzaspe.app.domain.model.PaymentMethodOption(
                paymentMethod,
                paymentMethodLabel(paymentMethod)
            )
        }
    }

    LaunchedEffect(existing?.id) {
        existing?.let {
            type = it.type
            amount = MoneyFormatter.centsToSoles(it.amountCents)
            description = it.description
            categoryId = it.categoryId
            note = it.note
            paymentMethod = it.paymentMethod
            dateText = DateUtils.formatDate(it.movementDate)
        }
    }

    LaunchedEffect(categories, categoryId) {
        if (categoryId > 0 && categories.isNotEmpty() && categories.none { it.id == categoryId }) {
            categoryId = 0
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(FinanzasSpacing.screen),
        verticalArrangement = Arrangement.spacedBy(FinanzasSpacing.medium)
    ) {
        AppTopBar(if (existing == null) "Nuevo movimiento" else "Editar movimiento")
        FinanzasCard {
            Text("Monto", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(
                value = amount,
                onValueChange = { amount = it },
                label = { Text("S/") },
                textStyle = MaterialTheme.typography.headlineSmall,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(FinanzasSpacing.small)) {
                if (type == "EXPENSE") {
                    Button(onClick = {}, modifier = Modifier.weight(1f)) { Text("Gasto") }
                    OutlinedButton(onClick = { type = "INCOME"; categoryId = 0 }, modifier = Modifier.weight(1f)) { Text("Ingreso") }
                } else {
                    OutlinedButton(onClick = { type = "EXPENSE"; categoryId = 0 }, modifier = Modifier.weight(1f)) { Text("Gasto") }
                    Button(onClick = {}, modifier = Modifier.weight(1f)) { Text("Ingreso") }
                }
            }
            Selector(
                label = "Categoria",
                value = categories.firstOrNull { it.id == categoryId }?.name ?: "Seleccionar",
                options = categories.map { it.id to it.name },
                onSelect = { categoryId = it }
            )
            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("Descripcion") },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("Nota (opcional)") },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedButton(onClick = { showMoreDetails = !showMoreDetails }, modifier = Modifier.fillMaxWidth()) {
                Text(if (showMoreDetails) "Ocultar mas detalles" else "Mas detalles")
            }
            if (showMoreDetails) {
                StringSelector(
                    label = "Metodo de pago",
                    value = paymentMethodLabel(paymentMethod),
                    options = paymentOptions.map { it.value to it.label },
                    onSelect = { paymentMethod = it }
                )
                OutlinedTextField(
                    value = dateText,
                    onValueChange = { dateText = it },
                    label = { Text("Fecha dd/MM/yyyy") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            uiState.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(
                onClick = {
                    viewModel.save(
                        id = existing?.id ?: 0,
                        type = type,
                        amountText = amount,
                        description = description,
                        categoryId = categoryId,
                        accountId = accountId,
                        paymentMethod = paymentMethod,
                        dateText = dateText,
                        note = note,
                        onSaved = onSaved
                    )
                },
                enabled = !uiState.isSaving &&
                    accountId > 0 &&
                    categories.any { it.id == categoryId },
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (uiState.isSaving) "Guardando..." else "Guardar movimiento") }
        }
    }
}

@Composable
private fun Selector(
    label: String,
    value: String,
    options: List<Pair<Long, String>>,
    onSelect: (Long) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge)
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Text(value, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.second, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    onClick = {
                        onSelect(option.first)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun StringSelector(
    label: String,
    value: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge)
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Text(value, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.second, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    onClick = {
                        onSelect(option.first)
                        expanded = false
                    }
                )
            }
        }
    }
}
