package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.ai.GeminiShoppingAiRepository
import com.example.data.ai.ShoppingAiRepository
import com.example.data.local.AppDatabase
import com.example.data.local.BudgetRepository
import com.example.data.local.BudgetStore
import com.example.data.local.ShoppingHistoryRepository
import com.example.data.local.ShoppingSessionWithItems
import com.example.model.AnalysisUiState
import com.example.model.SearchUiState
import com.example.model.SearchableProductRecord
import com.example.model.ShoppingItem
import com.example.model.formatInr
import com.example.util.BitmapUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "ShoppingViewModel"

data class CalculationSummary(
    val grandTotal: Double,
    val verifiedCount: Int,
    val unverifiedCount: Int,
    val totalUnits: Int,
    val isOverBudget: Boolean,
    val budgetLimit: Double?
)

class ShoppingViewModel(
    private val aiRepository: ShoppingAiRepository,
    private val historyRepository: ShoppingHistoryRepository,
    private val budgetRepository: BudgetStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : ViewModel() {

    private val _capturedBitmap = MutableStateFlow<Bitmap?>(null)
    val capturedBitmap: StateFlow<Bitmap?> = _capturedBitmap.asStateFlow()

    private val _items = MutableStateFlow<List<ShoppingItem>>(emptyList())
    val items: StateFlow<List<ShoppingItem>> = _items.asStateFlow()

    private val _analysisState = MutableStateFlow<AnalysisUiState>(AnalysisUiState.Idle)
    val analysisState: StateFlow<AnalysisUiState> = _analysisState.asStateFlow()

    private val _searchState = MutableStateFlow<SearchUiState>(SearchUiState.Idle)
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    private val _groupByCategory = MutableStateFlow(false)
    val groupByCategory: StateFlow<Boolean> = _groupByCategory.asStateFlow()

    private val _isGroupingLoading = MutableStateFlow(false)
    val isGroupingLoading: StateFlow<Boolean> = _isGroupingLoading.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    val budgetLimit: StateFlow<Double?> = budgetRepository.budgetLimit

    val historySessions: StateFlow<List<ShoppingSessionWithItems>> =
        historyRepository.allSessions.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList()
        )

    // Never include an unverified or missing price in the grand total without user confirmation.
    val grandTotal: StateFlow<Double> = _items
        .map { list -> list.sumOf { it.lineTotal ?: 0.0 } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = 0.0
        )

    val unverifiedCount: StateFlow<Int> = _items
        .map { list -> list.count { !it.isPriceVerified || it.mrp == null } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = 0
        )

    val isOverBudget: StateFlow<Boolean> = combine(grandTotal, budgetLimit) { total, limit ->
        limit != null && limit > 0.0 && total > limit
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = false
    )

    fun onPhotoCaptured(bitmap: Bitmap) {
        _capturedBitmap.value = BitmapUtils.scaleDownIfNeeded(bitmap, 2048)
        _analysisState.value = AnalysisUiState.Idle
    }

    fun retakePhoto() {
        _capturedBitmap.value = null
        _analysisState.value = AnalysisUiState.Idle
    }

    fun analyzeCapturedPhoto() {
        val photo = _capturedBitmap.value
        if (photo == null) {
            _snackbarMessage.value = "Capture or pick a grocery photo first."
            return
        }

        viewModelScope.launch {
            _analysisState.value = AnalysisUiState.Analyzing
            try {
                val (modelUsed, detected) = withContext(ioDispatcher) {
                    aiRepository.analyzeGroceryPhoto(photo)
                }

                // Deduplicate identical consecutive/overlapping detections by normalized name + price
                val seenKeys = mutableSetOf<String>()
                val newItems = buildList {
                    for (entry in detected) {
                        val normalizedName = entry.name.lowercase(Locale.ROOT)
                            .replace(Regex("[^a-z0-9]+"), " ")
                            .trim()
                        val dedupeKey = "$normalizedName|${entry.mrp ?: "none"}"
                        if (!seenKeys.add(dedupeKey)) {
                            continue
                        }
                        val thumb = withContext(Dispatchers.Default) {
                            BitmapUtils.cropProductThumbnail(
                                source = photo,
                                boxYMin = entry.boxYMin,
                                boxXMin = entry.boxXMin,
                                boxYMax = entry.boxYMax,
                                boxXMax = entry.boxXMax
                            )
                        }
                        add(
                            ShoppingItem(
                                name = entry.name,
                                mrp = entry.mrp,
                                quantity = 1,
                                mrpVisible = entry.mrpVisible,
                                nameUncertain = entry.nameUncertain,
                                mrpUncertain = entry.mrpUncertain,
                                isPriceVerified = entry.mrpVisible && !entry.mrpUncertain && entry.mrp != null,
                                confidenceNote = entry.confidenceNote,
                                categoryGroup = entry.categoryGroup,
                                thumbnail = thumb,
                                isManuallyAdded = false
                            )
                        )
                    }
                }

                val manualItems = _items.value.filter { it.isManuallyAdded }
                _items.value = newItems + manualItems
                _analysisState.value = AnalysisUiState.Success(
                    detectedCount = newItems.size,
                    modelUsed = modelUsed
                )

                if (newItems.isEmpty()) {
                    _snackbarMessage.value = "No grocery packages were clearly detected. Try retaking in brighter light or add items manually."
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Image analysis timed out", e)
                _analysisState.value = AnalysisUiState.Error(
                    message = "Analysis timed out. Please check your connection and tap Analyze Image to retry.",
                    isNetworkError = true
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to analyze grocery image", e)
                val isNet = GeminiShoppingAiRepository.isNetworkError(e)
                val friendly = if (isNet) {
                    "No internet connection or network error. Check Wi-Fi / mobile data and tap Analyze Image to retry."
                } else {
                    e.localizedMessage ?: "Unable to analyze image. Please try again."
                }
                _analysisState.value = AnalysisUiState.Error(message = friendly, isNetworkError = isNet)
            }
        }
    }

    fun addManualProduct(
        name: String,
        mrp: Double,
        quantity: Int,
        categoryGroup: String = "General Groceries"
    ) {
        val cleanName = name.trim()
        if (cleanName.isEmpty() || mrp <= 0.0 || quantity <= 0) return

        val newItem = ShoppingItem(
            name = cleanName,
            mrp = mrp,
            quantity = quantity,
            mrpVisible = true,
            nameUncertain = false,
            mrpUncertain = false,
            isPriceVerified = true,
            confidenceNote = "Manually added",
            categoryGroup = categoryGroup,
            thumbnail = null,
            isManuallyAdded = true
        )
        _items.value = _items.value + newItem
        _snackbarMessage.value = "Added $cleanName (${formatInr(mrp)})"
    }

    fun editProduct(
        itemId: String,
        name: String,
        mrp: Double?,
        quantity: Int,
        confirmPrice: Boolean
    ) {
        val cleanName = name.trim()
        if (cleanName.isEmpty() || quantity <= 0) return

        _items.value = _items.value.map { current ->
            if (current.id == itemId) {
                val hasValidMrp = mrp != null && mrp > 0.0
                current.copy(
                    name = cleanName,
                    mrp = if (hasValidMrp) mrp else null,
                    quantity = quantity,
                    mrpVisible = hasValidMrp,
                    nameUncertain = false,
                    mrpUncertain = hasValidMrp && !confirmPrice,
                    isPriceVerified = hasValidMrp && confirmPrice,
                    confidenceNote = if (hasValidMrp && confirmPrice) "Confirmed by user" else current.confidenceNote
                )
            } else {
                current
            }
        }
    }

    fun confirmUncertainPrice(itemId: String) {
        _items.value = _items.value.map { current ->
            if (current.id == itemId && current.mrp != null && current.mrp > 0.0) {
                current.copy(
                    mrpUncertain = false,
                    nameUncertain = false,
                    isPriceVerified = true,
                    confidenceNote = "Price confirmed by user"
                )
            } else {
                current
            }
        }
    }

    fun updateQuantity(itemId: String, delta: Int) {
        _items.value = _items.value.map { current ->
            if (current.id == itemId) {
                val nextQty = (current.quantity + delta).coerceIn(1, 99)
                current.copy(quantity = nextQty)
            } else {
                current
            }
        }
    }

    fun removeProduct(itemId: String) {
        _items.value = _items.value.filterNot { it.id == itemId }
    }

    fun clearAll() {
        _items.value = emptyList()
        _capturedBitmap.value = null
        _analysisState.value = AnalysisUiState.Idle
        _groupByCategory.value = false
        _snackbarMessage.value = "Cleared all items and photo."
    }

    fun buildCalculationSummary(): CalculationSummary {
        val list = _items.value
        val verifiedCount = list.count { it.isPriceVerified && it.mrp != null }
        val total = list.sumOf { it.lineTotal ?: 0.0 }
        val limit = budgetLimit.value
        return CalculationSummary(
            grandTotal = total,
            verifiedCount = verifiedCount,
            unverifiedCount = list.size - verifiedCount,
            totalUnits = list.sumOf { it.quantity },
            isOverBudget = limit != null && limit > 0.0 && total > limit,
            budgetLimit = limit
        )
    }

    fun saveCurrentCalculationToHistory(customTitle: String? = null) {
        val currentItems = _items.value
        if (currentItems.isEmpty()) {
            _snackbarMessage.value = "Add or scan at least one product before saving."
            return
        }
        val total = currentItems.sumOf { it.lineTotal ?: 0.0 }
        val defaultTitle = customTitle?.takeIf { it.isNotBlank() }
            ?: "Grocery Bill • ${currentItems.size} items (${
                SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date())
            })"

        viewModelScope.launch {
            withContext(ioDispatcher) {
                historyRepository.saveSession(
                    title = defaultTitle,
                    items = currentItems,
                    grandTotal = total,
                    budgetLimit = budgetLimit.value
                )
            }
            _snackbarMessage.value = "Saved bill (${formatInr(total)}) to History"
        }
    }

    fun loadSessionIntoCalculator(sessionWithItems: ShoppingSessionWithItems) {
        _items.value = sessionWithItems.items.map { entity ->
            ShoppingItem(
                name = entity.name,
                mrp = entity.mrp,
                quantity = entity.quantity,
                mrpVisible = entity.wasMrpVisible,
                nameUncertain = false,
                mrpUncertain = !entity.isPriceVerified && entity.mrp != null,
                isPriceVerified = entity.isPriceVerified,
                confidenceNote = "Loaded from history",
                categoryGroup = entity.categoryGroup,
                thumbnail = null,
                isManuallyAdded = true
            )
        }
        _capturedBitmap.value = null
        _analysisState.value = AnalysisUiState.Idle
        _snackbarMessage.value = "Loaded \"${sessionWithItems.session.title}\" into Calculator"
    }

    fun deleteHistorySession(sessionId: Long) {
        viewModelScope.launch {
            withContext(ioDispatcher) {
                historyRepository.deleteSession(sessionId)
            }
            _snackbarMessage.value = "Deleted saved bill"
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            withContext(ioDispatcher) {
                historyRepository.clearAll()
            }
            _snackbarMessage.value = "Cleared all saved history"
        }
    }

    fun setBudgetLimit(limit: Double?) {
        budgetRepository.setBudgetLimit(limit)
        _snackbarMessage.value = if (limit == null || limit <= 0.0) {
            "Shopping budget limit removed"
        } else {
            "Shopping budget limit set to ${formatInr(limit)}"
        }
    }

    fun toggleGroupingByMeaning() {
        val next = !_groupByCategory.value
        _groupByCategory.value = next
        if (!next || _items.value.isEmpty()) return

        viewModelScope.launch {
            _isGroupingLoading.value = true
            try {
                val assignments = withContext(ioDispatcher) {
                    aiRepository.groupItemsByMeaning(_items.value)
                }
                if (assignments.isNotEmpty()) {
                    _items.value = _items.value.map { item ->
                        val assigned = assignments[item.id]
                        if (assigned != null) item.copy(categoryGroup = assigned) else item
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Smart grouping fallback to existing categories", e)
            } finally {
                _isGroupingLoading.value = false
            }
        }
    }

    fun runSemanticSearch(query: String, queryImage: Bitmap?) {
        val trimmed = query.trim()
        if (trimmed.isEmpty() && queryImage == null) {
            _snackbarMessage.value = "Enter a product query or attach a product photo to search."
            return
        }

        viewModelScope.launch {
            _searchState.value = SearchUiState.Searching
            try {
                val currentRecords = _items.value.map { item ->
                    SearchableProductRecord(
                        id = "current_${item.id}",
                        name = item.name,
                        mrp = item.mrp,
                        categoryGroup = item.categoryGroup,
                        sourceLabel = "Current Cart",
                        timestampMillis = System.currentTimeMillis()
                    )
                }
                val historyRecords = historySessions.value.flatMap { sessionWithItems ->
                    val dateStr = SimpleDateFormat("dd MMM", Locale.getDefault())
                        .format(Date(sessionWithItems.session.createdAtMillis))
                    sessionWithItems.items.map { entity ->
                        SearchableProductRecord(
                            id = "hist_${entity.id}",
                            name = entity.name,
                            mrp = entity.mrp,
                            categoryGroup = entity.categoryGroup,
                            sourceLabel = "History ($dateStr)",
                            timestampMillis = sessionWithItems.session.createdAtMillis
                        )
                    }
                }

                val catalog = currentRecords + historyRecords
                val scaledQueryImg = queryImage?.let { BitmapUtils.scaleDownIfNeeded(it, 1024) }
                val response = withContext(Dispatchers.IO) {
                    aiRepository.semanticSearchAndMatch(
                        query = trimmed,
                        queryImage = scaledQueryImg,
                        catalog = catalog
                    )
                }
                val label = trimmed.ifEmpty { "Visual Photo Match" }
                _searchState.value = SearchUiState.Results(label, response)
            } catch (e: TimeoutCancellationException) {
                _searchState.value = SearchUiState.Error("Search timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Semantic search failed", e)
                val msg = if (GeminiShoppingAiRepository.isNetworkError(e)) {
                    "Internet connection is required for AI semantic & visual search."
                } else {
                    e.localizedMessage ?: "Search failed. Please try again."
                }
                _searchState.value = SearchUiState.Error(msg)
            }
        }
    }

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    class Factory(private val application: Application) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val db = AppDatabase.getInstance(application)
            return ShoppingViewModel(
                aiRepository = GeminiShoppingAiRepository(application),
                historyRepository = ShoppingHistoryRepository(db.shoppingHistoryDao()),
                budgetRepository = BudgetRepository(application)
            ) as T
        }
    }
}
