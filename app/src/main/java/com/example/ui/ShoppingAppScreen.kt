package com.example.ui

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.AppTab
import com.example.model.ShoppingItem
import com.example.ui.components.AddOrEditProductDialog
import com.example.ui.components.BudgetSettingsDialog
import com.example.ui.components.CalculatedSummaryDialog
import com.example.ui.components.CameraCaptureSection
import com.example.ui.components.CameraXFullScreenViewfinder
import com.example.ui.components.FreeTierInfoDialog
import com.example.ui.components.GrandTotalAndBudgetCard
import com.example.ui.components.HistoryScreen
import com.example.ui.components.ResultsTableSection
import com.example.ui.components.SmartSearchScreen
import com.example.ui.components.toDomainItems
import com.example.util.PdfReceiptExporter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShoppingAppScreen(
    viewModel: ShoppingViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val capturedBitmap by viewModel.capturedBitmap.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val grandTotal by viewModel.grandTotal.collectAsStateWithLifecycle()
    val unverifiedCount by viewModel.unverifiedCount.collectAsStateWithLifecycle()
    val budgetLimit by viewModel.budgetLimit.collectAsStateWithLifecycle()
    val isOverBudget by viewModel.isOverBudget.collectAsStateWithLifecycle()
    val analysisState by viewModel.analysisState.collectAsStateWithLifecycle()
    val searchState by viewModel.searchState.collectAsStateWithLifecycle()
    val groupByCategory by viewModel.groupByCategory.collectAsStateWithLifecycle()
    val isGroupingLoading by viewModel.isGroupingLoading.collectAsStateWithLifecycle()
    val historySessions by viewModel.historySessions.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(AppTab.CALCULATOR) }
    var showFullScreenCamera by remember { mutableStateOf(false) }
    var showAddDialog by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<ShoppingItem?>(null) }
    var showBudgetDialog by remember { mutableStateOf(false) }
    var showFreeTierDialog by remember { mutableStateOf(false) }
    var activeSummary by remember { mutableStateOf<CalculationSummary?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
        }
    }

    if (currentTab != AppTab.CALCULATOR && !showFullScreenCamera) {
        BackHandler {
            currentTab = AppTab.CALCULATOR
        }
    }

    val exportCurrentAsPdf: () -> Unit = {
        exportAndSharePdf(
            context = context,
            title = "Current Shopping Bill",
            items = items,
            grandTotal = grandTotal,
            budgetLimit = budgetLimit
        )
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 680.dp

        if (showFullScreenCamera) {
            CameraXFullScreenViewfinder(
                onDismiss = { showFullScreenCamera = false },
                onPhotoCaptured = { bitmap ->
                    showFullScreenCamera = false
                    viewModel.onPhotoCaptured(bitmap)
                },
                onError = { _ -> }
            )
        } else {
            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                topBar = {
                    TopAppBar(
                        title = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = MaterialTheme.shapes.small
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ShoppingCart,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .padding(6.dp)
                                            .size(20.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "AI Smart Shopping",
                                    style = MaterialTheme.typography.titleLarge
                                )
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = { showBudgetDialog = true },
                                modifier = Modifier.testTag("topbar_budget_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AccountBalanceWallet,
                                    contentDescription = "Budget Settings",
                                    tint = if (isOverBudget) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    }
                                )
                            }
                            IconButton(
                                onClick = { showFreeTierDialog = true },
                                modifier = Modifier.testTag("topbar_info_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Info,
                                    contentDescription = "AI Security and Free Tier Limits"
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            titleContentColor = MaterialTheme.colorScheme.onSurface
                        )
                    )
                },
                bottomBar = {
                    if (!useNavRail) {
                        NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                            NavigationBarItem(
                                selected = currentTab == AppTab.CALCULATOR,
                                onClick = { currentTab = AppTab.CALCULATOR },
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            if (items.isNotEmpty()) {
                                                Badge { Text("${items.size}") }
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = if (currentTab == AppTab.CALCULATOR) {
                                                Icons.Filled.Calculate
                                            } else {
                                                Icons.Outlined.Calculate
                                            },
                                            contentDescription = "Calculator"
                                        )
                                    }
                                },
                                label = { Text("Calculator") },
                                modifier = Modifier.testTag("nav_tab_calculator")
                            )
                            NavigationBarItem(
                                selected = currentTab == AppTab.SMART_SEARCH,
                                onClick = { currentTab = AppTab.SMART_SEARCH },
                                icon = {
                                    Icon(
                                        imageVector = if (currentTab == AppTab.SMART_SEARCH) {
                                            Icons.Filled.Search
                                        } else {
                                            Icons.Outlined.Search
                                        },
                                        contentDescription = "Smart Search"
                                    )
                                },
                                label = { Text("Smart Search") },
                                modifier = Modifier.testTag("nav_tab_search")
                            )
                            NavigationBarItem(
                                selected = currentTab == AppTab.HISTORY,
                                onClick = { currentTab = AppTab.HISTORY },
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            if (historySessions.isNotEmpty()) {
                                                Badge { Text("${historySessions.size}") }
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = if (currentTab == AppTab.HISTORY) {
                                                Icons.Filled.History
                                            } else {
                                                Icons.Outlined.History
                                            },
                                            contentDescription = "History"
                                        )
                                    }
                                },
                                label = { Text("History") },
                                modifier = Modifier.testTag("nav_tab_history")
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useNavRail) {
                        NavigationRail(
                            modifier = Modifier.fillMaxHeight(),
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            NavigationRailItem(
                                selected = currentTab == AppTab.CALCULATOR,
                                onClick = { currentTab = AppTab.CALCULATOR },
                                icon = { Icon(Icons.Filled.Calculate, contentDescription = "Calculator") },
                                label = { Text("Calculator") }
                            )
                            NavigationRailItem(
                                selected = currentTab == AppTab.SMART_SEARCH,
                                onClick = { currentTab = AppTab.SMART_SEARCH },
                                icon = { Icon(Icons.Filled.Search, contentDescription = "Smart Search") },
                                label = { Text("Search") }
                            )
                            NavigationRailItem(
                                selected = currentTab == AppTab.HISTORY,
                                onClick = { currentTab = AppTab.HISTORY },
                                icon = { Icon(Icons.Filled.History, contentDescription = "History") },
                                label = { Text("History") }
                            )
                        }
                    }

                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        val contentModifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 760.dp)

                        when (currentTab) {
                            AppTab.CALCULATOR -> {
                                LazyColumn(
                                    modifier = contentModifier,
                                    contentPadding = PaddingValues(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    item {
                                        CameraCaptureSection(
                                            capturedBitmap = capturedBitmap,
                                            analysisState = analysisState,
                                            isFullScreenCameraOpen = showFullScreenCamera,
                                            onOpenFullScreenCamera = { showFullScreenCamera = true },
                                            onPhotoCaptured = viewModel::onPhotoCaptured,
                                            onAnalyzeClick = viewModel::analyzeCapturedPhoto,
                                            onRetakeClick = viewModel::retakePhoto
                                        )
                                    }

                                item {
                                    GrandTotalAndBudgetCard(
                                        grandTotal = grandTotal,
                                        itemCount = items.size,
                                        unverifiedCount = unverifiedCount,
                                        totalUnits = items.sumOf { it.quantity },
                                        budgetLimit = budgetLimit,
                                        isOverBudget = isOverBudget,
                                        onCalculateTotalClick = {
                                            activeSummary = viewModel.buildCalculationSummary()
                                        },
                                        onSaveHistoryClick = {
                                            viewModel.saveCurrentCalculationToHistory()
                                        },
                                        onExportPdfClick = exportCurrentAsPdf,
                                        onBudgetSettingsClick = { showBudgetDialog = true }
                                    )
                                }

                                item {
                                    ResultsTableSection(
                                        items = items,
                                        groupByCategory = groupByCategory,
                                        isGroupingLoading = isGroupingLoading,
                                        onAddProductClick = { showAddDialog = true },
                                        onClearAllClick = viewModel::clearAll,
                                        onToggleGroupClick = viewModel::toggleGroupingByMeaning,
                                        onEditItemClick = { editingItem = it },
                                        onConfirmPriceClick = viewModel::confirmUncertainPrice,
                                        onUpdateQuantity = viewModel::updateQuantity,
                                        onRemoveItem = viewModel::removeProduct
                                    )
                                }
                            }
                        }

                        AppTab.SMART_SEARCH -> {
                            val totalCatalogCount =
                                items.size + historySessions.sumOf { it.items.size }
                            SmartSearchScreen(
                                searchState = searchState,
                                totalCatalogCount = totalCatalogCount,
                                onRunSearch = viewModel::runSemanticSearch,
                                modifier = contentModifier
                            )
                        }

                        AppTab.HISTORY -> {
                            HistoryScreen(
                                sessions = historySessions,
                                onLoadSession = { session ->
                                    viewModel.loadSessionIntoCalculator(session)
                                    currentTab = AppTab.CALCULATOR
                                },
                                onExportSessionPdf = { session ->
                                    exportAndSharePdf(
                                        context = context,
                                        title = session.session.title,
                                        items = session.toDomainItems(),
                                        grandTotal = session.session.grandTotal,
                                        budgetLimit = session.session.budgetLimitAtSave,
                                        createdAtMillis = session.session.createdAtMillis
                                    )
                                },
                                onDeleteSession = viewModel::deleteHistorySession,
                                onClearAllHistory = viewModel::clearHistory,
                                modifier = contentModifier
                            )
                        }
                    }
                }
            }
        }
        }
    }

    if (showAddDialog) {
        AddOrEditProductDialog(
            existingItem = null,
            onDismiss = { showAddDialog = false },
            onSave = { name, mrp, qty, _ ->
                if (mrp != null) {
                    viewModel.addManualProduct(name, mrp, qty)
                }
                showAddDialog = false
            }
        )
    }

    if (editingItem != null) {
        val target = editingItem!!
        AddOrEditProductDialog(
            existingItem = target,
            onDismiss = { editingItem = null },
            onSave = { name, mrp, qty, confirm ->
                viewModel.editProduct(target.id, name, mrp, qty, confirm)
                editingItem = null
            }
        )
    }

    if (showBudgetDialog) {
        BudgetSettingsDialog(
            currentLimit = budgetLimit,
            onDismiss = { showBudgetDialog = false },
            onSaveLimit = viewModel::setBudgetLimit
        )
    }

    if (showFreeTierDialog) {
        FreeTierInfoDialog(onDismiss = { showFreeTierDialog = false })
    }

    if (activeSummary != null) {
        CalculatedSummaryDialog(
            summary = activeSummary!!,
            onDismiss = { activeSummary = null },
            onSaveHistory = { viewModel.saveCurrentCalculationToHistory() },
            onExportPdf = exportCurrentAsPdf
        )
    }
}

private fun exportAndSharePdf(
    context: Context,
    title: String,
    items: List<ShoppingItem>,
    grandTotal: Double,
    budgetLimit: Double?,
    createdAtMillis: Long = System.currentTimeMillis()
) {
    if (items.isEmpty()) {
        Toast.makeText(context, "Add items before exporting PDF.", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        val uri = PdfReceiptExporter.exportToPdfUri(
            context = context,
            title = title,
            items = items,
            grandTotal = grandTotal,
            budgetLimit = budgetLimit,
            createdAtMillis = createdAtMillis
        )
        PdfReceiptExporter.launchSharePdfIntent(context, uri, title)
    } catch (e: Exception) {
        Toast.makeText(
            context,
            "Unable to export PDF: ${e.localizedMessage ?: "Unknown error"}",
            Toast.LENGTH_LONG
        ).show()
    }
}
