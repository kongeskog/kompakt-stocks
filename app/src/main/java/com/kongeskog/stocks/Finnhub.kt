package com.kongeskog.stocks

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Fundamentals only. Without a key the app simply has none to show. */
object Finnhub {
    private const val BASE = "https://finnhub.io/api/v1"
    val enabled get() = BuildConfig.FINNHUB_KEY.isNotEmpty()

    suspend fun fundamentals(symbol: String): Fundamentals? = withContext(Dispatchers.IO) {
        if (!enabled) return@withContext null
        val key = BuildConfig.FINNHUB_KEY
        val profile = Http.get("$BASE/stock/profile2?symbol=${enc(symbol)}&token=$key")
        val metric = Http.get("$BASE/stock/metric?symbol=${enc(symbol)}&metric=all&token=$key")
        parse(profile, metric)
    }

    /** Funds answer with empty objects, which gives an empty result rather than an error. */
    fun parse(profile: String, metric: String): Fundamentals {
        val p = JSONObject(profile)
        val m = JSONObject(metric).optJSONObject("metric") ?: JSONObject()
        fun first(vararg names: String) = names.firstNotNullOfOrNull { m.num(it) }
        return Fundamentals(
            // Share count and market cap come in millions.
            shares = p.num("shareOutstanding")?.takeIf { it > 0 }?.times(1e6),
            eps = first("epsTTM", "epsInclExtraItemsTTM", "epsBasicExclExtraItemsTTM", "epsAnnual"),
            dividend = first("dividendPerShareTTM", "dividendPerShareAnnual"),
            marketCap = (p.num("marketCapitalization") ?: m.num("marketCapitalization"))?.takeIf { it > 0 }?.times(1e6),
            pe = first("peTTM", "peInclExtraTTM", "peBasicExclExtraTTM", "peAnnual"),
            yieldPercent = first("dividendYieldIndicatedAnnual", "currentDividendYieldTTM"),
            industry = p.str("finnhubIndustry")?.takeIf { it.isNotBlank() && it != "N/A" },
        )
    }
}

/** The app's one data source: prices from Alpaca, fundamentals from Finnhub. */
object Providers : MarketData {
    override suspend fun quotes(symbols: List<String>, inSession: Boolean) = Alpaca.quotes(symbols, inSession)
    override suspend fun bars(symbols: List<String>, series: Series, start: Long) = Alpaca.bars(symbols, series, start)
    override suspend fun fundamentals(symbol: String) = Finnhub.fundamentals(symbol)
    override suspend fun assets() = Alpaca.assets()
    override suspend fun calendar(fromDay: Long, toDay: Long) = Alpaca.calendar(fromDay, toDay)
}
