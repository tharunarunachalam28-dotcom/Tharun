package com.example

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.ShoppingAiRepository
import com.example.data.local.AppDatabase
import com.example.data.local.BudgetRepository
import com.example.data.local.ShoppingHistoryRepository
import com.example.model.DetectedProductResult
import com.example.model.SearchUiState
import com.example.model.SearchableProductRecord
import com.example.model.SemanticMatchItem
import com.example.model.SemanticSearchResponse
import com.example.model.ShoppingItem
import com.example.ui.ShoppingAppScreen
import com.example.ui.ShoppingViewModel
import com.example.ui.theme.SmartShoppingTheme
import com.example.util.PdfReceiptExporter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@Ignore("Requires Robolectric android-all SDK artifact download (not cached in offline build container)")
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var historyRepository: ShoppingHistoryRepository
    private lateinit var budgetRepository: BudgetRepository
    private lateinit var fakeAiRepository: FakeShoppingAiRepository
    private lateinit var viewModel: ShoppingViewModel

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        historyRepository = ShoppingHistoryRepository(database.shoppingHistoryDao())
        budgetRepository = BudgetRepository(context).apply { setBudgetLimit(null) }
        fakeAiRepository = FakeShoppingAiRepository()
        viewModel = ShoppingViewModel(fakeAiRepository, historyRepository, budgetRepository)
    }

    @After
    fun teardown() {
        database.close()
    }

    @Test
    fun `app_name matches AI Smart Shopping Calculator`() {
        assertEquals("AI Smart Shopping Calculator", context.getString(R.string.app_name))
    }

    @Test
    fun `photo analysis deduplicates products excludes unverified prices and updates total on confirmation`() {
        runBlocking {
            val dummyPhoto = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)
            viewModel.onPhotoCaptured(dummyPhoto)
            viewModel.analyzeCapturedPhoto()

            composeTestRule.setContent {
                SmartShoppingTheme {
                    ShoppingAppScreen(viewModel = viewModel)
                }
            }
            composeTestRule.waitForIdle()

            // 7 input entries with 1 duplicate -> 6 unique products
            val items = viewModel.items.value
            assertEquals(6, items.size)

            // Verified sum: 20 + 58 + 140 + 35 = 253 (excludes uncertain ₹45 and MRP Not Visible)
            assertEquals(253.0, viewModel.grandTotal.first(), 0.01)
            assertEquals(2, viewModel.unverifiedCount.first())

            composeTestRule.onNodeWithText("MRP Not Visible").assertIsDisplayed()

            // Confirm uncertain item (₹45)
            val uncertainItem = items.first { it.mrpUncertain }
            viewModel.confirmUncertainPrice(uncertainItem.id)
            composeTestRule.waitForIdle()
            assertEquals(298.0, viewModel.grandTotal.first(), 0.01)

            // Increase quantity of ₹20 item by +1 -> total becomes 318
            val biscuits = items.first { it.name.contains("Parle-G") }
            viewModel.updateQuantity(biscuits.id, 1)
            composeTestRule.waitForIdle()
            assertEquals(318.0, viewModel.grandTotal.first(), 0.01)
        }
    }

    @Test
    fun `budget limit exceeded shows red warning banner`() {
        runBlocking {
            viewModel.addManualProduct("Basmati Rice 1kg", 160.0, 2)
            viewModel.setBudgetLimit(250.0)

            composeTestRule.setContent {
                SmartShoppingTheme {
                    ShoppingAppScreen(viewModel = viewModel)
                }
            }
            composeTestRule.waitForIdle()

            assertTrue(viewModel.isOverBudget.first())
            composeTestRule.onNodeWithTag("budget_exceeded_banner").assertIsDisplayed()
            composeTestRule.onNodeWithTag("grand_total_amount").assertIsDisplayed()
        }
    }

    @Test
    fun `save calculation stores session in Room database`() {
        runBlocking {
            viewModel.addManualProduct("Amul Milk 1L", 68.0, 2)
            viewModel.saveCurrentCalculationToHistory("Morning Groceries")
            Thread.sleep(200)

            val saved = historyRepository.allSessions.first()
            assertFalse(saved.isEmpty())
            assertEquals("Morning Groceries", saved.first().session.title)
            assertEquals(136.0, saved.first().session.grandTotal, 0.01)
            assertEquals(1, saved.first().items.size)
        }
    }

    @Test
    fun `pdf export creates valid non-empty PDF file`() {
        val sampleItems = listOf(
            ShoppingItem(
                name = "Tata Salt 1kg",
                mrp = 28.0,
                quantity = 2,
                mrpVisible = true,
                isPriceVerified = true
            ),
            ShoppingItem(
                name = "Local Spice Pack",
                mrp = null,
                quantity = 1,
                mrpVisible = false,
                isPriceVerified = false
            )
        )
        val uri = PdfReceiptExporter.exportToPdfUri(
            context = context,
            title = "Test Receipt",
            items = sampleItems,
            grandTotal = 56.0,
            budgetLimit = 100.0
        )
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        assertTrue(bytes != null && bytes.size > 100)
        assertEquals("%PDF", String(bytes!!.copyOfRange(0, 4)))
    }

    @Test
    fun `semantic search returns ranked matches`() {
        runBlocking {
            viewModel.addManualProduct("Britannia Marie Gold", 30.0, 1, "Snacks & Biscuits")
            viewModel.runSemanticSearch("tea time biscuits", null)
            Thread.sleep(150)

            val state = viewModel.searchState.value
            assertTrue(state is SearchUiState.Results)
            val results = state as SearchUiState.Results
            assertEquals(1, results.response.matches.size)
        }
    }
}

private class FakeShoppingAiRepository : ShoppingAiRepository {
    override suspend fun analyzeGroceryPhoto(bitmap: Bitmap): Pair<String, List<DetectedProductResult>> {
        val products = listOf(
            DetectedProductResult(
                name = "Parle-G Gold Biscuits 200g",
                mrp = 20.0,
                mrpVisible = true,
                nameUncertain = false,
                mrpUncertain = false,
                confidenceNote = "Clear MRP",
                categoryGroup = "Snacks & Biscuits",
                boxYMin = 50, boxXMin = 50, boxYMax = 300, boxXMax = 300
            ),
            // Intentional duplicate to verify deduplication
            DetectedProductResult(
                name = "Parle-G Gold Biscuits 200g",
                mrp = 20.0,
                mrpVisible = true,
                nameUncertain = false,
                mrpUncertain = false,
                confidenceNote = "Duplicate",
                categoryGroup = "Snacks & Biscuits",
                boxYMin = 50, boxXMin = 50, boxYMax = 300, boxXMax = 300
            ),
            DetectedProductResult(
                name = "Amul Butter 100g",
                mrp = 58.0,
                mrpVisible = true,
                nameUncertain = false,
                mrpUncertain = false,
                confidenceNote = "Clear MRP",
                categoryGroup = "Dairy & Fresh",
                boxYMin = 100, boxXMin = 320, boxYMax = 350, boxXMax = 550
            ),
            DetectedProductResult(
                name = "Fortune Sunflower Oil 1L",
                mrp = 140.0,
                mrpVisible = true,
                nameUncertain = false,
                mrpUncertain = false,
                confidenceNote = "Clear MRP",
                categoryGroup = "Staples & Cooking",
                boxYMin = 200, boxXMin = 600, boxYMax = 700, boxXMax = 900
            ),
            DetectedProductResult(
                name = "Tata Tea Gold 100g",
                mrp = 45.0,
                mrpVisible = true,
                nameUncertain = false,
                mrpUncertain = true, // Uncertain price -> excluded until confirmed
                confidenceNote = "Slightly blurry price",
                categoryGroup = "Beverages",
                boxYMin = 400, boxXMin = 50, boxYMax = 750, boxXMax = 300
            ),
            DetectedProductResult(
                name = "Maggi Noodles 4-Pack",
                mrp = null,
                mrpVisible = false, // Not visible
                nameUncertain = false,
                mrpUncertain = false,
                confidenceNote = "MRP printed on back",
                categoryGroup = "Snacks & Biscuits",
                boxYMin = 450, boxXMin = 320, boxYMax = 800, boxXMax = 580
            ),
            DetectedProductResult(
                name = "Haldiram Aloo Bhujia 150g",
                mrp = 35.0,
                mrpVisible = true,
                nameUncertain = false,
                mrpUncertain = false,
                confidenceNote = "Clear MRP",
                categoryGroup = "Snacks & Biscuits",
                boxYMin = 500, boxXMin = 600, boxYMax = 900, boxXMax = 950
            )
        )
        return "gemini-4-hydrogen" to products
    }

    override suspend fun semanticSearchAndMatch(
        query: String,
        queryImage: Bitmap?,
        catalog: List<SearchableProductRecord>
    ): SemanticSearchResponse {
        val matches = catalog.map {
            SemanticMatchItem(
                id = it.id,
                name = it.name,
                mrp = it.mrp,
                sourceLabel = it.sourceLabel,
                categoryGroup = it.categoryGroup,
                similarityScore = 92,
                matchReason = "Matches '$query' by category and snack meaning"
            )
        }
        return SemanticSearchResponse("Found ${matches.size} match(es)", matches)
    }

    override suspend fun groupItemsByMeaning(items: List<ShoppingItem>): Map<String, String> =
        items.associate { it.id to it.categoryGroup }
}
