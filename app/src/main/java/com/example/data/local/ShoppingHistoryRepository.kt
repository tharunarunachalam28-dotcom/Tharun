package com.example.data.local

import com.example.model.ShoppingItem
import kotlinx.coroutines.flow.Flow

class ShoppingHistoryRepository(private val dao: ShoppingHistoryDao) {
    val allSessions: Flow<List<ShoppingSessionWithItems>> = dao.getAllSessionsWithItems()

    suspend fun saveSession(
        title: String,
        items: List<ShoppingItem>,
        grandTotal: Double,
        budgetLimit: Double?
    ): Long {
        val verifiedCount = items.count { it.isPriceVerified && it.mrp != null }
        val unverifiedCount = items.size - verifiedCount
        val totalQty = items.sumOf { it.quantity }

        val session = ShoppingSessionEntity(
            title = title,
            createdAtMillis = System.currentTimeMillis(),
            grandTotal = grandTotal,
            verifiedItemCount = verifiedCount,
            unverifiedItemCount = unverifiedCount,
            totalQuantity = totalQty,
            budgetLimitAtSave = budgetLimit
        )

        val itemEntities = items.map { item ->
            ShoppingSessionItemEntity(
                sessionId = 0L,
                name = item.name,
                mrp = item.mrp,
                quantity = item.quantity,
                lineTotal = item.lineTotal,
                isPriceVerified = item.isPriceVerified,
                wasMrpVisible = item.mrpVisible,
                categoryGroup = item.categoryGroup
            )
        }
        return dao.insertSessionWithItems(session, itemEntities)
    }

    suspend fun deleteSession(sessionId: Long) {
        dao.deleteSessionById(sessionId)
    }

    suspend fun clearAll() {
        dao.clearAllSessions()
    }
}
