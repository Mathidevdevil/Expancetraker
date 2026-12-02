package com.spendwise.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.compose.*
import com.spendwise.app.ui.auth.AuthScreen
import com.spendwise.app.ui.auth.AuthViewModel
import com.spendwise.app.ui.budgets.BudgetsScreen
import com.spendwise.app.ui.budgets.BudgetsViewModel
import com.spendwise.app.ui.categories.CategoriesScreen
import com.spendwise.app.ui.categories.CategoriesViewModel
import com.spendwise.app.ui.components.QuickAddBottomSheet
import com.spendwise.app.ui.components.UpdateBottomSheet
import com.spendwise.app.ui.components.VoiceEntryBottomSheet
import com.spendwise.app.ui.components.glass.AuroraBackground
import com.spendwise.app.ui.components.glass.LiquidGlassBottomBar
import com.spendwise.app.ui.components.glass.LiquidTabItem
import com.spendwise.app.ui.dashboard.DashboardScreen
import com.spendwise.app.ui.dashboard.DashboardViewModel
import com.spendwise.app.ui.loans.EmiCalculatorScreen
import com.spendwise.app.ui.loans.LoanDetailScreen
import com.spendwise.app.ui.loans.LoansScreen
import com.spendwise.app.ui.loans.LoansViewModel
import com.spendwise.app.ui.reports.ReportsScreen
import com.spendwise.app.ui.reports.ReportsViewModel
import com.spendwise.app.ui.settings.SettingsScreen
import com.spendwise.app.ui.settings.SettingsViewModel
import com.spendwise.app.ui.theme.*
import com.spendwise.app.ui.transactions.TransactionsScreen
import com.spendwise.app.ui.transactions.TransactionsViewModel
import com.spendwise.app.ui.trips.TripsScreen
import com.spendwise.app.ui.trips.TripsViewModel
import dagger.hilt.android.AndroidEntryPoint

sealed class Screen(val route: String, val title: String, val icon: ImageVector) {
    object Dashboard : Screen("dashboard", "Overview", Icons.Default.AccountBalanceWallet)
    object Transactions : Screen("transactions", "Activity", Icons.Default.SwapHoriz)
    object Budgets : Screen("budgets", "Budgets", Icons.Default.PieChart)
    object Trips : Screen("trips", "Travel", Icons.Default.Flight)
    object Categories : Screen("categories", "Categories", Icons.Default.Sell)
    object Reports : Screen("reports", "Analytics", Icons.Default.BarChart)
    object Settings : Screen("settings", "Settings", Icons.Default.Settings)
    object Loans : Screen("loans", "Loans & EMI", Icons.Default.AccountBalance)
    object LoanDetail : Screen("loan_detail/{loanId}", "Loan Details", Icons.Default.AccountBalance) {
        fun route(loanId: String) = "loan_detail/$loanId"
    }
    object EmiCalculator : Screen("emi_calculator", "EMI Calculator", Icons.Default.Calculate)
    object Auth : Screen("auth", "Auth", Icons.Default.Lock)
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val dashboardViewModel: DashboardViewModel = hiltViewModel()
            val openRoute = intent?.getStringExtra("open_route")
            LaunchedEffect(Unit) {
                dashboardViewModel.initLoansSideEffects(applicationContext)
            }
            val themeId by dashboardViewModel.themeId.collectAsState()
            val themeMode by dashboardViewModel.themeMode.collectAsState()
            val isSystemDark = isSystemInDarkTheme()
            val isDark = when (themeMode) {
                "light" -> false
                "dark" -> true
                else -> isSystemDark
            }
            SpendwiseTheme(themeId = themeId, darkTheme = isDark) {
                MainAppScaffold(
                    dashboardViewModel = dashboardViewModel,
                    isDark = isDark,
                    initialNotificationRoute = openRoute
                )
            }
        }
    }
}

@Composable
fun MainAppScaffold(
    dashboardViewModel: DashboardViewModel,
    isDark: Boolean,
    initialNotificationRoute: String? = null
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    LaunchedEffect(initialNotificationRoute) {
        if (initialNotificationRoute == Screen.Loans.route && dashboardViewModel.isLoggedIn) {
            navController.navigate(Screen.Loans.route)
        }
    }

    var isQuickAddOpen by remember { mutableStateOf(false) }
    var isVoiceEntryOpen by remember { mutableStateOf(false) }
    val voiceLanguage by dashboardViewModel.voiceLanguage.collectAsState()
    val dashState by dashboardViewModel.uiState.collectAsState()
    val availableUpdate by dashboardViewModel.availableUpdate.collectAsState()
    val updateDownloadState by dashboardViewModel.updateDownloadState.collectAsState()

    // 4 Streamlined Tabs: Overview, Activity, Budgets, Travel
    // Categories is cleanly relocated into Settings (accessed from top profile avatar)
    val bottomTabs = listOf(
        LiquidTabItem(Screen.Dashboard.route, "Overview", Icons.Default.AccountBalanceWallet),
        LiquidTabItem(Screen.Transactions.route, "Activity", Icons.Default.SwapHoriz),
        LiquidTabItem(Screen.Budgets.route, "Budgets", Icons.Default.PieChart),
        LiquidTabItem(Screen.Trips.route, "Travel", Icons.Default.Flight)
    )

    val activeRoute = currentRoute ?: Screen.Dashboard.route
    val isMainTabScreen = activeRoute in listOf(
        Screen.Dashboard.route,
        Screen.Transactions.route,
        Screen.Budgets.route,
        Screen.Trips.route
    )
    val showBottomBar = activeRoute != Screen.Auth.route && isMainTabScreen

    Box(modifier = Modifier.fillMaxSize()) {
        // 1. Living Aurora Chromatic Backdrop
        AuroraBackground(isDark = isDark) {
            val startDestination = if (dashboardViewModel.isLoggedIn) Screen.Dashboard.route else Screen.Auth.route

            NavHost(
                navController = navController,
                startDestination = startDestination,
                modifier = Modifier.fillMaxSize()
            ) {
                composable(Screen.Auth.route) {
                    val vm: AuthViewModel = hiltViewModel()
                    AuthScreen(
                        viewModel = vm,
                        onAuthSuccess = {
                            navController.navigate(Screen.Dashboard.route) {
                                popUpTo(Screen.Auth.route) { inclusive = true }
                            }
                        },
                        isDark = isDark
                    )
                }
                composable(Screen.Dashboard.route) {
                    DashboardScreen(
                        viewModel = dashboardViewModel,
                        onNavigateToTransactions = { navController.navigate(Screen.Transactions.route) },
                        onNavigateToBudgets = { navController.navigate(Screen.Budgets.route) },
                        onNavigateToTrips = { navController.navigate(Screen.Trips.route) },
                        onNavigateToSettings = { navController.navigate(Screen.Settings.route) },
                        onNavigateToLoans = { navController.navigate(Screen.Loans.route) },
                        isDark = isDark,
                        onToggleTheme = {
                            dashboardViewModel.setThemeMode(if (isDark) "light" else "dark")
                        },
                        onOpenVoiceEntry = {
                            isVoiceEntryOpen = true
                        }
                    )
                }
                composable(Screen.Transactions.route) {
                    val vm: TransactionsViewModel = hiltViewModel()
                    TransactionsScreen(
                        viewModel = vm,
                        onOpenQuickAdd = { isQuickAddOpen = true },
                        isDark = isDark
                    )
                }
                composable(Screen.Budgets.route) {
                    val vm: BudgetsViewModel = hiltViewModel()
                    BudgetsScreen(
                        viewModel = vm,
                        isDark = isDark
                    )
                }
                composable(Screen.Trips.route) {
                    val vm: TripsViewModel = hiltViewModel()
                    TripsScreen(
                        viewModel = vm,
                        isDark = isDark
                    )
                }
                composable(Screen.Categories.route) {
                    val vm: CategoriesViewModel = hiltViewModel()
                    CategoriesScreen(
                        viewModel = vm,
                        isDark = isDark
                    )
                }
                composable(Screen.Reports.route) {
                    val vm: ReportsViewModel = hiltViewModel()
                    ReportsScreen(viewModel = vm)
                }
                composable(Screen.Settings.route) {
                    val vm: SettingsViewModel = hiltViewModel()
                    SettingsScreen(
                        viewModel = vm,
                        onBack = { navController.popBackStack() },
                        onNavigateToCategories = { navController.navigate(Screen.Categories.route) },
                        onNavigateToLoans = { navController.navigate(Screen.Loans.route) },
                        isDark = isDark,
                        onLogout = {
                            dashboardViewModel.logout()
                            navController.navigate(Screen.Auth.route) {
                                popUpTo(0) { inclusive = true }
                            }
                        }
                    )
                }
                composable(Screen.Loans.route) {
                    val vm: LoansViewModel = hiltViewModel()
                    LoansScreen(
                        viewModel = vm,
                        onBack = { navController.popBackStack() },
                        onOpenLoanDetail = { id -> navController.navigate(Screen.LoanDetail.route(id)) },
                        onOpenCalculator = { navController.navigate(Screen.EmiCalculator.route) }
                    )
                }
                composable(Screen.LoanDetail.route) { entry ->
                    val loanId = entry.arguments?.getString("loanId") ?: ""
                    val vm: LoansViewModel = hiltViewModel()
                    LoanDetailScreen(
                        loanId = loanId,
                        viewModel = vm,
                        onBack = { navController.popBackStack() }
                    )
                }
                composable(Screen.EmiCalculator.route) {
                    val vm: LoansViewModel = hiltViewModel()
                    EmiCalculatorScreen(
                        viewModel = vm,
                        onBack = { navController.popBackStack() },
                        onLoanSaved = {
                            navController.popBackStack(Screen.Loans.route, inclusive = false)
                        }
                    )
                }
            }
        }

        // 2. Liquid Glass Floating Bottom Bar & Floating Add FAB
        if (showBottomBar) {
            // Ambient gradient vignette so scrolling list items dissolve smoothly before the floating bar
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(130.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                if (isDark) Color(0x99090A12) else Color(0x99F8FAFC),
                                if (isDark) Color(0xF2090A12) else Color(0xF5F8FAFC)
                            )
                        )
                    )
            )

            LiquidGlassBottomBar(
                tabs = bottomTabs,
                currentRoute = activeRoute,
                onNavigate = { route ->
                    navController.navigate(route) {
                        popUpTo(Screen.Dashboard.route) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                onAddClick = { isQuickAddOpen = true },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp)
                    .navigationBarsPadding(),
                isDark = isDark
            )
        }

        // 3. Quick Add Transaction Bottom Sheet
        if (isQuickAddOpen) {
            QuickAddBottomSheet(
                onDismiss = { isQuickAddOpen = false },
                categories = dashState.categories,
                trips = dashState.activeTrips,
                currencySymbol = dashState.currencySymbol,
                isDark = isDark,
                onOpenVoiceEntry = {
                    isQuickAddOpen = false
                    isVoiceEntryOpen = true
                },
                onAddCategory = { name, type, icon, color ->
                    dashboardViewModel.addCategory(name, type, icon, color)
                },
                onSave = { amount, categoryId, tripId, paymentMethod, note, date, type ->
                    dashboardViewModel.quickAddExpense(amount, categoryId, tripId, paymentMethod, note, date = date, type = type)
                    isQuickAddOpen = false
                }
            )
        }

        // 3b. Voice Entry Bottom Sheet
        if (isVoiceEntryOpen) {
            VoiceEntryBottomSheet(
                onDismiss = { isVoiceEntryOpen = false },
                onSwitchToManual = {
                    isVoiceEntryOpen = false
                    isQuickAddOpen = true
                },
                categories = dashState.categories,
                voiceLanguage = voiceLanguage,
                isDark = isDark,
                onParseTranscript = { transcript ->
                    dashboardViewModel.parseVoiceTranscript(transcript)
                },
                onSaveTransaction = { amount, categoryId, paymentMethod, note, date, type ->
                    dashboardViewModel.quickAddExpense(
                        amount = amount,
                        categoryId = categoryId,
                        tripId = null,
                        paymentMethod = paymentMethod,
                        note = note,
                        date = date,
                        type = type
                    )
                    isVoiceEntryOpen = false
                }
            )
        }

        // 4. Over-The-Air In-App Auto Update Bottom Sheet
        if (availableUpdate != null) {
            UpdateBottomSheet(
                updateInfo = availableUpdate!!,
                downloadState = updateDownloadState,
                isDark = isDark,
                onStartDownload = {
                    dashboardViewModel.startUpdateDownload()
                },
                onInstall = {
                    dashboardViewModel.startUpdateDownload()
                },
                onDismiss = {
                    dashboardViewModel.dismissUpdate()
                }
            )
        }
    }
}
