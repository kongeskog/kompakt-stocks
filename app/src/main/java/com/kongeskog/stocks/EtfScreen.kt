package com.kongeskog.stocks

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mudita.mmd.components.divider.HorizontalDividerMMD
import com.mudita.mmd.components.search_bar.SearchBarDefaultsMMD
import com.mudita.mmd.components.search_bar.SearchBarMMD
import com.mudita.mmd.components.text.TextMMD
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.IOException

/** Search ETFs through EODHD and fill the watchlist with the chosen fund's holdings. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun EtfScreen(onBack: () -> Unit, onDone: () -> Unit) {
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val list = remember { LazyListState() }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Entry>>(emptyList()) }
    var searched by remember { mutableStateOf(false) }
    var applying by remember { mutableStateOf<Entry?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(query) {
        if (query.isBlank()) {
            results = emptyList()
            searched = false
            return@LaunchedEffect
        }
        delay(350)
        val found = try {
            OpenBB.search(query, etfsOnly = true)
        } catch (e: Exception) {
            emptyList()
        }
        results = found
        searched = true
        list.scrollToItem(0)
    }

    Column(Modifier.fillMaxSize()) {
        AppBar(stringResource(R.string.etfs), onBack)
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            SearchBarMMD(
                inputField = {
                    SearchBarDefaultsMMD.InputField(
                        query = query,
                        onQueryChange = { query = it },
                        onSearch = { focus.clearFocus() },
                        expanded = false,
                        onExpandedChange = {},
                        placeholder = { TextMMD(stringResource(R.string.etf_search_placeholder), style = MaterialTheme.typography.bodyMedium) },
                        leadingIcon = { Icon(Icons.Outlined.Search, null) },
                        trailingIcon = if (query.isEmpty()) null else {
                            { IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Clear, stringResource(R.string.clear)) } }
                        },
                    )
                },
                expanded = false,
                onExpandedChange = {},
                modifier = Modifier.weight(1f),
                content = {},
            )
        }
        HorizontalDividerMMD(thickness = 1.dp)
        val pending = applying
        if (pending != null) {
            Note(stringResource(R.string.etf_holdings_loading, pending.symbol))
            return@Column
        }
        val err = problem
        if (err != null) {
            Note(err, action = stringResource(R.string.etf_choose_other)) { problem = null }
            return@Column
        }
        if (searched && results.isEmpty()) {
            Note(stringResource(R.string.no_matches))
            return@Column
        }
        if (results.isEmpty()) {
            Note(stringResource(R.string.etf_search_placeholder))
            return@Column
        }
        ScrollList(Modifier.weight(1f), list) {
            items(results, key = { it.symbol }) { ch ->
                Row(
                    Modifier.fillMaxWidth().height(64.dp).clickable {
                        if (applying != null) return@clickable
                        focus.clearFocus()
                        problem = null
                        applying = ch
                        scope.launch {
                            try {
                                val entries = OpenBB.etfHoldings(ch.symbol)
                                if (entries.isEmpty()) {
                                    problem = ui(R.string.etf_no_holdings, ch.symbol)
                                    applying = null
                                } else {
                                    Store.replaceWith(entries)
                                    applying = null
                                    onDone()
                                }
                            } catch (e: IOException) {
                                problem = ui(R.string.etf_offline)
                                applying = null
                            } catch (e: ApiError) {
                                problem = e.message ?: ui(R.string.error_unreadable)
                                applying = null
                            } catch (e: Exception) {
                                problem = ui(R.string.error_unreadable)
                                applying = null
                            }
                        }
                    }.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        TextMMD(ch.symbol, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        TextMMD(ch.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                HorizontalDividerMMD(thickness = 1.dp)
            }
        }
    }
}
