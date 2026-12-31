package com.kongeskog.stocks

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mudita.mmd.components.divider.HorizontalDividerMMD
import com.mudita.mmd.components.tabs.PrimaryTabRowMMD
import com.mudita.mmd.components.tabs.TabMMD
import com.mudita.mmd.components.text.TextMMD
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import java.time.ZoneId

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(entry: Entry, onBack: () -> Unit) {
    val symbol = entry.symbol
    val resumed = LocalResumed.current
    val h24 = DateFormat.is24HourFormat(LocalContext.current)
    val zone = remember { ZoneId.systemDefault() }
    var data by remember { mutableStateOf<SymbolData?>(null) } // null until the saved copy is read
    var busy by remember { mutableStateOf(false) }
    var manual by remember { mutableIntStateOf(0) }
    val range = Store.range
    var tab by remember { mutableIntStateOf(0) }
    var cursor by remember { mutableStateOf<Int?>(null) }

    // Saved data first, in one frame; then whatever is stale, in one more, checked again every few
    // minutes while this screen is showing. "Try again" forces one fetch.
    var forced by remember { mutableIntStateOf(0) }
    LaunchedEffect(symbol, resumed, manual) {
        if (data == null) data = Repo.load(symbol)
        while (resumed) {
            val force = manual > forced
            forced = manual
            try {
                // Say so only when there is nothing to show yet; a routine update just lands.
                val fresh = Repo.refreshOne(symbol, force) { if (data?.empty != false) busy = true }
                if (fresh != null) {
                    snapshotFlow { cursor }.first { it == null } // never under a finger mid-scrub
                    data = fresh
                }
            } finally {
                busy = false
            }
            delay(Fresh.CHECK_EVERY)
        }
    }

    val d = data
    val model = remember(d, range, Repo.sessions) { d?.let { buildChart(range, it, Repo.sessions, zone, h24) } }
    val at = cursor?.takeIf { model != null && it <= model.last }
    val quote = d?.quote?.value

    Column(Modifier.fillMaxSize()) {
        AppBar(symbol, onBack) {
            if (Store.has(symbol)) {
                IconButton(onClick = { Store.remove(symbol) }) { Icon(Icons.Outlined.Check, stringResource(R.string.remove_from_list)) }
            } else if (!Store.full) {
                IconButton(onClick = { Store.add(entry) }) { Icon(Icons.Outlined.Add, stringResource(R.string.add_to_list)) }
            }
        }
        if (d == null) return@Column
        if (d.empty) {
            when {
                busy -> Note(stringResource(R.string.loading_symbol, entry.symbol))
                Repo.offline -> Note(stringResource(R.string.not_saved_offline), action = stringResource(R.string.try_again)) { manual++ }
                else -> Note(Repo.problem ?: stringResource(R.string.no_data_symbol, entry.symbol), action = stringResource(R.string.try_again)) { manual++ }
            }
            return@Column
        }

        // The price header stays put across both tabs and every range.
        val shown = if (at != null && model != null) model.price[at] else quote?.price ?: model?.price?.lastOrNull()
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextMMD(
                    entry.name, Modifier.weight(1f).padding(end = 8.dp),
                    style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                TextMMD(status(d.quote?.fetchedAt, busy, h24), style = MaterialTheme.typography.bodySmall, maxLines = 1)
            }
            Row(Modifier.height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                FixedDigits(shown?.let(::price) ?: NONE, 36.sp, Modifier.weight(1f))
            }
            // The chart tab measures from the range's baseline; the stats tab shows the day's change.
            val day = quote != null && (tab == 1 || model == null)
            val change = when {
                day -> quote!!.let { (it.price - it.prevClose) to (it.price - it.prevClose) / it.prevClose * 100 }
                model != null && shown != null -> model.change(shown)
                else -> null
            }
            val today = if (quote != null && quote.day != marketDay(nowSeconds())) sessionLabel(quote.day) else stringResource(Range.DAY.live)
            val label = when {
                day || (range == Range.DAY && at == null) -> today
                at != null -> model?.label(at)
                else -> stringResource(range.live)
            }
            TextMMD(
                if (change == null || shown == null) NONE
                else "${arrow(change.first)} ${signed(change.first, shown)} (${signedPercent(change.second)}) · $label",
                style = MaterialTheme.typography.bodyMedium, maxLines = 1,
            )
        }

        PrimaryTabRowMMD(selectedTabIndex = tab) {
            listOf(stringResource(R.string.tab_chart), stringResource(R.string.tab_stats)).forEachIndexed { i, title ->
                TabMMD(selected = tab == i, onClick = { tab = i; cursor = null }, text = { TextMMD(title, maxLines = 1) })
            }
        }

        if (tab == 0) {
            Chart(model, at, { cursor = it }, Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Range.entries.forEach { r ->
                    ChoiceButton(r.label, r == range, Modifier.weight(1f)) {
                        Store.choose(r)
                        cursor = null
                    }
                }
            }
        } else {
            Stats(d)
        }
    }
}

/** A fixed grid of equal rows; nothing here scrolls. Fundamentals are left out when there are none. */
@Composable
private fun Stats(d: SymbolData) {
    val q = d.quote?.value
    val derived = remember(d) { derive(d) }
    val f = d.fundamentals?.value?.takeIf { !it.empty }
    fun money(v: Double?) = v?.let(::price) ?: NONE
    val rows = buildList {
        add(listOf(stringResource(R.string.stat_open) to money(q?.open), stringResource(R.string.stat_prev_close) to money(q?.prevClose)))
        add(listOf(stringResource(R.string.stat_high) to money(q?.high), stringResource(R.string.stat_low) to money(q?.low)))
        add(listOf(stringResource(R.string.stat_52w_high) to money(derived.high52), stringResource(R.string.stat_52w_low) to money(derived.low52)))
        add(listOf(stringResource(R.string.stat_volume) to (q?.volume?.let { compact(it.toDouble()) } ?: NONE), stringResource(R.string.stat_avg_volume) to (derived.averageVolume?.let(::compact) ?: NONE)))
        if (f != null) {
            add(listOf(stringResource(R.string.stat_market_cap) to (f.marketCap(q?.price)?.let(::compact) ?: NONE), stringResource(R.string.stat_pe) to (f.pe(q?.price)?.let(::ratio) ?: NONE)))
            add(listOf(stringResource(R.string.stat_eps) to (f.eps?.let(::ratio) ?: NONE), stringResource(R.string.stat_div_yield) to (f.yieldPercent(q?.price)?.takeIf { it > 0 }?.let(::percent) ?: NONE)))
            add(listOf(stringResource(R.string.stat_industry) to (f.industry ?: NONE)))
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        rows.forEach { cells ->
            Row(Modifier.fillMaxWidth().height(44.dp), horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                cells.forEach { (label, value) ->
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        TextMMD(label, Modifier.padding(end = 8.dp), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        TextMMD(
                            value, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.End,
                        )
                    }
                }
            }
            HorizontalDividerMMD(thickness = 1.dp)
        }
    }
}
