@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.spendlens.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.spendlens.app.data.db.TxnEntity
import com.spendlens.app.data.repo.SpendRepository
import com.spendlens.app.domain.Category
import com.spendlens.app.ui.SpendViewModel
import com.spendlens.app.ui.components.FilterSheet
import com.spendlens.app.ui.screens.AccountsScreen
import com.spendlens.app.ui.screens.AddTxnSheet
import com.spendlens.app.ui.screens.BudgetsScreen
import com.spendlens.app.ui.screens.HomeScreen
import com.spendlens.app.ui.screens.InsightsScreen
import com.spendlens.app.ui.screens.OnboardingScreen
import com.spendlens.app.ui.screens.SettingsScreen
import com.spendlens.app.ui.screens.TransactionsScreen
import com.spendlens.app.ui.screens.TxnDetailSheet
import com.spendlens.app.ui.theme.Ink
import com.spendlens.app.ui.theme.SpendLensTheme

private enum class Tab(val label: String, val icon: ImageVector) {
    HOME("Overview", Icons.Filled.Home),
    TXNS("Activity", Icons.Filled.ReceiptLong),
    INSIGHTS("Insights", Icons.Filled.Insights),
    BUDGETS("Budgets", Icons.Filled.Savings),
    ACCOUNTS("Accounts", Icons.Filled.AccountBalanceWallet),
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            SpendLensTheme {
                Box(Modifier.fillMaxSize().background(Ink.Plane)) {
                    SpendLensRoot()
                }
            }
        }
    }
}

@Composable
private fun SpendLensRoot(vm: SpendViewModel = viewModel()) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val state by vm.state.collectAsState()
    val filter by vm.filter.collectAsState()
    val settings by vm.settings.collectAsState()
    val progress by vm.importProgress.collectAsState()
    val aiProgress by vm.aiProgress.collectAsState()
    val unclassified by vm.unclassified.collectAsState()
    val message by vm.message.collectAsState()

    // Keep the "N unknown" count on the Settings button honest after an import
    // or a manual recategorisation.
    LaunchedEffect(state.transactions.size) { vm.refreshUnclassifiedCount() }

    var tab by remember { mutableStateOf(Tab.HOME) }
    var showSettings by remember { mutableStateOf(false) }
    var showFilters by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
    var detailTxn by remember { mutableStateOf<TxnEntity?>(null) }

    var hasSmsPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var permissionDenied by remember { mutableStateOf(false) }

    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { granted ->
        hasSmsPermission = granted[Manifest.permission.READ_SMS] == true
        // Android stops showing the dialog after repeated denials; detect that so we
        // can point at app settings instead of re-prompting into a void.
        if (!hasSmsPermission) permissionDenied = true
    }

    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            vm.consumeMessage()
        }
    }

    // Onboarding owns the screen until SMS access is granted and a scan has run.
    val needsOnboarding = !hasSmsPermission || (!settings.onboarded && state.transactions.isEmpty())
    if (needsOnboarding) {
        OnboardingScreen(
            hasPermission = hasSmsPermission,
            permissionPermanentlyDenied = permissionDenied && !hasSmsPermission,
            progress = progress,
            savedApiKey = settings.jevApiKey,
            onApiKey = vm::setJevApiKey,
            onRequestPermission = {
                permissionLauncher.launch(requiredPermissions())
            },
            onOpenSettings = {
                context.startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null),
                    ),
                )
            },
            onImport = { months -> vm.runImport(months) },
        )
        return
    }

    Scaffold(
        containerColor = Ink.Plane,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        if (showSettings) "Settings" else tab.label,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = Ink.Primary,
                    )
                },
                navigationIcon = {
                    if (!showSettings) {
                        IconButton(onClick = { showFilters = true }) {
                            BadgedBox(
                                badge = {
                                    if (filter.activeCount > 0) {
                                        Badge(containerColor = Ink.Accent, contentColor = Ink.OnAccent) {
                                            Text("${filter.activeCount}")
                                        }
                                    }
                                },
                            ) {
                                Icon(Icons.Filled.FilterList, contentDescription = "Filters", tint = Ink.Primary)
                            }
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { showSettings = !showSettings }) {
                        Icon(
                            Icons.Filled.Settings,
                            contentDescription = "Settings",
                            tint = if (showSettings) Ink.Accent else Ink.Primary,
                        )
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = Ink.Plane,
                    titleContentColor = Ink.Primary,
                ),
            )
        },
        bottomBar = {
            if (!showSettings) {
                NavigationBar(containerColor = Ink.Surface, tonalElevation = 0.dp) {
                    Tab.entries.forEach { entry ->
                        NavigationBarItem(
                            selected = tab == entry,
                            onClick = { tab = entry },
                            icon = { Icon(entry.icon, contentDescription = entry.label) },
                            label = {
                                Text(entry.label, style = MaterialTheme.typography.labelSmall)
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Ink.OnAccent,
                                selectedTextColor = Ink.Accent,
                                indicatorColor = Ink.Accent,
                                unselectedIconColor = Ink.Muted,
                                unselectedTextColor = Ink.Muted,
                            ),
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            if (!showSettings) {
                FloatingActionButton(
                    onClick = { showAdd = true },
                    containerColor = Ink.Accent,
                    contentColor = Ink.OnAccent,
                    shape = RoundedCornerShape(18.dp),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Add transaction")
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when {
                showSettings -> SettingsScreen(
                    state = state,
                    settings = settings,
                    progress = progress,
                    aiProgress = aiProgress,
                    unclassified = unclassified,
                    onAiEnabled = vm::setAiEnabled,
                    onApiKey = vm::setJevApiKey,
                    onRunAi = vm::runAiCategorisation,
                    onImport = { months ->
                        if (hasSmsPermission) vm.runImport(months)
                        else permissionLauncher.launch(requiredPermissions())
                    },
                    onLiveCapture = vm::setLiveCapture,
                    onBudgetAlerts = { enabled ->
                        vm.setBudgetAlerts(enabled)
                        if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                        }
                    },
                    onWipe = vm::wipeAll,
                )

                tab == Tab.HOME -> HomeScreen(
                    state = state,
                    filter = filter,
                    onSeeAll = { tab = Tab.TXNS },
                    onTxnClick = { detailTxn = it },
                    onCategoryClick = { category ->
                        vm.updateFilter { it.copy(categories = setOf(category)) }
                        tab = Tab.TXNS
                    },
                    onImport = { vm.runImport(settings.lookbackMonths) },
                )

                tab == Tab.TXNS -> TransactionsScreen(
                    state = state,
                    query = filter.query,
                    onQueryChange = { q -> vm.updateFilter { it.copy(query = q) } },
                    onTxnClick = { detailTxn = it },
                )

                tab == Tab.INSIGHTS -> InsightsScreen(
                    state = state,
                    onCategoryClick = { category ->
                        vm.updateFilter { it.copy(categories = setOf(category)) }
                        tab = Tab.TXNS
                    },
                )

                tab == Tab.BUDGETS -> BudgetsScreen(
                    state = state,
                    onSetBudget = vm::setBudget,
                )

                tab == Tab.ACCOUNTS -> AccountsScreen(
                    state = state,
                    onRename = vm::renameAccount,
                    onToggleHidden = vm::setAccountHidden,
                )
            }
        }
    }

    if (showFilters) {
        FilterSheet(
            filter = filter,
            accounts = state.accounts,
            onDismiss = { showFilters = false },
            onApply = { updated ->
                vm.updateFilter { updated }
                showFilters = false
            },
            onReset = { vm.resetFilter() },
        )
    }

    if (showAdd) {
        AddTxnSheet(
            accounts = state.accounts,
            onDismiss = { showAdd = false },
            onSave = { amount, direction, category, merchant, accountId, at, note ->
                vm.addManual(amount, direction, category, merchant, accountId, at, note)
                showAdd = false
            },
        )
    }

    detailTxn?.let { txn ->
        TxnDetailSheet(
            txn = txn,
            accountLabel = state.accounts.firstOrNull { it.id == txn.accountId }
                ?.let { SpendRepository.accountLabel(it) } ?: "Unknown account",
            onDismiss = { detailTxn = null },
            onRecategorise = { category, applyToMerchant ->
                vm.recategorise(txn.id, category, applyToMerchant)
                detailTxn = null
            },
            onDelete = {
                vm.deleteTxn(txn.id)
                detailTxn = null
            },
        )
    }
}

private fun requiredPermissions(): Array<String> = buildList {
    add(Manifest.permission.READ_SMS)
    add(Manifest.permission.RECEIVE_SMS)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        add(Manifest.permission.POST_NOTIFICATIONS)
    }
}.toTypedArray()
