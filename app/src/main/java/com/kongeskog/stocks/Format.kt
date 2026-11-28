package com.kongeskog.stocks

import java.util.Locale
import kotlin.math.abs

const val UP = "▲"
const val DOWN = "▼"
const val MINUS = "−"
const val NONE = "–"

/**
 * Two decimals with thousands separators; four below a dollar, where cents hide the movement, and
 * none on six-figure prices, which wouldn't fit. [of] is the price that sets the precision, so a
 * small change in a large price isn't shown to four places.
 */
fun price(v: Double, of: Double = v): String {
    val a = abs(of)
    return String.format(Locale.US, if (a < 1 && a != 0.0) "%,.4f" else if (a >= 100_000) "%,.0f" else "%,.2f", v)
}

private fun sign(v: Double) = if (v < 0) MINUS else "+"

fun arrow(v: Double) = if (v < 0) DOWN else UP

/** "+2.31" or "−2.31", to the precision of the price [of] it is a change in. */
fun signed(v: Double, of: Double): String = sign(v) + price(abs(v), of)

/** "+1.24%" or "−1.24%". */
fun signedPercent(v: Double): String = sign(v) + String.format(Locale.US, "%.2f%%", abs(v))

/** "1.24%", for use beside an arrow. */
fun percent(v: Double): String = String.format(Locale.US, "%.2f%%", abs(v))

/** 2,950,000,000,000 as "2.95T". */
fun compact(v: Double): String {
    val a = abs(v)
    val (scaled, unit) = when {
        a >= 1e12 -> v / 1e12 to "T"
        a >= 1e9 -> v / 1e9 to "B"
        a >= 1e6 -> v / 1e6 to "M"
        a >= 1e3 -> v / 1e3 to "K"
        else -> return String.format(Locale.US, "%.0f", v)
    }
    val digits = if (abs(scaled) >= 100) 0 else if (abs(scaled) >= 10) 1 else 2
    return String.format(Locale.US, "%.${digits}f%s", scaled, unit)
}

fun ratio(v: Double): String = String.format(Locale.US, "%.2f", v)
