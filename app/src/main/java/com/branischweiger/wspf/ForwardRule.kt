package com.branischweiger.wspf

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

data class ForwardRule(
    val id: Long,
    val localPort: Int,
    val externalPort: Int,
)

/**
 * Хранилище единственного правила проброса (SharedPreferences, JSON).
 */
class RuleStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("rules", Context.MODE_PRIVATE)

    private val _rule = MutableStateFlow(load())
    val rule: StateFlow<ForwardRule?> = _rule.asStateFlow()

    fun save(localPort: Int, externalPort: Int) {
        val old = _rule.value
        if (old != null && old.localPort == localPort && old.externalPort == externalPort) return
        _rule.value = ForwardRule(
            id = old?.id ?: System.currentTimeMillis(),
            localPort = localPort,
            externalPort = externalPort,
        )
        persist()
    }

    private fun load(): ForwardRule? {
        val raw = prefs.getString(KEY, null) ?: return null
        return runCatching {
            val o = JSONObject(raw)
            ForwardRule(
                id = o.getLong("id"),
                localPort = o.getInt("localPort"),
                externalPort = o.getInt("externalPort"),
            )
        }.getOrNull()
    }

    private fun persist() {
        val r = _rule.value ?: run {
            prefs.edit().remove(KEY).apply()
            return
        }
        val o = JSONObject()
            .put("id", r.id)
            .put("localPort", r.localPort)
            .put("externalPort", r.externalPort)
        prefs.edit().putString(KEY, o.toString()).apply()
    }

    private companion object {
        const val KEY = "forward_rule"
    }
}