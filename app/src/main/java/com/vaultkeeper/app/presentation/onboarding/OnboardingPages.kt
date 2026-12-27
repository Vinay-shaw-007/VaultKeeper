package com.vaultkeeper.app.presentation.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.vaultkeeper.app.R
import com.vaultkeeper.app.presentation.components.PinDots
import com.vaultkeeper.app.security.PinManager
import com.vaultkeeper.app.ui.theme.VaultKeeperTheme
import kotlinx.coroutines.delay

// LEARN: The five onboarding beats, kept apart from OnboardingScreen because that file owns the
// pager, the progress and the exit, while this one owns what each page shows. The split is what
// keeps the navigation-shaped question -- can this be skipped, and where does it lead -- readable
// in one short file rather than buried under drawing code.
//
// Every page has something to *do* rather than something to read, and each animation is driven by
// an `active` flag the pager sets when a page settles, not by a one-shot LaunchedEffect(Unit).
// The difference matters: pages are composed before they are visible and stay composed after they
// scroll away, so an effect keyed on Unit would play the animation into an offscreen page and then
// show a finished, static picture when the user finally arrives. Keying on `active` also replays
// the beat when a page is swiped back to, which is what makes this feel like something being
// operated rather than a slideshow that already ran.
//
// Nothing here reads the vault -- there is no vault yet at this point in the flow, since onboarding
// sits ahead of PIN creation. The sample credentials on the groups page are literals, and the only
// live thing on any page is the password generator, which is real precisely because it is the one
// piece the user is being invited to judge.

/** The five beats, in order. This enum is the single source of truth for how many steps exist. */
internal enum class OnboardingPage {
    VAULT,
    LOCK,
    GENERATOR,
    GROUPS,
    BACKUP,
}

@Composable
internal fun OnboardingPageContent(
    page: OnboardingPage,
    active: Boolean,
    samplePassword: String,
    onReroll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (page) {
        OnboardingPage.VAULT -> VaultPage(active = active, modifier = modifier)
        OnboardingPage.LOCK -> LockPage(active = active, modifier = modifier)
        OnboardingPage.GENERATOR -> GeneratorPage(
            password = samplePassword,
            onReroll = onReroll,
            modifier = modifier,
        )

        OnboardingPage.GROUPS -> GroupsPage(modifier = modifier)
        OnboardingPage.BACKUP -> BackupPage(active = active, modifier = modifier)
    }
}

// ---------------------------------------------------------------------------------------------
// 1 - Your vault
// ---------------------------------------------------------------------------------------------

@Composable
private fun VaultPage(active: Boolean, modifier: Modifier = Modifier) {
    // Animatable rather than animateFloatAsState, because the value has to be *reset* to open and
    // then driven shut each time the page settles. animateFloatAsState only ever moves towards a
    // target, so arriving on a page whose target was already met would show a shut padlock and no
    // snap at all.
    val openness = remember { Animatable(1f) }
    LaunchedEffect(active) {
        if (active) {
            openness.snapTo(1f)
            // A beat before the snap, so the page has stopped moving when the eye arrives.
            delay(SETTLE_PAUSE_MS)
            openness.animateTo(0f, animationSpec = SNAP_SPRING)
        } else {
            openness.snapTo(1f)
        }
    }

    PageScaffold(
        title = "Your vault, sealed on this phone",
        body = "Every password is encrypted with a key the hardware will not hand back, not even " +
            "to this app. Nothing is uploaded, and there is no account to sign in to.",
        modifier = modifier,
    ) {
        Padlock(openness = openness.value, modifier = Modifier.size(132.dp))
    }
}

// ---------------------------------------------------------------------------------------------
// 2 - The lock
// ---------------------------------------------------------------------------------------------

@Composable
private fun LockPage(active: Boolean, modifier: Modifier = Modifier) {
    var entered by remember { mutableIntStateOf(0) }
    var opened by remember { mutableStateOf(false) }

    LaunchedEffect(active) {
        if (!active) {
            entered = 0
            opened = false
            return@LaunchedEffect
        }
        // Loops for as long as the page stays settled; leaving cancels the effect, so the
        // animation costs nothing while nobody is watching it.
        while (true) {
            entered = 0
            opened = false
            delay(SETTLE_PAUSE_MS * 2)
            repeat(DEMO_PIN_LENGTH) {
                delay(300)
                entered = it + 1
            }
            delay(420)
            opened = true
            delay(1_900)
        }
    }

    val openness by animateFloatAsState(
        targetValue = if (opened) 1f else 0f,
        animationSpec = SNAP_SPRING,
        label = "unlock",
    )

    PageScaffold(
        title = "Unlocking is the decryption",
        body = "Your PIN does not open a screen, it unwraps the key. A wrong PIN produces nothing " +
            "at all -- and after five, a countdown starts that a restart cannot clear.",
        modifier = modifier,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Padlock(openness = openness, modifier = Modifier.size(112.dp))
            Spacer(Modifier.height(28.dp))
            // The real component from the real lock screen, so what is demonstrated here is
            // literally what the screen after next will look like. Silent, because it is a picture of
            // somebody typing and not the reader's own digits.
            PinDots(enteredCount = entered, modifier = Modifier.clearAndSetSemantics { })
        }
    }
}

// ---------------------------------------------------------------------------------------------
// 3 - Password generator
// ---------------------------------------------------------------------------------------------

@Composable
private fun GeneratorPage(
    password: String,
    onReroll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Keyed on the password so every reroll -- the first composition included -- refills the bar
    // from empty. A bar that is simply always full is a picture; one that fills is a reward.
    val fill = remember { Animatable(0f) }
    LaunchedEffect(password) {
        fill.snapTo(0f)
        fill.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        )
    }

    PageScaffold(
        title = "Passwords worth using",
        body = "Drawn from the operating system entropy pool, never a clock-seeded random number. " +
            "Tap Roll again -- this is the real generator, not a picture of one.",
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                AnimatedContent(
                    targetState = password,
                    transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(140)) },
                    label = "password",
                ) { value ->
                    Text(
                        text = value,
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = FontFamily.Monospace,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 16.dp),
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            StrengthBar(fill = fill.value)
            Spacer(Modifier.height(8.dp))
            Text(
                text = "${OnboardingViewModel.SAMPLE_ENTROPY_BITS} bits of entropy",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(14.dp))
            FilledTonalButton(onClick = onReroll) {
                Icon(
                    painter = painterResource(R.drawable.ic_refresh),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("Roll again")
            }
        }
    }
}

@Composable
private fun StrengthBar(fill: Float, modifier: Modifier = Modifier) {
    // Colours are read out here, in the composable, because a DrawScope is not a composable and
    // cannot reach MaterialTheme from inside the draw lambda.
    val track = MaterialTheme.colorScheme.surfaceVariant
    val bar = MaterialTheme.colorScheme.primary
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(10.dp),
    ) {
        val radius = CornerRadius(size.height / 2f)
        drawRoundRect(color = track, cornerRadius = radius)
        val filled = size.width * fill.coerceIn(0f, 1f)
        if (filled > 0f) {
            // Never narrower than it is tall: a rounded rect shorter than its own corner diameter
            // renders as a pinched sliver rather than as a dot.
            drawRoundRect(
                color = bar,
                size = Size(maxOf(filled, size.height), size.height),
                cornerRadius = radius,
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// 4 - Groups
// ---------------------------------------------------------------------------------------------

private data class SampleEntry(val name: String, val group: String)

private val SAMPLE_GROUPS = listOf("Banking", "Work", "Personal")

private val SAMPLE_ENTRIES = listOf(
    SampleEntry("Chase", "Banking"),
    SampleEntry("GitHub", "Work"),
    SampleEntry("Netflix", "Personal"),
    SampleEntry("Amex", "Banking"),
)

@Composable
private fun GroupsPage(modifier: Modifier = Modifier) {
    // No "All" chip here: four chips overflow a narrow phone in a single row, and tapping the
    // selected chip again already means "show everything". The real list screen has the width for
    // an All chip and does carry one -- this is a demo of the idea, not a replica of the screen.
    var selected by remember { mutableStateOf<String?>(null) }

    PageScaffold(
        title = "Folders you make",
        body = "Groups are optional. Save credentials now, create a group later and file " +
            "them in. Tap a chip to filter down, or tap it again to see everything.",
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SAMPLE_GROUPS.forEach { group ->
                    FilterChip(
                        selected = selected == group,
                        onClick = { selected = if (selected == group) null else group },
                        label = { Text(group) },
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            Column(modifier = Modifier.fillMaxWidth()) {
                SAMPLE_ENTRIES.forEach { entry ->
                    AnimatedVisibility(
                        visible = selected == null || selected == entry.group,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically(),
                    ) {
                        SampleRow(entry)
                    }
                }
            }
        }
    }
}

@Composable
private fun SampleRow(entry: SampleEntry) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_folder),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(entry.name, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.weight(1f))
        Text(
            text = entry.group,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ---------------------------------------------------------------------------------------------
// 5 - Encrypted backup
// ---------------------------------------------------------------------------------------------

@Composable
private fun BackupPage(active: Boolean, modifier: Modifier = Modifier) {
    var ciphertext by remember { mutableStateOf(decorativeCiphertext()) }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        while (true) {
            delay(110)
            ciphertext = decorativeCiphertext()
        }
    }

    PageScaffold(
        title = "One file, one passphrase",
        body = "Export an encrypted backup you can carry to a new phone. Importing merges into " +
            "the vault you already have -- it never wipes it first.",
        modifier = modifier,
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(R.drawable.ic_shield),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("vaultkeeper.vkx", style = MaterialTheme.typography.labelLarge)
                }

                Spacer(Modifier.height(12.dp))
                // The real file is two lines: a plaintext header naming the KDF parameters, then
                // the ciphertext. Showing that shape is the honest illustration -- the header is
                // not a secret, and drawing the whole file as opaque would misdescribe it.
                CodeLine(SAMPLE_HEADER)
                Spacer(Modifier.height(6.dp))
                CodeLine(ciphertext, maxLines = 2)

                Spacer(Modifier.height(14.dp))
                Text(
                    text = "600,000 PBKDF2 rounds, and a passphrase only you have.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun CodeLine(text: String, maxLines: Int = 1) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontFamily = FontFamily.Monospace,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

private const val SAMPLE_HEADER = "{\"format\":\"vaultkeeper.export\",\"version\":1,\"kdf\":{..."

private const val BASE64_ALPHABET =
    "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

/**
 * Decoration only -- a stream of base64-looking characters. Not a key, not a password, never
 * stored. Deliberately kotlin.random rather than SecureRandom: nothing about this string needs to
 * be unpredictable, and reaching for the secure generator here would suggest to the next reader
 * that it does.
 */
private fun decorativeCiphertext(length: Int = 64): String =
    buildString(length) { repeat(length) { append(BASE64_ALPHABET.random()) } }

// ---------------------------------------------------------------------------------------------
// Shared pieces
// ---------------------------------------------------------------------------------------------

/**
 * Common frame for every page: a fixed-height illustration slot above a title and a body.
 *
 * Fixed-height because the pages are swiped between -- letting each illustration size itself would
 * slide the title up and down as the user pages across, which reads as a broken layout rather than
 * as five different pictures.
 */
@Composable
private fun PageScaffold(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    illustration: @Composable () -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(ILLUSTRATION_HEIGHT),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            illustration()
        }

        Spacer(Modifier.height(32.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * A padlock drawn rather than imported, for the same reason this app's icons are hand-authored
 * vector XML: there is no Material icons dependency here, and an icon glyph could not be animated
 * open and shut in any case.
 *
 * [openness] runs 0 (shut) to 1 (open) and lifts the shackle as a single unit -- arc and both legs
 * translated together -- so the legs keep their length and a gap opens beneath them. Stretching the
 * legs instead reads as the lock melting rather than opening.
 */
@Composable
private fun Padlock(
    openness: Float,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.primary,
    keyholeColor: Color = MaterialTheme.colorScheme.surface,
) {
    Canvas(modifier = modifier) {
        val stroke = size.minDimension * 0.095f
        val bodyTop = size.height * 0.44f
        val bodyLeft = size.width * 0.13f
        val bodyWidth = size.width * 0.74f
        val bodyHeight = size.height * 0.50f

        val shackleWidth = size.width * 0.44f
        val shackleLeft = (size.width - shackleWidth) / 2f
        val shackleTop = size.height * 0.15f
        val lift = openness.coerceIn(0f, 1f) * size.height * 0.17f

        translate(top = -lift) {
            drawArc(
                color = tint,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(shackleLeft, shackleTop),
                size = Size(shackleWidth, shackleWidth),
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            val legTop = shackleTop + shackleWidth / 2f
            // The legs run a little way *into* the body, so at rest there is no seam and the gap
            // that appears when the shackle lifts is unmistakably a gap.
            val legBottom = bodyTop + bodyHeight * 0.18f
            listOf(shackleLeft, shackleLeft + shackleWidth).forEach { x ->
                drawLine(
                    color = tint,
                    start = Offset(x, legTop),
                    end = Offset(x, legBottom),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
            }
        }

        drawRoundRect(
            color = tint,
            topLeft = Offset(bodyLeft, bodyTop),
            size = Size(bodyWidth, bodyHeight),
            cornerRadius = CornerRadius(stroke * 1.7f),
        )

        val keyholeCenter = Offset(size.width / 2f, bodyTop + bodyHeight * 0.38f)
        drawCircle(
            color = keyholeColor,
            radius = size.minDimension * 0.055f,
            center = keyholeCenter,
        )
        drawRoundRect(
            color = keyholeColor,
            topLeft = Offset(keyholeCenter.x - stroke * 0.28f, keyholeCenter.y),
            size = Size(stroke * 0.56f, bodyHeight * 0.30f),
            cornerRadius = CornerRadius(stroke * 0.3f),
        )
    }
}

private val ILLUSTRATION_HEIGHT = 244.dp

private const val SETTLE_PAUSE_MS = 280L
private const val DEMO_PIN_LENGTH = PinManager.MIN_PIN_LENGTH

private val SNAP_SPRING = spring<Float>(
    dampingRatio = Spring.DampingRatioMediumBouncy,
    stiffness = Spring.StiffnessLow,
)

@Preview(showBackground = true, heightDp = 720)
@Composable
private fun VaultPagePreview() {
    VaultKeeperTheme {
        OnboardingPageContent(OnboardingPage.VAULT, active = true, samplePassword = "", onReroll = {})
    }
}

@Preview(showBackground = true, heightDp = 720, name = "Generator")
@Composable
private fun GeneratorPagePreview() {
    VaultKeeperTheme {
        OnboardingPageContent(
            page = OnboardingPage.GENERATOR,
            active = true,
            samplePassword = "aK7#pQ2vL9!mR4xZ",
            onReroll = {},
        )
    }
}

@Preview(showBackground = true, heightDp = 720, name = "Groups")
@Composable
private fun GroupsPagePreview() {
    VaultKeeperTheme {
        OnboardingPageContent(OnboardingPage.GROUPS, active = true, samplePassword = "", onReroll = {})
    }
}

@Preview(showBackground = true, heightDp = 720, name = "Backup")
@Composable
private fun BackupPagePreview() {
    VaultKeeperTheme {
        OnboardingPageContent(OnboardingPage.BACKUP, active = false, samplePassword = "", onReroll = {})
    }
}
