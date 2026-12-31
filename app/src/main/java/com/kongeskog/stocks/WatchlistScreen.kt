package com.kongeskog.stocks

import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.activity.compose.BackHandler
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mudita.mmd.components.divider.HorizontalDividerMMD
import com.mudita.mmd.components.text.TextMMD
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay

private val RowHeight = 72.dp

@Composable
fun WatchlistScreen(scope: CoroutineScope, state: LazyListState, onOpen: (Entry) -> Unit, onSearch: () -> Unit, onSettings: () -> Unit) {
    val list = Store.watchlist
    val resumed = LocalResumed.current
    val h24 = DateFormat.is24HourFormat(LocalContext.current)
    var editing by remember { mutableStateOf(false) }
    if (list.isEmpty()) editing = false
    BackHandler(editing) { editing = false }
    // On opening, on coming back to the app, when the list changes, and every few minutes while
    // this screen is showing. Each check fetches only what has gone stale, which is often nothing.
    LaunchedEffect(resumed, list.map { it.symbol }.toSet()) {
        while (resumed) {
            Repo.refreshAll(scope)
            delay(Fresh.CHECK_EVERY)
        }
    }

    Column(Modifier.fillMaxSize()) {
        AppBar(if (editing) stringResource(R.string.edit) else "Stocks") {
            if (editing) {
                IconButton(onClick = { editing = false }) { Icon(Icons.Outlined.Check, stringResource(R.string.done)) }
            } else {
                IconButton(onClick = onSearch) { Icon(Icons.Outlined.Search, stringResource(R.string.search)) }
                if (list.isNotEmpty()) IconButton(onClick = { editing = true }) { Icon(Icons.Outlined.Edit, stringResource(R.string.edit_list)) }
                IconButton(onClick = onSettings) { Icon(Icons.Outlined.Settings, stringResource(R.string.settings)) }
            }
        }
        if (list.isEmpty()) {
            Note(stringResource(R.string.no_stocks), action = stringResource(R.string.add_stock), onAction = onSearch)
            return@Column
        }
        // The same line in both modes, so the rows don't shift when editing starts.
        TextMMD(
            status(Repo.boardAt, Repo.busy, h24),
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            style = MaterialTheme.typography.bodySmall, maxLines = 1,
        )
        HorizontalDividerMMD(thickness = 1.dp)
        ScrollList(Modifier.weight(1f), state) {
            items(list, key = { it.symbol }) { e ->
                if (editing) EditRow(e, list.first() != e, list.last() != e)
                else StockRow(e, Repo.quotes[e.symbol], Repo.sparks[e.symbol]) { onOpen(e) }
                HorizontalDividerMMD(thickness = 1.dp)
            }
        }
    }
}

@Composable
private fun Names(e: Entry, modifier: Modifier) {
    Column(modifier) {
        TextMMD(e.symbol, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        TextMMD(e.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Every row is the same height, so the lines stay put as the list moves. */
@Composable
private fun StockRow(e: Entry, q: Quote?, spark: FloatArray?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(RowHeight).clickable(onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Names(e, Modifier.weight(1f))
        Sparkline(spark, Modifier.padding(horizontal = 8.dp).size(64.dp, 28.dp))
        Column(Modifier.width(100.dp), horizontalAlignment = Alignment.End) {
            if (q == null) {
                TextMMD(NONE, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            } else {
                val change = (q.price - q.prevClose) / q.prevClose * 100
                TextMMD(price(q.price), fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                TextMMD("${arrow(change)} ${percent(change)}", style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            }
        }
    }
}

@Composable
private fun EditRow(e: Entry, canUp: Boolean, canDown: Boolean) {
    Row(
        Modifier.fillMaxWidth().height(RowHeight).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Names(e, Modifier.weight(1f))
        // A move that can't happen leaves a gap rather than a greyed-out button, so the columns still line up.
        if (canUp) IconButton(onClick = { Store.move(e.symbol, -1) }) { Icon(Icons.Outlined.KeyboardArrowUp, stringResource(R.string.move_up)) }
        else Spacer(Modifier.size(48.dp))
        if (canDown) IconButton(onClick = { Store.move(e.symbol, 1) }) { Icon(Icons.Outlined.KeyboardArrowDown, stringResource(R.string.move_down)) }
        else Spacer(Modifier.size(48.dp))
        IconButton(onClick = { Store.remove(e.symbol) }) { Icon(Icons.Outlined.Close, stringResource(R.string.remove)) }
    }
}
