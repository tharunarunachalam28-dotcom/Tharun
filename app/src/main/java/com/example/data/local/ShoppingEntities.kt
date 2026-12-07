package com.example.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(tableName = "shopping_sessions")
data class ShoppingSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val grandTotal: Double,
    val verifiedItemCount: Int,
    val unverifiedItemCount: Int,
    val totalQuantity: Int,
    val budgetLimitAtSave: Double? = null
)

@Entity(
    tableName = "shopping_session_items",
    foreignKeys = [
        ForeignKey(
            entity = ShoppingSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["sessionId"])]
)
data class ShoppingSessionItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val name: String,
    val mrp: Double?,
    val quantity: Int,
    val lineTotal: Double?,
    val isPriceVerified: Boolean,
    val wasMrpVisible: Boolean,
    val categoryGroup: String
)

data class ShoppingSessionWithItems(
    @Embedded val session: ShoppingSessionEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "sessionId"
    )
    val items: List<ShoppingSessionItemEntity>
)
