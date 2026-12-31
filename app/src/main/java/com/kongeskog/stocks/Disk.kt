package com.kongeskog.stocks

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** What the watchlist shows, saved whole so the first frame is complete. */
class Board(val quotes: Map<String, Quote>, val sparks: Map<String, FloatArray>, val fetchedAt: Long)

/**
 * Plain files under filesDir, which Android never purges: this is the offline copy, not a cache.
 * Bars are one line each (`t,o,h,l,c,v`) under a first line holding the fetch time.
 */
object Disk {
    private lateinit var root: File

    fun init(c: Context) {
        root = c.filesDir
        File(root, "sym").mkdirs()
    }

    val symbols get() = File(root, "symbols.tsv")
    val etfs get() = File(root, "etfs.tsv")

    private fun dir(symbol: String) = File(root, "sym/" + symbol.replace(Regex("[^A-Za-z0-9]"), "_"))

    /** Write beside the target, then rename, so a killed process can't leave half a file. */
    fun write(f: File, text: String) {
        f.parentFile?.mkdirs()
        val tmp = File(f.parentFile, "${f.name}.${Thread.currentThread().id}.tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(f)) tmp.delete()
    }

    private fun read(f: File): String? = try {
        f.readText()
    } catch (e: Exception) {
        null // missing or unreadable: same as never saved
    }

    fun writeBars(symbol: String, series: Series, bars: List<Bar>, fetchedAt: Long) {
        val sb = StringBuilder(bars.size * 48).append(fetchedAt).append('\n')
        bars.forEach { b ->
            sb.append(b.t).append(',').append(b.o).append(',').append(b.h).append(',')
                .append(b.l).append(',').append(b.c).append(',').append(b.v).append('\n')
        }
        write(File(dir(symbol), "${series.file}.txt"), sb.toString())
    }

    fun readBars(symbol: String, series: Series): Stored<List<Bar>>? = try {
        File(dir(symbol), "${series.file}.txt").bufferedReader().use { r ->
            val at = r.readLine().toLong()
            val bars = ArrayList<Bar>()
            r.forEachLine { line ->
                val p = line.split(',')
                if (p.size == 6) bars += Bar(p[0].toLong(), p[1].toDouble(), p[2].toDouble(), p[3].toDouble(), p[4].toDouble(), p[5].toLong())
            }
            Stored(bars, at)
        }
    } catch (e: Exception) {
        null
    }

    /** Just the fetch time, without parsing the bars. */
    fun barsAt(symbol: String, series: Series): Long? = try {
        File(dir(symbol), "${series.file}.txt").bufferedReader().use { it.readLine().toLong() }
    } catch (e: Exception) {
        null
    }

    private fun Quote.json() = JSONObject().put("p", price).put("pc", prevClose).put("o", open)
        .put("h", high).put("l", low).put("v", volume).put("d", day)

    private fun quote(o: JSONObject) = Quote(
        o.getDouble("p"), o.getDouble("pc"), o.getDouble("o"), o.getDouble("h"), o.getDouble("l"), o.getLong("v"), o.getLong("d"),
    )

    fun writeQuote(symbol: String, q: Quote, fetchedAt: Long) =
        write(File(dir(symbol), "quote.json"), q.json().put("at", fetchedAt).toString())

    fun readQuote(symbol: String): Stored<Quote>? = try {
        val o = JSONObject(File(dir(symbol), "quote.json").readText())
        Stored(quote(o), o.getLong("at"))
    } catch (e: Exception) {
        null
    }

    fun writeFundamentals(symbol: String, f: Fundamentals, fetchedAt: Long) {
        val o = JSONObject().put("at", fetchedAt)
        f.shares?.let { o.put("shares", it) }
        f.eps?.let { o.put("eps", it) }
        f.dividend?.let { o.put("dividend", it) }
        f.marketCap?.let { o.put("cap", it) }
        f.pe?.let { o.put("pe", it) }
        f.yieldPercent?.let { o.put("yield", it) }
        f.industry?.let { o.put("industry", it) }
        write(File(dir(symbol), "fund.json"), o.toString())
    }

    fun readFundamentals(symbol: String): Stored<Fundamentals>? = try {
        val o = JSONObject(File(dir(symbol), "fund.json").readText())
        Stored(
            Fundamentals(o.num("shares"), o.num("eps"), o.num("dividend"), o.num("cap"), o.num("pe"), o.num("yield"), o.str("industry")),
            o.getLong("at"),
        )
    } catch (e: Exception) {
        null
    }

    fun load(symbol: String) = SymbolData(
        readQuote(symbol),
        readBars(symbol, Series.INTRADAY),
        readBars(symbol, Series.DAILY),
        readBars(symbol, Series.WEEKLY),
        readFundamentals(symbol),
    )

    fun writeBoard(b: Board) {
        val quotes = JSONObject()
        b.quotes.forEach { (s, q) -> quotes.put(s, q.json()) }
        val sparks = JSONObject()
        b.sparks.forEach { (s, a) -> sparks.put(s, JSONArray().apply { a.forEach { put(it.toDouble()) } }) }
        write(File(root, "board.json"), JSONObject().put("at", b.fetchedAt).put("quotes", quotes).put("sparks", sparks).toString())
    }

    fun readBoard(): Board? = try {
        val o = JSONObject(File(root, "board.json").readText())
        val q = o.getJSONObject("quotes")
        val s = o.getJSONObject("sparks")
        Board(
            q.keys().asSequence().associateWith { quote(q.getJSONObject(it)) },
            s.keys().asSequence().associateWith { k -> s.getJSONArray(k).let { a -> FloatArray(a.length()) { a.getDouble(it).toFloat() } } },
            o.getLong("at"),
        )
    } catch (e: Exception) {
        null
    }

    fun writeCalendar(sessions: List<Session>, fetchedAt: Long) =
        write(File(root, "calendar.txt"), sessions.joinToString("\n", "$fetchedAt\n") { "${it.day},${it.open},${it.close}" })

    fun readCalendar(): Stored<List<Session>>? = try {
        val lines = File(root, "calendar.txt").readLines()
        Stored(lines.drop(1).map { it.split(',') }.map { Session(it[0].toLong(), it[1].toLong(), it[2].toLong()) }, lines[0].toLong())
    } catch (e: Exception) {
        null
    }

    /** Drops saved data for symbols that are no longer wanted. */
    fun keepOnly(symbols: Collection<String>) {
        val keep = symbols.map { dir(it).name }.toSet()
        File(root, "sym").listFiles()?.forEach { if (it.name !in keep) it.deleteRecursively() }
    }
}
