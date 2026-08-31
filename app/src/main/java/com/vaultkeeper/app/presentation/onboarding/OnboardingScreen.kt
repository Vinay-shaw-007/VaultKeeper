package com.vaultkeeper.app.presentation.onboarding

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme
import kotlinx.coroutines.launch

// LEARN: The first screen a new install shows, and the only one in the app that sits ahead of the
// lock. It is reachable *only* as the start destination MainActivity picks when no PIN exists,
// which is why it needs no stored "seen" flag: a vault that exists is proof onboarding happened,
// so the two cannot desync, and clearing app data correctly shows it again. Keeping the condition
// identical to the one that chooses SET_PIN is what makes that hold -- an independently persisted
// flag would be a second source of truth able to disagree with the first.
//
// Nothing here touches the vault, and there is nothing yet to touch. That is the security story of
// this screen in one line: it renders before any key exists, so no amount of skipping, swiping or
// backing out of it can reveal anything.
//
// Like LockScreen and SetPinScreen this has no Scaffold of its own, so it applies the system bar
// insets itself. The outer Scaffold in MainActivity contributes background only.
@Composable
fun OnboardingScreen(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: OnboardingViewModel = hiltViewModel(),
) {
    val samplePassword by viewModel.samplePassword.collectAsStateWithLifecycle()

    OnboardingContent(
        samplePassword = samplePassword,
        onReroll = viewModel::reroll,
        onFinished = onFinished,
        modifier = modifier,
    )
}

/** Stateless body, so the whole flow can be previewed and inspected without a Hilt graph. */
@Composable
private fun OnboardingContent(
    samplePassword: String,
    onReroll: () -> Unit,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pages = OnboardingPage.entries
    val pagerState = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()

    // The furthest page reached, not a set of visited pages: the pager is linear, so an Int says
    // exactly the same thing and is one of the few types rememberSaveable can store without a
    // custom Saver. mutableIntStateOf rather than mutableStateOf(0) because the boxing form is a
    // lint finding (AutoboxingStateCreation) this project treats as a regression.
    var furthestPage by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(pagerState.currentPage) {
        furthestPage = maxOf(furthestPage, pagerState.currentPage)
    }

    val onLastPage = pagerState.currentPage == pages.lastIndex

    Column(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.systemBars),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Step ${pagerState.currentPage + 1} of ${pages.size}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            // Skip lands exactly where finishing lands. Onboarding explains the app; it does not
            // gate it, and a user who already knows what a password manager is should not have to
            // swipe five times to create a PIN.
            TextButton(onClick = onFinished) { Text("Skip") }
        }

        StepProgress(
            furthestPage = furthestPage,
            total = pages.size,
            modifier = Modifier.padding(horizontal = 24.dp),
        )

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f),
        ) { page ->
            OnboardingPageContent(
                page = pages[page],
                // settledPage, not currentPage: currentPage flips at the halfway point of a drag,
                // so keying the animations off it would start them while the page is still sliding.
                active = pagerState.settledPage == page,
                samplePassword = samplePassword,
                onReroll = onReroll,
            )
        }

        Button(
            onClick = {
                if (onLastPage) {
                    onFinished()
                } else {
                    scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 32.dp, vertical = 24.dp)
                .height(52.dp),
        ) {
            Text(if (onLastPage) "Create your PIN" else "Next")
        }
    }
}

/**
 * The segmented bar that fills as the user advances.
 *
 * Segments rather than a continuous progress bar because the point is that onboarding is short and
 * finite: five discrete marks say how much is left in a way a partly-filled line does not. A
 * segment stays lit once its page has been reached, so swiping back does not appear to undo
 * progress the user has already made.
 */
@Composable
private fun StepProgress(furthestPage: Int, total: Int, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            // One announcement for the bar, rather than five unlabelled boxes read out in turn.
            .clearAndSetSemantics { },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(total) { index ->
            val reached = index <= furthestPage
            val color by animateColorAsState(
                targetValue = if (reached) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                animationSpec = tween(durationMillis = 400),
                label = "segment",
            )
            Spacer(
                modifier = Modifier
                    .weight(1f)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(color),
            )
        }
    }
}

@Preview(showBackground = true, heightDp = 800)
@Composable
private fun OnboardingContentPreview() {
    VaultKeeperTheme {
        OnboardingContent(
            samplePassword = "aK7#pQ2vL9!mR4xZ",
            onReroll = {},
            onFinished = {},
        )
    }
}
