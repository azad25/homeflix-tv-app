package com.homeflix.tv.comingsoon

import android.view.KeyEvent as AKeyEvent
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.State
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import com.homeflix.tv.presentation.ui.InfoTagDeck
import com.homeflix.tv.presentation.ui.TagPace
import com.homeflix.tv.presentation.ui.TitleLogo
import com.homeflix.tv.presentation.ui.rememberRevealStage
import com.homeflix.tv.presentation.ui.revealStep
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.homeflix.tv.presentation.ui.SizedImage
import com.homeflix.tv.presentation.ui.Tv
import com.homeflix.tv.presentation.ui.throttleKeyRepeat

private val Safe = 48.dp

/** Full-screen Coming Soon, starting at [startKey] ("movie:123" / "tv:456"). */
@Composable
fun ComingSoonScreen(startKey: String?, onExit: () -> Unit, vm: ComingSoonViewModel = hiltViewModel()) {
    LaunchedEffect(Unit) { vm.start(startKey) }
    com.homeflix.tv.screensaver.BlockScreensaver("comingsoon") // already a wall of trailers
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.controller.pause() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { vm.controller.resume() }
    val state by vm.controller.state.collectAsState()
    ComingSoonContent(state, vm.controller, onExit) { m ->
        var view by remember { mutableStateOf<SurfaceView?>(null) }
        AndroidView(factory = { ctx -> SurfaceView(ctx).also { view = it; vm.attach(it) } }, modifier = m)
        DisposableEffect(Unit) { onDispose { view?.let(vm::detach) } }
    }
}

/**
 * Coming Soon, Netflix-clip style:
 *
 * 1. A red tag slides in at the top left ("COMING SOON · Atlas Falls"), holds,
 *    and gives way to the next one (when it's out, its rank, studio, reminder,
 *    what's up next). It keeps playing over the trailer even when the rest hides.
 * 2. The details rise in one by one in the lower half: poster, title logo,
 *    release date, a short description, genres, then Notify Me / Details.
 * 3. On the next title the old details fade out and the same steps run again,
 *    so nothing pops in all at once. Any key press shows everything at once.
 *
 * Everything is sized from the screen ([k] = height / 540 dp), and the details
 * never take more than about the bottom half.
 */
@Composable
fun ComingSoonContent(state: ComingSoonState, c: ComingSoonController, onExit: () -> Unit, video: @Composable (Modifier) -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    BackHandler { if (c.back()) onExit() }
    // Nothing coming soon (or the server can't say): leave quietly.
    LaunchedEffect(state.loading, state.items.isEmpty()) { if (!state.loading && state.items.isEmpty()) onExit() }

    Box(
        Modifier.fillMaxSize().background(Color.Black).testTag("comingsoon")
            .focusRequester(focus).focusable()
            .throttleKeyRepeat(120L)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key.nativeKeyCode) {
                    AKeyEvent.KEYCODE_DPAD_LEFT -> c.left()
                    AKeyEvent.KEYCODE_DPAD_RIGHT -> c.right()
                    AKeyEvent.KEYCODE_DPAD_UP -> c.up()
                    AKeyEvent.KEYCODE_DPAD_DOWN -> c.down()
                    AKeyEvent.KEYCODE_DPAD_CENTER, AKeyEvent.KEYCODE_ENTER, AKeyEvent.KEYCODE_NUMPAD_ENTER -> c.ok()
                    AKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, AKeyEvent.KEYCODE_MEDIA_PLAY, AKeyEvent.KEYCODE_MEDIA_PAUSE -> c.playPause()
                    AKeyEvent.KEYCODE_MEDIA_NEXT, AKeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> c.next()
                    AKeyEvent.KEYCODE_MEDIA_PREVIOUS, AKeyEvent.KEYCODE_MEDIA_REWIND -> c.previous()
                    AKeyEvent.KEYCODE_BACK -> if (c.back()) onExit()
                    else -> { c.wake(); return@onPreviewKeyEvent false }
                }
                true
            }
    ) {
        video(Modifier.fillMaxSize())
        // The backdrop covers the video until its first frame (and stays for titles without a trailer).
        val item = state.current
        if (!state.videoVisible) {
            Crossfade(targetState = item?.backdropUrl, animationSpec = tween(400), label = "csBackdrop") { url ->
                SizedImage(url, 960.dp, 540.dp, Modifier.fillMaxSize())
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val k = (maxHeight.value / 540f).coerceIn(0.8f, 1.4f)
            val screenH = maxHeight
            // Kept outside the overlay, so a woken overlay doesn't replay the steps.
            val stage = rememberRevealStage(state.revealId, steps = REVEAL_STEPS, stepMs = 260, startMs = 650, skip = state.revealAll)

            if (state.paused) {
                Icon(Icons.Filled.Pause, "Paused", tint = Color.White,
                    modifier = Modifier.align(Alignment.Center).size(64.dp).clip(RoundedCornerShape(50)).background(Color(0x99000000)).padding(12.dp))
            }
            // The details: a dark wash and the staged text, in the lower half only.
            AnimatedVisibility(
                visible = state.overlayVisible && item != null,
                enter = fadeIn(tween(220)), exit = fadeOut(tween(500)),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) { item?.let { Overlay(state, it, stage, k, screenH) } }

            // The red tag at the top left: plays over the trailer whether or not the details show.
            if (item != null) {
                val next = state.items.getOrNull((state.index + 1) % state.items.size.coerceAtLeast(1))?.takeIf { state.items.size > 1 }
                // A soft shade behind the tag so a bright sky in the trailer can't wash it out.
                Box(Modifier.fillMaxWidth().height((110 * k).dp)
                    .background(Brush.verticalGradient(0f to Color(0x66000000), 1f to Color.Transparent)))
                InfoTagDeck(
                    tags = ComingSoonTags.of(item, next),
                    key = "${item.key}#${state.revealId}",
                    modifier = Modifier.align(Alignment.TopStart).padding(start = Safe * k, top = (30 * k).dp),
                    scale = k,
                    pace = TagPace(startMs = 250, holdMs = 3_000, gapMs = 400, restMs = 12_000, cycles = 2)
                )
            }
            // Where we are in the lineup, quietly at the top right with the details.
            AnimatedVisibility(
                visible = state.overlayVisible && state.items.size > 1,
                enter = fadeIn(tween(220)), exit = fadeOut(tween(500)),
                modifier = Modifier.align(Alignment.TopEnd).padding(end = Safe * k, top = (38 * k).dp)
            ) {
                Text("${state.index + 1} / ${state.items.size}", color = Tv.TextSecondary, fontSize = (12 * k).sp, fontWeight = FontWeight.SemiBold)
            }
            state.message?.let {
                Text(it, color = Color.White, fontSize = 15.sp, modifier = Modifier.align(Alignment.TopCenter).padding(top = 40.dp)
                    .clip(RoundedCornerShape(50)).background(Color(0xCC1F1F1F)).padding(horizontal = 18.dp, vertical = 8.dp))
            }
        }
    }
}

/** Reveal steps: 1 poster, 2 title logo, 3 kind and date, 4 description, 5 genres/cast, 6 buttons. */
private const val REVEAL_STEPS = 6

@Composable
private fun Overlay(state: ComingSoonState, item: ComingSoonItem, stage: State<Int>, k: Float, screenH: Dp) {
    val browsing = state.zone == CsZone.STRIP
    Box(Modifier.fillMaxWidth().height(screenH * 0.62f).testTag("cs_overlay")) {
        // Legibility over any trailer: a wash rising from the bottom, a little deeper on the left.
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Transparent, 0.3f to Color(0x66000000), 1f to Color(0xF2000000))))
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Color(0x99000000), 0.55f to Color(0x22000000), 1f to Color.Transparent)))

        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth()
                .heightIn(max = screenH * 0.56f)
                .padding(start = Safe * k, end = Safe * k, bottom = (22 * k).dp)
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                // 1. The poster, standing at the bottom like a card.
                Box(
                    Modifier.revealStep(stage, 1, rise = (24 * k).dp)
                        .size((104 * k).dp, (156 * k).dp)
                        .shadow(14.dp, RoundedCornerShape(6.dp))
                        .clip(RoundedCornerShape(6.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(6.dp))
                        .background(Tv.Surface)
                ) {
                    SizedImage(item.posterUrl ?: item.backdropUrl, 104.dp, 156.dp, Modifier.fillMaxSize(), contentDescription = item.title)
                }
                Column(Modifier.padding(start = (22 * k).dp).widthIn(max = (620 * k).dp)) {
                    // 3. The kind line, over the title like Netflix's "SERIES".
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.revealStep(stage, 3, rise = 10.dp)) {
                        val kind = buildList {
                            add(if (item.isSeries) "SERIES" else "MOVIE")
                            item.releaseLabel?.takeIf { it.isNotBlank() }?.let { add(it.uppercase()) }
                        }.joinToString("  ·  ")
                        Text(kind, color = Tv.TextSecondary, fontSize = (12 * k).sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                        if (item.rank > 0) {
                            Text("#${item.rank} in ${if (item.isSeries) "Series" else "Movies"}", color = Color.White, fontSize = (11 * k).sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(start = 12.dp).clip(RoundedCornerShape(3.dp)).background(Tv.Red).padding(horizontal = 6.dp, vertical = 1.dp))
                        }
                    }
                    // 2. The title as its logo (text only when the title has no logo).
                    val logoH = ((if (state.details || browsing) 50 else 74) * k).dp
                    Box(Modifier.padding(top = (6 * k).dp).height(logoH).revealStep(stage, 2, rise = (12 * k).dp), contentAlignment = Alignment.BottomStart) {
                        TitleLogo(
                            logoUrl = item.logoUrl,
                            title = item.title,
                            maxWidth = (380 * k).dp,
                            maxHeight = logoH,
                            textStyle = TextStyle(color = Color.White, fontSize = ((if (state.details || browsing) 28 else 36) * k).sp, fontWeight = FontWeight.Black,
                                lineHeight = ((if (state.details || browsing) 30 else 38) * k).sp, shadow = Shadow(Color.Black, blurRadius = 14f))
                        )
                    }
                    // 3. When: "Coming Friday, February 12, 2027" with a small countdown.
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = (10 * k).dp).revealStep(stage, 3, rise = 10.dp)) {
                        val date = ComingSoonDates.fullDate(item)
                        Text(if (date.isNotBlank()) "Coming $date" else "Coming soon", color = Color.White, fontSize = (16 * k).sp, fontWeight = FontWeight.SemiBold,
                            style = TextStyle(shadow = Shadow(Color.Black, blurRadius = 8f)))
                        Text(ComingSoonDates.countdown(item.daysUntil), color = Color.White, fontSize = (12 * k).sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(start = 12.dp).clip(RoundedCornerShape(50))
                                .border(1.dp, Color(0x80FFFFFF), RoundedCornerShape(50)).padding(horizontal = 9.dp, vertical = 2.dp))
                        if (state.noTrailer) Text("   Trailer coming soon", color = Tv.TextMuted, fontSize = (12 * k).sp)
                    }
                    // While the viewer browses the strip, the longer text and the buttons step aside for it.
                    AnimatedVisibility(
                        visible = !browsing,
                        enter = fadeIn(tween(300)) + expandVertically(tween(300), expandFrom = Alignment.Top),
                        exit = fadeOut(tween(200)) + shrinkVertically(tween(300), shrinkTowards = Alignment.Top)
                    ) {
                        Column {
                            // 4. A short description (longer with Details).
                            item.overview?.takeIf { it.isNotBlank() }?.let {
                                Text(it, color = Tv.TextPrimary, fontSize = (14 * k).sp, lineHeight = (20 * k).sp, maxLines = if (state.details) 4 else 2,
                                    overflow = TextOverflow.Ellipsis, style = TextStyle(shadow = Shadow(Color.Black, blurRadius = 8f)),
                                    modifier = Modifier.padding(top = (8 * k).dp).revealStep(stage, 4, rise = 10.dp))
                            }
                            // 5. Genres and studio ("Action  •  Drama  •  Studio A"), and the cast with Details.
                            val line = (item.genres.orEmpty().take(3) + listOfNotNull(item.studio?.takeIf { it.isNotBlank() })).joinToString("  •  ")
                            if (line.isNotBlank()) {
                                Text(line, color = Tv.TextSecondary, fontSize = (13 * k).sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = (6 * k).dp).revealStep(stage, 5, rise = 8.dp))
                            }
                            item.cast.orEmpty().takeIf { it.isNotEmpty() }?.let {
                                Text("Starring  ${it.take(if (state.details) 4 else 3).joinToString(" · ")}", color = Tv.TextMuted, fontSize = (12 * k).sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = (4 * k).dp).revealStep(stage, 5, rise = 8.dp))
                            }
                            // 6. The buttons.
                            Row(Modifier.padding(top = (12 * k).dp).revealStep(stage, 6, rise = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                val on = item.notifyOn
                                CsButton(if (on) "We'll Notify You" else "Notify Me", if (on) Icons.Filled.Check else Icons.Filled.NotificationsNone,
                                    focused = state.zone == CsZone.NOTIFY, k = k)
                                item.notify?.status?.takeIf { on && it.isNotBlank() }?.let {
                                    Text(it.replaceFirstChar { c -> c.uppercase() }, color = Tv.TextMuted, fontSize = (12 * k).sp)
                                }
                                CsButton(if (state.details) "Less" else "Details", Icons.Filled.Info, focused = state.zone == CsZone.DETAILS, k = k)
                                Text("▼  More titles", color = Tv.TextMuted, fontSize = (12 * k).sp, modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                }
            }
            // The other titles, only while the viewer browses them (▼ from the buttons).
            AnimatedVisibility(
                visible = browsing,
                enter = fadeIn(tween(300, delayMillis = 120)) + expandVertically(tween(320), expandFrom = Alignment.Bottom),
                exit = fadeOut(tween(200)) + shrinkVertically(tween(300), shrinkTowards = Alignment.Bottom)
            ) { Strip(state, k) }
        }
    }
}

@Composable
private fun CsButton(text: String, icon: ImageVector, focused: Boolean, k: Float = 1f) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (focused) Color.White else Color(0x33FFFFFF))
            .padding(horizontal = (16 * k).dp, vertical = (7 * k).dp)
    ) {
        Icon(icon, null, tint = if (focused) Color.Black else Color.White, modifier = Modifier.size((18 * k).dp))
        Text("  $text", color = if (focused) Color.Black else Color.White, fontSize = (14 * k).sp, fontWeight = FontWeight.SemiBold)
    }
}

/** The upcoming titles; the playing one is lifted, outlined in white and named under it. */
@Composable
private fun Strip(state: ComingSoonState, k: Float) {
    val list = rememberLazyListState()
    LaunchedEffect(state.index) { list.animateScrollToItem((state.index - 2).coerceAtLeast(0)) }
    val w = (132 * k).dp
    val h = (74 * k).dp
    LazyRow(state = list, horizontalArrangement = Arrangement.spacedBy((10 * k).dp),
        contentPadding = PaddingValues(top = (14 * k).dp, start = 4.dp, end = 4.dp)) {
        itemsIndexed(state.items, key = { _, it -> it.key }) { i, it ->
            val current = i == state.index
            Column(Modifier.width(w).graphicsLayer { val sc = if (current) 1.05f else 1f; scaleX = sc; scaleY = sc; alpha = if (current) 1f else 0.7f }) {
                Box(
                    Modifier.fillMaxWidth().height(h).clip(RoundedCornerShape(6.dp)).background(Tv.Surface)
                        .border(if (current) 3.dp else 0.dp, if (current) Color.White else Color.Transparent, RoundedCornerShape(6.dp))
                ) {
                    SizedImage(it.backdropUrl ?: it.posterUrl, 132.dp, 74.dp, Modifier.fillMaxSize())
                    if (!it.logoUrl.isNullOrBlank()) {
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color(0xB3000000))))
                        SizedImage(it.logoUrl, 80.dp, 28.dp, Modifier.align(Alignment.BottomStart).padding(start = 6.dp, bottom = 5.dp)
                            .size((80 * k).dp, (28 * k).dp), contentScale = androidx.compose.ui.layout.ContentScale.Fit, alignment = Alignment.BottomStart)
                    }
                    if (it.notifyOn) Icon(Icons.Filled.Notifications, null, tint = Color.White,
                        modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size((16 * k).dp).clip(RoundedCornerShape(50)).background(Color(0x99000000)).padding(3.dp))
                }
                Text(if (current) it.title else ComingSoonDates.cardLine(it), color = if (current) Color.White else Tv.TextMuted,
                    fontSize = (11 * k).sp, fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = (4 * k).dp))
            }
        }
    }
}
