package com.kongeskog.stocks

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

class Tick(val x: Float, val text: String)

/**
 * A chart ready to draw: points with x in 0..1 across the plot, the dotted baseline (the last close
 * before the window, which every range's change is measured from) and the axis labels.
 */
class ChartModel(
    val range: Range,
    val x: FloatArray,
    val price: DoubleArray,
    val time: LongArray,
    val baseline: Double,
    val yMin: Double,
    val yMax: Double,
    val lo: Int,
    val hi: Int,
    val ticks: List<Tick>,
    private val zone: ZoneId,
    private val h24: Boolean,
) {
    val last get() = price.size - 1

    /** 0 at the top of the plot, 1 at the bottom. */
    fun y(p: Double): Float = ((yMax - p) / (yMax - yMin)).toFloat()

    fun nearest(xFraction: Float): Int {
        var best = 0
        for (i in x.indices) if (abs(x[i] - xFraction) < abs(x[best] - xFraction)) best = i
        return best
    }

    /** Absolute and percentage change against the baseline. */
    fun change(p: Double): Pair<Double, Double> = (p - baseline) to (if (baseline != 0.0) (p - baseline) / baseline * 100 else 0.0)

    /** What the cursor is pointing at: a time within a day, otherwise a trading date. */
    fun label(i: Int): String = when (range) {
        Range.DAY -> clock(time[i], zone, h24)
        Range.WEEK -> Instant.ofEpochSecond(time[i]).atZone(zone).format(weekday) + " " + clock(time[i], zone, h24)
        Range.MONTH, Range.QUARTER, Range.YTD -> date(time[i]).format(dayMonth)
        Range.YEAR, Range.FIVE_YEARS -> date(time[i]).format(dayMonthYear)
    }
}

private val weekday = DateTimeFormatter.ofPattern("EEE", Locale.getDefault())
private val dayMonth = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
private val dayMonthYear = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())
private val month = DateTimeFormatter.ofPattern("MMM", Locale.getDefault())
private val hour24 = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
private val hour12 = DateTimeFormatter.ofPattern("h:mm", Locale.getDefault())

fun clock(epochSeconds: Long, zone: ZoneId, h24: Boolean): String =
    Instant.ofEpochSecond(epochSeconds).atZone(zone).format(if (h24) hour24 else hour12)

/** A bar's trading date. */
private fun date(epochSeconds: Long): LocalDate = LocalDate.ofEpochDay(marketDay(epochSeconds))

/** "Fri 27 Nov", for a session that isn't today's. */
fun sessionLabel(day: Long): String = LocalDate.ofEpochDay(day).let { it.format(weekday) + " " + it.format(dayMonth) }

private const val BAR = 5 * 60L

/** The calendar's session for [day], or the usual hours if the calendar doesn't reach it. */
private fun session(day: Long, sessions: List<Session>): Session = sessions.firstOrNull { it.day == day } ?: run {
    val d = LocalDate.ofEpochDay(day)
    Session(day, d.atTime(LocalTime.of(9, 30)).atZone(MarketZone).toEpochSecond(), d.atTime(LocalTime.of(16, 0)).atZone(MarketZone).toEpochSecond())
}

/** Returns null when there is nothing to draw for [range]. */
fun buildChart(range: Range, d: SymbolData, sessions: List<Session>, zone: ZoneId, h24: Boolean): ChartModel? {
    val xs = ArrayList<Float>()
    val ps = ArrayList<Double>()
    val ts = ArrayList<Long>()
    val ticks = ArrayList<Tick>()
    val baseline: Double
    val quote = d.quote

    if (range.series == Series.INTRADAY) {
        val byDay = d.intraday?.value.orEmpty().groupBy { marketDay(it.t) }.toSortedMap()
        val days = byDay.keys.toList().takeLast(if (range == Range.DAY) 1 else 5)
        if (days.isEmpty()) return null
        val n = days.size
        days.forEachIndexed { k, day ->
            val s = session(day, sessions)
            val length = (s.close - s.open).toFloat()
            fun add(t: Long, p: Double) {
                xs += (k + ((t - s.open) / length).coerceIn(0f, 1f)) / n
                ps += p
                ts += t
            }
            val bars = byDay.getValue(day)
            add(s.open, bars.first().o)
            bars.forEach { add(minOf(it.t + BAR, s.close), it.c) }
            // Once the data has reached the close, end on the official closing price.
            if (k == n - 1 && quote != null && quote.value.day == day && quote.fetchedAt - Fresh.DELAY >= s.close) {
                if (ts.last() >= s.close) ps[ps.size - 1] = quote.value.price else add(s.close, quote.value.price)
            }
            if (range == Range.WEEK) ticks += Tick((k + 0.5f) / n, LocalDate.ofEpochDay(day).format(weekday))
        }
        val first = days.first()
        baseline = d.daily?.value?.lastOrNull { marketDay(it.t) < first }?.c
            ?: quote?.value?.takeIf { range == Range.DAY && it.day == first }?.prevClose
            ?: ps.first()
        if (range == Range.DAY) {
            val s = session(first, sessions)
            ticks += Tick(0f, clock(s.open, zone, h24))
            // The whole hour nearest the middle of the session, in the phone's zone.
            val middle = (s.open + s.close) / 2
            val onHour = Instant.ofEpochSecond(middle + 1800).atZone(zone).withMinute(0).withSecond(0).toEpochSecond()
            ticks += Tick((onHour - s.open) / (s.close - s.open).toFloat(), clock(onHour, zone, h24))
            ticks += Tick(1f, clock(s.close, zone, h24))
        }
    } else {
        // Closes with the saved quote folded in as the newest point.
        class P(val day: Long, val t: Long, val c: Double)
        val all = d.bars(range.series)?.value.orEmpty().mapTo(ArrayList()) { P(marketDay(it.t), it.t, it.c) }
        if (quote != null && all.isNotEmpty()) {
            val q = quote.value
            val last = all.last()
            val covered = if (range.series == Series.WEEKLY) q.day < last.day + 7 else q.day == last.day
            val t = LocalDate.ofEpochDay(q.day).atStartOfDay(MarketZone).toEpochSecond()
            if (covered && q.day >= last.day) all[all.size - 1] = P(last.day, last.t, q.price)
            else if (q.day > last.day) all += P(q.day, t, q.price)
        }
        if (all.isEmpty()) return null
        val end = LocalDate.ofEpochDay(all.last().day)
        val from = when (range) {
            Range.MONTH -> end.minusMonths(1)
            Range.QUARTER -> end.minusMonths(3)
            Range.YTD -> end.withDayOfYear(1).minusDays(1) // measured from last year's final close
            Range.YEAR -> end.minusYears(1)
            else -> end.minusYears(5)
        }.toEpochDay()
        val window = all.filter { it.day > from }
        baseline = all.lastOrNull { it.day <= from }?.c ?: window.first().c
        val n = window.size
        window.forEachIndexed { i, p ->
            xs += if (n == 1) 1f else i / (n - 1f)
            ps += p.c
            ts += p.t
        }
        fun dateAt(i: Int) = LocalDate.ofEpochDay(window[i].day)
        when (range) {
            Range.MONTH -> listOf(0, n / 2, n - 1).distinct().forEach { ticks += Tick(xs[it], dateAt(it).format(dayMonth)) }
            else -> for (i in 1 until n) {
                val a = dateAt(i - 1)
                val b = dateAt(i)
                when (range) {
                    Range.QUARTER -> if (a.month != b.month) ticks += Tick(xs[i], b.format(month))
                    // Every month early in the year, every second one once they would crowd.
                    Range.YTD -> if (a.month != b.month && (end.monthValue <= 6 || b.monthValue % 2 == 1)) ticks += Tick(xs[i], b.format(month))
                    Range.YEAR -> if (a.month != b.month && (b.monthValue - 1) % 3 == 0) ticks += Tick(xs[i], b.format(month))
                    else -> if (a.year != b.year) ticks += Tick(xs[i], b.year.toString())
                }
            }
        }
    }

    var lo = 0
    var hi = 0
    for (i in ps.indices) {
        if (ps[i] < ps[lo]) lo = i
        if (ps[i] > ps[hi]) hi = i
    }
    var yMin = minOf(ps[lo], baseline)
    var yMax = maxOf(ps[hi], baseline)
    // A near-flat stretch shouldn't be stretched to fill the plot.
    val least = maxOf(abs(ps.last()) * 0.002, 0.0001)
    if (yMax - yMin < least) {
        val mid = (yMax + yMin) / 2
        yMin = mid - least / 2
        yMax = mid + least / 2
    }
    return ChartModel(
        range, xs.toFloatArray(), ps.toDoubleArray(), ts.toLongArray(), baseline, yMin, yMax, lo, hi, ticks, zone, h24,
    )
}

/** Day range, year range and average volume, worked out from saved bars. */
class Derived(val high52: Double?, val low52: Double?, val averageVolume: Double?)

fun derive(d: SymbolData): Derived {
    val daily = d.daily?.value.orEmpty()
    if (daily.isEmpty()) return Derived(null, null, null)
    val from = marketDay(daily.last().t) - 365
    val year = daily.filter { marketDay(it.t) > from }
    val q = d.quote?.value
    return Derived(
        maxOf(year.maxOf { it.h }, q?.high ?: Double.MIN_VALUE),
        minOf(year.minOf { it.l }, q?.low ?: Double.MAX_VALUE),
        daily.takeLast(30).map { it.v }.average(),
    )
}
