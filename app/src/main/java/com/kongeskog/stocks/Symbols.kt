package com.kongeskog.stocks

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** Every listed symbol, searched on the phone. A copy ships in the app so search works offline at once. */
object Symbols {
    @Volatile
    private var list: List<Entry>? = null

    suspend fun all(c: Context): List<Entry> = list ?: withContext(Dispatchers.IO) {
        val text = try {
            if (Disk.symbols.exists()) Disk.symbols.readText() else c.assets.open("symbols.tsv").bufferedReader().use { it.readText() }
        } catch (e: IOException) {
            ""
        }
        parse(text).also { list = it }
    }

    /** Fetches the list again when the copy in use (saved, or the one shipped with the app) is a month old. */
    suspend fun refreshIfOld(c: Context) {
        val since = if (Disk.symbols.exists()) Disk.symbols.lastModified()
        else c.packageManager.getPackageInfo(c.packageName, 0).lastUpdateTime
        if (all(c).isNotEmpty() && nowSeconds() - since / 1000 < Fresh.SYMBOLS_AGE) return
        try {
            val fresh = Providers.assets()
            if (fresh.size < 1000) return // a truncated reply must not replace a good list
            withContext(Dispatchers.IO) { Disk.write(Disk.symbols, format(fresh)) }
            list = fresh
        } catch (e: IOException) {
        } catch (e: ApiError) {
        }
    }

    fun format(entries: List<Entry>) = entries.joinToString("\n") { "${it.symbol}\t${it.name}" }

    fun parse(text: String): List<Entry> = text.lineSequence().mapNotNull { line ->
        val tab = line.indexOf('\t')
        if (tab <= 0) null else Entry(line.substring(0, tab), line.substring(tab + 1))
    }.toList()

    private val suffix = Regex(
        "\\s+(Class [A-Z] )?(Common Stock|Common Shares|Ordinary Shares|American Depositary Shares|Capital Stock)\\b.*$",
        RegexOption.IGNORE_CASE,
    )

    /** "Apple Inc. Common Stock" is just "Apple Inc." on a narrow screen. */
    fun cleanName(name: String): String = name.replace(suffix, "").trim().trimEnd(',')

    /** Best matches first: the exact symbol, symbols starting with the query, then company names. */
    fun search(entries: List<Entry>, query: String, limit: Int = 40): List<Entry> {
        val q = query.trim().uppercase()
        if (q.isEmpty()) return emptyList()
        fun rank(e: Entry): Int {
            val name = e.name.uppercase()
            return when {
                e.symbol == q -> 0
                e.symbol.startsWith(q) -> 1
                name.startsWith(q) -> 2
                name.contains(" $q") -> 3
                q.length >= 3 && name.contains(q) -> 4
                else -> -1
            }
        }
        return entries.mapNotNull { e -> rank(e).takeIf { it >= 0 }?.let { it to e } }
            .sortedWith(compareBy({ it.first }, { it.second.symbol.length }, { it.second.symbol }))
            .take(limit).map { it.second }
    }
}
