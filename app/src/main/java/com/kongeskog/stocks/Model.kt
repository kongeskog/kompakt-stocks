package com.kongeskog.stocks

import java.time.Instant
import java.time.ZoneId

/** The exchange's zone: sessions and bar dates are worked out here, then shown in the phone's zone. */
val MarketZone: ZoneId = ZoneId.of("America/New_York")

/** Epoch day in the exchange's zone for a time in epoch seconds. */
fun marketDay(epochSeconds: Long): Long =
    Instant.ofEpochSecond(epochSeconds).atZone(MarketZone).toLocalDate().toEpochDay()

/** What is stored per symbol. Six chart ranges are cut from these three. */
enum class Series(val timeframe: String, val file: String) {
    INTRADAY("5Min", "intraday"),
    DAILY("1Day", "daily"),
    WEEKLY("1Week", "weekly"),
}

enum class Range(val label: String, val series: Series, val live: Int) {
    DAY("1D", Series.INTRADAY, R.string.range_today),
    WEEK("1W", Series.INTRADAY, R.string.range_past_week),
    MONTH("1M", Series.DAILY, R.string.range_past_month),
    QUARTER("3M", Series.DAILY, R.string.range_past_3_months),
    YTD("YTD", Series.DAILY, R.string.range_ytd),
    YEAR("1Y", Series.DAILY, R.string.range_past_year),
    FIVE_YEARS("5Y", Series.WEEKLY, R.string.range_past_5_years),
}

/** [t] is the bar's start in epoch seconds. */
class Bar(val t: Long, val o: Double, val h: Double, val l: Double, val c: Double, val v: Long)

/** The latest session's figures. [day] is that session's epoch day in the exchange's zone. */
data class Quote(
    val price: Double,
    val prevClose: Double,
    val open: Double,
    val high: Double,
    val low: Double,
    val volume: Long,
    val day: Long,
)

/**
 * Raw inputs rather than ratios, so market cap, P/E and yield follow the saved price. The provider's
 * own ratios are kept as a fallback for when an input is missing.
 */
data class Fundamentals(
    val shares: Double? = null,
    val eps: Double? = null,
    val dividend: Double? = null,
    val marketCap: Double? = null,
    val pe: Double? = null,
    val yieldPercent: Double? = null,
    val industry: String? = null,
) {
    val empty get() = shares == null && eps == null && marketCap == null && pe == null && industry == null

    fun marketCap(price: Double?): Double? = if (shares != null && price != null) shares * price else marketCap
    fun pe(price: Double?): Double? = when {
        eps != null && eps <= 0 -> null // no meaningful ratio on a loss
        eps != null && price != null -> price / eps
        else -> pe
    }
    fun yieldPercent(price: Double?): Double? =
        if (dividend != null && price != null && price > 0) dividend / price * 100 else yieldPercent
}

/** One regular trading session; [open] and [close] in epoch seconds, [day] as in [marketDay]. */
data class Session(val day: Long, val open: Long, val close: Long)

data class Entry(val symbol: String, val name: String)

/** A value with the time it was fetched, in epoch seconds. */
class Stored<T>(val value: T, val fetchedAt: Long)

/** Everything a detail screen shows for one symbol, as last saved. */
class SymbolData(
    val quote: Stored<Quote>? = null,
    val intraday: Stored<List<Bar>>? = null,
    val daily: Stored<List<Bar>>? = null,
    val weekly: Stored<List<Bar>>? = null,
    val fundamentals: Stored<Fundamentals>? = null,
) {
    fun bars(series: Series) = when (series) {
        Series.INTRADAY -> intraday
        Series.DAILY -> daily
        Series.WEEKLY -> weekly
    }
    val empty get() = quote == null && intraday == null && daily == null && weekly == null
}

/** The seam between the app and its providers: swap the implementation to change data source. */
interface MarketData {
    suspend fun quotes(symbols: List<String>, inSession: Boolean): Map<String, Quote>
    suspend fun bars(symbols: List<String>, series: Series, start: Long): Map<String, List<Bar>>
    suspend fun fundamentals(symbol: String): Fundamentals?
    suspend fun assets(): List<Entry>
    suspend fun calendar(fromDay: Long, toDay: Long): List<Session>
}
