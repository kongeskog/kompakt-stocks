package com.kongeskog.stocks

import android.content.Context

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.mudita.mmd.components.buttons.ButtonMMD
import com.mudita.mmd.components.buttons.OutlinedButtonMMD
import com.mudita.mmd.components.text.TextMMD
import com.mudita.mmd.components.top_app_bar.TopAppBarMMD

/** False while the app is in the background, so nothing fetches or redraws off-screen. */
val LocalResumed = compositionLocalOf { true }

lateinit var appContext: Context

/** Resource lookup for strings built outside composition. */
fun ui(id: Int, vararg args: Any): String = appContext.getString(id, *args)

/** Compact age such as "3h". Computed when a screen draws; it never ticks. */
@Composable
fun ago(epochSeconds: Long): String {
    val m = ((nowSeconds() - epochSeconds) / 60).coerceAtLeast(0)
    return when {
        m < 1 -> stringResource(R.string.ago_now)
        m < 60 -> stringResource(R.string.ago_minutes, m)
        m < 1440 -> stringResource(R.string.ago_hours, m / 60)
        else -> stringResource(R.string.ago_days, m / 1440)
    }
}

/**
 * Text where every character sits in a fixed-width cell. Digits never shift sideways as they
 * change, so only the pixels of the digit that actually changed need to flip.
 */
@Composable
fun FixedDigits(text: String, size: TextUnit, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.Bold) {
    val density = LocalDensity.current
    val digit = with(density) { (size * 0.60f).toDp() }
    val separator = with(density) { (size * 0.30f).toDp() }
    Row(modifier, horizontalArrangement = Arrangement.Start, verticalAlignment = Alignment.CenterVertically) {
        text.forEach { c ->
            Box(Modifier.width(if (c.isDigit()) digit else separator), contentAlignment = Alignment.Center) {
                TextMMD(c.toString(), fontSize = size, fontWeight = weight, maxLines = 1, softWrap = false)
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun AppBar(title: String, onBack: (() -> Unit)? = null, actions: @Composable () -> Unit = {}) {
    TopAppBarMMD(
        title = { TextMMD(title, style = MaterialTheme.typography.titleLarge, maxLines = 1) },
        navigationIcon = {
            if (onBack != null) IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back))
            }
        },
        actions = { actions() },
    )
}

/** A filled button when selected, an outlined one otherwise. */
@Composable
fun ChoiceButton(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val padding = PaddingValues(horizontal = 2.dp)
    if (selected) {
        ButtonMMD(onClick, modifier.height(48.dp), contentPadding = padding) {
            TextMMD(text, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
        }
    } else {
        OutlinedButtonMMD(onClick, modifier.height(48.dp), contentPadding = padding) {
            TextMMD(text, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
        }
    }
}

/** Static centred message, with an optional way forward. */
@Composable
fun Note(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Column(
        modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        TextMMD(
            text, Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
        )
        if (action != null) {
            Spacer(Modifier.height(16.dp))
            // Outlined: a full-width black fill is slow to draw on e-ink and leaves a ghost behind.
            OutlinedButtonMMD(onAction, Modifier.fillMaxWidth().height(56.dp)) {
                TextMMD(action, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            }
        }
    }
}

/**
 * One quiet line that says how current the screen is. [fetchedAt] is when its prices were fetched;
 * [busy] is this screen's own fetch in progress.
 */
@Composable
fun status(fetchedAt: Long?, busy: Boolean, h24: Boolean): String {
    val now = nowSeconds()
    val sessions = Repo.sessions
    return when {
        busy -> stringResource(R.string.status_updating)
        fetchedAt == null -> if (Repo.offline) stringResource(R.string.status_offline) else Repo.problem.orEmpty()
        Repo.offline -> stringResource(R.string.status_offline_saved, ago(fetchedAt))
        Repo.problem != null -> stringResource(R.string.status_saved, ago(fetchedAt))
        Fresh.open(now, sessions) != null -> stringResource(R.string.status_open, clock(fetchedAt, java.time.ZoneId.systemDefault(), h24))
        else -> Fresh.lastClose(now + Fresh.DELAY, sessions)?.let { stringResource(R.string.status_closed_at, sessionLabel(marketDay(it))) } ?: stringResource(R.string.status_closed)
    }
}
