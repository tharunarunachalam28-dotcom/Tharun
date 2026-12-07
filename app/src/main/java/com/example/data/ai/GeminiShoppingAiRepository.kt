package com.example.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.example.model.DetectedProductResult
import com.example.model.SearchableProductRecord
import com.example.model.SemanticMatchItem
import com.example.model.SemanticSearchResponse
import com.example.model.ShoppingItem
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.IOException
import java.net.UnknownHostException

private const val TAG = "GeminiShoppingAi"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

class NetworkUnavailableException(message: String) : IOException(message)

interface ShoppingAiRepository {
    suspend fun analyzeGroceryPhoto(bitmap: Bitmap): Pair<String, List<DetectedProductResult>>
    suspend fun semanticSearchAndMatch(
        query: String,
        queryImage: Bitmap?,
        catalog: List<SearchableProductRecord>
    ): SemanticSearchResponse

    suspend fun groupItemsByMeaning(items: List<ShoppingItem>): Map<String, String>
}

class GeminiShoppingAiRepository(
    private val appContext: Context
) : ShoppingAiRepository {

    private val productDetectionSchema = Schema.obj(
        properties = mapOf(
            "products" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "name" to Schema.string(
                            description = "Product name and brand/pack variant if visible, e.g. 'Britannia Good Day 200g'"
                        ),
                        "mrp" to Schema.double(
                            description = "Exact numeric MRP price in Indian Rupees ONLY if clearly printed and readable. Null if not visible.",
                            nullable = true
                        ),
                        "mrpVisible" to Schema.boolean(
                            description = "True ONLY if printed MRP price digits are clearly visible and readable on the package."
                        ),
                        "nameUncertain" to Schema.boolean(
                            description = "True if the product label is blurry, partially hidden, or uncertain."
                        ),
                        "mrpUncertain" to Schema.boolean(
                            description = "True if the printed MRP is faint, partially occluded, or ambiguous."
                        ),
                        "confidenceNote" to Schema.string(
                            description = "Short explanation of MRP visibility or ambiguity.",
                            nullable = true
                        ),
                        "categoryGroup" to Schema.string(
                            description = "Grocery aisle group such as 'Dairy & Fresh', 'Snacks & Biscuits', 'Beverages', 'Staples & Grains', 'Spices & Condiments', or 'Personal & Home Care'"
                        ),
                        "boxYMin" to Schema.integer(description = "Normalized bounding box top coordinate 0..1000", nullable = true),
                        "boxXMin" to Schema.integer(description = "Normalized bounding box left coordinate 0..1000", nullable = true),
                        "boxYMax" to Schema.integer(description = "Normalized bounding box bottom coordinate 0..1000", nullable = true),
                        "boxXMax" to Schema.integer(description = "Normalized bounding box right coordinate 0..1000", nullable = true)
                    ),
                    optionalProperties = listOf(
                        "mrp",
                        "confidenceNote",
                        "boxYMin",
                        "boxXMin",
                        "boxYMax",
                        "boxXMax"
                    )
                ),
                description = "Deduplicated list of distinct visible grocery products in the photograph"
            )
        )
    )

    private val semanticSearchSchema = Schema.obj(
        properties = mapOf(
            "summary" to Schema.string(
                description = "Brief helpful summary of the semantic/visual matches found"
            ),
            "matches" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "id" to Schema.string(description = "Exact id of the matching record from the catalog"),
                        "similarityScore" to Schema.integer(description = "Relevance/similarity percentage 0..100"),
                        "categoryGroup" to Schema.string(description = "Semantic grocery group name"),
                        "matchReason" to Schema.string(description = "Why this product matches by meaning, use-case, or visual appearance")
                    )
                ),
                description = "Ranked matching items sorted by descending similarityScore"
            )
        )
    )

    private val groupingSchema = Schema.obj(
        properties = mapOf(
            "assignments" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "id" to Schema.string(description = "Exact item id"),
                        "categoryGroup" to Schema.string(description = "Concise semantic grocery group name")
                    )
                )
            )
        )
    )

    private fun createDetectionModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = productDetectionSchema
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            },
            systemInstruction = content {
                text(
                    """
                    You are a precision Indian retail MRP vision analyzer.
                    Analyze ONE photograph containing multiple grocery products (often 6 to 10 items, possibly overlapping).
                    STRICT RULES:
                    1. Identify every distinct visible grocery package separately without duplicating the same physical package.
                    2. Inspect overlapping or partially occluded items carefully so none are missed or double-counted.
                    3. Extract ONLY the printed Maximum Retail Price (MRP / M.R.P. / Rs. / ₹) in Indian Rupees when it is clearly visible and readable.
                    4. NEVER guess, estimate, or recall prices from memory. If the MRP is not visible or unreadable on the package, set mrp = null and mrpVisible = false.
                    5. NEVER confuse net weight/volume (e.g., 500g, 1kg, 250ml, 1L), pack counts (e.g., 6 pcs), promotional discounts (e.g., Save ₹10, 20% OFF), batch codes, or manufacturing dates with MRP.
                    6. Mark nameUncertain = true if the product name/brand is partially obscured or blurry. Mark mrpUncertain = true if the price digits are faint or ambiguous.
                    7. Provide normalized 0..1000 bounding boxes (boxYMin, boxXMin, boxYMax, boxXMax) around each product package.
                    """.trimIndent()
                )
            }
        )

    private fun createSearchModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = semanticSearchSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            }
        )

    private fun createGroupingModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = groupingSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            }
        )

    private val primaryDetectionModel by lazy { createDetectionModel(PRIMARY_MODEL, ThinkingLevel.LOW) }
    private val fallbackDetectionModel by lazy { createDetectionModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL) }

    private val primarySearchModel by lazy { createSearchModel(PRIMARY_MODEL, ThinkingLevel.LOW) }
    private val fallbackSearchModel by lazy { createSearchModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL) }

    private val primaryGroupingModel by lazy { createGroupingModel(PRIMARY_MODEL, ThinkingLevel.LOW) }
    private val fallbackGroupingModel by lazy { createGroupingModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL) }

    override suspend fun analyzeGroceryPhoto(bitmap: Bitmap): Pair<String, List<DetectedProductResult>> {
        ensureInternetConnected()
        val prompt = content {
            image(bitmap)
            text(
                "Detect all distinct grocery products in this photo. Return each product's name, strictly visible printed MRP (or null if not visible), uncertainty flags, grocery category group, and bounding box coordinates."
            )
        }

        val (modelUsed, jsonString) = runWithFallback(
            primary = primaryDetectionModel,
            fallback = fallbackDetectionModel
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("Gemini returned an empty analysis response.")
        }

        val parsed = parseDetectionJson(jsonString)
        return modelUsed to parsed
    }

    override suspend fun semanticSearchAndMatch(
        query: String,
        queryImage: Bitmap?,
        catalog: List<SearchableProductRecord>
    ): SemanticSearchResponse {
        ensureInternetConnected()
        if (catalog.isEmpty()) {
            return SemanticSearchResponse(
                summary = "No products available in your current bill or saved history yet.",
                matches = emptyList()
            )
        }

        val catalogLines = catalog.take(120).joinToString("\n") { rec ->
            val priceStr = rec.mrp?.let { "₹$it" } ?: "MRP Not Visible"
            "- id=\"${rec.id}\" | name=\"${rec.name}\" | mrp=$priceStr | group=\"${rec.categoryGroup}\" | source=\"${rec.sourceLabel}\""
        }

        val prompt = content {
            if (queryImage != null) {
                image(queryImage)
            }
            text(
                """
                Perform semantic and visual product search & matching across the user's grocery catalog.
                User query: "${query.ifBlank { "Find visually and semantically similar grocery products in the catalog." }}"
                ${if (queryImage != null) "Also compare the attached product photo visually (brand, packaging, product type, pack size) against the catalog." else ""}
                
                Catalog items:
                $catalogLines
                
                Return matching catalog items ranked by similarityScore (0..100), including matches by meaning (e.g. 'tea time snacks' -> biscuits/namkeen/tea, 'cooking essentials' -> oil/spices/atta) and visual similarity if an image was attached. Only return item ids present in the catalog above with similarityScore >= 40.
                """.trimIndent()
            )
        }

        val (_, jsonString) = runWithFallback(
            primary = primarySearchModel,
            fallback = fallbackSearchModel
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        val json = JSONObject(jsonString)
        val summary = json.optString("summary", "Matching products found by semantic & visual similarity.")
        val catalogById = catalog.associateBy { it.id }
        val matchesArray = json.optJSONArray("matches")
        val matches = buildList {
            if (matchesArray != null) {
                for (i in 0 until matchesArray.length()) {
                    val obj = matchesArray.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    val record = catalogById[id] ?: continue
                    add(
                        SemanticMatchItem(
                            id = id,
                            name = record.name,
                            mrp = record.mrp,
                            sourceLabel = record.sourceLabel,
                            categoryGroup = obj.optString("categoryGroup", record.categoryGroup),
                            similarityScore = obj.optInt("similarityScore", 70).coerceIn(0, 100),
                            matchReason = obj.optString("matchReason", "Similar grocery item")
                        )
                    )
                }
            }
        }.sortedByDescending { it.similarityScore }

        return SemanticSearchResponse(summary = summary, matches = matches)
    }

    override suspend fun groupItemsByMeaning(items: List<ShoppingItem>): Map<String, String> {
        ensureInternetConnected()
        if (items.isEmpty()) return emptyMap()
        val itemLines = items.joinToString("\n") { "- id=\"${it.id}\" | name=\"${it.name}\"" }
        val prompt = """
            Group these Indian grocery shopping items into 3 to 6 clean, meaningful aisle/category groups (e.g., "Dairy & Fresh", "Snacks & Biscuits", "Beverages", "Staples & Grains", "Spices & Cooking", "Personal & Home Care").
            Items:
            $itemLines
        """.trimIndent()

        val (_, jsonString) = runWithFallback(
            primary = primaryGroupingModel,
            fallback = fallbackGroupingModel
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        val json = JSONObject(jsonString)
        val arr = json.optJSONArray("assignments") ?: return emptyMap()
        val map = mutableMapOf<String, String>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id")
            val group = obj.optString("categoryGroup")
            if (id.isNotBlank() && group.isNotBlank()) {
                map[id] = group
            }
        }
        return map
    }

    private fun parseDetectionJson(jsonString: String): List<DetectedProductResult> {
        val root = try {
            JSONObject(jsonString)
        } catch (e: Exception) {
            Log.e(TAG, "Malformed JSON from Gemini: ${jsonString.take(300)}", e)
            throw IllegalStateException("AI returned an unexpected format. Please tap Analyze Image to try again.", e)
        }
        val productsArr = root.optJSONArray("products") ?: return emptyList()
        val results = mutableListOf<DetectedProductResult>()
        for (i in 0 until productsArr.length()) {
            val obj = productsArr.optJSONObject(i) ?: continue
            val name = obj.optString("name").trim()
            if (name.isEmpty()) continue

            val mrpVisible = obj.optBoolean("mrpVisible", false)
            val rawMrp = if (obj.isNull("mrp")) {
                null
            } else {
                obj.optDouble("mrp", Double.NaN).takeIf { !it.isNaN() && it > 0.0 }
            }
            val validMrp = if (mrpVisible) rawMrp else null

            results.add(
                DetectedProductResult(
                    name = name,
                    mrp = validMrp,
                    mrpVisible = mrpVisible && validMrp != null,
                    nameUncertain = obj.optBoolean("nameUncertain", false),
                    mrpUncertain = obj.optBoolean("mrpUncertain", false),
                    confidenceNote = if (obj.isNull("confidenceNote")) null else obj.optString("confidenceNote"),
                    categoryGroup = obj.optString("categoryGroup", "General Groceries")
                        .ifBlank { "General Groceries" },
                    boxYMin = if (obj.isNull("boxYMin")) null else obj.optInt("boxYMin").coerceIn(0, 1000),
                    boxXMin = if (obj.isNull("boxXMin")) null else obj.optInt("boxXMin").coerceIn(0, 1000),
                    boxYMax = if (obj.isNull("boxYMax")) null else obj.optInt("boxYMax").coerceIn(0, 1000),
                    boxXMax = if (obj.isNull("boxXMax")) null else obj.optInt("boxXMax").coerceIn(0, 1000)
                )
            )
        }
        return results
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): Pair<String, T> {
        try {
            val result = withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
            return PRIMARY_MODEL to result
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model $PRIMARY_MODEL timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back to $FALLBACK_MODEL", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model $PRIMARY_MODEL hit transient failure; falling back to $FALLBACK_MODEL", e)
        }

        val fallbackResult = withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
        return FALLBACK_MODEL to fallbackResult
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private fun ensureInternetConnected() {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val network = cm?.activeNetwork
        val capabilities = network?.let { cm.getNetworkCapabilities(it) }
        val connected = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        if (!connected) {
            throw NetworkUnavailableException(
                "No internet connection detected. Check Wi-Fi or mobile data and try again."
            )
        }
    }

    companion object {
        fun isNetworkError(t: Throwable): Boolean {
            return t is NetworkUnavailableException ||
                t is UnknownHostException ||
                t is IOException ||
                t.cause is UnknownHostException ||
                t.message?.contains("unable to resolve host", ignoreCase = true) == true ||
                t.message?.contains("network", ignoreCase = true) == true
        }
    }
}
