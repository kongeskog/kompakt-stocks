package com.kongeskog.stocks

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import com.mudita.mmd.ThemeMMD

private sealed interface Sub {
    data class Detail(val entry: Entry) : Sub
    data object Search : Sub
    data object Settings : Sub
    data object Etfs : Sub
    data object Server : Sub
}

class MainActivity : ComponentActivity() {
    private var resumed by mutableStateOf(true)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appContext = applicationContext
        Disk.init(this)
        Store.init(this)
        Repo.init()
        setContent {
            ThemeMMD {
                CompositionLocalProvider(LocalResumed provides resumed) { App() }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumed = true
    }

    override fun onPause() {
        super.onPause()
        resumed = false
    }
}

@Composable
private fun App() {
    // Outlives any one screen, so the watchlist's saving for offline carries on behind a detail screen.
    val scope = rememberCoroutineScope()
    val stack = remember { mutableStateListOf<Sub>() }
    val search = remember { SearchState() }
    // Kept here, above the screens, so coming back finds the list where it was, scroll bar included.
    val watchlist = remember { LazyListState() }

    fun pop() {
        stack.removeAt(stack.lastIndex)
    }
    BackHandler(stack.isNotEmpty()) { pop() }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        when (val top = stack.lastOrNull()) {
            is Sub.Detail -> key(top.entry.symbol) { DetailScreen(top.entry, ::pop) }
            Sub.Settings -> SettingsScreen(::pop, onEtfs = { stack.add(Sub.Etfs) }, onServer = { stack.add(Sub.Server) })
            Sub.Server -> ServerScreen(::pop)
            Sub.Etfs -> EtfScreen(::pop) {
                stack.clear()
                scope.launch { watchlist.scrollToItem(0) }
            }
            Sub.Search -> SearchScreen(search, ::pop) { stack.add(Sub.Detail(it)) }
            null -> WatchlistScreen(
                scope,
                watchlist,
                onOpen = { stack.add(Sub.Detail(it)) },
                onSearch = {
                    search.query = ""
                    stack.add(Sub.Search)
                },
                onSettings = { stack.add(Sub.Settings) },
            )
        }
    }
}
