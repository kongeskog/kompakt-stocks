package com.kongeskog.stocks

/**
 * When saved data needs fetching again. Prices arrive 15 minutes late, so data fetched at time f is
 * complete up to f - DELAY. All times are epoch seconds.
 */
object Fresh {
    const val DELAY = 15 * 60L
    private const val INTRADAY_AGE = 5 * 60L

    /** How often an open screen checks again, in milliseconds: just past the age at which prices go stale. */
    const val CHECK_EVERY = (INTRADAY_AGE + 5) * 1000
    private const val DAY = 24 * 3600L
    const val FUNDAMENTALS_AGE = 7 * DAY
    const val SYMBOLS_AGE = 30 * DAY

    /** The session the exchange is in right now, for the open or closed label. */
    fun open(now: Long, sessions: List<Session>): Session? = sessions.firstOrNull { now >= it.open && now < it.close }

    /** The session the delayed data is currently moving through. */
    fun inSession(now: Long, sessions: List<Session>): Boolean = open(now - DELAY, sessions) != null

    /** The latest close that delayed data has already reached. */
    fun lastClose(now: Long, sessions: List<Session>): Long? =
        sessions.filter { it.close <= now - DELAY }.maxOfOrNull { it.close }

    /** Quotes and 5-minute bars: every few minutes in a session, otherwise once after the close. */
    fun intradayStale(fetchedAt: Long?, now: Long, sessions: List<Session>): Boolean {
        if (fetchedAt == null) return true
        if (inSession(now, sessions)) return fetchedAt < now - INTRADAY_AGE
        val close = lastClose(now, sessions) ?: return fetchedAt < now - DAY
        return fetchedAt - DELAY < close
    }

    /** Daily and weekly bars: once per finished session. */
    fun dailyStale(fetchedAt: Long?, now: Long, sessions: List<Session>): Boolean {
        if (fetchedAt == null) return true
        val close = lastClose(now, sessions) ?: return fetchedAt < now - DAY
        return fetchedAt - DELAY < close
    }

    fun stale(series: Series, fetchedAt: Long?, now: Long, sessions: List<Session>) =
        if (series == Series.INTRADAY) intradayStale(fetchedAt, now, sessions) else dailyStale(fetchedAt, now, sessions)

    /** The calendar is refetched daily, or at once when it no longer reaches past today. */
    fun calendarStale(fetchedAt: Long?, now: Long, sessions: List<Session>): Boolean =
        fetchedAt == null || fetchedAt < now - DAY || sessions.none { it.close > now }

    /** The last [count] sessions that have started, oldest first. */
    fun recent(now: Long, sessions: List<Session>, count: Int): List<Session> =
        sessions.filter { it.open <= now }.sortedBy { it.open }.takeLast(count)
}
