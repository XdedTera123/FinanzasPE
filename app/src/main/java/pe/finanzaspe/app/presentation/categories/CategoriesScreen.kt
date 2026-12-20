package pe.finanzaspe.app.presentation.categories

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import pe.finanzaspe.app.domain.model.Category
import pe.finanzaspe.app.domain.model.CategoryTypeOptions
import pe.finanzaspe.app.domain.model.categoryTypeLabel
import pe.finanzaspe.app.domain.usecase.AddCategoryUseCase
import pe.finanzaspe.app.domain.usecase.DeleteCategoryUseCase
import pe.finanzaspe.app.domain.usecase.GetCategoriesUseCase
import pe.finanzaspe.app.domain.usecase.UpdateCategoryUseCase
import pe.finanzaspe.app.presentation.common.FinanzasCard
import pe.finanzaspe.app.presentation.common.FinanzasSpacing
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class CategoriesUiState(
    val selected: Category? = null,
    val pendingDelete: Category? = null,
    val deletableCategoryIds: Set<Long> = emptySet(),
    val error: String? = null,
    val message: String? = null
)

class CategoriesViewModel(
    getCategoriesUseCase: GetCategoriesUseCase,
    private val addCategoryUseCase: AddCategoryUseCase,
    private val updateCategoryUseCase: UpdateCategoryUseCase,
    private val deleteCategoryUseCase: DeleteCategoryUseCase
) : ViewModel() {
    val categories: Flow<List<Category>> = getCategoriesUseCase()
    private val _uiState = MutableStateFlow(CategoriesUiState())
    val uiState: StateFlow<CategoriesUiState> = _uiState.asStateFlow()

    fun add(name: String, type: String) {
        viewModelScope.launch {
            runCatching {
                addCategoryUseCase(Category(name = name.trim(), type = type, icon = "category"))
            }.onSuccess {
                _uiState.value = _uiState.value.copy(message = "Categoria creada", error = null)
            }.onFailure {
                _uiState.value = _uiState.value.copy(error = it.message ?: "No se pudo crear la categoria")
            }
        }
    }

    fun manage(category: Category) {
        _uiState.value = _uiState.value.copy(selected = category, error = null)
        viewModelScope.launch {
            val canDelete = runCatching { deleteCategoryUseCase.canDelete(category) }.getOrDefault(false)
            _uiState.value = _uiState.value.copy(
                deletableCategoryIds = if (canDelete) {
                    _uiState.value.deletableCategoryIds + category.id
                } else {
                    _uiState.value.deletableCategoryIds - category.id
                }
            )
        }
    }

    fun dismissManage() {
        _uiState.value = _uiState.value.copy(selected = null, error = null)
    }

    fun update(category: Category) {
        viewModelScope.launch {
            runCatching { updateCategoryUseCase(category.copy(name = category.name.trim())) }
                .onSuccess {
                    _uiState.value = _uiState.value.copy(
                        selected = null,
                        error = null,
                        message = "Categoria actualizada"
                    )
                }
                .onFailure {
                    _uiState.value = _uiState.value.copy(error = it.message ?: "No se pudo actualizar la categoria")
                }
        }
    }

    fun toggle(category: Category) {
        viewModelScope.launch {
            runCatching { updateCategoryUseCase(category.copy(active = !category.active)) }
                .onSuccess {
                    _uiState.value = _uiState.value.copy(
                        selected = null,
                        error = null,
                        message = if (category.active) "Categoria desactivada" else "Categoria activada"
                    )
                }
                .onFailure {
                    _uiState.value = _uiState.value.copy(error = it.message ?: "No se pudo actualizar la categoria")
                }
        }
    }

    fun requestDelete(category: Category) {
        _uiState.value = _uiState.value.copy(pendingDelete = category, error = null)
    }

    fun dismissDelete() {
        _uiState.value = _uiState.value.copy(pendingDelete = null)
    }

    fun confirmDelete() {
        val category = _uiState.value.pendingDelete ?: return
        viewModelScope.launch {
            runCatching { deleteCategoryUseCase(category) }
                .onSuccess {
                    _uiState.value = _uiState.value.copy(
                        selected = null,
                        pendingDelete = null,
                        deletableCategoryIds = _uiState.value.deletableCategoryIds - category.id,
                        error = null,
                        message = "Categoria eliminada"
                    )
                }
                .onFailure {
                    _uiState.value = _uiState.value.copy(
                        pendingDelete = null,
                        error = it.message ?: "No se pudo eliminar la categoria"
                    )
                }
        }
    }

    fun clearMessage() {
        _uiState.value = _uiState.value.copy(message = null)
    }
}

@Composable
fun CategoriesScreen(viewModel: CategoriesViewModel) {
    val categories by viewModel.categories.collectAsStateWithLifecycle(initialValue = emptyList())
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("EXPENSE") }

    LaunchedEffect(uiState.message) {
        uiState.message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = FinanzasSpacing.adaptiveScreenPadding()),
            verticalArrangement = Arrangement.spacedBy(FinanzasSpacing.medium),
            contentPadding = PaddingValues(
                top = FinanzasSpacing.medium,
                bottom = FinanzasSpacing.adaptiveBottomPadding()
            )
        ) {
            item { Text("Categorias", style = MaterialTheme.typography.headlineSmall) }
            item {
                FinanzasCard {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Nueva categoria") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    CategoryTypePicker(type, onType = { type = it })
                    Button(
                        onClick = {
                            if (name.isNotBlank()) {
                                viewModel.add(name, type)
                                name = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Crear categoria") }
                    uiState.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            }
            items(categories, key = { it.id }) { category ->
                CategoryCard(
                    category = category,
                    onOpen = { viewModel.manage(category) },
                    onToggle = { viewModel.toggle(category) }
                )
            }
        }
    }

    uiState.selected?.let { category ->
        ManageCategoryDialog(
            category = category,
            canDelete = category.id in uiState.deletableCategoryIds,
            error = uiState.error,
            onDismiss = viewModel::dismissManage,
            onSave = viewModel::update,
            onToggle = viewModel::toggle,
            onDelete = viewModel::requestDelete
        )
    }

    uiState.pendingDelete?.let { category ->
        AlertDialog(
            onDismissRequest = viewModel::dismissDelete,
            title = { Text("Eliminar categoria?") },
            text = { Text("Se eliminara permanentemente \"${category.name}\". Esta accion no se puede deshacer.") },
            confirmButton = {
                TextButton(onClick = viewModel::confirmDelete) {
                    Text("Eliminar", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = viewModel::dismissDelete) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun CategoryCard(
    category: Category,
    onOpen: () -> Unit,
    onToggle: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(category.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(categoryTypeLabel(category.type), color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!category.active) {
                    Text("Desactivada", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
            Switch(
                checked = category.active,
                onCheckedChange = { onToggle() }
            )
        }
    }
}

@Composable
private fun ManageCategoryDialog(
    category: Category,
    canDelete: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (Category) -> Unit,
    onToggle: (Category) -> Unit,
    onDelete: (Category) -> Unit
) {
    var name by remember(category.id) { mutableStateOf(category.name) }
    var type by remember(category.id) { mutableStateOf(category.type) }
    var active by remember(category.id) { mutableStateOf(category.active) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Gestionar categoria") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(FinanzasSpacing.small)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nombre") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Text("Tipo", style = MaterialTheme.typography.labelLarge)
                CategoryTypePicker(type, onType = { type = it })
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Activa")
                    Switch(checked = active, onCheckedChange = { active = it })
                }
                if (!canDelete) {
                    Text(
                        "No puedes eliminar esta categoria porque contiene movimientos o informacion asociada. Puedes desactivarla para conservar tu historial.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(category.copy(name = name, type = type, active = active)) },
                enabled = name.isNotBlank()
            ) { Text("Guardar") }
        },
        dismissButton = {
            Column(
                modifier = Modifier.widthIn(min = 160.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                horizontalAlignment = Alignment.End
            ) {
                TextButton(onClick = { onToggle(category) }) {
                    Text(if (category.active) "Desactivar" else "Activar")
                }
                if (canDelete) {
                    TextButton(onClick = { onDelete(category) }) {
                        Text("Eliminar categoria", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Cerrar") }
            }
        }
    )
}

@Composable
private fun CategoryTypePicker(
    selectedType: String,
    onType: (String) -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        CategoryTypeOptions.forEach { (value, label) ->
            if (selectedType == value) {
                Button(
                    onClick = { onType(value) },
                    modifier = Modifier.weight(1f)
                ) { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            } else {
                OutlinedButton(
                    onClick = { onType(value) },
                    modifier = Modifier.weight(1f)
                ) { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}
