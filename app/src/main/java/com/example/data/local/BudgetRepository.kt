package com.example.data.local

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

interface BudgetStore {
    val budgetLimit: StateFlow<Double?>
    fun setBudgetLimit(limit: Double?)
}

private const val PREFS_NAME = "smart_shopping_budget_prefs"
private const val KEY_BUDGET_LIMIT = "max_shopping_budget_inr"

class BudgetRepository(context: Context) : BudgetStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _budgetLimit = MutableStateFlow(readStoredLimit())
    override val budgetLimit: StateFlow<Double?> = _budgetLimit.asStateFlow()

    private fun readStoredLimit(): Double? {
        if (!prefs.contains(KEY_BUDGET_LIMIT)) return null
        val raw = prefs.getFloat(KEY_BUDGET_LIMIT, -1f).toDouble()
        return if (raw > 0.0) raw else null
    }

    override fun setBudgetLimit(limit: Double?) {
        if (limit == null || limit <= 0.0) {
            prefs.edit().remove(KEY_BUDGET_LIMIT).apply()
            _budgetLimit.value = null
        } else {
            prefs.edit().putFloat(KEY_BUDGET_LIMIT, limit.toFloat()).apply()
            _budgetLimit.value = limit
        }
    }
}
