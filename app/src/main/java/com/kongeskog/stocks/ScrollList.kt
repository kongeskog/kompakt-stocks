package com.kongeskog.stocks

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalOverscrollConfiguration
import androidx.compose.runtime.CompositionLocalProvider
import kotlinx.coroutines.launch

private val Overlap = 32.dp
private val Thumb = 40.dp

/**
 * LazyColumnMMD with drag scrolling that follows the finger, plus a scrollbar drawn like
 * MMD's (chevrons, 8dp outlined track) that fixes MMD's two problems with scrollStep = 0:
 * - the arrows move one screen (keeping a line of overlap) instead of scrollStep items,
 *   which is zero items here;
 * - the thumb is a fixed size and tracks the distance scrolled, because MMD sizes and places it by
 *   item counts, which misbehaves when the list is only slightly longer than the screen.
 * The bar is hidden when everything fits, but its space stays reserved.
 */
@Composable
fun ScrollList(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val overlap = with(LocalDensity.current) { Overlap.toPx() }
    val scrollable by remember(state) { derivedStateOf { state.canScrollForward || state.canScrollBackward } }
    fun page(direction: Int) = scope.launch {
        val info = state.layoutInfo
        val height = info.viewportEndOffset - info.viewportStartOffset
        state.scrollBy(direction * (height - overlap))
    }

    Row(modifier) {
        Box(Modifier.weight(1f).fillMaxHeight()) {
            NoOverscroll { LazyColumn(Modifier.fillMaxSize(), state = state, content = content) }
        }
        // The bar's column is always there, so rows don't jump sideways when a list turns out to
        // be long enough to scroll; the bar itself is only drawn when it is.
        Column(
            Modifier.fillMaxHeight().width(40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!scrollable) return@Column
            Chevron(
                if (state.canScrollBackward) com.mudita.mmd.R.drawable.chevron_filled_up
                else com.mudita.mmd.R.drawable.chevron_dotted_up,
                stringResource(R.string.page_up), state.canScrollBackward,
            ) { page(-1) }
            Track(state, Modifier.weight(1f)) { f -> scope.launch { jump(state, f) } }
            Chevron(
                if (state.canScrollForward) com.mudita.mmd.R.drawable.chevron_filled_down
                else com.mudita.mmd.R.drawable.chevron_dotted_down,
                stringResource(R.string.page_down), state.canScrollForward,
            ) { page(1) }
        }
    }
}

@Composable
private fun Chevron(icon: Int, label: String, enabled: Boolean, onClick: () -> Unit) {
    // 24dp icon with 16dp above and below, as in MMD; the whole 56dp strip is tappable.
    Icon(
        painterResource(icon), label,
        Modifier.clickable(enabled = enabled, onClick = onClick).padding(vertical = 16.dp).size(24.dp),
        tint = Color.Black,
    )
}

@Composable
private fun Track(state: LazyListState, modifier: Modifier, onTap: (Float) -> Unit) {
    val progress by remember(state) {
        derivedStateOf {
            val info = state.layoutInfo
            val first = info.visibleItemsInfo.firstOrNull()
            when {
                !state.canScrollBackward -> 0f
                !state.canScrollForward -> 1f
                first == null || info.totalItemsCount == 0 -> 0f
                else -> {
                    // How far through the scrollable distance, not through the items: a list only
                    // a little longer than the screen would otherwise leave the thumb near the top
                    // and then jump it to the bottom.
                    val average = info.visibleItemsInfo.sumOf { it.size }.toFloat() / info.visibleItemsInfo.size
                    val viewport = info.viewportEndOffset - info.viewportStartOffset
                    val range = average * info.totalItemsCount - viewport
                    val scrolled = first.index * average - first.offset
                    if (range > 0) (scrolled / range).coerceIn(0f, 1f) else 0f
                }
            }
        }
    }
    val thumb = with(LocalDensity.current) { Thumb.toPx() }
    // The track is only 8dp wide, so the tap area is the full 40dp column around it.
    Box(
        modifier.width(40.dp).pointerInput(Unit) {
            detectTapGestures { onTap((it.y / size.height).coerceIn(0f, 1f)) }
        },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxHeight().width(8.dp).border(1.dp, Color.Black, RoundedCornerShape(4.dp))) {
        val h = minOf(thumb, size.height)
        drawRoundRect(
            Color.Black,
            topLeft = Offset(0f, (size.height - h) * progress),
            size = Size(size.width, h),
            cornerRadius = CornerRadius(size.width / 2),
        )
        }
    }
}

/** Tapping the track jumps to that point, the inverse of the thumb's position. */
private suspend fun jump(state: LazyListState, fraction: Float) {
    val total = state.layoutInfo.totalItemsCount
    if (total == 0) return
    when {
        fraction < 0.03f -> state.scrollToItem(0)
        fraction > 0.97f -> {
            state.scrollToItem(total - 1)
            state.scrollBy(Float.MAX_VALUE / 4) // to the very end of the last item
        }
        else -> {
            // The inverse of the thumb's position: a share of the scrollable distance.
            val info = state.layoutInfo
            val shown = info.visibleItemsInfo
            if (shown.isEmpty()) return
            val average = shown.sumOf { it.size }.toFloat() / shown.size
            val range = average * total - (info.viewportEndOffset - info.viewportStartOffset)
            val target = (fraction * range).coerceAtLeast(0f)
            val index = (target / average).toInt().coerceIn(0, total - 1)
            state.scrollToItem(index, (target - index * average).toInt())
        }
    }
}

/** Plain list with fling, like Kalmer's; MMD's list stops dead on release. No overscroll stretch. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NoOverscroll(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalOverscrollConfiguration provides null, content = content)
