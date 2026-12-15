package com.homeflix.tv.screensaver

import android.graphics.Matrix
import android.view.TextureView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.Shadow
import com.homeflix.tv.presentation.ui.InfoTagDeck
import com.homeflix.tv.presentation.ui.TagPace
import com.homeflix.tv.presentation.ui.rememberRevealStage
import com.homeflix.tv.presentation.ui.revealStep
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import com.homeflix.tv.core.PreviewPlayer
import com.homeflix.tv.presentation.ui.BrandWordmark
import com.homeflix.tv.presentation.ui.SizedImage
import com.homeflix.tv.presentation.ui.TitleLogo
import com.homeflix.tv.presentation.ui.Tv
import com.homeflix.tv.util.DeviceCapabilities
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The Netflix-style screen saver, drawn over the whole app while
 * [ScreensaverController.showing]. Each slide is an upcoming trailer or a
 * clip of a movie just added: its backdrop drifts in slowly, then the clip
 * takes over full screen. It keeps playing until a key is pressed; it never fades to black. The
 * TV's own sleep timer work.
 *
 * The words, Netflix-clip style and slower than Coming Soon (this is ambient):
 * 1. A red tag slides in at the top left ("COMING SOON · Atlas Falls"), then
 *    gives way to the next ("NOW PLAYING", when it arrives or was added, its
 *    rating or genre, "UP NEXT").
 * 2. In the lower half, the details rise in one at a time: poster, title logo,
 *    the HomeFlix mark with the kind and when, then genres and a short line.
 * 3. The longer text steps back while the clip plays and returns near its end;
 *    at the end of a slide the details fade out, and the next slide's details
 *    step in again rather than appearing all at once.
 *
 * Smoothness: the clip plays on a TextureView that is never faded or scaled;
 * the backdrop above it fades out instead and stops moving once the clip
 * shows, the progress bar is drawn without recomposing, and the app
 * underneath isn't drawn while covered ([ScreensaverController.covered]).
 */
@UnstableApi
@Composable
fun ScreensaverOverlay(controller: ScreensaverController, repository: ScreensaverRepository, previewPlayer: PreviewPlayer) {
    val showing by controller.showing.collectAsState()
    // A hero trailer or clip playing on screen is media playing: no screen saver over it.
    LaunchedEffect(previewPlayer) {
        previewPlayer.visibleKey.collect { controller.onPreviewPlaying(it != null) }
    }
    AnimatedVisibility(showing, enter = fadeIn(tween(FADE_IN_MS)), exit = fadeOut(tween(250))) {
        ScreensaverScreen(controller, repository, previewPlayer)
    }
}

private const val FADE_IN_MS = 900
private const val ART_LEAD_MS = 2_500L      // the backdrop shows alone before the clip takes over
private const val STILL_SLIDE_MS = 12_000L  // a slide with no clip
private const val MAX_CLIP_MS = 45_000L     // a clip with no set length
private const val FIRST_FRAME_WAIT_MS = 8_000L
private const val DETAILS_MS = 7_000L       // the longer text shows this long once the clip starts…
private const val DETAILS_AGAIN_MS = 6_000L // …and comes back this long before it ends
private const val ART_FADE_MS = 800

@UnstableApi
@Composable
private fun ScreensaverScreen(controller: ScreensaverController, repository: ScreensaverRepository, previewPlayer: PreviewPlayer) {
    val context = LocalContext.current
    val sound by controller.settings.sound.collectAsState()
    val videoAllowed = remember { !DeviceCapabilities.isVeryLowRam(context) }

    // One video decoder at a time: the hero previews underneath pause while we show.
    DisposableEffect(previewPlayer) {
        previewPlayer.suspendForScreensaver()
        onDispose { previewPlayer.resumeAfterScreensaver() }
    }
    // Once faded in, the app underneath stops being drawn.
    LaunchedEffect(Unit) { delay(FADE_IN_MS + 50L); controller.setCovered(true) }
    DisposableEffect(Unit) { onDispose { controller.setCovered(false) } }

    val player = remember(sound) { ScreensaverPlayer(context.applicationContext, sound) }
    DisposableEffect(player) { onDispose { player.release() } }

    var slides by remember { mutableStateOf(repository.cachedSlides()) }
    LaunchedEffect(Unit) {
        val fresh = repository.slides()
        if (fresh.isNotEmpty()) slides = fresh
        else if (slides.isEmpty()) controller.hide() // nothing to show (server unreachable): stay in the app
    }
    val latest by rememberUpdatedState(slides)

    // Keep the TV awake while slides play; after a long while, fade to black and let it sleep.
    var resting by remember { mutableStateOf(false) }
    // The user wants it to keep playing, never black out (a black screen reads as a TV that went off).
    val view = LocalView.current
    DisposableEffect(resting) {
        view.keepScreenOn = !resting
        onDispose { view.keepScreenOn = false }
    }

    var slide by remember { mutableStateOf<SaverSlide?>(null) }
    // The last slide's backdrop stays underneath, so a backdrop that is still loading never shows black.
    var behind by remember { mutableStateOf<SaverSlide?>(null) }
    var artVisible by remember { mutableStateOf(true) }
    var details by remember { mutableStateOf(true) }
    // Counts slides, so the same title coming round again still replays its reveal.
    var slideSeq by remember { mutableIntStateOf(0) }
    // The details fade out together at the end of a slide.
    var leaving by remember { mutableStateOf(false) }
    val progress = remember { Animatable(0f) }

    LaunchedEffect(slides.isNotEmpty(), resting, player) {
        if (latest.isEmpty() || resting) {
            player.stop()
            slide = null
            return@LaunchedEffect
        }
        var index = latest.indices.random() // a different first title each time
        while (isActive) {
            val list = latest
            val s = list[index % list.size]
            behind = slide ?: s
            slide = s
            slideSeq++
            leaving = false
            artVisible = true
            details = true
            progress.snapTo(0f)
            val url = s.videoUrl
            var shown = false
            if (videoAllowed && url != null) {
                player.load(url, s.videoStart) // buffers, paused, while the backdrop shows
                delay(ART_LEAD_MS)
                val first = withTimeoutOrNull(FIRST_FRAME_WAIT_MS) {
                    player.state.first { it != ScreensaverPlayer.State.Loading && it != ScreensaverPlayer.State.Idle }
                }
                if (first == ScreensaverPlayer.State.Playing) {
                    shown = true
                    player.start()
                    artVisible = false
                    val length = if (s.videoDuration > 0) (s.videoDuration * 1_000).toLong() else MAX_CLIP_MS
                    val bar = launch { progress.animateTo(1f, tween(length.toInt(), easing = LinearEasing)) }
                    val text = launch {
                        delay(DETAILS_MS); details = false
                        if (length > DETAILS_MS + DETAILS_AGAIN_MS * 2) { delay(length - DETAILS_MS - DETAILS_AGAIN_MS); details = true }
                    }
                    withTimeoutOrNull(length) {
                        player.state.first { it == ScreensaverPlayer.State.Ended || it == ScreensaverPlayer.State.Failed }
                    }
                    bar.cancel(); text.cancel()
                    leaving = true                // the details fade out as they are (no jump)
                    artVisible = true            // the backdrop fades back in over the clip
                    delay(ART_FADE_MS.toLong())
                    player.fadeOutAndStop()
                } else {
                    player.stop()
                }
            }
            if (!shown) {
                val bar = launch { progress.animateTo(1f, tween(STILL_SLIDE_MS.toInt(), easing = LinearEasing)) }
                delay(STILL_SLIDE_MS)
                bar.cancel()
                leaving = true
                delay(LEAVE_MS)
            }
            index = (index + 1) % latest.size.coerceAtLeast(1)
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val s = slide
        if (s != null) {
            behind?.let { key(it.key) { SlideArt(it, moving = false) } }
            // The clip, underneath; never faded or scaled itself (that costs frames on TV GPUs).
            SaverVideo(player)
            val artAlpha by animateFloatAsState(if (artVisible) 1f else 0f, tween(ART_FADE_MS), label = "saverArt")
            if (artAlpha > 0f) {
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = artAlpha }) {
                    Crossfade(targetState = s, animationSpec = tween(1_000), label = "saverArtSlide") { SlideArt(it, moving = artVisible) }
                }
            }
            Scrims()
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val k = (maxHeight.value / 540f).coerceIn(0.8f, 1.4f)
                val stage = rememberRevealStage(slideSeq, steps = SAVER_STEPS, stepMs = 380, startMs = 700)
                val leave = animateFloatAsState(if (leaving) 1f else 0f, tween(if (leaving) LEAVE_MS.toInt() else 0), label = "saverLeave")
                val next = latest.getOrNull((latest.indexOfFirst { it.key == s.key } + 1).mod(latest.size.coerceAtLeast(1)))
                // A soft shade behind the tag, so a bright sky in a clip can't wash it out.
                Box(Modifier.fillMaxWidth().height((120 * k).dp)
                    .background(Brush.verticalGradient(0f to Color(0x66000000), 1f to Color.Transparent)))
                InfoTagDeck(
                    tags = SaverText.tags(s, next, withVideo = videoAllowed),
                    key = slideSeq,
                    modifier = Modifier.align(Alignment.TopStart).padding(start = (64 * k).dp, top = (40 * k).dp),
                    scale = k,
                    pace = TagPace(startMs = 600, holdMs = 3_600, gapMs = 700, restMs = 20_000, cycles = 1)
                )
                SlideInfo(
                    s, details, { progress.value }, stage, k,
                    Modifier.align(Alignment.BottomStart)
                        .heightIn(max = maxHeight * 0.5f)
                        .graphicsLayer { alpha = 1f - leave.value; translationY = leave.value * 12f }
                )
            }
        }
        PressAnyButtonHint(Modifier.align(Alignment.BottomEnd))
    }
}

/** Backdrop (poster when there is none) with a slow push-in while it's the only thing showing. */
@Composable
private fun SlideArt(s: SaverSlide, moving: Boolean) {
    val zoom = remember(s.key) { Animatable(1.0f) }
    LaunchedEffect(s.key, moving) {
        if (moving) zoom.animateTo(1.12f, tween(30_000, easing = LinearEasing)) // stops while the clip covers it
    }
    Box(
        Modifier.fillMaxSize().clipToBounds().graphicsLayer {
            scaleX = zoom.value
            scaleY = zoom.value
            transformOrigin = TransformOrigin(0.7f, 0.4f)
        }
    ) {
        SizedImage(s.backdropUrl ?: s.posterUrl, 1280.dp, 720.dp, Modifier.fillMaxSize(), crossfadeMs = 400)
    }
}

@UnstableApi
@Composable
private fun SaverVideo(player: ScreensaverPlayer) {
    val aspect by player.videoAspect.collectAsState()
    AndroidView(
        factory = { ctx ->
            TextureView(ctx).also { tv ->
                player.attach(tv)
                tv.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ -> cover(v as TextureView, player.videoAspect.value) }
            }
        },
        update = { cover(it, aspect) },
        onRelease = { player.detach(it) },
        modifier = Modifier.fillMaxSize()
    )
}

/** Cover-scale the video to the screen without distortion (TextureView stretches by default). */
private fun cover(view: TextureView, videoAspect: Float) {
    val w = view.width.toFloat()
    val h = view.height.toFloat()
    if (w <= 0f || h <= 0f || videoAspect <= 0f) return
    val viewAspect = w / h
    val zoom = 1.02f
    val (sx, sy) = if (videoAspect > viewAspect) (videoAspect / viewAspect) * zoom to zoom else zoom to (viewAspect / videoAspect) * zoom
    view.setTransform(Matrix().apply { setScale(sx, sy, w / 2f, h / 2f) })
}

private val LeftScrim = Brush.horizontalGradient(0f to Color(0xCC000000), 0.45f to Color(0x55000000), 0.7f to Color.Transparent)
private val BottomScrim = Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color(0xE6000000))

@Composable
private fun Scrims() {
    Box(Modifier.fillMaxSize().background(LeftScrim))
    Box(Modifier.fillMaxSize().background(BottomScrim))
}

/** Reveal steps: 1 poster, 2 title logo, 3 mark/kind/when, 4 genres and rating, 5 short line, 6 progress. */
private const val SAVER_STEPS = 6
private const val LEAVE_MS = 500L

@Composable
private fun SlideInfo(s: SaverSlide, details: Boolean, progress: () -> Float, stage: State<Int>, k: Float, modifier: Modifier) {
    Row(
        modifier.padding(start = (64 * k).dp, end = (64 * k).dp, bottom = (52 * k).dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy((24 * k).dp)
    ) {
        // 1. The poster, like a card standing at the bottom of the screen.
        Box(
            Modifier.revealStep(stage, 1, rise = (28 * k).dp, durationMs = 700)
                .size((112 * k).dp, (168 * k).dp)
                .shadow(16.dp, RoundedCornerShape(6.dp))
                .clip(RoundedCornerShape(6.dp))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(6.dp))
                .background(Tv.Surface)
        ) {
            SizedImage(s.posterUrl ?: s.backdropUrl, 112.dp, 168.dp, Modifier.fillMaxSize(), contentDescription = s.title)
        }
        Column(Modifier.widthIn(max = (560 * k).dp)) {
            // 3. The small HomeFlix mark and what this is, like Netflix's "N FILM".
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.revealStep(stage, 3, rise = 10.dp, durationMs = 600)) {
                BrandWordmark(fontSize = (15 * k).sp, markSize = (12 * k).dp)
                Text(
                    SaverText.badge(s),
                    color = if (s.isComingSoon) Tv.Red else Color.White,
                    fontSize = (12 * k).sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp
                )
            }
            // 2. The title logo.
            Box(Modifier.padding(top = (10 * k).dp).revealStep(stage, 2, rise = (14 * k).dp, durationMs = 700)) {
                TitleLogo(
                    logoUrl = s.logoUrl,
                    title = s.title,
                    maxWidth = (420 * k).dp,
                    maxHeight = (110 * k).dp,
                    textStyle = TextStyle(color = Color.White, fontSize = (40 * k).sp, fontWeight = FontWeight.ExtraBold, lineHeight = (44 * k).sp,
                        shadow = Shadow(Color.Black, blurRadius = 12f))
                )
            }
            // 3. When it arrives, or when it was added.
            val whenLine = SaverText.whenLine(s)
            if (whenLine.isNotBlank()) {
                Text(whenLine, color = Color.White, fontSize = (16 * k).sp, fontWeight = FontWeight.SemiBold,
                    style = TextStyle(shadow = Shadow(Color.Black, blurRadius = 8f)),
                    modifier = Modifier.padding(top = (12 * k).dp).revealStep(stage, 3, rise = 10.dp, durationMs = 600))
            }
            // The longer text steps back while the clip plays and gives its space back, so the
            // title logo settles down beside the poster and both stay lined up at the bottom.
            AnimatedVisibility(
                visible = details,
                enter = fadeIn(tween(600)) + expandVertically(tween(600), expandFrom = Alignment.Top),
                exit = fadeOut(tween(600)) + shrinkVertically(tween(600), shrinkTowards = Alignment.Top)
            ) { Column {
                // 4. Year, genres, rating.
                val meta = SaverText.meta(s)
                if (meta.isNotBlank()) {
                    Text(meta, color = Tv.TextSecondary, fontSize = (14 * k).sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(top = (6 * k).dp).revealStep(stage, 4, rise = 8.dp, durationMs = 600))
                }
                // 5. One short line: the tagline or the start of the story.
                val blurb = SaverText.blurb(s)
                if (blurb.isNotBlank()) {
                    Text(blurb, color = Color.White.copy(alpha = 0.86f), fontSize = (15 * k).sp, lineHeight = (21 * k).sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(shadow = Shadow(Color.Black, blurRadius = 8f)),
                        modifier = Modifier.padding(top = (8 * k).dp).revealStep(stage, 5, rise = 8.dp, durationMs = 600))
                }
            } }
            // 6. How long this slide has left, drawn without recomposing every frame.
            Box(
                Modifier.padding(top = (16 * k).dp).revealStep(stage, 6, rise = 0.dp).width((160 * k).dp).height(2.dp).drawBehind {
                    val r = CornerRadius(size.height, size.height)
                    drawRoundRect(Color.White.copy(alpha = 0.22f), cornerRadius = r)
                    drawRoundRect(Color.White.copy(alpha = 0.9f), size = Size(size.width * progress().coerceIn(0f, 1f), size.height), cornerRadius = r)
                }
            )
        }
    }
}

@Composable
private fun PressAnyButtonHint(modifier: Modifier) {
    var visible by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { delay(5_000); visible = false }
    val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(800), label = "saverHint")
    Text(
        "Press any button to return to HomeFlix",
        color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp,
        modifier = modifier.padding(end = 64.dp, bottom = 52.dp).graphicsLayer { this.alpha = alpha }
    )
}
