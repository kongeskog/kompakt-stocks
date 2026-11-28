package com.kongeskog.stocks

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

fun nowSeconds() = System.currentTimeMillis() / 1000

/**
 * Saved data first, the network second. Screens always draw what is on disk; a refresh fetches only
 * what [Fresh] calls stale, writes it to disk, and publishes each screen's data in one go.
 */
object Repo {
    private const val DAY = 24 * 3600L
    private const val SPARK_POINTS = 22
    private val api: MarketData = Providers

    var quotes by mutableStateOf(mapOf<String, Quote>())
        private set
    var sparks by mutableStateOf(mapOf<String, FloatArray>())
        private set

    /** When the watchlist's prices were fetched. */
    var boardAt by mutableStateOf<Long?>(null)
        private set
    var sessions by mutableStateOf(listOf<Session>())
        private set
    var busy by mutableStateOf(false)
        private set

    /** The last attempt found no connection. */
    var offline by mutableStateOf(false)
        private set

    /** The last attempt was refused, in words that can be shown. */
    var problem by mutableStateOf<String?>(null)
        private set

    private var calendarAt: Long? = null
    private var job: Job? = null
    private var jobSymbols = listOf<String>()

    fun init() {
        Disk.readBoard()?.let {
            quotes = it.quotes
            sparks = it.sparks
            boardAt = it.fetchedAt
        }
        Disk.readCalendar()?.let {
            sessions = it.value
            calendarAt = it.fetchedAt
        }
    }

    /** Runs [block], turning failures into [offline] or [problem]. Returns null if it failed. */
    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block().also {
            offline = false
            problem = null
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: IOException) {
        offline = true
        null
    } catch (e: ApiError) {
        problem = e.message
        null
    } catch (e: Exception) {
        problem = "The data couldn't be read"
        null
    }

    /**
     * Refreshes the watchlist: prices and sparklines first, published once, then every symbol's
     * charts and fundamentals straight to disk so each one opens offline.
     */
    fun refreshAll(scope: CoroutineScope) {
        val symbols = Store.watchlist.map { it.symbol }
        // A run in progress is left alone unless the list has changed under it.
        if (job?.isActive == true) {
            if (symbols.toSet() == jobSymbols.toSet()) return
            job?.cancel()
        }
        jobSymbols = symbols
        job = scope.launch {
            try {
                attempt {
                    calendar()
                    if (symbols.isEmpty()) return@attempt
                    val now = nowSeconds()
                    if (Fresh.intradayStale(boardAt, now, sessions) || symbols.any { it !in quotes }) {
                        // Say so only when a row has nothing to show yet; a routine update just lands.
                        busy = symbols.any { it !in quotes }
                        val board = withContext(Dispatchers.IO) {
                            val fresh = api.quotes(symbols, Fresh.inSession(now, sessions))
                            fresh.forEach { (s, q) -> Disk.writeQuote(s, q, now) }
                            fetchStale(symbols, Series.DAILY, now)
                            val sparks = symbols.mapNotNull { s -> spark(s)?.let { s to it } }.toMap()
                            Board(fresh, sparks, now).also(Disk::writeBoard)
                        }
                        quotes = board.quotes
                        sparks = board.sparks
                        boardAt = board.fetchedAt
                        busy = false
                    }
                    withContext(Dispatchers.IO) {
                        fetchStale(symbols, Series.DAILY, now)
                        fetchStale(symbols, Series.INTRADAY, now)
                        fetchStale(symbols, Series.WEEKLY, now)
                        fundamentals(symbols, now)
                        Disk.keepOnly(symbols)
                    }
                }
            } finally {
                busy = false
            }
        }
    }

    /** What is saved for [symbol]; never touches the network. */
    suspend fun load(symbol: String): SymbolData = withContext(Dispatchers.IO) { Disk.load(symbol) }

    /**
     * Fetches whatever is stale for one symbol. Returns null if nothing changed or it failed.
     * [onFetch] runs only if there is something to fetch, so a fresh screen doesn't flash a status.
     */
    suspend fun refreshOne(symbol: String, manual: Boolean = false, onFetch: () -> Unit = {}): SymbolData? = attempt {
        calendar()
        val now = nowSeconds()
        val fresh = withContext(Dispatchers.IO) {
            val saved = Disk.load(symbol)
            val quote = manual || Fresh.intradayStale(saved.quote?.fetchedAt, now, sessions)
            val series = Series.entries.filter { manual || Fresh.stale(it, saved.bars(it)?.fetchedAt, now, sessions) }
            val fund = Finnhub.enabled && (saved.fundamentals?.fetchedAt ?: 0) < now - Fresh.FUNDAMENTALS_AGE
            if (!quote && series.isEmpty() && !fund) return@withContext null
            withContext(Dispatchers.Main) { onFetch() }
            var q: Quote? = null
            if (quote) {
                q = api.quotes(listOf(symbol), Fresh.inSession(now, sessions))[symbol]
                q?.let { Disk.writeQuote(symbol, it, now) }
            }
            series.forEach { fetch(listOf(symbol), it, now) }
            if (fund) fundamentals(listOf(symbol), now)
            Disk.load(symbol) to q
        } ?: return@attempt null
        // Keep the watchlist row in step with what the detail screen now shows.
        fresh.second?.let { if (symbol in quotes) quotes = quotes + (symbol to it) }
        fresh.first
    }

    private suspend fun calendar() {
        val now = nowSeconds()
        if (!Fresh.calendarStale(calendarAt, now, sessions)) return
        try {
            val today = marketDay(now)
            val fetched = api.calendar(today - 14, today + 30)
            if (fetched.isEmpty()) return
            withContext(Dispatchers.IO) { Disk.writeCalendar(fetched, now) }
            sessions = fetched
            calendarAt = now
        } catch (e: ApiError) {
            if (sessions.isEmpty()) throw e // an old calendar still does the job
        } catch (e: IOException) {
            if (sessions.isEmpty()) throw e
        }
    }

    private suspend fun fetchStale(symbols: List<String>, series: Series, now: Long) {
        val stale = symbols.filter { Fresh.stale(series, Disk.barsAt(it, series), now, sessions) }
        if (stale.isNotEmpty()) fetch(stale, series, now)
    }

    /**
     * One request per group of symbols. Intraday files that already hold the earlier sessions only
     * fetch the latest one and merge it; the first fetch after a close replaces the file, which also
     * picks up split adjustments.
     */
    private suspend fun fetch(symbols: List<String>, series: Series, now: Long) {
        val window = Fresh.recent(now - Fresh.DELAY, sessions, 5)
        val start = when (series) {
            Series.INTRADAY -> window.firstOrNull()?.open ?: (now - 8 * DAY)
            Series.DAILY -> now - 400 * DAY
            Series.WEEKLY -> now - (5 * 366 + 21) * DAY
        }
        val latest = window.lastOrNull()
        val (top, full) = if (series == Series.INTRADAY && latest != null && window.size > 1) {
            symbols.partition { s -> (Disk.barsAt(s, series) ?: 0) - Fresh.DELAY >= latest.open }
        } else {
            emptyList<String>() to symbols
        }
        if (full.isNotEmpty()) {
            val bars = api.bars(full, series, start)
            full.forEach { s -> Disk.writeBars(s, series, regular(bars[s].orEmpty(), series), now) }
        }
        if (top.isNotEmpty() && latest != null) {
            val bars = api.bars(top, series, latest.open)
            top.forEach { s ->
                val kept = Disk.readBars(s, series)?.value.orEmpty().filter { it.t >= start && it.t < latest.open }
                Disk.writeBars(s, series, kept + regular(bars[s].orEmpty(), series), now)
            }
        }
    }

    /** Intraday bars are kept for regular sessions only. */
    private fun regular(bars: List<Bar>, series: Series): List<Bar> =
        if (series != Series.INTRADAY || sessions.isEmpty()) bars
        else bars.filter { b -> sessions.any { b.t >= it.open && b.t < it.close } }

    private suspend fun fundamentals(symbols: List<String>, now: Long) {
        if (!Finnhub.enabled) return
        val due = symbols.filter { (Disk.readFundamentals(it)?.fetchedAt ?: 0) < now - Fresh.FUNDAMENTALS_AGE }
        for ((i, symbol) in due.withIndex()) {
            if (i > 0) delay(1100) // two calls each, and the free plan allows 60 a minute
            try {
                api.fundamentals(symbol)?.let { Disk.writeFundamentals(symbol, it, now) }
            } catch (e: ApiError) {
                if (e.code == 429) return
            }
        }
    }

    private fun spark(symbol: String): FloatArray? {
        val closes = Disk.readBars(symbol, Series.DAILY)?.value?.takeLast(SPARK_POINTS) ?: return null
        return if (closes.size < 2) null else FloatArray(closes.size) { closes[it].c.toFloat() }
    }
}
