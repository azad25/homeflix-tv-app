package com.homeflix.tv.screensaver

import android.graphics.Matrix
import android.view.TextureView
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
 * takes over full screen. The poster, title logo, a small HomeFlix mark and a
 * "Coming soon" / "New on HomeFlix" line sit at the bottom left; the longer
 * text steps back while the clip plays and returns near its end. After
 * [MAX_RUN_MS] it fades to black and lets the TV's own sleep timer work.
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
private const val MAX_RUN_MS = 30 * 60_000L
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
    LaunchedEffect(Unit) { delay(MAX_RUN_MS); resting = true }
    val view = LocalView.current
    DisposableEffect(resting) {
        view.keepScreenOn = !resting
        onDispose { view.keepScreenOn = false }
    }

    var slide by remember { mutableStateOf<SaverSlide?>(null) }
    var artVisible by remember { mutableStateOf(true) }
    var details by remember { mutableStateOf(true) }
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
            slide = s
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
                    details = true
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
            }
            index = (index + 1) % latest.size.coerceAtLeast(1)
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val s = slide
        if (s != null) {
            // The clip, underneath; never faded or scaled itself (that costs frames on TV GPUs).
            SaverVideo(player)
            val artAlpha by animateFloatAsState(if (artVisible) 1f else 0f, tween(ART_FADE_MS), label = "saverArt")
            if (artAlpha > 0f) {
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = artAlpha }) {
                    Crossfade(targetState = s, animationSpec = tween(1_000), label = "saverArtSlide") { SlideArt(it, moving = artVisible) }
                }
            }
            Scrims()
            AnimatedContent(
                targetState = s,
                transitionSpec = {
                    (fadeIn(tween(700, delayMillis = 250)) + slideInVertically(tween(700, delayMillis = 250)) { it / 10 })
                        .togetherWith(fadeOut(tween(300)))
                },
                modifier = Modifier.align(Alignment.BottomStart),
                label = "saverInfo"
            ) { shownSlide ->
                SlideInfo(shownSlide, details, { progress.value })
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

@Composable
private fun SlideInfo(s: SaverSlide, details: Boolean, progress: () -> Float) {
    Row(
        Modifier.padding(start = 64.dp, end = 64.dp, bottom = 52.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        // The poster, like a card standing at the bottom of the screen.
        Box(
            Modifier.size(112.dp, 168.dp)
                .shadow(16.dp, RoundedCornerShape(6.dp))
                .clip(RoundedCornerShape(6.dp))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(6.dp))
                .background(Tv.Surface)
        ) {
            SizedImage(s.posterUrl ?: s.backdropUrl, 112.dp, 168.dp, Modifier.fillMaxSize(), contentDescription = s.title)
        }
        Column(Modifier.widthIn(max = 560.dp)) {
            // The small HomeFlix mark and what this is, like Netflix's "N FILM".
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BrandWordmark(fontSize = 15.sp, markSize = 12.dp)
                Text(
                    SaverText.badge(s),
                    color = if (s.isComingSoon) Tv.Red else Color.White,
                    fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp
                )
            }
            Box(Modifier.padding(top = 10.dp)) {
                TitleLogo(
                    logoUrl = s.logoUrl,
                    title = s.title,
                    maxWidth = 440.dp,
                    maxHeight = 130.dp,
                    textStyle = TextStyle(color = Color.White, fontSize = 42.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 46.sp)
                )
            }
            val whenLine = SaverText.whenLine(s)
            if (whenLine.isNotBlank()) {
                Text(whenLine, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 12.dp))
            }
            // The longer text steps back while the clip plays and gives its space back, so the
            // title logo settles down beside the poster and both stay lined up at the bottom.
            AnimatedVisibility(
                visible = details,
                enter = fadeIn(tween(600)) + expandVertically(tween(600), expandFrom = Alignment.Top),
                exit = fadeOut(tween(600)) + shrinkVertically(tween(600), shrinkTowards = Alignment.Top)
            ) { Column {
                val meta = SaverText.meta(s)
                if (meta.isNotBlank()) {
                    Text(meta, color = Tv.TextSecondary, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(top = 6.dp))
                }
                val blurb = SaverText.blurb(s)
                if (blurb.isNotBlank()) {
                    Text(blurb, color = Color.White.copy(alpha = 0.82f), fontSize = 15.sp, lineHeight = 21.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                }
            } }
            // How long this slide has left, drawn without recomposing every frame.
            Box(
                Modifier.padding(top = 16.dp).width(160.dp).height(2.dp).drawBehind {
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
