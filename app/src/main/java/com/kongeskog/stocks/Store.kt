package com.kongeskog.stocks

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

/** The watchlist, in the user's order. */
object Store {
    const val MAX = 50
    private lateinit var prefs: SharedPreferences

    const val DEFAULT_OPENBB = ""

    var watchlist by mutableStateOf(listOf<Entry>())
        private set

    /** Base URL of the OpenBB Platform API, editable in Settings. */
    var openbbUrl by mutableStateOf(DEFAULT_OPENBB)
        private set

    fun saveOpenbbUrl(value: String) {
        openbbUrl = value.trim().trimEnd('/').ifEmpty { DEFAULT_OPENBB }
        prefs.edit().putString("openbb_url", openbbUrl).apply()
    }

    /** The chart range last chosen, kept across stocks and launches. */
    var range by mutableStateOf(Range.DAY)
        private set

    /** EODHD API key typed into settings; empty if none was. */
    var eodhdToken by mutableStateOf("")
        private set
    /** What requests are sent with: the key from settings, or failing that the one the build came with. */
    val token get() = eodhdToken.ifBlank { BuildConfig.EODHD_TOKEN }
    val hasKeys get() = token.isNotBlank()

    fun saveToken(value: String) {
        eodhdToken = value.trim()
        prefs.edit().putString("eodhd_token", eodhdToken).apply()
    }

    fun choose(r: Range) {
        range = r
        prefs.edit().putString("range", r.name).apply()
    }

    fun init(c: Context) {
        prefs = c.getSharedPreferences("stocks", Context.MODE_PRIVATE)
        eodhdToken = prefs.getString("eodhd_token", "").orEmpty()
        openbbUrl = prefs.getString("openbb_url", DEFAULT_OPENBB)?.trim()?.trimEnd('/')?.ifEmpty { DEFAULT_OPENBB } ?: DEFAULT_OPENBB
        range = Range.entries.firstOrNull { it.name == prefs.getString("range", null) } ?: Range.DAY
        watchlist = try {
            val a = JSONArray(prefs.getString("watchlist", "[]"))
            List(a.length()) { a.getJSONObject(it).let { o ->
                val s = o.getString("s")
                // Old EODHD symbols carried a .US suffix; OpenBB/Yahoo use plain US tickers.
                Entry(if (s.endsWith(".US")) s.dropLast(3) else s, o.getString("n"))
            } }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun save(list: List<Entry>) {
        watchlist = list
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("s", it.symbol).put("n", it.name)) }
        prefs.edit().putString("watchlist", a.toString()).apply()
    }

    fun has(symbol: String) = watchlist.any { it.symbol == symbol }
    val full get() = watchlist.size >= MAX

    fun add(e: Entry) {
        if (!has(e.symbol) && !full) save(watchlist + e)
    }

    fun remove(symbol: String) = save(watchlist.filter { it.symbol != symbol })

    /** Replaces the watchlist with the holdings chosen from an ETF. */
    fun replaceWith(list: List<Entry>) = save(list.take(MAX))

    fun move(symbol: String, by: Int) {
        val i = watchlist.indexOfFirst { it.symbol == symbol }
        val j = i + by
        if (i < 0 || j !in watchlist.indices) return
        save(watchlist.toMutableList().apply { add(j, removeAt(i)) })
    }
}
