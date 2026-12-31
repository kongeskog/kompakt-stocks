package com.kongeskog.stocks

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

/** `optString` turns JSON null into the string "null". */
fun JSONObject.str(name: String): String? = if (isNull(name)) null else optString(name)
fun JSONObject.num(name: String): Double? = if (isNull(name)) null else optDouble(name).takeIf { !it.isNaN() }

/** Market data through the self-hosted OpenBB Platform API. */
object OpenBB {
    private val base get() = Store.openbbUrl.trimEnd('/').ifEmpty { Store.DEFAULT_OPENBB }
    private const val PROVIDER = "yfinance"

    suspend fun search(query: String, etfsOnly: Boolean = false, limit: Int = 40): List<Entry> =
        withContext(Dispatchers.IO) {
            val q = query.trim()
            if (q.isEmpty() || base.isEmpty()) return@withContext emptyList()
            val body = Http.get("${base}/api/v1/equity/search?query=${enc(q)}&provider=$PROVIDER")
            parseSearch(body, etfsOnly)
        }

    fun parseSearch(body: String, etfsOnly: Boolean = false): List<Entry> {
        val a = JSONObject(body).optJSONArray("results") ?: return emptyList()
        val out = ArrayList<Entry>()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            if (etfsOnly && o.str("asset_type")?.uppercase() != "ETF") continue
            val symbol = o.str("symbol")?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val name = o.str("name") ?: symbol
            out += Entry(symbol, name)
        }
        return out
    }

    suspend fun quotes(symbols: List<String>, inSession: Boolean): Map<String, Quote> =
        withContext(Dispatchers.IO) {
            val out = HashMap<String, Quote>()
            if (base.isEmpty()) return@withContext out
            for (sym in symbols) {
                try {
                    val body = Http.get("${base}/api/v1/equity/price/quote?symbol=${enc(sym)}&provider=$PROVIDER")
                    parseQuotes(body).forEach { (s, q) -> out[s] = q }
                } catch (e: Exception) { }
            }
            out
        }

    fun parseQuotes(body: String): Map<String, Quote> {
        val a = JSONObject(body).optJSONArray("results") ?: return emptyMap()
        val out = HashMap<String, Quote>()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            val sym = o.str("symbol")?.trim()?.uppercase() ?: continue
            val price = o.num("last_price") ?: o.num("close") ?: continue
            val prev = o.num("prev_close") ?: price
            out[sym] = Quote(
                price = price, prevClose = prev,
                open = o.num("open") ?: price, high = o.num("high") ?: price, low = o.num("low") ?: price,
                volume = o.optLong("volume", 0), day = marketDay(nowSeconds()),
            )
        }
        return out
    }

    suspend fun bars(symbols: List<String>, series: Series, start: Long): Map<String, List<Bar>> =
        withContext(Dispatchers.IO) {
            val out = HashMap<String, List<Bar>>()
            if (base.isEmpty()) return@withContext out
            val interval = when (series) {
                Series.INTRADAY -> "5m"
                Series.DAILY -> "1d"
                Series.WEEKLY -> "1wk"
            }
            val from = LocalDate.ofEpochDay(start / 86400).toString()
            for (sym in symbols) {
                try {
                    val body = Http.get("${base}/api/v1/equity/price/historical?symbol=${enc(sym)}&provider=$PROVIDER&interval=$interval&start_date=$from")
                    out[sym] = if (series == Series.INTRADAY) parseIntraday(body) else parseDaily(body)
                } catch (e: Exception) {
                    out[sym] = emptyList()
                }
            }
            out
        }

    private fun parseDaily(body: String): List<Bar> {
        val a = JSONObject(body).optJSONArray("results") ?: return emptyList()
        val out = ArrayList<Bar>(a.length())
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            val date = o.str("date") ?: continue
            val c = o.num("close") ?: continue
            val t = try {
                LocalDate.parse(date.take(10)).atTime(12, 0).toEpochSecond(ZoneOffset.UTC)
            } catch (e: Exception) { continue }
            out += Bar(t, o.num("open") ?: c, o.num("high") ?: c, o.num("low") ?: c, c, o.optLong("volume", 0))
        }
        return out.sortedBy { it.t }
    }

    private fun parseIntraday(body: String): List<Bar> {
        val a = JSONObject(body).optJSONArray("results") ?: return emptyList()
        val out = ArrayList<Bar>(a.length())
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            val date = o.str("date") ?: continue
            val c = o.num("close") ?: continue
            val t = try {
                LocalDateTime.parse(date.take(19)).atZone(MarketZone).toEpochSecond()
            } catch (e: Exception) { continue }
            out += Bar(t, o.num("open") ?: c, o.num("high") ?: c, o.num("low") ?: c, c, o.optLong("volume", 0))
        }
        return out.sortedBy { it.t }
    }

    suspend fun etfHoldings(symbol: String): List<Entry> = withContext(Dispatchers.IO) {
        if (base.isEmpty()) return@withContext emptyList()
        val body = Http.get("${base}/api/v1/etf/holdings?symbol=${enc(symbol)}&provider=fmp")
        parseHoldings(body)
    }

    fun parseHoldings(body: String, limit: Int = 50): List<Entry> {
        val a = JSONObject(body).optJSONArray("results") ?: return emptyList()
        val ranked = ArrayList<Pair<Double, Entry>>()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            val sym = (o.str("symbol") ?: o.str("ticker") ?: o.str("name"))?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val name = (o.str("name") ?: o.str("holding_name") ?: sym).trim()
            val w = o.num("weight") ?: o.num("weight_percent") ?: 0.0
            ranked += w to Entry(sym, name)
        }
        return ranked.sortedByDescending { it.first }.take(limit).map { it.second }
    }

    suspend fun calendar(fromDay: Long, toDay: Long): List<Session> = withContext(Dispatchers.IO) {
        val out = ArrayList<Session>()
        for (d in fromDay..toDay) {
            val date = LocalDate.ofEpochDay(d)
            if (date.dayOfWeek.value >= 6) continue
            out += Session(d, date.atTime(9, 30).atZone(MarketZone).toEpochSecond(), date.atTime(16, 0).atZone(MarketZone).toEpochSecond())
        }
        out
    }
}

object Providers : MarketData {
    override suspend fun quotes(symbols: List<String>, inSession: Boolean) = OpenBB.quotes(symbols, inSession)
    override suspend fun bars(symbols: List<String>, series: Series, start: Long) = OpenBB.bars(symbols, series, start)
    override suspend fun fundamentals(symbol: String): Fundamentals? = null
    override suspend fun assets(): List<Entry> = emptyList()
    override suspend fun calendar(fromDay: Long, toDay: Long) = OpenBB.calendar(fromDay, toDay)
}
