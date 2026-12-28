package com.branischweiger.wspf

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Проверка новой версии через GitHub Releases (публичный API, без ключа).
 * Ничего не скачивает — только читает тег последнего релиза и сравнивает
 * с текущей версией. Страница релиза открывается в браузере отдельно.
 *
 * Любые сетевые ошибки (нет сети, API недоступен, лимит запросов) молча
 * означают «обновлений нет» — пользователь об этом не уведомляется.
 */
object UpdateChecker {

    private const val API_URL =
        "https://api.github.com/repos/branischweiger/wspf/releases/latest"

    /** Страница последнего релиза — открывается в браузере по тапу. */
    const val RELEASES_PAGE = "https://github.com/branischweiger/wspf/releases/latest"

    /** Все релизы сразу (у проекта их мало — одна страница, per_page=100). */
    private const val RELEASES_API_URL =
        "https://api.github.com/repos/branischweiger/wspf/releases?per_page=100"

    /**
     * Возвращает тег более новой версии (например, "0.2a") или null,
     * если новее не чего нет / проверить не удалось. Вызывать не из main-потока.
     */
    fun checkLatestVersion(currentVersion: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(API_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5_000
                readTimeout = 5_000
                requestMethod = "GET"
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "wspf-app")
            }
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
            val json = conn.inputStream.bufferedReader().use { it.readText() }
            val tag = JSONObject(json).optString("tag_name").trim().removePrefix("v")
            if (tag.isNotEmpty() && isNewer(tag, currentVersion)) tag else null
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Суммарное число скачиваний ВСЕХ APK всех релизов (download_count
     * каждого ассета каждого релиза — то, что показывает бейдж shields.io
     * /total). null — не удалось получить (нет сети / лимит API).
     * Вызывать не из main-потока.
     */
    fun fetchTotalDownloads(): Int? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(RELEASES_API_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5_000
                readTimeout = 5_000
                requestMethod = "GET"
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "wspf-app")
            }
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
            val releases = JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
            var sum = 0
            for (i in 0 until releases.length()) {
                val assets = releases.optJSONObject(i)?.optJSONArray("assets") ?: continue
                for (j in 0 until assets.length()) {
                    sum += assets.optJSONObject(j)?.optInt("download_count", 0) ?: 0
                }
            }
            sum
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    /** "0.2" > "0.1a"; "0.2a" > "0.2"; числа сравниваются по частям, суффикс — строкой. */
    internal fun isNewer(candidate: String, current: String): Boolean {
        val (cn, cs) = parse(candidate)
        val (un, us) = parse(current)
        for (i in 0 until maxOf(cn.size, un.size)) {
            val a = cn.getOrElse(i) { 0 }
            val b = un.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return cs > us
    }

    private fun parse(v: String): Pair<List<Int>, String> {
        val m = Regex("^(\\d+(?:\\.\\d+)*)(.*)$").find(v.trim()) ?: return emptyList<Int>() to v
        return m.groupValues[1].split('.').mapNotNull { it.toIntOrNull() } to m.groupValues[2]
    }
}