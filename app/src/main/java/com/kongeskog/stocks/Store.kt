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

    var watchlist by mutableStateOf(listOf<Entry>())
        private set

    /** The chart range last chosen, kept across stocks and launches. */
    var range by mutableStateOf(Range.DAY)
        private set

    /** Alpaca keys typed into settings; empty if none were. */
    var alpacaKey by mutableStateOf("")
        private set
    var alpacaSecret by mutableStateOf("")
        private set
    /** What requests are sent with: the keys from settings, or failing that the ones the build came with. */
    val keyId get() = alpacaKey.ifBlank { BuildConfig.ALPACA_KEY }
    val secret get() = alpacaSecret.ifBlank { BuildConfig.ALPACA_SECRET }
    val hasKeys get() = keyId.isNotBlank() && secret.isNotBlank()

    fun saveKeys(key: String, secret: String) {
        alpacaKey = key.trim()
        alpacaSecret = secret.trim()
        prefs.edit().putString("alpaca_key", alpacaKey).putString("alpaca_secret", alpacaSecret).apply()
    }

    fun choose(r: Range) {
        range = r
        prefs.edit().putString("range", r.name).apply()
    }

    fun init(c: Context) {
        prefs = c.getSharedPreferences("stocks", Context.MODE_PRIVATE)
        alpacaKey = prefs.getString("alpaca_key", "").orEmpty()
        alpacaSecret = prefs.getString("alpaca_secret", "").orEmpty()
        range = Range.entries.firstOrNull { it.name == prefs.getString("range", null) } ?: Range.DAY
        watchlist = try {
            val a = JSONArray(prefs.getString("watchlist", "[]"))
            List(a.length()) { a.getJSONObject(it).let { o -> Entry(o.getString("s"), o.getString("n")) } }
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

    fun move(symbol: String, by: Int) {
        val i = watchlist.indexOfFirst { it.symbol == symbol }
        val j = i + by
        if (i < 0 || j !in watchlist.indices) return
        save(watchlist.toMutableList().apply { add(j, removeAt(i)) })
    }
}
