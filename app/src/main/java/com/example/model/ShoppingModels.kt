package com.example.model

import android.graphics.Bitmap
import java.text.NumberFormat
import java.util.Locale
import java.util.UUID

data class ShoppingItem(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val mrp: Double?,
    val quantity: Int = 1,
    val mrpVisible: Boolean,
    val nameUncertain: Boolean = false,
    val mrpUncertain: Boolean = false,
    val isPriceVerified: Boolean = mrpVisible && !mrpUncertain && mrp != null,
    val confidenceNote: String? = null,
    val categoryGroup: String = "General Groceries",
    val thumbnail: Bitmap? = null,
    val isManuallyAdded: Boolean = false
) {
    val lineTotal: Double?
        get() = if (mrp != null && isPriceVerified) mrp * quantity else null

    val needsUserConfirmation: Boolean
        get() = !isPriceVerified || mrp == null || nameUncertain
}

data class DetectedProductResult(
    val name: String,
    val mrp: Double?,
    val mrpVisible: Boolean,
    val nameUncertain: Boolean,
    val mrpUncertain: Boolean,
    val confidenceNote: String?,
    val categoryGroup: String,
    val boxYMin: Int?,
    val boxXMin: Int?,
    val boxYMax: Int?,
    val boxXMax: Int?
)

data class SearchableProductRecord(
    val id: String,
    val name: String,
    val mrp: Double?,
    val categoryGroup: String,
    val sourceLabel: String,
    val timestampMillis: Long
)

data class SemanticMatchItem(
    val id: String,
    val name: String,
    val mrp: Double?,
    val sourceLabel: String,
    val categoryGroup: String,
    val similarityScore: Int,
    val matchReason: String
)

data class SemanticSearchResponse(
    val summary: String,
    val matches: List<SemanticMatchItem>
)

sealed interface AnalysisUiState {
    data object Idle : AnalysisUiState
    data object Analyzing : AnalysisUiState
    data class Success(val detectedCount: Int, val modelUsed: String) : AnalysisUiState
    data class Error(val message: String, val isNetworkError: Boolean = false) : AnalysisUiState
}

sealed interface SearchUiState {
    data object Idle : SearchUiState
    data object Searching : SearchUiState
    data class Results(val queryLabel: String, val response: SemanticSearchResponse) : SearchUiState
    data class Error(val message: String) : SearchUiState
}

enum class AppTab {
    CALCULATOR,
    SMART_SEARCH,
    HISTORY
}

fun formatInr(amount: Double): String {
    val formatter = NumberFormat.getCurrencyInstance(Locale("en", "IN"))
    formatter.minimumFractionDigits = if (amount % 1.0 == 0.0) 0 else 2
    formatter.maximumFractionDigits = 2
    return formatter.format(amount)
}
