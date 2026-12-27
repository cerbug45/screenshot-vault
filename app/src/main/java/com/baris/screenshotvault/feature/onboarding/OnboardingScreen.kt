package com.baris.screenshotvault.feature.onboarding

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.baris.screenshotvault.R
import kotlinx.coroutines.launch

private enum class Page(@StringRes val title: Int, @StringRes val text: Int, val picture: @Composable () -> Unit) {
    Add(R.string.intro_import_title, R.string.intro_import_text, { AddPicture() }),
    Find(R.string.intro_search_title, R.string.intro_search_text, { FindPicture() }),
    Order(R.string.intro_order_title, R.string.intro_order_text, { OrderPicture() }),
    Private(R.string.intro_private_title, R.string.intro_private_text, { PrivatePicture() }),
}

/** The introduction. Pages turn by swiping, with the button, and backwards with the device's back gesture. */
@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val pager = rememberPagerState { Page.entries.size }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == Page.entries.lastIndex
    BackHandler(enabled = pager.currentPage > 0) {
        scope.launch { pager.animateScrollToPage(pager.currentPage - 1) }
    }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp), Alignment.CenterEnd) {
                // On the last page the button below does the same.
                if (!last) TextButton(onClick = onDone) { Text(stringResource(R.string.intro_skip)) }
            }
            HorizontalPager(pager, Modifier.weight(1f)) { PageContent(Page.entries[it]) }
            Dots(pager.currentPage)
            Button(
                onClick = {
                    if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
                },
                modifier = Modifier.padding(24.dp).widthIn(max = 480.dp).fillMaxWidth().heightIn(min = 56.dp),
            ) {
                Text(
                    stringResource(if (last) R.string.intro_start else R.string.intro_next),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}

/** What a title of two lines and a text of five need at the normal type size, and the space around them. */
private val TEXT_HEIGHT = 200.dp
private val PAGE_SPACE = 72.dp
private const val SMALLEST_PICTURE = 0.4f

@Composable
private fun PageContent(page: Page) {
    BoxWithConstraints(Modifier.fillMaxSize(), Alignment.Center) {
        // The words come first: the picture takes what they leave, and gives way where that is too little.
        val room = maxHeight - TEXT_HEIGHT * LocalDensity.current.fontScale - PAGE_SPACE
        val scale = (room / PICTURE_HEIGHT).coerceAtMost(1f)
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (scale >= SMALLEST_PICTURE) {
                Box(Modifier.padding(bottom = 28.dp * scale).clearAndSetSemantics {}) { Scaled(scale, page.picture) }
            }
            Text(
                stringResource(page.title),
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(page.text),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                // The same height on every page, so that the pictures do not jump up and down between them.
                minLines = 3,
                modifier = Modifier.widthIn(max = 420.dp),
            )
        }
    }
}

/** Everything inside is measured in dp, so a smaller dp makes a smaller picture. */
@Composable
private fun Scaled(scale: Float, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density * scale, density.fontScale), content)
}

/** How far along the introduction is; the current page's dot is stretched. */
@Composable
private fun Dots(current: Int) {
    val label = stringResource(R.string.intro_page, current + 1, Page.entries.size)
    Row(
        Modifier.padding(top = 12.dp).clearAndSetSemantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Page.entries.forEach { page ->
            val on = page.ordinal == current
            val width by animateDpAsState(if (on) 24.dp else 8.dp)
            val color by animateColorAsState(
                if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
            )
            Box(Modifier.size(width, 8.dp).background(color, CircleShape))
        }
    }
}
