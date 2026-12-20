package pe.finanzaspe.app.presentation.navigation

import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import pe.finanzaspe.app.AppContainer
import pe.finanzaspe.app.BuildConfig
import pe.finanzaspe.app.data.mapper.toDomain
import pe.finanzaspe.app.domain.review.isReviewable
import pe.finanzaspe.app.presentation.categories.CategoriesScreen
import pe.finanzaspe.app.presentation.categories.CategoriesViewModel
import pe.finanzaspe.app.presentation.common.FinanzasCard
import pe.finanzaspe.app.presentation.common.FinanzasSpacing
import pe.finanzaspe.app.presentation.common.SectionHeader
import pe.finanzaspe.app.presentation.common.SimpleViewModelFactory
import pe.finanzaspe.app.presentation.dashboard.DashboardScreen
import pe.finanzaspe.app.presentation.dashboard.DashboardViewModel
import pe.finanzaspe.app.presentation.gmail.GmailViewModel
import pe.finanzaspe.app.presentation.movementform.MovementFormScreen
import pe.finanzaspe.app.presentation.movementform.MovementFormViewModel
import pe.finanzaspe.app.presentation.movements.MovementsScreen
import pe.finanzaspe.app.presentation.movements.MovementsViewModel
import pe.finanzaspe.app.presentation.review.ReviewScreen
import pe.finanzaspe.app.presentation.review.ReviewViewModel
import pe.finanzaspe.app.presentation.settings.SettingsScreen
import kotlinx.coroutines.flow.map

object Routes {
    const val DASHBOARD = "dashboard"
    const val MOVEMENTS = "movements"
    const val MOVEMENT_FORM = "movement_form?movementId={movementId}&type={type}"
    const val CATEGORIES = "categories"
    const val REVIEW = "review"
    const val SETTINGS = "settings"
}

internal data class BottomDestination(val route: String, val label: String, val icon: ImageVector)

internal val MainBottomDestinations = listOf(
    BottomDestination(Routes.DASHBOARD, "Resumen", Icons.Filled.Home),
    BottomDestination(Routes.MOVEMENTS, "Movimientos", Icons.AutoMirrored.Filled.List),
    BottomDestination(Routes.REVIEW, "Por revisar", Icons.Filled.CheckCircle)
)

internal val QuickAddActions = listOf(
    "Registrar gasto" to "movement_form?type=EXPENSE",
    "Registrar ingreso" to "movement_form?type=INCOME"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppNavigation(container: AppContainer) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    var showQuickAdd by remember { mutableStateOf(false) }
    val pending by remember {
        container.reviewDao.observeSuggestions().map { list -> list.count { it.toDomain().isReviewable() } }.flowOn(Dispatchers.Default)
    }.collectAsStateWithLifecycle(initialValue = 0)

    Scaffold(
        floatingActionButton = {
            if (currentRoute in setOf(Routes.DASHBOARD, Routes.MOVEMENTS)) {
                FloatingActionButton(
                    onClick = { showQuickAdd = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) { Icon(Icons.Filled.Add, contentDescription = "Registrar movimiento") }
            }
        },
        floatingActionButtonPosition = FabPosition.End,
        bottomBar = {
            Surface(
                modifier = Modifier.navigationBarsPadding(),
                color = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    MainBottomDestinations.forEach { destination ->
                        NavigationBarItem(
                            selected = currentRoute == destination.route,
                            onClick = {
                                if (destination.route == Routes.DASHBOARD) {
                                    navController.popBackStack(Routes.DASHBOARD, inclusive = false)
                                } else {
                                    navController.navigate(destination.route) {
                                        popUpTo(Routes.DASHBOARD)
                                        launchSingleTop = true
                                    }
                                }
                            },
                            icon = {
                                if (destination.route == Routes.REVIEW && pending > 0) {
                                    BadgedBox(badge = { Badge { Text(if (pending > 99) "99+" else "$pending") } }) {
                                        Icon(destination.icon, contentDescription = destination.label)
                                    }
                                } else {
                                    Icon(destination.icon, contentDescription = destination.label)
                                }
                            },
                            label = { Text(destination.label, maxLines = 1) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer
                            )
                        )
                    }
                }
            }
        }
    ) { padding ->
        if (showQuickAdd) {
            ModalBottomSheet(onDismissRequest = { showQuickAdd = false }) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(FinanzasSpacing.screen),
                    verticalArrangement = Arrangement.spacedBy(FinanzasSpacing.small)
                ) {
                    SectionHeader("Registrar movimiento")
                    QuickAddActions.forEach { (label, route) ->
                        FinanzasCard(
                            modifier = Modifier.clickable {
                                showQuickAdd = false
                                navController.navigate(route)
                            }
                        ) { Text(label) }
                    }
                }
            }
        }
        NavHost(
            navController = navController,
            startDestination = Routes.DASHBOARD,
            modifier = Modifier.padding(padding)
        ) {
            composable(Routes.DASHBOARD) {
                val vm: DashboardViewModel = viewModel(
                    factory = SimpleViewModelFactory {
                        DashboardViewModel(container.reviewDao, container.getMovementsUseCase, container.getCategoriesUseCase)
                    }
                )
                DashboardScreen(
                    viewModel = vm,
                    onMovements = { navController.navigate(Routes.MOVEMENTS) },
                    onReview = { navController.navigate(Routes.REVIEW) },
                    onSettings = { navController.navigate(Routes.SETTINGS) }
                )
            }
            composable(Routes.REVIEW) {
                val vm: ReviewViewModel = viewModel(
                    factory = SimpleViewModelFactory {
                        ReviewViewModel(
                            container.reviewDao,
                            container.getMovementsUseCase,
                            container.getCategoriesUseCase,
                            container.addCategoryUseCase
                        )
                    }
                )
                val gmailVm = gmailViewModel(container)
                var rangeLabel by remember { mutableStateOf(searchRangeLabel(container)) }
                ReviewScreen(vm, gmailVm, rangeLabel) { days, date ->
                    if (days != null) container.gmailPreferences.setRollingDays(days)
                    if (date != null) container.gmailPreferences.setStartDate(date)
                    rangeLabel = searchRangeLabel(container)
                    gmailVm.rescan(container.reviewDao)
                }
            }
            composable(Routes.SETTINGS) {
                val appearanceMode by container.appearancePreferences.mode.collectAsStateWithLifecycle()
                val gmailVm = gmailViewModel(container)
                var startDate by remember { mutableStateOf(container.gmailPreferences.startDate()) }
                var rollingDays by remember { mutableStateOf(container.gmailPreferences.rollingDays()) }
                SettingsScreen(
                    gmailViewModel = gmailVm,
                    startDate = startDate,
                    rollingDays = rollingDays,
                    onStartDate = {
                        container.gmailPreferences.setStartDate(it)
                        startDate = it
                        rollingDays = null
                        gmailVm.applyStartDate(it, container.reviewDao)
                    },
                    onRollingDays = { days ->
                        container.gmailPreferences.setRollingDays(days)
                        rollingDays = days
                        startDate = container.gmailPreferences.startDate()
                        startDate?.let { gmailVm.applyStartDate(it, container.reviewDao) }
                    },
                    pins = container.pinPreferences,
                    appearanceMode = appearanceMode,
                    onAppearanceModeChange = container.appearancePreferences::setMode,
                    onCategories = { navController.navigate(Routes.CATEGORIES) },
                    reviewDao = container.reviewDao,
                    versionName = BuildConfig.VERSION_NAME
                )
            }
            composable(Routes.MOVEMENTS) {
                val vm: MovementsViewModel = viewModel(
                    factory = SimpleViewModelFactory {
                        MovementsViewModel(
                            container.getFilteredMovementsUseCase,
                            container.getCategoriesUseCase,
                            container.getAccountsUseCase,
                            container.deleteMovementUseCase
                        )
                    }
                )
                MovementsScreen(
                    viewModel = vm,
                    onAdd = { navController.navigate("movement_form") },
                    onEdit = { id -> navController.navigate("movement_form?movementId=$id") },
                    showFab = false
                )
            }
            composable(
                route = Routes.MOVEMENT_FORM,
                arguments = listOf(
                    navArgument("movementId") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                    navArgument("type") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }
                )
            ) { entry ->
                val movementId = entry.arguments?.getString("movementId")?.toLongOrNull()
                val type = entry.arguments?.getString("type")
                val vm: MovementFormViewModel = viewModel(
                    factory = SimpleViewModelFactory {
                        MovementFormViewModel(
                            movementId = movementId,
                            type = type,
                            getMovementByIdUseCase = container.getMovementByIdUseCase,
                            addMovementUseCase = container.addMovementUseCase,
                            updateMovementUseCase = container.updateMovementUseCase,
                            getCategoriesUseCase = container.getCategoriesUseCase,
                            getAccountsUseCase = container.getAccountsUseCase
                        )
                    }
                )
                MovementFormScreen(viewModel = vm, onSaved = { navController.popBackStack() })
            }
            composable(Routes.CATEGORIES) {
                val vm: CategoriesViewModel = viewModel(
                    factory = SimpleViewModelFactory {
                        CategoriesViewModel(
                            container.getCategoriesUseCase,
                            container.addCategoryUseCase,
                            container.updateCategoryUseCase,
                            container.deleteCategoryUseCase
                        )
                    }
                )
                CategoriesScreen(vm)
            }
        }
    }
}

private fun searchRangeLabel(container: AppContainer): String {
    val prefs = container.gmailPreferences
    return prefs.rollingDays()?.let { "últimos $it días" }
        ?: prefs.startDate()?.let { "desde el ${pe.finanzaspe.app.util.DateUtils.formatDate(it)}" }
        ?: "últimos 90 días"
}

@Composable
private fun gmailViewModel(container: AppContainer): GmailViewModel = viewModel(
    factory = SimpleViewModelFactory {
        GmailViewModel(
            container.authorizeGmailUseCase,
            container.revokeGmailAccessUseCase,
            container.getGmailConnectionStateUseCase,
            container.syncGmailUseCase,
            container.getGmailSyncSummaryUseCase
        )
    }
)
