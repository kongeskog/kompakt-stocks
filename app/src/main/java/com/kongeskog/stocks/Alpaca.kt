package com.kongeskog.stocks

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** `optString` turns JSON null into the string "null". */
fun JSONObject.str(name: String): String? = if (isNull(name)) null else optString(name)
fun JSONObject.num(name: String): Double? = if (isNull(name)) null else optDouble(name).takeIf { !it.isNaN() }

/** Prices, bars, the symbol list and the trading calendar. Everything is asked for 15 minutes late. */
object Alpaca {
    private const val DATA = "https://data.alpaca.markets"
    private const val TRADING = "https://paper-api.alpaca.markets"
    private val headers
        get() = mapOf(
            "APCA-API-KEY-ID" to Store.keyId,
            "APCA-API-SECRET-KEY" to Store.secret,
        )

    /** Full-market delayed quotes if the plan allows them, otherwise the single-venue feed. */
    @Volatile
    private var quoteFeed = "delayed_sip"

    suspend fun quotes(symbols: List<String>, inSession: Boolean): Map<String, Quote> = withContext(Dispatchers.IO) {
        fun fetch() = Http.get("$DATA/v2/stocks/snapshots?symbols=${enc(symbols.joinToString(","))}&feed=$quoteFeed", headers)
        val body = try {
            fetch()
        } catch (e: ApiError) {
            if (quoteFeed == "iex" || e.code !in listOf(400, 403, 422)) throw e
            quoteFeed = "iex"
            fetch()
        }
        parseSnapshots(body, inSession)
    }

    suspend fun bars(symbols: List<String>, series: Series, start: Long): Map<String, List<Bar>> =
        withContext(Dispatchers.IO) {
            val out = HashMap<String, MutableList<Bar>>()
            var end = ""
            var token: String? = null
            while (true) {
                val url = "$DATA/v2/stocks/bars?symbols=${enc(symbols.joinToString(","))}" +
                    "&timeframe=${series.timeframe}&start=${Instant.ofEpochSecond(start)}$end" +
                    "&limit=10000&adjustment=split&feed=sip&sort=asc" +
                    (token?.let { "&page_token=${enc(it)}" } ?: "")
                val body = try {
                    Http.get(url, headers)
                } catch (e: ApiError) {
                    // The free plan refuses full-market data newer than 15 minutes: ask for older, once.
                    if (end.isNotEmpty() || e.code !in listOf(403, 422)) throw e
                    end = "&end=${Instant.ofEpochSecond(System.currentTimeMillis() / 1000 - 20 * 60)}"
                    continue
                }
                token = parseBars(body, out) ?: break
            }
            out
        }

    suspend fun calendar(fromDay: Long, toDay: Long): List<Session> = withContext(Dispatchers.IO) {
        parseCalendar(
            Http.get("$TRADING/v2/calendar?start=${LocalDate.ofEpochDay(fromDay)}&end=${LocalDate.ofEpochDay(toDay)}", headers)
        )
    }

    suspend fun assets(): List<Entry> = withContext(Dispatchers.IO) {
        parseAssets(Http.get("$TRADING/v2/assets?status=active&asset_class=us_equity", headers))
    }

    /**
     * In a session the price is the latest trade. Outside one it is the session's official close,
     * because the latest trade may be an after-hours print.
     */
    fun parseSnapshots(body: String, inSession: Boolean): Map<String, Quote> {
        val root = JSONObject(body).let { it.optJSONObject("snapshots") ?: it }
        val out = HashMap<String, Quote>()
        for (symbol in root.keys()) {
            val s = root.optJSONObject(symbol) ?: continue
            val day = s.optJSONObject("dailyBar") ?: continue
            val close = day.num("c") ?: continue
            val trade = s.optJSONObject("latestTrade")?.num("p")
            out[symbol] = Quote(
                price = if (inSession) trade ?: close else close,
                prevClose = s.optJSONObject("prevDailyBar")?.num("c") ?: day.num("o") ?: close,
                open = day.num("o") ?: close,
                high = day.num("h") ?: close,
                low = day.num("l") ?: close,
                volume = day.optLong("v"),
                day = marketDay(Instant.parse(day.getString("t")).epochSecond),
            )
        }
        return out
    }

    /** Adds one page of bars to [into] and returns the token for the next page, if any. */
    fun parseBars(body: String, into: MutableMap<String, MutableList<Bar>>): String? {
        val root = JSONObject(body)
        val bars = root.optJSONObject("bars")
        if (bars != null) for (symbol in bars.keys()) {
            val a = bars.optJSONArray(symbol) ?: continue
            val list = into.getOrPut(symbol) { ArrayList(a.length()) }
            for (i in 0 until a.length()) {
                val b = a.getJSONObject(i)
                list += Bar(
                    Instant.parse(b.getString("t")).epochSecond,
                    b.getDouble("o"), b.getDouble("h"), b.getDouble("l"), b.getDouble("c"), b.optLong("v"),
                )
            }
        }
        return root.str("next_page_token")?.takeIf { it.isNotEmpty() }
    }

    fun parseCalendar(body: String): List<Session> {
        val a = JSONArray(body)
        return List(a.length()) {
            val o = a.getJSONObject(it)
            val date = LocalDate.parse(o.getString("date"))
            fun at(field: String) = date.atTime(LocalTime.parse(o.getString(field))).atZone(MarketZone).toEpochSecond()
            Session(date.toEpochDay(), at("open"), at("close"))
        }
    }

    /** Exchange-listed, tradable symbols only: over-the-counter names have no full-market bars. */
    fun parseAssets(body: String): List<Entry> {
        val a = JSONArray(body)
        val out = ArrayList<Entry>(a.length())
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            if (!o.optBoolean("tradable") || o.str("exchange") == "OTC" || o.str("status") != "active") continue
            val symbol = o.str("symbol") ?: continue
            out += Entry(symbol, Symbols.cleanName(o.str("name").orEmpty()))
        }
        return out.sortedBy { it.symbol }
    }
}
