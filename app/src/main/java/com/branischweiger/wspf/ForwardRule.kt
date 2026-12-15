package com.branischweiger.wspf

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

data class ForwardRule(
    val id: Long,
    val name: String,
    val localPort: Int,
    val externalPort: Int,
)

/**
 * Хранилище правил проброса (SharedPreferences, JSON-массив).
 * Новый ключ forward_rules: [{"id":…,"localPort":…,"externalPort":…}, …].
 * Старый одиночный ключ forward_rule мигрирует в список при первой загрузке.
 */
class RuleStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("rules", Context.MODE_PRIVATE)

    private val _rules = MutableStateFlow(load())
    val rules: StateFlow<List<ForwardRule>> = _rules.asStateFlow()

    /** Заменяет весь список правил (UI отдаёт только полностью валидные). */
    fun save(rules: List<ForwardRule>) {
        val normalized = rules.distinctBy { it.id }
        if (normalized == _rules.value) return
        _rules.value = normalized
        persist()
    }

    private fun load(): List<ForwardRule> {
        prefs.getString(KEY, null)?.let { return parseArray(it) }
        // миграция со старого формата одного правила
        val old = prefs.getString(OLD_KEY, null) ?: return emptyList()
        val migrated = parseSingle(old)
        if (migrated.isNotEmpty()) {
            prefs.edit()
                .putString(KEY, toJson(migrated))
                .remove(OLD_KEY)
                .apply()
        }
        return migrated
    }

    private fun persist() {
        val list = _rules.value
        if (list.isEmpty()) {
            prefs.edit().remove(KEY).apply()
            return
        }
        prefs.edit().putString(KEY, toJson(list)).apply()
    }

    private fun toJson(rules: List<ForwardRule>): String {
        val arr = JSONArray()
        rules.forEach { r ->
            arr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("name", r.name)
                    .put("localPort", r.localPort)
                    .put("externalPort", r.externalPort),
            )
        }
        return arr.toString()
    }

    private fun parseArray(raw: String): List<ForwardRule> = runCatching {
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            ForwardRule(
                id = o.getLong("id"),
                name = o.optString("name", ""),
                localPort = o.getInt("localPort"),
                externalPort = o.getInt("externalPort"),
            )
        }
    }.getOrDefault(emptyList())

    private fun parseSingle(raw: String): List<ForwardRule> = runCatching {
        val o = JSONObject(raw)
        listOf(
            ForwardRule(
                id = o.getLong("id"),
                name = o.optString("name", ""),
                localPort = o.getInt("localPort"),
                externalPort = o.getInt("externalPort"),
            ),
        )
    }.getOrDefault(emptyList())

    private companion object {
        const val KEY = "forward_rules"
        const val OLD_KEY = "forward_rule"
    }
}