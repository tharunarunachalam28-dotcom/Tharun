package com.example

import android.graphics.Bitmap
import com.example.data.ai.ShoppingAiRepository
import com.example.data.local.BudgetStore
import com.example.data.local.ShoppingHistoryDao
import com.example.data.local.ShoppingHistoryRepository
import com.example.data.local.ShoppingSessionEntity
import com.example.data.local.ShoppingSessionItemEntity
import com.example.data.local.ShoppingSessionWithItems
import com.example.model.SearchableProductRecord
import com.example.model.SemanticSearchResponse
import com.example.model.ShoppingItem
import com.example.model.formatInr
import com.example.ui.ShoppingViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ExampleUnitTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var fakeDao: InMemoryShoppingHistoryDao
    private lateinit var historyRepo: ShoppingHistoryRepository
    private lateinit var budgetStore: InMemoryBudgetStore
    private lateinit var fakeAi: UnitFakeAiRepository
    private lateinit var viewModel: ShoppingViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakeDao = InMemoryShoppingHistoryDao()
        historyRepo = ShoppingHistoryRepository(fakeDao)
        budgetStore = InMemoryBudgetStore()
        fakeAi = UnitFakeAiRepository()
        viewModel = ShoppingViewModel(fakeAi, historyRepo, budgetStore, testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `unverified and missing MRP items are excluded from lineTotal and grandTotal until confirmed`() = runTest {
        val verified = ShoppingItem(
            name = "Amul Butter 100g",
            mrp = 58.0,
            quantity = 2,
            mrpVisible = true,
            mrpUncertain = false,
            isPriceVerified = true
        )
        val uncertain = ShoppingItem(
            name = "Tata Tea Gold 100g",
            mrp = 45.0,
            quantity = 1,
            mrpVisible = true,
            mrpUncertain = true,
            isPriceVerified = false
        )
        val missingMrp = ShoppingItem(
            name = "Maggi 4-Pack",
            mrp = null,
            quantity = 1,
            mrpVisible = false,
            mrpUncertain = false,
            isPriceVerified = false
        )

        assertEquals(116.0, verified.lineTotal!!, 0.01)
        assertNull(uncertain.lineTotal)
        assertNull(missingMrp.lineTotal)
        assertFalse(verified.needsUserConfirmation)
        assertTrue(uncertain.needsUserConfirmation)
        assertTrue(missingMrp.needsUserConfirmation)
    }

    @Test
    fun `manual add edit quantity update and clearAll calculate grandTotal accurately`() = runTest {
        viewModel.addManualProduct("Parle-G 200g", 20.0, 2)
        viewModel.addManualProduct("Tata Salt 1kg", 28.0, 1)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(68.0, viewModel.grandTotal.first(), 0.01)
        assertEquals(0, viewModel.unverifiedCount.first())

        val salt = viewModel.items.value.first { it.name.contains("Tata Salt") }
        viewModel.updateQuantity(salt.id, 2)
        testDispatcher.scheduler.advanceUntilIdle()
        // 20*2 + 28*3 = 124
        assertEquals(124.0, viewModel.grandTotal.first(), 0.01)

        viewModel.editProduct(salt.id, "Tata Salt 1kg", 30.0, 3, confirmPrice = true)
        testDispatcher.scheduler.advanceUntilIdle()
        // 20*2 + 30*3 = 130
        assertEquals(130.0, viewModel.grandTotal.first(), 0.01)

        viewModel.removeProduct(salt.id)
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(40.0, viewModel.grandTotal.first(), 0.01)

        viewModel.clearAll()
        testDispatcher.scheduler.advanceUntilIdle()
        assertTrue(viewModel.items.value.isEmpty())
        assertEquals(0.0, viewModel.grandTotal.first(), 0.01)
    }

    @Test
    fun `budget limit triggers isOverBudget when grandTotal exceeds limit`() = runTest {
        viewModel.setBudgetLimit(100.0)
        viewModel.addManualProduct("Cooking Oil 1L", 145.0, 1)
        testDispatcher.scheduler.advanceUntilIdle()

        val summary = viewModel.buildCalculationSummary()
        assertTrue(summary.isOverBudget)
        assertEquals(145.0, summary.grandTotal, 0.01)
        assertEquals(100.0, summary.budgetLimit!!, 0.01)

        viewModel.setBudgetLimit(200.0)
        testDispatcher.scheduler.advanceUntilIdle()
        val updatedSummary = viewModel.buildCalculationSummary()
        assertFalse(updatedSummary.isOverBudget)
    }

    @Test
    fun `saving session persists items into history repository and loads back`() = runTest {
        viewModel.addManualProduct("Aashirvaad Atta 5kg", 245.0, 1)
        viewModel.saveCurrentCalculationToHistory("Monthly Staples")
        testDispatcher.scheduler.advanceUntilIdle()

        val sessions = fakeDao.getAllSessionsWithItems().first()
        assertEquals(1, sessions.size)
        assertEquals("Monthly Staples", sessions.first().session.title)
        assertEquals(245.0, sessions.first().session.grandTotal, 0.01)

        viewModel.clearAll()
        testDispatcher.scheduler.advanceUntilIdle()
        assertTrue(viewModel.items.value.isEmpty())

        viewModel.loadSessionIntoCalculator(sessions.first())
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, viewModel.items.value.size)
        assertEquals("Aashirvaad Atta 5kg", viewModel.items.value.first().name)
    }

    @Test
    fun `indian rupee formatting formats whole and decimal amounts cleanly`() {
        val whole = formatInr(1250.0)
        val decimal = formatInr(45.5)
        assertTrue(whole.contains("₹") && whole.contains("1,250"))
        assertTrue(decimal.contains("₹") && decimal.contains("45.50"))
    }
}

private class InMemoryBudgetStore : BudgetStore {
    private val _limit = MutableStateFlow<Double?>(null)
    override val budgetLimit: StateFlow<Double?> = _limit.asStateFlow()
    override fun setBudgetLimit(limit: Double?) {
        _limit.value = if (limit != null && limit > 0.0) limit else null
    }
}

private class InMemoryShoppingHistoryDao : ShoppingHistoryDao {
    private val sessionsFlow = MutableStateFlow<List<ShoppingSessionWithItems>>(emptyList())
    private var nextId = 1L

    override fun getAllSessionsWithItems(): Flow<List<ShoppingSessionWithItems>> = sessionsFlow

    override suspend fun insertSession(session: ShoppingSessionEntity): Long {
        val assignedId = nextId++
        val saved = session.copy(id = assignedId)
        sessionsFlow.value = listOf(ShoppingSessionWithItems(saved, emptyList())) + sessionsFlow.value
        return assignedId
    }

    override suspend fun insertItems(items: List<ShoppingSessionItemEntity>) {
        val targetSessionId = items.firstOrNull()?.sessionId ?: return
        sessionsFlow.value = sessionsFlow.value.map { entry ->
            if (entry.session.id == targetSessionId) {
                entry.copy(items = items)
            } else {
                entry
            }
        }
    }

    override suspend fun deleteSessionById(sessionId: Long) {
        sessionsFlow.value = sessionsFlow.value.filterNot { it.session.id == sessionId }
    }

    override suspend fun clearAllSessions() {
        sessionsFlow.value = emptyList()
    }
}

private class UnitFakeAiRepository : ShoppingAiRepository {
    override suspend fun analyzeGroceryPhoto(bitmap: Bitmap) = "gemini-4-hydrogen" to emptyList<com.example.model.DetectedProductResult>()
    override suspend fun semanticSearchAndMatch(
        query: String,
        queryImage: Bitmap?,
        catalog: List<SearchableProductRecord>
    ) = SemanticSearchResponse("Ok", emptyList())

    override suspend fun groupItemsByMeaning(items: List<ShoppingItem>): Map<String, String> = emptyMap()
}
