package com.spendwise.app.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.util.Log
import com.spendwise.app.budgets.BudgetAlertManager
import com.spendwise.app.data.local.AppDatabase
import com.spendwise.app.data.local.SecurePrefsHelper
import com.spendwise.app.data.local.ThemePreferencesStore
import com.spendwise.app.data.model.*
import com.spendwise.app.data.remote.SupabaseClientProvider
import com.spendwise.app.loans.LoanCalcInput
import com.spendwise.app.loans.LoanCalcPayment
import com.spendwise.app.loans.LoanCalculator
import com.spendwise.app.loans.PartPaymentMode
import com.spendwise.app.loans.RateChange
import com.spendwise.app.ui.theme.AppThemeId
import com.spendwise.app.ui.theme.AppThemeMode
import com.spendwise.app.util.BudgetEditScope
import com.spendwise.app.util.FinanceCalculator
import io.github.jan.supabase.gotrue.auth
import io.github.jan.supabase.postgrest.from
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*
import javax.inject.Inject
import javax.inject.Singleton

data class UserProfile(
    val name: String = "Spendwise User",
    val email: String = "user@spendwise.app",
    val initials: String = "SU"
)

@Singleton
class FinanceRepository @Inject constructor(
    private val context: Context,
    private val appDatabase: AppDatabase,
    private val supabaseProvider: SupabaseClientProvider
) {
    private val prefs = SecurePrefsHelper.create(context)
    private val themePrefsStore = ThemePreferencesStore(context)
    private val categoryDao = appDatabase.categoryDao()
    private val transactionDao = appDatabase.transactionDao()
    private val budgetDao = appDatabase.budgetDao()
    private val budgetAlertLogDao = appDatabase.budgetAlertLogDao()
    private val monthlyBudgetPlanDao = appDatabase.monthlyBudgetPlanDao()
    private val tripDao = appDatabase.tripDao()
    private val loanDao = appDatabase.loanDao()
    private val loanPaymentDao = appDatabase.loanPaymentDao()

    init {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                categoryDao.cleanLegacyCategories()
            } catch (e: Exception) {
                Log.w("FinanceRepository", "Error cleaning legacy categories: ${e.message}")
            }
            // Trigger automatic sync on launch
            syncPendingToCloud()
        }

        // Automatic Network Connectivity Callback:
        // Automatically syncs offline-created records to Supabase the instant device goes back online!
        try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            if (cm != null) {
                val request = NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build()
                cm.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        Log.i("FinanceRepository", "Device back online! Syncing pending offline records...")
                        CoroutineScope(Dispatchers.IO).launch {
                            syncPendingToCloud()
                        }
                    }
                })
            }
        } catch (e: Exception) {
            Log.w("FinanceRepository", "Failed to register network callback: ${e.message}")
        }
    }

    private fun nowIsoUtc(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date())
    }

    private fun todayIsoDate(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }

    private val canonicalCategoryAliases = mapOf(
        "food & dining" to "cat-food",
        "transportation" to "cat-trans",
        "shopping" to "cat-shop",
        "entertainment" to "cat-ent",
        "bills & utilities" to "cat-bills",
        "healthcare" to "cat-health",
        "travel" to "cat-travel",
        "groceries" to "cat-groc",
        "education" to "cat-edu",
        "other expense" to "cat-other-exp",
        "salary" to "cat-sal",
        "investment" to "cat-inv",
        "freelance" to "cat-free",
        "gift / bonus" to "cat-gift",
        "other income" to "cat-other-inc",
        "loans & emi" to "cat-loans-emi"
    )

    internal suspend fun resolveCanonicalCategoryId(categoryId: String?): String? {
        if (categoryId == null) return null
        if (categoryId.startsWith("cat-")) return categoryId
        val cat = categoryDao.getCategoryById(categoryId) ?: return categoryId
        val mapped = canonicalCategoryAliases[cat.name.lowercase().trim()]
        // Only remap if it's a legacy/default duplicate of a system category; preserve all user custom category IDs!
        return if (mapped != null && (cat.isDefault || cat.userId == null)) {
            mapped
        } else {
            cat.id
        }
    }

    private suspend fun ensureDefaultCategoriesSeeded() {
        val defaults = listOf(
            CategoryEntity(id = "cat-food", name = "Food & Dining", type = "expense", icon = "Utensils", color = "#EF4444", isDefault = true),
            CategoryEntity(id = "cat-trans", name = "Transportation", type = "expense", icon = "Car", color = "#F59E0B", isDefault = true),
            CategoryEntity(id = "cat-shop", name = "Shopping", type = "expense", icon = "ShoppingBag", color = "#EC4899", isDefault = true),
            CategoryEntity(id = "cat-ent", name = "Entertainment", type = "expense", icon = "Film", color = "#8B5CF6", isDefault = true),
            CategoryEntity(id = "cat-bills", name = "Bills & Utilities", type = "expense", icon = "Zap", color = "#3B82F6", isDefault = true),
            CategoryEntity(id = "cat-health", name = "Healthcare", type = "expense", icon = "HeartPulse", color = "#10B981", isDefault = true),
            CategoryEntity(id = "cat-travel", name = "Travel", type = "expense", icon = "Plane", color = "#06B6D4", isDefault = true),
            CategoryEntity(id = "cat-groc", name = "Groceries", type = "expense", icon = "ShoppingCart", color = "#84CC16", isDefault = true),
            CategoryEntity(id = "cat-edu", name = "Education", type = "expense", icon = "GraduationCap", color = "#6366F1", isDefault = true),
            CategoryEntity(id = "cat-other-exp", name = "Other Expense", type = "expense", icon = "MoreHorizontal", color = "#64748B", isDefault = true),
            CategoryEntity(id = "cat-sal", name = "Salary", type = "income", icon = "Briefcase", color = "#10B981", isDefault = true),
            CategoryEntity(id = "cat-inv", name = "Investment", type = "income", icon = "TrendingUp", color = "#059669", isDefault = true),
            CategoryEntity(id = "cat-free", name = "Freelance", type = "income", icon = "Laptop", color = "#34D399", isDefault = true),
            CategoryEntity(id = "cat-gift", name = "Gift / Bonus", type = "income", icon = "Gift", color = "#2DD4BF", isDefault = true),
            CategoryEntity(id = "cat-other-inc", name = "Other Income", type = "income", icon = "PlusCircle", color = "#14B8A6", isDefault = true),
            CategoryEntity(id = "cat-loans-emi", name = "Loans & EMI", type = "expense", icon = "Landmark", color = "#D4AF6A", isDefault = true)
        )
        categoryDao.insertAll(defaults)
    }

    private fun deduplicateCategories(list: List<CategoryEntity>): List<CategoryEntity> {
        val grouped = LinkedHashMap<String, CategoryEntity>()
        for (cat in list) {
            val key = "${cat.name.trim().lowercase()}|${cat.type.trim().lowercase()}"
            val existing = grouped[key]
            if (existing == null) {
                grouped[key] = cat
            } else {
                // Always prefer canonical global slug ID ('cat-*') over copied UUID defaults
                val existingCanonical = existing.id.startsWith("cat-")
                val candidateCanonical = cat.id.startsWith("cat-")
                if (!existingCanonical && candidateCanonical) {
                    grouped[key] = cat
                } else if (existingCanonical == candidateCanonical && existing.isDefault && !cat.isDefault) {
                    grouped[key] = cat
                }
            }
        }
        return grouped.values.toList()
    }

    var selectedCurrency: String
        get() = prefs.getString("selected_currency", "INR") ?: "INR"
        set(value) { prefs.putString("selected_currency", value) }

    var selectedCurrencySymbol: String
        get() = prefs.getString("selected_currency_symbol", "₹") ?: "₹"
        set(value) { prefs.putString("selected_currency_symbol", value) }

    var isLoggedIn: Boolean
        get() = prefs.getBoolean("is_logged_in", false)
        set(value) { prefs.putBoolean("is_logged_in", value) }

    var authUserId: String
        get() = prefs.getString("auth_user_id", "") ?: ""
        set(value) { prefs.putString("auth_user_id", value) }

    fun getEffectiveUserId(): String {
        val storedId = authUserId
        if (storedId.isNotBlank()) return storedId
        if (supabaseProvider.isConfigured) {
            val liveUid = runCatching { supabaseProvider.getClient().auth.currentUserOrNull()?.id }.getOrNull()
            if (!liveUid.isNullOrBlank()) {
                authUserId = liveUid
                return liveUid
            }
        }
        val storedEmail = prefs.getString("user_email", "") ?: ""
        if (storedEmail.isNotBlank() && storedEmail != "user@spendwise.app") {
            return storedEmail
        }
        return "user@spendwise.app"
    }

    fun getAllUserIdentifiers(): List<String> {
        val list = mutableListOf<String>()
        val storedId = authUserId
        if (storedId.isNotBlank()) list.add(storedId)
        val storedEmail = prefs.getString("user_email", "") ?: ""
        if (storedEmail.isNotBlank() && storedEmail != "user@spendwise.app") list.add(storedEmail)
        val uid = getEffectiveUserId()
        if (uid.isNotBlank() && uid != "user@spendwise.app") list.add(uid)
        return list.distinct()
    }

    fun logout() {
        isLoggedIn = false
        authUserId = ""
        if (supabaseProvider.isConfigured) {
            CoroutineScope(Dispatchers.IO).launch {
                runCatching { supabaseProvider.getClient().auth.signOut() }
            }
        }
    }

    suspend fun clearAllUserData() {
        transactionDao.clearAllTransactions()
        budgetDao.clearAllBudgets()
        budgetAlertLogDao.clearAllAlertLogs()
        monthlyBudgetPlanDao.clearAllPlans()
        tripDao.clearAllTrips()
        loanPaymentDao.clearAllLoanPayments()
        loanDao.clearAllLoans()
    }

    /**
     * Permanently deletes all user-entered financial records (transactions, budgets,
     * monthly plans, budget alert logs, trips, loans, loan payments, and custom categories)
     * locally and from Supabase cloud while preserving login session, preferences,
     * and default categories.
     */
    suspend fun clearAllEnteredData() {
        clearAllUserData()
        categoryDao.clearCustomCategories()
        ensureDefaultCategoriesSeeded()

        val userIds = getAllUserIdentifiers().filter { it != "demo-user" }
        if (supabaseProvider.isConfigured && userIds.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                val client = supabaseProvider.getClient()
                listOf(
                    "loan_payments",
                    "loans",
                    "budget_alert_logs",
                    "monthly_budget_plans",
                    "budgets",
                    "transactions",
                    "trips"
                ).forEach { table ->
                    runCatching {
                        client.from(table).delete {
                            filter { isIn("user_id", userIds) }
                        }
                    }.onFailure { e ->
                        Log.w("FinanceRepository", "Failed clearing cloud $table: ${e::class.java.simpleName}")
                    }
                }
                runCatching {
                    client.from("categories").delete {
                        filter {
                            isIn("user_id", userIds)
                            eq("is_default", false)
                        }
                    }
                }.onFailure { e ->
                    Log.w("FinanceRepository", "Failed clearing cloud custom categories: ${e::class.java.simpleName}")
                }
            }
        }
    }

    private val _themeId = MutableStateFlow(
        AppThemeId.fromWireKey(prefs.getString("ui_theme", AppThemeId.ROYAL_PLUM.wireKey))
    )
    val themeId: StateFlow<AppThemeId> = _themeId.asStateFlow()

    private val _themeMode = MutableStateFlow(
        prefs.getString("theme_mode", "dark") ?: "dark"
    )
    val themeMode: StateFlow<String> = _themeMode.asStateFlow()

    init {
        CoroutineScope(Dispatchers.IO).launch {
            launch {
                themePrefsStore.observeThemeId().collect { storedId ->
                    _themeId.value = storedId
                }
            }
            launch {
                themePrefsStore.observeThemeMode(prefs.getString("theme_mode", "dark")).collect { storedMode ->
                    _themeMode.value = storedMode.wireKey
                }
            }
        }
    }

    fun setThemeId(themeId: AppThemeId) {
        prefs.putString("ui_theme", themeId.wireKey)
        _themeId.value = themeId
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { themePrefsStore.setThemeId(themeId) }
            syncAppearanceToProfiles(uiTheme = themeId.wireKey, uiMode = null)
        }
    }

    fun setThemeMode(mode: String) {
        val validMode = when (mode) {
            "light", "system" -> mode
            else -> "dark"
        }
        prefs.putString("theme_mode", validMode)
        _themeMode.value = validMode
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { themePrefsStore.setThemeMode(AppThemeMode.fromWireKey(validMode)) }
            syncAppearanceToProfiles(uiTheme = null, uiMode = validMode)
        }
    }

    private suspend fun syncAppearanceToProfiles(uiTheme: String?, uiMode: String?) {
        if (!supabaseProvider.isConfigured) return
        val uid = runCatching { supabaseProvider.getClient().auth.currentUserOrNull()?.id }.getOrNull() ?: return
        runCatching {
            val payload = buildMap<String, String> {
                if (uiTheme != null) put("ui_theme", uiTheme)
                if (uiMode != null) put("ui_mode", uiMode)
            }
            if (payload.isNotEmpty()) {
                supabaseProvider.getClient().from("profiles").update(payload) {
                    filter { eq("id", uid) }
                }
            }
        }
    }

    private val _voiceLanguage = MutableStateFlow(
        prefs.getString("voice_language", "en-IN") ?: "en-IN"
    )
    val voiceLanguage: StateFlow<String> = _voiceLanguage.asStateFlow()

    fun setVoiceLanguage(languageTag: String) {
        val valid = if (languageTag == "ta-IN") "ta-IN" else "en-IN"
        prefs.putString("voice_language", valid)
        _voiceLanguage.value = valid
    }

    private val _autoMarkEmiPaid = MutableStateFlow(
        prefs.getBoolean("auto_mark_emi_paid", false)
    )
    val autoMarkEmiPaid: StateFlow<Boolean> = _autoMarkEmiPaid.asStateFlow()

    fun setAutoMarkEmiPaid(enabled: Boolean) {
        prefs.putBoolean("auto_mark_emi_paid", enabled)
        _autoMarkEmiPaid.value = enabled
    }

    private val _userProfile = MutableStateFlow(
        UserProfile(
            name = prefs.getString("user_name", "Spendwise User") ?: "Spendwise User",
            email = prefs.getString("user_email", "user@spendwise.app") ?: "user@spendwise.app",
            initials = prefs.getString("user_initials", "SU") ?: "SU"
        )
    )
    val userProfile: StateFlow<UserProfile> = _userProfile.asStateFlow()

    fun updateProfile(name: String, email: String, initials: String? = null) {
        val cleanName = name.trim().ifEmpty { "User" }
        val cleanEmail = email.trim().ifEmpty { "user@spendwise.app" }
        val derivedInitials = initials?.trim()?.takeIf { it.isNotBlank() } ?: cleanName.split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .map { it.first().uppercaseChar() }
            .joinToString("")
            .ifEmpty { "SW" }

        prefs.putStrings(
            mapOf(
                "user_name" to cleanName,
                "user_email" to cleanEmail,
                "user_initials" to derivedInitials
            )
        )

        _userProfile.value = UserProfile(
            name = cleanName,
            email = cleanEmail,
            initials = derivedInitials
        )
    }

    // Transactions with joined category and trip
    val transactionsWithDetails: Flow<List<TransactionWithDetails>> = combine(
        transactionDao.getAllTransactions(),
        categoryDao.getAllCategories(),
        tripDao.getAllTrips()
    ) { txs, cats, trips ->
        val dedupedCats = deduplicateCategories(cats)
        val catMap = cats.associateBy { it.id }
        val canonicalMap = dedupedCats.associateBy { it.id }
        val tripMap = trips.associateBy { it.id }
        txs.map { tx ->
            val rawCat = tx.categoryId?.let { catMap[it] }
            val resolvedCat = when {
                rawCat != null && (!rawCat.isDefault || rawCat.id.startsWith("cat-")) -> rawCat
                rawCat != null -> canonicalCategoryAliases[rawCat.name.trim().lowercase()]?.let { canonicalMap[it] } ?: rawCat
                else -> tx.categoryId?.let { canonicalMap[it] }
            }
            TransactionWithDetails(
                transaction = tx,
                category = resolvedCat,
                trip = tx.tripId?.let { tripMap[it] }
            )
        }
    }

    val allCategories: Flow<List<CategoryEntity>> = categoryDao.getAllCategories().map { deduplicateCategories(it) }
    val allTransactions: Flow<List<TransactionEntity>> = transactionDao.getAllTransactions()
    val allTrips: Flow<List<TripEntity>> = tripDao.getAllTrips()
    val allBudgets: Flow<List<BudgetEntity>> = budgetDao.getAllBudgets()
    val allMonthlyBudgetPlans: Flow<List<MonthlyBudgetPlanEntity>> = monthlyBudgetPlanDao.getAllPlans()
    val allLoans: Flow<List<LoanEntity>> = loanDao.getAllLoans()
    val allLoanPayments: Flow<List<LoanPaymentEntity>> = loanPaymentDao.getAllLoanPayments()

    fun getBudgetsForMonth(month: Int, year: Int): Flow<List<BudgetEntity>> =
        budgetDao.getBudgetsForMonth(month, year, FinanceCalculator.formatMonthStart(year, month))

    fun getMonthlyBudgetPlan(monthStart: String): Flow<MonthlyBudgetPlanEntity?> =
        monthlyBudgetPlanDao.getPlanForMonth(monthStart)

    fun getBudgetAlertLogsForMonth(monthStart: String): Flow<List<BudgetAlertLogEntity>> =
        budgetAlertLogDao.getAlertLogsForMonth(monthStart)

    fun getTransactionsForTrip(tripId: String): Flow<List<TransactionEntity>> =
        transactionDao.getTransactionsForTrip(tripId)

    /**
     * Complete Two-Way Sync:
     * 1. Pushes all pending offline transactions, categories, budgets, and trips to Supabase.
     * 2. Removes any items marked for deletion while offline from Supabase and Room.
     * 3. Pulls down any remote updates from Supabase into local Room.
     */
    suspend fun syncPendingToCloud() = withContext(Dispatchers.IO) {
        if (!supabaseProvider.isConfigured) return@withContext
        val currentUserId = getEffectiveUserId()
        if (currentUserId == "demo-user") return@withContext

        try {
            val client = supabaseProvider.getClient()

            // 1. Sync Pending Categories (so category IDs exist for transactions)
            try {
                val pendingCats = categoryDao.getPendingSyncCategories()
                for (cat in pendingCats) {
                    try {
                        val targetCat = cat.copy(
                            userId = if (cat.isDefault) null else (cat.userId?.takeIf { it.isNotBlank() } ?: currentUserId),
                            createdAt = cat.createdAt.ifBlank { nowIsoUtc() }
                        )
                        categoryDao.insertOrUpdate(targetCat)
                        client.from("categories").upsert(targetCat)
                        categoryDao.updateSyncStatus(cat.id, SyncStatus.SYNCED)
                        Log.i("FinanceRepository", "Synced offline category ${cat.name} to cloud")
                    } catch (e: Exception) {
                        Log.w("FinanceRepository", "Failed syncing pending category ${cat.id}: ${e.message}")
                    }
                }

                val pendingDeleteCats = categoryDao.getPendingDeleteCategories()
                for (cat in pendingDeleteCats) {
                    try {
                        client.from("categories").delete { filter { eq("id", cat.id) } }
                        categoryDao.deletePermanently(cat.id)
                    } catch (e: Exception) {
                        Log.w("FinanceRepository", "Failed deleting remote category ${cat.id}: ${e.message}")
                    }
                }
            } catch (e: Exception) {
                Log.w("FinanceRepository", "Error syncing pending categories: ${e.message}")
            }

            // 2. Sync Pending Trips
            try {
                val pendingTrips = tripDao.getPendingSyncTrips()
                for (trip in pendingTrips) {
                    try {
                        val targetTrip = trip.copy(
                            userId = if ((trip.userId == "user@spendwise.app" || trip.userId == "default-user" || trip.userId.isBlank()) && currentUserId != "user@spendwise.app") {
                                currentUserId
                            } else trip.userId,
                            createdAt = trip.createdAt.ifBlank { nowIsoUtc() }
                        )
                        tripDao.insertOrUpdate(targetTrip)
                        client.from("trips").upsert(targetTrip)
                        tripDao.updateSyncStatus(trip.id, SyncStatus.SYNCED)
                        Log.i("FinanceRepository", "Synced offline trip ${trip.destination} to cloud")
                    } catch (e: Exception) {
                        Log.w("FinanceRepository", "Failed syncing pending trip ${trip.id}: ${e.message}")
                    }
                }

                val pendingDeleteTrips = tripDao.getPendingDeleteTrips()
                for (trip in pendingDeleteTrips) {
                    try {
                        client.from("trips").delete { filter { eq("id", trip.id) } }
                        tripDao.deletePermanently(trip.id)
                    } catch (e: Exception) {
                        Log.w("FinanceRepository", "Failed deleting remote trip ${trip.id}: ${e.message}")
                    }
                }
            } catch (e: Exception) {
                Log.w("FinanceRepository", "Error syncing pending trips: ${e.message}")
            }

            // 3. Sync Pending Transactions (Expenses and Incomes added while offline)
            try {
                val pendingTxs = transactionDao.getPendingSyncTransactions()
                for (tx in pendingTxs) {
                    try {
                        val resolvedCatId = resolveCanonicalCategoryId(tx.categoryId)
                        val targetTx = tx.copy(
                            userId = if (tx.userId == "user@spendwise.app" && currentUserId != "user@spendwise.app") {
                                currentUserId
                            } else tx.userId,
                            categoryId = resolvedCatId,
                            createdAt = tx.createdAt.ifBlank { nowIsoUtc() }
                        )
                        ensureParentsExistInCloud(targetTx.categoryId, targetTx.tripId, currentUserId)
                        transactionDao.insertOrUpdate(targetTx)
                        client.from("transactions").upsert(targetTx)
                        transactionDao.updateSyncStatus(tx.id, SyncStatus.SYNCED)
                    } catch (e: Exception) {
                        Log.w("FinanceRepository", "Failed syncing pending transaction: ${e::class.java.simpleName}")
                    }
                }

                val pendingDeleteTxs = transactionDao.getPendingDeleteTransactions()
                for (tx in pendingDeleteTxs) {
                    try {
                        client.from("transactions").delete { filter { eq("id", tx.id) } }
                        transactionDao.deletePermanently(tx.id)
                    } catch (e: Exception) {
                        Log.w("FinanceRepository", "Failed deleting remote transaction ${tx.id}: ${e.message}")
                    }
                }
            } catch (e: Exception) {
                Log.w("FinanceRepository", "Error syncing pending transactions: ${e.message}")
            }

            // 4. Sync Pending Budgets
            try {
                val pendingBudgets = budgetDao.getPendingSyncBudgets()
                for (b in pendingBudgets) {
                    try {
                        val targetBudget = b.copy(
                            userId = if ((b.userId == "user@spendwise.app" || b.userId == "default-user" || b.userId.isBlank()) && currentUserId != "user@spendwise.app") {
                                currentUserId
                            } else b.userId,
                            categoryId = resolveCanonicalCategoryId(b.categoryId) ?: b.categoryId,
                            monthStart = FinanceCalculator.resolveMonthStart(b),
                            createdAt = b.createdAt.ifBlank { nowIsoUtc() }
                        )
                        ensureParentsExistInCloud(targetBudget.categoryId, null, currentUserId)
                        budgetDao.insertOrUpdate(targetBudget)
                        client.from("budgets").upsert(targetBudget)
                        budgetDao.updateSyncStatus(b.id, SyncStatus.SYNCED)
                        Log.i("FinanceRepository", "Synced offline budget ${b.id} to cloud")
                    } catch (e: Exception) {
                        Log.w("FinanceRepository", "Failed syncing pending budget ${b.id}: ${e.message}")
                    }
                }

                val pendingDeleteBudgets = budgetDao.getPendingDeleteBudgets()
                for (b in pendingDeleteBudgets) {
                    try {
                        client.from("budgets").delete { filter { eq("id", b.id) } }
                        budgetDao.deletePermanently(b.id)
                    } catch (e: Exception) {
                        Log.w("FinanceRepository", "Failed deleting remote budget ${b.id}: ${e.message}")
                    }
                }

                for (log in budgetAlertLogDao.getPendingSyncAlertLogs()) {
                    runCatching {
                        val cleanLog = log.copy(
                            userId = if (log.userId.isBlank() || log.userId == "user@spendwise.app") currentUserId else log.userId
                        )
                        client.from("budget_alert_logs").upsert(cleanLog)
                        budgetAlertLogDao.updateSyncStatus(cleanLog.id, SyncStatus.SYNCED)
                    }
                }

                for (plan in monthlyBudgetPlanDao.getPendingSyncPlans()) {
                    runCatching {
                        val uid = if (plan.userId.isBlank() || plan.userId == "user@spendwise.app" || plan.userId == "default-user") currentUserId else plan.userId
                        val dto = MonthlyBudgetPlanRemoteDto(
                            id = plan.id,
                            userId = uid,
                            month = plan.month,
                            totalAmount = FinanceCalculator.fromPaise(plan.totalAmountPaise),
                            createdAt = plan.createdAt.ifBlank { nowIsoUtc() }
                        )
                        client.from("monthly_budget_plans").upsert(dto)
                        monthlyBudgetPlanDao.updateSyncStatus(plan.id, SyncStatus.SYNCED)
                    }.onFailure { e ->
                        Log.w("FinanceRepository", "Failed syncing pending monthly budget plan ${plan.id}: ${e.message}")
                    }
                }

                for (plan in monthlyBudgetPlanDao.getPendingDeletePlans()) {
                    runCatching {
                        client.from("monthly_budget_plans").delete { filter { eq("id", plan.id) } }
                        monthlyBudgetPlanDao.deletePermanently(plan.id)
                    }
                }
            } catch (e: Exception) {
                Log.w("FinanceRepository", "Error syncing pending budgets: ${e.message}")
            }

            // 5. Sync Pending Loans & Loan Payments
            try {
                val pendingLoans = loanDao.getPendingSyncLoans()
                for (loan in pendingLoans) {
                    try {
                        val targetLoan = loan.copy(
                            userId = if ((loan.userId == "user@spendwise.app" || loan.userId == "default-user" || loan.userId.isBlank()) && currentUserId != "user@spendwise.app") {
                                currentUserId
                            } else loan.userId,
                            createdAt = loan.createdAt.ifBlank { nowIsoUtc() }
                        )
                        loanDao.insertOrUpdate(targetLoan)
                        client.from("loans").upsert(targetLoan)
                        loanDao.updateSyncStatus(loan.id, SyncStatus.SYNCED)
                    } catch (e: Exception) {
                        Log.w("FinanceRepository", "Failed syncing pending loan: ${e::class.java.simpleName}")
                    }
                }
                for (loan in loanDao.getPendingDeleteLoans()) {
                    try {
                        client.from("loans").delete { filter { eq("id", loan.id) } }
                        loanDao.deletePermanently(loan.id)
                    } catch (e: Exception) {
                        Log.w("FinanceRepository", "Failed deleting remote loan: ${e::class.java.simpleName}")
                    }
                }

                val pendingLoanPays = loanPaymentDao.getPendingSyncLoanPayments()
                for (lp in pendingLoanPays) {
                    try {
                        val targetLp = lp.copy(
                            userId = if ((lp.userId == "user@spendwise.app" || lp.userId == "default-user" || lp.userId.isBlank()) && currentUserId != "user@spendwise.app") {
                                currentUserId
                            } else lp.userId,
                            createdAt = lp.createdAt.ifBlank { nowIsoUtc() }
                        )
                        loanPaymentDao.insertOrUpdate(targetLp)
                        client.from("loan_payments").upsert(targetLp)
                        loanPaymentDao.updateSyncStatus(lp.id, SyncStatus.SYNCED)
                    } catch (e: Exception) {
                        Log.w("FinanceRepository", "Failed syncing pending loan payment: ${e::class.java.simpleName}")
                    }
                }
                for (lp in loanPaymentDao.getPendingDeleteLoanPayments()) {
                    try {
                        client.from("loan_payments").delete { filter { eq("id", lp.id) } }
                        loanPaymentDao.deletePermanently(lp.id)
                    } catch (e: Exception) {
                        Log.w("FinanceRepository", "Failed deleting remote loan payment: ${e::class.java.simpleName}")
                    }
                }
            } catch (e: Exception) {
                Log.w("FinanceRepository", "Error syncing pending loans: ${e::class.java.simpleName}")
            }

            // 6. Pull any remote updates from Supabase
            syncFromCloud()
        } catch (e: Exception) {
            Log.e("FinanceRepository", "Global sync error: ${e.message}", e)
        }
    }

    /**
     * Restore all user data from Supabase cloud into local Room database.
     * Guarantees data is preserved even after uninstall / reinstall on same account.
     */
    suspend fun syncFromCloud() {
        if (!supabaseProvider.isConfigured) return
        withContext(Dispatchers.IO) {
            try {
                val client = supabaseProvider.getClient()
                val userIds = getAllUserIdentifiers()
                if (userIds.isEmpty()) return@withContext

                // 1. Transactions (protect all locally pending inserts/updates/deletes and reconcile remote deletions)
                try {
                    val remoteTxs = client.from("transactions").select {
                        filter {
                            isIn("user_id", userIds)
                        }
                    }.decodeList<TransactionEntity>()
                    val pendingIds = (
                        transactionDao.getPendingSyncTransactions().map { it.id } +
                        transactionDao.getPendingDeleteTransactions().map { it.id }
                    ).toSet()
                    val safeRemoteTxs = remoteTxs.filter { !pendingIds.contains(it.id) }
                    if (safeRemoteTxs.isNotEmpty()) {
                        transactionDao.insertAll(safeRemoteTxs)
                    }
                    val remoteIds = remoteTxs.map { it.id }.toSet()
                    val staleSyncedIds = transactionDao.getSyncedIds().filter { !remoteIds.contains(it) }
                    staleSyncedIds.chunked(500).forEach { chunk ->
                        transactionDao.deleteSyncedByIds(chunk)
                    }
                    Log.i("FinanceRepository", "Synced ${remoteTxs.size} transactions from Supabase")
                } catch (e: Exception) {
                    Log.w("FinanceRepository", "Error fetching remote transactions: ${e.message}")
                }

                // 2. Trips
                try {
                    val remoteTrips = client.from("trips").select {
                        filter {
                            isIn("user_id", userIds)
                        }
                    }.decodeList<TripEntity>()
                    val pendingTripIds = (
                        tripDao.getPendingSyncTrips().map { it.id } +
                        tripDao.getPendingDeleteTrips().map { it.id }
                    ).toSet()
                    val safeTrips = remoteTrips.filter { !pendingTripIds.contains(it.id) }
                    if (safeTrips.isNotEmpty()) {
                        tripDao.insertAll(safeTrips)
                    }
                    val remoteTripIds = remoteTrips.map { it.id }.toSet()
                    val staleTripIds = tripDao.getSyncedIds().filter { !remoteTripIds.contains(it) }
                    staleTripIds.chunked(500).forEach { chunk ->
                        tripDao.deleteSyncedByIds(chunk)
                    }
                    Log.i("FinanceRepository", "Synced ${remoteTrips.size} trips from Supabase")
                } catch (e: Exception) {
                    Log.w("FinanceRepository", "Error fetching remote trips: ${e.message}")
                }

                // 3. Budgets
                try {
                    val remoteBudgets = client.from("budgets").select {
                        filter {
                            isIn("user_id", userIds)
                        }
                    }.decodeList<BudgetEntity>()
                    val pendingBudgetIds = (
                        budgetDao.getPendingSyncBudgets().map { it.id } +
                        budgetDao.getPendingDeleteBudgets().map { it.id }
                    ).toSet()
                    val safeBudgets = remoteBudgets
                        .filter { !pendingBudgetIds.contains(it.id) }
                        .map { b -> b.copy(monthStart = FinanceCalculator.resolveMonthStart(b)) }
                    if (safeBudgets.isNotEmpty()) {
                        budgetDao.insertAll(safeBudgets)
                    }
                    val remoteBudgetIds = remoteBudgets.map { it.id }.toSet()
                    val staleBudgetIds = budgetDao.getSyncedIds().filter { !remoteBudgetIds.contains(it) }
                    staleBudgetIds.chunked(500).forEach { chunk ->
                        budgetDao.deleteSyncedByIds(chunk)
                    }
                    Log.i("FinanceRepository", "Synced ${remoteBudgets.size} budgets from Supabase")

                    runCatching {
                        val remoteAlertLogs = client.from("budget_alert_logs").select {
                            filter { isIn("user_id", userIds) }
                        }.decodeList<BudgetAlertLogEntity>()
                        if (remoteAlertLogs.isNotEmpty()) {
                            budgetAlertLogDao.insertAll(remoteAlertLogs)
                        }
                    }

                    runCatching {
                        val remotePlans = client.from("monthly_budget_plans").select {
                            filter { isIn("user_id", userIds) }
                        }.decodeList<MonthlyBudgetPlanRemoteDto>()
                        val pendingPlanIds = (
                            monthlyBudgetPlanDao.getPendingSyncPlans().map { it.id } +
                            monthlyBudgetPlanDao.getPendingDeletePlans().map { it.id }
                        ).toSet()
                        val safePlans = remotePlans
                            .filter { !pendingPlanIds.contains(it.id) }
                            .map { dto ->
                                MonthlyBudgetPlanEntity(
                                    id = dto.id,
                                    userId = dto.userId,
                                    month = dto.month,
                                    totalAmountPaise = FinanceCalculator.toPaise(dto.totalAmount),
                                    createdAt = dto.createdAt,
                                    syncStatus = SyncStatus.SYNCED
                                )
                            }
                        if (safePlans.isNotEmpty()) {
                            monthlyBudgetPlanDao.insertAll(safePlans)
                        }
                        val remotePlanIds = remotePlans.map { it.id }.toSet()
                        val stalePlanIds = monthlyBudgetPlanDao.getSyncedIds().filter { !remotePlanIds.contains(it) }
                        stalePlanIds.chunked(500).forEach { chunk ->
                            monthlyBudgetPlanDao.deleteSyncedByIds(chunk)
                        }
                    }
                } catch (e: Exception) {
                    Log.w("FinanceRepository", "Error fetching remote budgets: ${e.message}")
                }

                // 4. Categories (seed canonical defaults + only current user's custom categories)
                try {
                    ensureDefaultCategoriesSeeded()
                    val remoteCats = client.from("categories").select {
                        filter {
                            or {
                                exact("user_id", null)
                                isIn("user_id", userIds)
                            }
                        }
                    }.decodeList<CategoryEntity>()

                    if (remoteCats.isNotEmpty()) {
                        val pendingCatIds = categoryDao.getPendingSyncCategories().map { it.id }.toSet()
                        val filteredCats = remoteCats.filter { cat ->
                            val belongsToUser = cat.userId == null || userIds.contains(cat.userId)
                            val isClonedDefault = cat.isDefault && !cat.id.startsWith("cat-")
                            if (isClonedDefault) {
                                // Migrate any local references from legacy cloned default UUIDs to canonical cat-* slug
                                canonicalCategoryAliases[cat.name.trim().lowercase()]?.let { canonicalId ->
                                    transactionDao.migrateCategoryIds(cat.id, canonicalId)
                                    categoryDao.migrateBudgetCategoryIds(cat.id, canonicalId)
                                }
                            }
                            belongsToUser && !isClonedDefault && !pendingCatIds.contains(cat.id)
                        }
                        if (filteredCats.isNotEmpty()) {
                            categoryDao.insertAll(filteredCats)
                        }
                    }
                    categoryDao.cleanLegacyCategories()
                } catch (e: Exception) {
                    Log.w("FinanceRepository", "Error fetching remote categories: ${e.message}")
                }

                // 5. Loans & Loan Payments
                try {
                    val remoteLoans = client.from("loans").select {
                        filter { isIn("user_id", userIds) }
                    }.decodeList<LoanEntity>()
                    val pendingLoanIds = (
                        loanDao.getPendingSyncLoans().map { it.id } +
                        loanDao.getPendingDeleteLoans().map { it.id }
                    ).toSet()
                    val safeLoans = remoteLoans.filter { !pendingLoanIds.contains(it.id) }
                    if (safeLoans.isNotEmpty()) loanDao.insertAll(safeLoans)
                    val remoteLoanIds = remoteLoans.map { it.id }.toSet()
                    val staleLoanIds = loanDao.getSyncedIds().filter { !remoteLoanIds.contains(it) }
                    staleLoanIds.chunked(500).forEach { loanDao.deleteSyncedByIds(it) }

                    val remoteLoanPayments = client.from("loan_payments").select {
                        filter { isIn("user_id", userIds) }
                    }.decodeList<LoanPaymentEntity>()
                    val pendingPayIds = (
                        loanPaymentDao.getPendingSyncLoanPayments().map { it.id } +
                        loanPaymentDao.getPendingDeleteLoanPayments().map { it.id }
                    ).toSet()
                    val safePays = remoteLoanPayments.filter { !pendingPayIds.contains(it.id) }
                    if (safePays.isNotEmpty()) loanPaymentDao.insertAll(safePays)
                    val remotePayIds = remoteLoanPayments.map { it.id }.toSet()
                    val stalePayIds = loanPaymentDao.getSyncedIds().filter { !remotePayIds.contains(it) }
                    stalePayIds.chunked(500).forEach { loanPaymentDao.deleteSyncedByIds(it) }
                } catch (e: Exception) {
                    Log.w("FinanceRepository", "Error fetching remote loans: ${e::class.java.simpleName}")
                }
                ensureLegacyBudgetsMigrated12Months()
            } catch (e: Exception) {
                Log.e("FinanceRepository", "Cloud sync exception: ${e.message}", e)
            }
        }
    }

    private suspend fun ensureParentsExistInCloud(categoryId: String?, tripId: String?, currentUserId: String) {
        if (!supabaseProvider.isConfigured || currentUserId == "demo-user") return
        val client = supabaseProvider.getClient()
        if (!categoryId.isNullOrBlank() && !categoryId.startsWith("cat-")) {
            val cat = categoryDao.getCategoryById(categoryId)
            if (cat != null && cat.syncStatus != SyncStatus.SYNCED) {
                runCatching {
                    val cloudCat = cat.copy(
                        userId = if (cat.isDefault) null else (cat.userId?.takeIf { it.isNotBlank() } ?: currentUserId),
                        createdAt = cat.createdAt.ifBlank { nowIsoUtc() }
                    )
                    client.from("categories").upsert(cloudCat)
                    categoryDao.insertOrUpdate(cloudCat.copy(syncStatus = SyncStatus.SYNCED))
                }
            }
        }
        if (!tripId.isNullOrBlank()) {
            val trip = tripDao.getTripById(tripId)
            if (trip != null && trip.syncStatus != SyncStatus.SYNCED) {
                runCatching {
                    val cloudTrip = trip.copy(
                        userId = if (trip.userId.isBlank() || trip.userId == "default-user" || trip.userId == "user@spendwise.app") currentUserId else trip.userId,
                        createdAt = trip.createdAt.ifBlank { nowIsoUtc() }
                    )
                    client.from("trips").upsert(cloudTrip)
                    tripDao.insertOrUpdate(cloudTrip.copy(syncStatus = SyncStatus.SYNCED))
                }
            }
        }
    }

    // Sub-5-second fast write to Room local DB + Background Cloud Upload
    suspend fun quickAddExpense(
        amount: Double,
        categoryId: String?,
        tripId: String?,
        paymentMethod: String,
        note: String?,
        date: String = todayIsoDate(),
        type: String = "expense"
    ) {
        quickAddExpenseAndReturnId(amount, categoryId, tripId, paymentMethod, note, date, type)
    }

    suspend fun quickAddExpenseAndReturnId(
        amount: Double,
        categoryId: String?,
        tripId: String?,
        paymentMethod: String,
        note: String?,
        date: String = todayIsoDate(),
        type: String = "expense"
    ): String {
        val currentUserId = getEffectiveUserId()
        val canonicalCatId = resolveCanonicalCategoryId(categoryId)
        val tx = TransactionEntity(
            userId = currentUserId,
            categoryId = canonicalCatId,
            tripId = tripId,
            type = type,
            amount = amount,
            date = date,
            note = note,
            paymentMethod = paymentMethod,
            createdAt = nowIsoUtc(),
            syncStatus = SyncStatus.PENDING_INSERT
        )
        transactionDao.insertOrUpdate(tx)

        // Upload to Supabase if online
        if (supabaseProvider.isConfigured && currentUserId != "demo-user") {
            withContext(Dispatchers.IO) {
                try {
                    ensureParentsExistInCloud(canonicalCatId, tripId, currentUserId)
                    supabaseProvider.getClient().from("transactions").upsert(tx)
                    transactionDao.insertOrUpdate(tx.copy(syncStatus = SyncStatus.SYNCED))
                } catch (e: Exception) {
                    Log.w("FinanceRepository", "Saved locally. Supabase upload queued/error: ${e::class.java.simpleName}")
                }
            }
        }
        evaluateAndLogCurrentMonthBudgetAlerts()
        return tx.id
    }

    suspend fun insertTransaction(transaction: TransactionEntity) {
        val currentUserId = getEffectiveUserId()
        val canonicalCatId = resolveCanonicalCategoryId(transaction.categoryId)
        val cleanTx = transaction.copy(
            userId = if (transaction.userId.isBlank() || transaction.userId == "default-user") currentUserId else transaction.userId,
            categoryId = canonicalCatId,
            createdAt = transaction.createdAt.ifBlank { nowIsoUtc() }
        )
        transactionDao.insertOrUpdate(cleanTx)
        if (supabaseProvider.isConfigured && cleanTx.userId != "demo-user") {
            withContext(Dispatchers.IO) {
                try {
                    ensureParentsExistInCloud(cleanTx.categoryId, cleanTx.tripId, currentUserId)
                    supabaseProvider.getClient().from("transactions").upsert(cleanTx)
                    transactionDao.insertOrUpdate(cleanTx.copy(syncStatus = SyncStatus.SYNCED))
                } catch (e: Exception) {
                    Log.w("FinanceRepository", "Error uploading transaction to Supabase: ${e.message}")
                }
            }
        }
        evaluateAndLogCurrentMonthBudgetAlerts()
    }

    suspend fun updateTransaction(transaction: TransactionEntity) {
        val currentUserId = getEffectiveUserId()
        val canonicalCatId = resolveCanonicalCategoryId(transaction.categoryId)
        val normalizedType = if (transaction.type.trim().equals("income", ignoreCase = true)) "income" else "expense"
        val normalizedDate = transaction.date.trim().take(10).ifBlank { todayIsoDate() }
        val cleanTx = transaction.copy(
            userId = if (
                transaction.userId.isBlank() ||
                transaction.userId == "default-user" ||
                transaction.userId == "user@spendwise.app"
            ) currentUserId else transaction.userId,
            type = normalizedType,
            date = normalizedDate,
            tripId = if (normalizedType == "income") null else transaction.tripId,
            categoryId = canonicalCatId,
            createdAt = transaction.createdAt.ifBlank { nowIsoUtc() }
        )
        val updated = cleanTx.copy(syncStatus = SyncStatus.PENDING_UPDATE)
        transactionDao.insertOrUpdate(updated)

        // Keep any linked loan payment in sync when an EMI transaction is edited
        val linkedPayment = loanPaymentDao.getPaymentByLinkedTransactionId(updated.id)
        if (linkedPayment != null) {
            val updatedPaise = Math.round(updated.amount * 100.0).coerceAtLeast(1L)
            val syncedPayment = linkedPayment.copy(
                amountPaise = updatedPaise,
                date = updated.date,
                syncStatus = SyncStatus.PENDING_UPDATE
            )
            loanPaymentDao.insertOrUpdate(syncedPayment)
            if (supabaseProvider.isConfigured && syncedPayment.userId != "demo-user") {
                withContext(Dispatchers.IO) {
                    runCatching {
                        supabaseProvider.getClient().from("loan_payments").upsert(syncedPayment)
                        loanPaymentDao.insertOrUpdate(syncedPayment.copy(syncStatus = SyncStatus.SYNCED))
                    }
                }
            }
        }

        if (supabaseProvider.isConfigured && updated.userId != "demo-user") {
            withContext(Dispatchers.IO) {
                try {
                    ensureParentsExistInCloud(updated.categoryId, updated.tripId, currentUserId)
                    supabaseProvider.getClient().from("transactions").upsert(updated)
                    transactionDao.insertOrUpdate(updated.copy(syncStatus = SyncStatus.SYNCED))
                } catch (e: Exception) {
                    Log.w("FinanceRepository", "Error updating transaction in Supabase: ${e.message}")
                }
            }
        }
        evaluateAndLogCurrentMonthBudgetAlerts()
    }

    suspend fun deleteTransaction(id: String) {
        val linkedLoanPayment = loanPaymentDao.getPaymentByLinkedTransactionId(id)
        if (linkedLoanPayment != null) {
            deleteLoanPayment(linkedLoanPayment.id, linkedLoanPayment.loanId)
        }

        transactionDao.markForDeletion(id)
        if (supabaseProvider.isConfigured) {
            withContext(Dispatchers.IO) {
                try {
                    supabaseProvider.getClient().from("transactions").delete {
                        filter { eq("id", id) }
                    }
                    transactionDao.deletePermanently(id)
                } catch (e: Exception) {
                    Log.w("FinanceRepository", "Error deleting transaction from Supabase: ${e::class.java.simpleName}")
                }
            }
        }
    }

    suspend fun insertCategory(category: CategoryEntity) {
        val currentUserId = getEffectiveUserId()
        val cleanCat = category.copy(
            userId = if (category.isDefault) null else (category.userId?.takeIf { it.isNotBlank() } ?: currentUserId),
            createdAt = category.createdAt.ifBlank { nowIsoUtc() }
        )
        categoryDao.insertOrUpdate(cleanCat)
        if (supabaseProvider.isConfigured && cleanCat.userId != null && cleanCat.userId != "demo-user") {
            withContext(Dispatchers.IO) {
                try {
                    supabaseProvider.getClient().from("categories").upsert(cleanCat)
                    categoryDao.insertOrUpdate(cleanCat.copy(syncStatus = SyncStatus.SYNCED))
                } catch (e: Exception) {
                    Log.w("FinanceRepository", "Error uploading category to Supabase: ${e.message}")
                }
            }
        }
    }

    suspend fun deleteCategory(id: String) {
        categoryDao.markForDeletion(id)
        if (supabaseProvider.isConfigured) {
            withContext(Dispatchers.IO) {
                try {
                    supabaseProvider.getClient().from("categories").delete {
                        filter { eq("id", id) }
                    }
                    categoryDao.deletePermanently(id)
                } catch (e: Exception) {
                    Log.w("FinanceRepository", "Error deleting category from Supabase: ${e.message}")
                }
            }
        }
    }

    suspend fun setBudget(
        categoryId: String,
        month: Int,
        year: Int,
        amount: Double,
        existingId: String? = null,
        repeatMonthly: Boolean = true,
        scope: BudgetEditScope = BudgetEditScope.THIS_MONTH_ONLY
    ) {
        if (month !in 1..12 || year !in 2000..2100 || !amount.isFinite() || amount < 0.0) return
        val currentUserId = getEffectiveUserId()
        val canonicalCatId = resolveCanonicalCategoryId(categoryId) ?: categoryId
        val allExisting = budgetDao.getAllBudgetsOnce()
        val toSave = FinanceCalculator.applyBudgetEditScope(
            allBudgets = allExisting,
            categoryId = canonicalCatId,
            targetYear = year,
            targetMonth = month,
            newAmount = amount,
            repeatMonthly = repeatMonthly,
            scope = scope,
            userId = currentUserId,
            existingId = existingId,
            createdAt = nowIsoUtc()
        ).map { row ->
            row.copy(
                userId = if (row.userId.isBlank() || row.userId == "default-user" || row.userId == "user@spendwise.app") {
                    currentUserId
                } else row.userId,
                monthStart = FinanceCalculator.resolveMonthStart(row)
            )
        }
        if (toSave.isEmpty()) return
        budgetDao.insertAll(toSave)

        if (supabaseProvider.isConfigured && currentUserId != "demo-user") {
            withContext(Dispatchers.IO) {
                try {
                    ensureParentsExistInCloud(canonicalCatId, null, currentUserId)
                    for (b in toSave) {
                        supabaseProvider.getClient().from("budgets").upsert(b)
                        budgetDao.insertOrUpdate(b.copy(syncStatus = SyncStatus.SYNCED))
                    }
                } catch (e: Exception) {
                    Log.w("FinanceRepository", "Error uploading budget to Supabase: ${e.message}")
                }
            }
        }
        evaluateAndLogCurrentMonthBudgetAlerts()
    }

    /**
     * Non-destructive one-time backfill assigning any legacy budgets to current IST month
     * + next 11 months (12 months total) with repeatMonthly preserved.
     */
    suspend fun ensureLegacyBudgetsMigrated12Months() {
        val currentUserId = getEffectiveUserId()
        val migrationKey = "budgets_monthly_12m_migrated_$currentUserId"
        if (prefs.getBoolean(migrationKey, false)) return

        val existing = budgetDao.getAllBudgetsOnce().map {
            it.copy(monthStart = FinanceCalculator.resolveMonthStart(it))
        }
        if (existing.isEmpty()) return

        // First backfill empty monthStart on existing rows cleanly without changing IDs
        val missingStartRows = budgetDao.getAllBudgetsOnce().filter { it.monthStart.isBlank() }.map {
            it.copy(
                monthStart = FinanceCalculator.resolveMonthStart(it),
                syncStatus = if (it.syncStatus == SyncStatus.SYNCED) SyncStatus.PENDING_UPDATE else it.syncStatus
            )
        }
        if (missingStartRows.isNotEmpty()) {
            budgetDao.insertAll(missingStartRows)
        }

        val currentIst = FinanceCalculator.currentIstYearMonth()
        val additions = FinanceCalculator.planLegacyBudgets12Months(
            existingBudgets = existing,
            currentIstYm = currentIst,
            userId = currentUserId,
            createdAt = nowIsoUtc()
        )
        if (additions.isNotEmpty()) {
            budgetDao.insertAll(additions)
            if (supabaseProvider.isConfigured && currentUserId != "demo-user") {
                withContext(Dispatchers.IO) {
                    runCatching {
                        for (b in additions) {
                            supabaseProvider.getClient().from("budgets").upsert(b)
                            budgetDao.updateSyncStatus(b.id, SyncStatus.SYNCED)
                        }
                    }
                }
            }
        }
        prefs.putBoolean(migrationKey, true)

        // Backfill missing MonthlyBudgetPlan rows per existing month without blocking future runs
        val allBudgetsPostMig = budgetDao.getAllBudgetsOnce()
        val existingPlans = monthlyBudgetPlanDao.getAllPlansOnce()
        val planAdditions = FinanceCalculator.planLegacyMonthlyBudgetPlans(
            existingBudgets = allBudgetsPostMig,
            existingPlans = existingPlans,
            userId = currentUserId,
            createdAt = nowIsoUtc()
        )
        if (planAdditions.isNotEmpty()) {
            monthlyBudgetPlanDao.insertAll(planAdditions)
            if (supabaseProvider.isConfigured && currentUserId != "demo-user") {
                withContext(Dispatchers.IO) {
                    runCatching {
                        for (plan in planAdditions) {
                            val dto = MonthlyBudgetPlanRemoteDto(
                                id = plan.id,
                                userId = plan.userId,
                                month = plan.month,
                                totalAmount = FinanceCalculator.fromPaise(plan.totalAmountPaise),
                                createdAt = plan.createdAt
                            )
                            supabaseProvider.getClient().from("monthly_budget_plans").upsert(dto)
                            monthlyBudgetPlanDao.updateSyncStatus(plan.id, SyncStatus.SYNCED)
                        }
                    }
                }
            }
        }
    }

    /**
     * Copies recurring category limits (repeatMonthly = true, 0 spent) into targetYear/targetMonth
     * when that month has no budgets configured yet, and carries over the prior month's plan total if any.
     */
    suspend fun ensureMonthBudgetsInitialized(targetYear: Int, targetMonth: Int) {
        if (targetMonth !in 1..12 || targetYear !in 2000..2100) return
        val currentUserId = getEffectiveUserId()
        val allBudgets = budgetDao.getAllBudgetsOnce()
        val copies = FinanceCalculator.planRecurringMonthBudgets(
            allBudgets = allBudgets,
            targetYear = targetYear,
            targetMonth = targetMonth,
            userId = currentUserId,
            createdAt = nowIsoUtc()
        )
        if (copies.isEmpty()) return

        budgetDao.insertAll(copies)
        val targetStart = FinanceCalculator.formatMonthStart(targetYear, targetMonth)
        val existingPlan = monthlyBudgetPlanDao.getPlanForMonthOnce(targetStart)
        if (existingPlan == null) {
            val allPlans = monthlyBudgetPlanDao.getAllPlansOnce()
            val priorPlan = allPlans.filter { it.month < targetStart }.maxByOrNull { it.month }
            val copiedSumPaise = copies.sumOf { FinanceCalculator.toPaise(it.amount) }
            val targetPlanPaise = maxOf(priorPlan?.totalAmountPaise ?: 0L, copiedSumPaise)
                .coerceAtMost(FinanceCalculator.MAX_MONTHLY_BUDGET_PAISE)
            if (targetPlanPaise > 0L) {
                val newPlan = MonthlyBudgetPlanEntity(
                    userId = currentUserId,
                    month = targetStart,
                    totalAmountPaise = targetPlanPaise,
                    createdAt = nowIsoUtc(),
                    syncStatus = SyncStatus.PENDING_INSERT
                )
                monthlyBudgetPlanDao.insertOrUpdate(newPlan)
                if (supabaseProvider.isConfigured && currentUserId != "demo-user") {
                    withContext(Dispatchers.IO) {
                        runCatching {
                            val dto = MonthlyBudgetPlanRemoteDto(
                                id = newPlan.id,
                                userId = newPlan.userId,
                                month = newPlan.month,
                                totalAmount = FinanceCalculator.fromPaise(newPlan.totalAmountPaise),
                                createdAt = newPlan.createdAt
                            )
                            supabaseProvider.getClient().from("monthly_budget_plans").upsert(dto)
                            monthlyBudgetPlanDao.updateSyncStatus(newPlan.id, SyncStatus.SYNCED)
                        }
                    }
                }
            }
        }

        if (supabaseProvider.isConfigured && currentUserId != "demo-user") {
            withContext(Dispatchers.IO) {
                runCatching {
                    for (b in copies) {
                        ensureParentsExistInCloud(b.categoryId, null, currentUserId)
                        supabaseProvider.getClient().from("budgets").upsert(b)
                        budgetDao.updateSyncStatus(b.id, SyncStatus.SYNCED)
                    }
                }
            }
        }
    }

    /**
     * Atomically saves a monthly total budget plan + category allocations for (targetYear, targetMonth).
     * Never persists an over-assigned plan; deletes rows whose limit is set to 0/empty.
     */
    suspend fun saveMonthlyBudgetPlanAndAllocations(
        targetYear: Int,
        targetMonth: Int,
        totalPaise: Long,
        rows: List<com.spendwise.app.util.BudgetPlannerRowDraft>,
        scope: BudgetEditScope = BudgetEditScope.THIS_MONTH_ONLY
    ) {
        if (targetMonth !in 1..12 || targetYear !in 2000..2100) return
        val summary = FinanceCalculator.computeBudgetPlannerSummary(totalPaise, rows)
        if (!summary.canSave) return

        val currentUserId = getEffectiveUserId()
        val nowIso = nowIsoUtc()
        val targetStart = FinanceCalculator.formatMonthStart(targetYear, targetMonth)

        // 1. Upsert MonthlyBudgetPlanEntity for targetStart (+ already-created future months if requested)
        val existingPlans = monthlyBudgetPlanDao.getAllPlansOnce()
        val currentPlan = existingPlans.firstOrNull { it.month == targetStart }
        val updatedPlan = MonthlyBudgetPlanEntity(
            id = currentPlan?.id ?: java.util.UUID.randomUUID().toString(),
            userId = currentPlan?.userId?.takeIf { it.isNotBlank() } ?: currentUserId,
            month = targetStart,
            totalAmountPaise = totalPaise.coerceIn(1L, FinanceCalculator.MAX_MONTHLY_BUDGET_PAISE),
            createdAt = currentPlan?.createdAt?.takeIf { it.isNotBlank() } ?: nowIso,
            syncStatus = if (currentPlan != null) SyncStatus.PENDING_UPDATE else SyncStatus.PENDING_INSERT
        )
        val plansToSave = mutableListOf(updatedPlan)
        if (scope == BudgetEditScope.THIS_AND_FUTURE_MONTHS) {
            existingPlans.filter { it.month > targetStart }.forEach { futurePlan ->
                plansToSave.add(
                    futurePlan.copy(
                        totalAmountPaise = totalPaise.coerceIn(1L, FinanceCalculator.MAX_MONTHLY_BUDGET_PAISE),
                        syncStatus = SyncStatus.PENDING_UPDATE
                    )
                )
            }
        }
        monthlyBudgetPlanDao.insertAll(plansToSave)

        // 2. Apply category allocations: >0 upserted, <=0 deleted from selected month (and repeating future if scope)
        val allExistingBudgets = budgetDao.getAllBudgetsOnce()
        val existingForMonth = allExistingBudgets
            .filter { FinanceCalculator.resolveMonthStart(it) == targetStart }
            .associateBy { resolveCanonicalCategoryId(it.categoryId) ?: it.categoryId }

        val toUpsert = mutableListOf<BudgetEntity>()
        val toDeleteIds = mutableListOf<String>()

        for (draft in rows) {
            val canonicalCatId = resolveCanonicalCategoryId(draft.categoryId) ?: draft.categoryId
            val existingRow = existingForMonth[canonicalCatId]
            if (draft.amountPaise > 0L) {
                val amountDouble = FinanceCalculator.fromPaise(draft.amountPaise)
                val scopedRows = FinanceCalculator.applyBudgetEditScope(
                    allBudgets = allExistingBudgets,
                    categoryId = canonicalCatId,
                    targetYear = targetYear,
                    targetMonth = targetMonth,
                    newAmount = amountDouble,
                    repeatMonthly = draft.repeatMonthly,
                    scope = scope,
                    userId = currentUserId,
                    existingId = existingRow?.id,
                    createdAt = nowIso
                )
                toUpsert.addAll(scopedRows.map { r -> r.copy(monthStart = FinanceCalculator.resolveMonthStart(r)) })
            } else {
                if (existingRow != null) {
                    toDeleteIds.add(existingRow.id)
                }
                if (scope == BudgetEditScope.THIS_AND_FUTURE_MONTHS) {
                    allExistingBudgets
                        .filter {
                            (resolveCanonicalCategoryId(it.categoryId) ?: it.categoryId) == canonicalCatId &&
                                FinanceCalculator.resolveMonthStart(it) > targetStart &&
                                it.repeatMonthly
                        }
                        .forEach { toDeleteIds.add(it.id) }
                }
            }
        }

        if (toUpsert.isNotEmpty()) {
            budgetDao.insertAll(toUpsert)
        }
        for (delId in toDeleteIds) {
            budgetDao.markForDeletion(delId)
        }

        evaluateAndLogCurrentMonthBudgetAlerts()

        if (supabaseProvider.isConfigured && currentUserId != "demo-user") {
            CoroutineScope(Dispatchers.IO).launch {
                for (plan in plansToSave) {
                    runCatching {
                        val dto = MonthlyBudgetPlanRemoteDto(
                            id = plan.id,
                            userId = plan.userId,
                            month = plan.month,
                            totalAmount = FinanceCalculator.fromPaise(plan.totalAmountPaise),
                            createdAt = plan.createdAt
                        )
                        supabaseProvider.getClient().from("monthly_budget_plans").upsert(dto)
                        monthlyBudgetPlanDao.updateSyncStatus(plan.id, SyncStatus.SYNCED)
                    }
                }
                for (b in toUpsert) {
                    runCatching {
                        ensureParentsExistInCloud(b.categoryId, null, currentUserId)
                        supabaseProvider.getClient().from("budgets").upsert(b)
                        budgetDao.updateSyncStatus(b.id, SyncStatus.SYNCED)
                    }
                }
                for (delId in toDeleteIds) {
                    runCatching {
                        supabaseProvider.getClient().from("budgets").delete { filter { eq("id", delId) } }
                        budgetDao.deletePermanently(delId)
                    }
                }
            }
        }
    }

    suspend fun evaluateAndLogCurrentMonthBudgetAlerts() {
        val currentIst = FinanceCalculator.currentIstYearMonth()
        val year = currentIst.year
        val month = currentIst.monthValue
        val monthStart = FinanceCalculator.formatMonthStart(year, month)
        val currentUserId = getEffectiveUserId()

        val monthBudgets = budgetDao.getBudgetsForMonthOnce(month, year, monthStart)
        if (monthBudgets.isEmpty()) return

        val cats = deduplicateCategories(categoryDao.getAllCategories().first())
        val txs = transactionDao.getAllTransactions().first()
        val existingLogs = budgetAlertLogDao.getAlertLogsForMonthOnce(monthStart)
        val newAlerts = FinanceCalculator.evaluateNewBudgetAlerts(
            budgets = monthBudgets,
            transactions = txs,
            existingLogs = existingLogs,
            targetYear = year,
            targetMonth = month
        )
        if (newAlerts.isEmpty()) return

        val nowIso = nowIsoUtc()
        val newLogs = mutableListOf<BudgetAlertLogEntity>()
        val existingKeys = existingLogs.map { "${it.categoryId}|${it.threshold}" }.toSet()
        for (alert in newAlerts) {
            if (alert.threshold == 100 && !existingKeys.contains("${alert.categoryId}|80")) {
                newLogs.add(
                    BudgetAlertLogEntity(
                        userId = currentUserId,
                        categoryId = alert.categoryId,
                        monthStart = monthStart,
                        threshold = 80,
                        triggeredAt = nowIso,
                        syncStatus = SyncStatus.PENDING_INSERT
                    )
                )
            }
            newLogs.add(
                BudgetAlertLogEntity(
                    userId = currentUserId,
                    categoryId = alert.categoryId,
                    monthStart = monthStart,
                    threshold = alert.threshold,
                    triggeredAt = nowIso,
                    syncStatus = SyncStatus.PENDING_INSERT
                )
            )
        }
        budgetAlertLogDao.insertAll(newLogs)

        if (supabaseProvider.isConfigured && currentUserId != "demo-user") {
            withContext(Dispatchers.IO) {
                runCatching {
                    for (log in newLogs) {
                        supabaseProvider.getClient().from("budget_alert_logs").upsert(log)
                        budgetAlertLogDao.updateSyncStatus(log.id, SyncStatus.SYNCED)
                    }
                }
            }
        }

        val catNames = cats.associate { it.id to it.name }
        BudgetAlertManager.dispatchAlerts(context, newAlerts, catNames, selectedCurrencySymbol)
    }

    suspend fun deleteBudget(id: String) {
        budgetDao.markForDeletion(id)
        if (supabaseProvider.isConfigured) {
            withContext(Dispatchers.IO) {
                try {
                    supabaseProvider.getClient().from("budgets").delete {
                        filter { eq("id", id) }
                    }
                    budgetDao.deletePermanently(id)
                } catch (e: Exception) {
                    Log.w("FinanceRepository", "Error deleting budget from Supabase: ${e.message}")
                }
            }
        }
    }

    suspend fun insertTrip(trip: TripEntity) {
        val currentUserId = getEffectiveUserId()
        val cleanTrip = trip.copy(
            userId = if (trip.userId.isBlank() || trip.userId == "default-user" || trip.userId == "user@spendwise.app") currentUserId else trip.userId,
            createdAt = trip.createdAt.ifBlank { nowIsoUtc() }
        )
        tripDao.insertOrUpdate(cleanTrip)
        if (supabaseProvider.isConfigured && cleanTrip.userId != "demo-user") {
            withContext(Dispatchers.IO) {
                try {
                    supabaseProvider.getClient().from("trips").upsert(cleanTrip)
                    tripDao.insertOrUpdate(cleanTrip.copy(syncStatus = SyncStatus.SYNCED))
                } catch (e: Exception) {
                    Log.w("FinanceRepository", "Error uploading trip to Supabase: ${e.message}")
                }
            }
        }
    }

    suspend fun deleteTrip(id: String) {
        tripDao.markForDeletion(id)
        if (supabaseProvider.isConfigured) {
            withContext(Dispatchers.IO) {
                try {
                    supabaseProvider.getClient().from("trips").delete {
                        filter { eq("id", id) }
                    }
                    tripDao.deletePermanently(id)
                } catch (e: Exception) {
                    Log.w("FinanceRepository", "Error deleting trip from Supabase: ${e.message}")
                }
            }
        }
    }

    // =========================================================================
    // Loans & EMI Operations (Additive)
    // =========================================================================

    fun parseRateChanges(jsonStr: String?): List<RateChange> {
        if (jsonStr.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = Json.parseToJsonElement(jsonStr).jsonArray
            arr.mapNotNull { el ->
                val obj = el.jsonObject
                val dt = obj["effectiveDate"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val bps = obj["rateBps"]?.jsonPrimitive?.content?.toIntOrNull() ?: return@mapNotNull null
                RateChange(dt, bps)
            }
        }.getOrDefault(emptyList())
    }

    suspend fun upsertLoan(loan: LoanEntity) {
        val currentUserId = getEffectiveUserId()
        val existing = loanDao.getLoanById(loan.id)
        val cleanLoan = loan.copy(
            userId = if (loan.userId.isBlank() || loan.userId == "default-user" || loan.userId == "user@spendwise.app") currentUserId else loan.userId,
            createdAt = loan.createdAt.ifBlank { nowIsoUtc() },
            syncStatus = if (existing != null) SyncStatus.PENDING_UPDATE else SyncStatus.PENDING_INSERT
        )
        loanDao.insertOrUpdate(cleanLoan)
        if (supabaseProvider.isConfigured && cleanLoan.userId != "demo-user") {
            withContext(Dispatchers.IO) {
                try {
                    supabaseProvider.getClient().from("loans").upsert(cleanLoan)
                    loanDao.insertOrUpdate(cleanLoan.copy(syncStatus = SyncStatus.SYNCED))
                } catch (e: Exception) {
                    Log.w("FinanceRepository", "Error uploading loan to Supabase: ${e::class.java.simpleName}")
                }
            }
        }
    }

    suspend fun deleteLoan(id: String) {
        loanDao.markForDeletion(id)
        loanPaymentDao.deleteByLoanId(id)
        if (supabaseProvider.isConfigured) {
            withContext(Dispatchers.IO) {
                try {
                    supabaseProvider.getClient().from("loans").delete {
                        filter { eq("id", id) }
                    }
                    loanDao.deletePermanently(id)
                } catch (e: Exception) {
                    Log.w("FinanceRepository", "Error deleting loan from Supabase: ${e::class.java.simpleName}")
                }
            }
        }
    }

    /**
     * Marks an EMI as paid by creating a normal expense transaction via quickAddExpenseAndReturnId
     * under the "Loans & EMI" default category and linking it via loan_payments.
     */
    suspend fun markEmiPaid(
        loan: LoanEntity,
        amountPaise: Long,
        date: String = todayIsoDate(),
        paymentMethod: String = loan.paymentMethod
    ): LoanPaymentEntity {
        val currentUserId = getEffectiveUserId()
        ensureDefaultCategoriesSeeded()
        val rupees = amountPaise.toDouble() / 100.0
        val txId = quickAddExpenseAndReturnId(
            amount = rupees,
            categoryId = "cat-loans-emi",
            tripId = null,
            paymentMethod = paymentMethod,
            note = "${loan.name} EMI (${loan.lender})",
            date = date,
            type = "expense"
        )
        val payment = LoanPaymentEntity(
            userId = currentUserId,
            loanId = loan.id,
            date = date,
            amountPaise = amountPaise,
            kind = "EMI",
            linkedTransactionId = txId,
            createdAt = nowIsoUtc(),
            syncStatus = SyncStatus.PENDING_INSERT
        )
        insertLoanPaymentAndRefreshStatus(loan, payment)
        return payment
    }

    suspend fun addPartPayment(
        loan: LoanEntity,
        amountPaise: Long,
        date: String = todayIsoDate(),
        mode: PartPaymentMode
    ): LoanPaymentEntity {
        val currentUserId = getEffectiveUserId()
        ensureDefaultCategoriesSeeded()
        val rupees = amountPaise.toDouble() / 100.0
        val txId = quickAddExpenseAndReturnId(
            amount = rupees,
            categoryId = "cat-loans-emi",
            tripId = null,
            paymentMethod = loan.paymentMethod,
            note = "${loan.name} Part-payment (${mode.label})",
            date = date,
            type = "expense"
        )
        val payment = LoanPaymentEntity(
            userId = currentUserId,
            loanId = loan.id,
            date = date,
            amountPaise = amountPaise,
            kind = "Part-payment",
            partPaymentMode = mode.wireValue,
            linkedTransactionId = txId,
            createdAt = nowIsoUtc(),
            syncStatus = SyncStatus.PENDING_INSERT
        )
        insertLoanPaymentAndRefreshStatus(loan, payment)
        return payment
    }

    suspend fun forecloseLoan(
        loan: LoanEntity,
        settlementAmountPaise: Long,
        date: String = todayIsoDate()
    ): LoanPaymentEntity {
        val currentUserId = getEffectiveUserId()
        ensureDefaultCategoriesSeeded()
        val txId = if (settlementAmountPaise > 0L) {
            quickAddExpenseAndReturnId(
                amount = settlementAmountPaise.toDouble() / 100.0,
                categoryId = "cat-loans-emi",
                tripId = null,
                paymentMethod = loan.paymentMethod,
                note = "${loan.name} Foreclosure (${loan.lender})",
                date = date,
                type = "expense"
            )
        } else null

        val payment = LoanPaymentEntity(
            userId = currentUserId,
            loanId = loan.id,
            date = date,
            amountPaise = settlementAmountPaise.coerceAtLeast(1L),
            kind = "Foreclosure",
            linkedTransactionId = txId,
            createdAt = nowIsoUtc(),
            syncStatus = SyncStatus.PENDING_INSERT
        )
        loanPaymentDao.insertOrUpdate(payment)
        if (supabaseProvider.isConfigured && payment.userId != "demo-user") {
            withContext(Dispatchers.IO) {
                runCatching {
                    supabaseProvider.getClient().from("loan_payments").upsert(payment)
                    loanPaymentDao.insertOrUpdate(payment.copy(syncStatus = SyncStatus.SYNCED))
                }
            }
        }
        upsertLoan(loan.copy(status = "Closed"))
        return payment
    }

    suspend fun recordSimpleLoanPayment(
        loan: LoanEntity,
        amountPaise: Long,
        date: String = todayIsoDate(),
        recordExpense: Boolean = true
    ): LoanPaymentEntity {
        val currentUserId = getEffectiveUserId()
        val txId = if (recordExpense && amountPaise > 0L) {
            ensureDefaultCategoriesSeeded()
            val noteText = if (loan.lender.isBlank()) {
                "${loan.name} Loan payment"
            } else {
                "${loan.name} Loan payment (${loan.lender})"
            }
            quickAddExpenseAndReturnId(
                amount = amountPaise.toDouble() / 100.0,
                categoryId = "cat-loans-emi",
                tripId = null,
                paymentMethod = loan.paymentMethod.ifBlank { "bank_transfer" },
                note = noteText,
                date = date,
                type = "expense"
            )
        } else null

        val payment = LoanPaymentEntity(
            userId = currentUserId,
            loanId = loan.id,
            date = date,
            amountPaise = amountPaise.coerceAtLeast(1L),
            kind = "Part-payment",
            partPaymentMode = null,
            linkedTransactionId = txId,
            createdAt = nowIsoUtc(),
            syncStatus = SyncStatus.PENDING_INSERT
        )
        insertLoanPaymentAndRefreshStatus(loan, payment)
        return payment
    }

    suspend fun markLoanSettled(
        loan: LoanEntity,
        remainingPaise: Long,
        date: String = todayIsoDate()
    ) {
        if (remainingPaise > 0L) {
            recordSimpleLoanPayment(
                loan = loan,
                amountPaise = remainingPaise,
                date = date,
                recordExpense = true
            )
        }
        val latest = loanDao.getLoanById(loan.id) ?: loan
        if (!latest.status.equals("Closed", ignoreCase = true)) {
            upsertLoan(latest.copy(status = "Closed"))
        }
    }

    private suspend fun insertLoanPaymentAndRefreshStatus(loan: LoanEntity, payment: LoanPaymentEntity) {
        loanPaymentDao.insertOrUpdate(payment)
        if (supabaseProvider.isConfigured && payment.userId != "demo-user") {
            withContext(Dispatchers.IO) {
                runCatching {
                    supabaseProvider.getClient().from("loan_payments").upsert(payment)
                    loanPaymentDao.insertOrUpdate(payment.copy(syncStatus = SyncStatus.SYNCED))
                }
            }
        }
        val allPays = loanPaymentDao.getPaymentsForLoanOnce(loan.id)
        val summary = LoanCalculator.calculateSimpleSummary(
            totalAmountPaise = loan.principalPaise,
            status = "Active",
            payments = allPays.map {
                LoanCalcPayment(it.id, it.date, it.amountPaise, it.kind, it.partPaymentMode, it.linkedTransactionId)
            }
        )
        if (summary.remainingPaise <= 0L && loan.status != "Closed") {
            upsertLoan(loan.copy(status = "Closed"))
        }
    }

    suspend fun deleteLoanPayment(paymentId: String, loanId: String) {
        loanPaymentDao.markForDeletion(paymentId)
        if (supabaseProvider.isConfigured) {
            withContext(Dispatchers.IO) {
                runCatching {
                    supabaseProvider.getClient().from("loan_payments").delete {
                        filter { eq("id", paymentId) }
                    }
                    loanPaymentDao.deletePermanently(paymentId)
                }
            }
        }
        val loan = loanDao.getLoanById(loanId) ?: return
        val remainingPays = loanPaymentDao.getPaymentsForLoanOnce(loanId)
        val recomputed = LoanCalculator.calculateSimpleSummary(
            totalAmountPaise = loan.principalPaise,
            status = "Active",
            payments = remainingPays.map {
                LoanCalcPayment(it.id, it.date, it.amountPaise, it.kind, it.partPaymentMode, it.linkedTransactionId)
            }
        )
        if (loan.status == "Closed" && recomputed.remainingPaise > 0L) {
            upsertLoan(loan.copy(status = "Active"))
        }
    }

    private val autoMarkMutex = Mutex()

    suspend fun autoMarkDueEmisIfEnabled() = autoMarkMutex.withLock {
        val globalEnabled = _autoMarkEmiPaid.value
        val today = java.time.LocalDate.now()
        val todayIso = today.toString()
        val loans = loanDao.getAllLoansOnce()
        for (loan in loans) {
            if (loan.status.equals("Closed", true)) continue
            if (!globalEnabled && !loan.autoMarkPaid) continue
            val pays = loanPaymentDao.getPaymentsForLoanOnce(loan.id)
            val summary = LoanCalculator.calculateSummary(
                loan = LoanCalcInput(
                    id = loan.id,
                    name = loan.name,
                    lender = loan.lender,
                    type = loan.type,
                    principalPaise = loan.principalPaise,
                    interestRateBps = loan.interestRateBps,
                    tenureMonths = loan.tenureMonths,
                    startDate = loan.startDate,
                    emiAmountPaise = loan.emiAmountPaise,
                    isCustomEmi = loan.isCustomEmi,
                    emiDueDay = loan.emiDueDay,
                    status = loan.status,
                    rateChanges = parseRateChanges(loan.rateChangesJson)
                ),
                payments = pays.map {
                    LoanCalcPayment(it.id, it.date, it.amountPaise, it.kind, it.partPaymentMode, it.linkedTransactionId)
                },
                today = today
            )
            val nextDue = summary.nextDueDate ?: continue
            val alreadyRecordedForDue = pays.any { it.kind == "EMI" && it.date == nextDue }
            if (!alreadyRecordedForDue && nextDue <= todayIso && summary.nextDueAmountPaise > 0L) {
                markEmiPaid(loan, summary.nextDueAmountPaise, nextDue, loan.paymentMethod)
            }
        }
    }

    fun generateCSVFile(context: Context, transactions: List<TransactionWithDetails>): java.io.File {
        val file = java.io.File(context.cacheDir, "spendwise_report_${System.currentTimeMillis()}.csv")
        file.bufferedWriter().use { writer ->
            writer.write("Date,Type,Category,Trip,Amount,Payment Method,Note\n")
            for (item in transactions) {
                val t = item.transaction
                val catName = com.spendwise.app.util.ReportExportManager.sanitizeCsvCell(item.category?.name ?: "").replace("\"", "\"\"")
                val tripDest = com.spendwise.app.util.ReportExportManager.sanitizeCsvCell(item.trip?.destination ?: "").replace("\"", "\"\"")
                val cleanNote = com.spendwise.app.util.ReportExportManager.sanitizeCsvCell(t.note ?: "").replace("\"", "\"\"")
                writer.write("${t.date},${t.type},\"$catName\",\"$tripDest\",${t.amount},${t.paymentMethod},\"$cleanNote\"\n")
            }
        }
        return file
    }
}
