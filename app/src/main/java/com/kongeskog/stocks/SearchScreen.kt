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
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mudita.mmd.components.divider.HorizontalDividerMMD
import com.mudita.mmd.components.search_bar.SearchBarDefaultsMMD
import com.mudita.mmd.components.search_bar.SearchBarMMD
import com.mudita.mmd.components.text.TextMMD
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Holds the query and results, so they survive opening a result and coming back. */
class SearchState {
    var query by mutableStateOf("")
    var results by mutableStateOf(listOf<Entry>())
    var searched by mutableStateOf(false)
    val list = LazyListState()
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(state: SearchState, onBack: () -> Unit, onOpen: (Entry) -> Unit) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val requester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (state.query.isEmpty()) requester.requestFocus()
        Symbols.refreshIfOld(context)
    }
    // Filter once typing pauses, so the list redraws per word rather than per letter.
    LaunchedEffect(state.query) {
        if (state.query.isBlank()) {
            state.results = emptyList()
            state.searched = false
            return@LaunchedEffect
        }
        delay(250)
        val all = Symbols.all(context)
        val found = withContext(Dispatchers.Default) { Symbols.search(all, state.query) }
        // New results start at the top; coming back from a stock keeps the place.
        if (found != state.results) {
            state.results = found
            state.list.scrollToItem(0)
        }
        state.searched = true
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(end = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
            SearchBarMMD(
                inputField = {
                    SearchBarDefaultsMMD.InputField(
                        query = state.query,
                        onQueryChange = { state.query = it },
                        onSearch = { focus.clearFocus() },
                        expanded = false,
                        onExpandedChange = {},
                        modifier = Modifier.focusRequester(requester),
                        placeholder = { TextMMD("Symbol or company", style = MaterialTheme.typography.bodyMedium) },
                        leadingIcon = { Icon(Icons.Outlined.Search, null) },
                        trailingIcon = if (state.query.isEmpty()) null else {
                            { IconButton(onClick = { state.query = "" }) { Icon(Icons.Outlined.Clear, "Clear") } }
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
        if (state.searched && state.results.isEmpty()) {
            Note("No matches")
        } else {
            ScrollList(Modifier.weight(1f), state.list) {
                items(state.results, key = { it.symbol }) { e ->
                    Row(
                        Modifier.fillMaxWidth().height(64.dp).clickable {
                            focus.clearFocus()
                            onOpen(e)
                        }.padding(start = 16.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            TextMMD(e.symbol, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            TextMMD(e.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (Store.has(e.symbol)) {
                            IconButton(onClick = { Store.remove(e.symbol) }) { Icon(Icons.Outlined.Check, "Remove from list") }
                        } else if (!Store.full) {
                            IconButton(onClick = { Store.add(e) }) { Icon(Icons.Outlined.Add, "Add to list") }
                        }
                    }
                    HorizontalDividerMMD(thickness = 1.dp)
                }
            }
        }
    }
}
