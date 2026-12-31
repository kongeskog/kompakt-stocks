package com.kongeskog.stocks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

private fun et(month: Int, day: Int, hour: Int, minute: Int) =
    LocalDateTime.of(2026, month, day, hour, minute).atZone(MarketZone).toEpochSecond()

private fun day(month: Int, day: Int) = LocalDate.of(2026, month, day).toEpochDay()

/** Wed 25 Nov, the short Friday after Thanksgiving, and Mon 30 Nov. Thursday is a holiday. */
private val sessions = listOf(
    Session(day(11, 25), et(11, 25, 9, 30), et(11, 25, 16, 0)),
    Session(day(11, 27), et(11, 27, 9, 30), et(11, 27, 13, 0)),
    Session(day(11, 30), et(11, 30, 9, 30), et(11, 30, 16, 0)),
)

class FreshTest {
    @Test
    fun delayedDataEntersTheSessionFifteenMinutesLate() {
        assertNotNull(Fresh.open(et(11, 30, 9, 40), sessions))
        assertFalse(Fresh.inSession(et(11, 30, 9, 40), sessions))
        assertTrue(Fresh.inSession(et(11, 30, 10, 0), sessions))
        assertTrue(Fresh.inSession(et(11, 30, 16, 10), sessions))
        assertFalse(Fresh.inSession(et(11, 30, 16, 15), sessions))
    }

    @Test
    fun weekendNeedsNothingOnceTheCloseIsSaved() {
        val saturday = et(11, 28, 12, 0)
        assertFalse(Fresh.intradayStale(et(11, 27, 13, 20), saturday, sessions))
        assertFalse(Fresh.dailyStale(et(11, 27, 13, 20), saturday, sessions))
    }

    @Test
    fun aFetchJustAfterTheBellHasNotSeenTheClose() {
        val saturday = et(11, 28, 12, 0)
        assertTrue(Fresh.intradayStale(et(11, 27, 13, 5), saturday, sessions))
        assertTrue(Fresh.dailyStale(et(11, 27, 13, 5), saturday, sessions))
    }

    @Test
    fun inSessionPricesAgeInMinutes() {
        val now = et(11, 30, 11, 0)
        assertFalse(Fresh.intradayStale(now - 4 * 60, now, sessions))
        assertTrue(Fresh.intradayStale(now - 6 * 60, now, sessions))
    }

    @Test
    fun dailyBarsWaitForTheNextClose() {
        val friday = et(11, 27, 14, 0)
        assertFalse(Fresh.dailyStale(friday, et(11, 30, 11, 0), sessions))
        assertFalse(Fresh.dailyStale(friday, et(11, 30, 16, 10), sessions))
        assertTrue(Fresh.dailyStale(friday, et(11, 30, 16, 20), sessions))
    }

    @Test
    fun preMarketKeepsFridaysData() {
        assertFalse(Fresh.intradayStale(et(11, 27, 13, 20), et(11, 30, 9, 35), sessions))
    }

    @Test
    fun nothingSavedIsAlwaysStale() {
        assertTrue(Fresh.intradayStale(null, et(11, 28, 12, 0), sessions))
        assertTrue(Fresh.calendarStale(null, et(11, 28, 12, 0), sessions))
        assertTrue(Fresh.calendarStale(et(12, 1, 9, 0), et(12, 1, 10, 0), sessions)) // nothing ahead
        assertFalse(Fresh.calendarStale(et(11, 28, 9, 0), et(11, 28, 10, 0), sessions))
    }

    @Test
    fun recentSessionsSkipTheHoliday() {
        assertEquals(listOf(day(11, 25), day(11, 27)), Fresh.recent(et(11, 28, 12, 0), sessions, 5).map { it.day })
    }
}

class ChartTest {
    private val zone = ZoneId.of("America/New_York")
    private fun bar(t: Long, c: Double, o: Double = c) = Bar(t, o, c, c, c, 100)
    private fun daily(month: Int, d: Int, c: Double) = bar(LocalDate.of(2026, month, d).atStartOfDay(MarketZone).toEpochSecond(), c)

    private val friday = listOf(
        bar(et(11, 27, 9, 30), 101.0, o = 100.5),
        bar(et(11, 27, 9, 35), 102.0),
        bar(et(11, 27, 9, 45), 99.0), // 9:40 had no trades
    )

    @Test
    fun dayChartSpansTheWholeShortSession() {
        val d = SymbolData(
            intraday = Stored(friday, et(11, 27, 10, 5)),
            daily = Stored(listOf(daily(11, 25, 100.0)), et(11, 25, 17, 0)),
        )
        val m = buildChart(Range.DAY, d, sessions, zone, true)!!
        assertEquals(4, m.price.size) // the open, then three bars
        assertEquals(0f, m.x[0], 0f)
        assertEquals(100.5, m.price[0], 0.0)
        assertEquals(5f / 210, m.x[1], 1e-6f) // 13:00 close: 210 minutes
        assertEquals(20f / 210, m.x[3], 1e-6f)
        assertEquals(100.0, m.baseline, 0.0)
        assertEquals(2, m.hi)
        assertEquals(3, m.lo)
        assertEquals(listOf("09:30", "11:00", "13:00"), m.ticks.map { it.text })
        assertEquals("09:50", m.label(3))
        assertEquals(-1.0, m.change(99.0).first, 1e-9)
        assertEquals(-1.0, m.change(99.0).second, 1e-9)
    }

    @Test
    fun dayChartEndsOnTheOfficialClose() {
        val quote = Quote(98.5, 100.0, 100.5, 102.0, 98.0, 1000, day(11, 27))
        val d = SymbolData(quote = Stored(quote, et(11, 27, 13, 20)), intraday = Stored(friday, et(11, 27, 13, 20)))
        val m = buildChart(Range.DAY, d, sessions, zone, true)!!
        assertEquals(1f, m.x[m.last], 0f)
        assertEquals(98.5, m.price[m.last], 0.0)
        assertEquals(100.0, m.baseline, 0.0) // no daily bars saved: the quote's previous close
    }

    @Test
    fun weekChartGivesEachSessionAnEqualSlot() {
        val wednesday = listOf(bar(et(11, 25, 9, 30), 100.0), bar(et(11, 25, 15, 55), 100.0))
        val m = buildChart(Range.WEEK, SymbolData(intraday = Stored(wednesday + friday, 0)), sessions, zone, true)!!
        assertEquals(listOf("Wed", "Fri"), m.ticks.map { it.text })
        assertEquals(0.5f, m.x[2], 1e-6f) // Wednesday's last bar ends at its close
        assertEquals(0.5f, m.x[3], 1e-6f) // Friday opens in the second half
        assertEquals("Fri 09:50", m.label(m.last))
    }

    @Test
    fun monthChartMeasuresFromTheCloseBeforeTheWindow() {
        val bars = (1..27).filter { LocalDate.of(2026, 11, it).dayOfWeek.value <= 5 }.map { daily(11, it, 100.0 + it) } +
            listOf(daily(10, 27, 90.0), daily(10, 28, 95.0))
        val sorted = bars.sortedBy { it.t }
        val quote = Quote(140.0, 127.0, 128.0, 141.0, 127.0, 1000, day(11, 30))
        val m = buildChart(Range.MONTH, SymbolData(quote = Stored(quote, 0), daily = Stored(sorted, 0)), sessions, zone, true)!!
        assertEquals(140.0, m.price[m.last], 0.0) // Monday's quote is the newest point
        assertEquals(1f, m.x[m.last], 0f)
        assertEquals(102.0, m.price[0], 0.0) // 2 Nov is the first day inside the month
        assertEquals(95.0, m.baseline, 0.0)
        assertEquals("27 Nov", m.label(m.last - 1))
    }

    @Test
    fun yearToDateMeasuresFromLastYearsFinalClose() {
        fun on(y: Int, m: Int, d: Int, c: Double) = bar(LocalDate.of(y, m, d).atStartOfDay(MarketZone).toEpochSecond(), c)
        val bars = listOf(on(2025, 12, 30, 80.0), on(2025, 12, 31, 100.0), on(2026, 1, 2, 104.0), on(2026, 6, 1, 120.0), on(2026, 11, 27, 150.0))
        val m = buildChart(Range.YTD, SymbolData(daily = Stored(bars, 0)), sessions, zone, true)!!
        assertEquals(3, m.price.size)
        assertEquals(104.0, m.price[0], 0.0)
        assertEquals(100.0, m.baseline, 0.0)
        assertEquals(50.0, m.change(150.0).second, 1e-9)
        assertEquals(listOf("Nov"), m.ticks.map { it.text }) // odd months only, this late in the year
        assertEquals("2 Jan", m.label(0))
    }

    @Test
    fun sameDayQuoteReplacesTheLastBar() {
        val quote = Quote(111.0, 100.0, 100.0, 112.0, 99.0, 1000, day(11, 27))
        val d = SymbolData(quote = Stored(quote, 0), daily = Stored(listOf(daily(11, 25, 100.0), daily(11, 27, 110.0)), 0))
        val m = buildChart(Range.MONTH, d, sessions, zone, true)!!
        assertEquals(2, m.price.size)
        assertEquals(111.0, m.price[1], 0.0)
    }

    @Test
    fun flatPricesSitMidPlot() {
        val d = SymbolData(daily = Stored(listOf(daily(11, 25, 50.0), daily(11, 27, 50.0)), 0))
        val m = buildChart(Range.MONTH, d, sessions, zone, true)!!
        assertEquals(0.5f, m.y(50.0), 1e-6f)
        assertTrue(m.yMax > m.yMin)
    }

    @Test
    fun nothingSavedMeansNoChart() {
        assertNull(buildChart(Range.DAY, SymbolData(), sessions, zone, true))
        assertNull(buildChart(Range.YEAR, SymbolData(), sessions, zone, true))
    }

    @Test
    fun cursorSnapsToTheNearestPoint() {
        val m = buildChart(Range.DAY, SymbolData(intraday = Stored(friday, 0)), sessions, zone, true)!!
        assertEquals(0, m.nearest(-1f))
        assertEquals(1, m.nearest(0.03f))
        assertEquals(m.last, m.nearest(2f))
    }
}

class OpenBBTest {
    @Test
    fun searchBuildsSymbolsAndFiltersEtfs() {
        val body = """{"results":[{"symbol":"VOO","name":"Vanguard S&P 500 ETF","asset_type":"ETF"},{"symbol":"AAPL","name":"Apple Inc.","asset_type":"EQUITY"},{"symbol":"MWAC.DE","name":"Amundi MSCI ACWI II","asset_type":"ETF"}]}"""
        assertEquals(listOf(Entry("VOO", "Vanguard S&P 500 ETF"), Entry("MWAC.DE", "Amundi MSCI ACWI II")), OpenBB.parseSearch(body, etfsOnly = true))
        assertEquals(3, OpenBB.parseSearch(body).size)
    }

    @Test
    fun quotesAndBarsParse() {
        val q = OpenBB.parseQuotes("""{"results":[{"symbol":"AAPL","last_price":336.67,"prev_close":339.98,"open":339.94,"high":340.2,"low":335.1,"volume":100}]}""").getValue("AAPL")
        assertEquals(336.67, q.price, 0.0)
        val daily = OpenBB.parseHoldings("""{"results":[{"symbol":"NVDA","name":"NVIDIA","weight":8.38},{"symbol":"AAPL","name":"Apple","weight":7.36}]}""")
        assertEquals(listOf("NVDA", "AAPL"), daily.map { it.symbol })
    }

    @Test
    fun lossMakersHaveNoPe() {
        assertNull(Fundamentals(eps = -2.0, pe = -10.0).pe(50.0))
    }
}

class SymbolsTest {
    private val entries = listOf(
        Entry("A", "Agilent Technologies Inc."), Entry("AA", "Alcoa Corporation"), Entry("AAPL", "Apple Inc."),
        Entry("APLE", "Apple Hospitality REIT Inc."), Entry("MSFT", "Microsoft Corporation"), Entry("PINE", "Alpine Income Property Trust"),
    )

    @Test
    fun exactSymbolThenPrefixThenName() {
        assertEquals(listOf("A", "AA", "AAPL", "APLE", "PINE"), Symbols.search(entries, "a").map { it.symbol })
        assertEquals(listOf("AAPL", "APLE"), Symbols.search(entries, "apple").map { it.symbol })
        assertEquals(listOf("MSFT"), Symbols.search(entries, "soft").map { it.symbol })
        assertTrue(Symbols.search(entries, "  ").isEmpty())
    }

    @Test
    fun listSurvivesSavingAndLoading() {
        assertEquals(entries, Symbols.parse(Symbols.format(entries)))
    }

    @Test
    fun formatting() {
        assertEquals("1,234.50", price(1234.5))
        assertEquals("0.4521", price(0.4521))
        assertEquals("−2.31", signed(-2.31, 231.0))
        assertEquals("−0.81", signed(-0.81, 231.0))
        assertEquals("742,310", price(742310.0))
        assertEquals("+1.24%", signedPercent(1.239))
        assertEquals("2.95T", compact(2.95e12))
        assertEquals("41.0M", compact(41e6))
        assertEquals("950", compact(950.0))
    }
}
