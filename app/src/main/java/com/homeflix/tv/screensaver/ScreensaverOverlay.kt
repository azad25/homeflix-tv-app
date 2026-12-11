package com.homeflix.tv.screensaver

import android.graphics.Matrix
import android.view.TextureView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The Netflix-style screen saver, drawn over the whole app while
 * [ScreensaverController.showing]. Each slide is an upcoming trailer or a
 * clip of a movie just added: its backdrop drifts in slowly (Ken Burns),
 * then the clip fades in over it. The poster, title logo and a "Coming soon"
 * or "New on HomeFlix" pill sit at the bottom and swap sides every slide
 * (gentler on OLED panels), the next titles wait in a small "Up next" rail,
 * and the HomeFlix logo and a clock stay at the top. After [MAX_RUN_MS] it
 * settles into a quiet logo-only screen and lets the TV's own sleep timer work.
 */
@UnstableApi
@Composable
fun ScreensaverOverlay(controller: ScreensaverController, repository: ScreensaverRepository, previewPlayer: PreviewPlayer) {
    val showing by controller.showing.collectAsState()
    AnimatedVisibility(showing, enter = fadeIn(tween(900)), exit = fadeOut(tween(250))) {
        ScreensaverScreen(controller, repository, previewPlayer)
    }
}

private const val MAX_RUN_MS = 30 * 60_000L
private const val ART_LEAD_MS = 1_800L      // the backdrop shows alone before the clip fades in
private const val STILL_SLIDE_MS = 11_000L  // a slide with no clip
private const val MAX_CLIP_MS = 45_000L     // a clip with no set length
private const val FIRST_FRAME_WAIT_MS = 8_000L
private const val VIDEO_FADE_MS = 700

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
    val player = remember(sound) { ScreensaverPlayer(context.applicationContext, sound) }
    DisposableEffect(player) { onDispose { player.release() } }

    var slides by remember { mutableStateOf(repository.cachedSlides()) }
    LaunchedEffect(Unit) { repository.slides().takeIf { it.isNotEmpty() }?.let { slides = it } }
    val latest by rememberUpdatedState(slides)

    // Keep the TV awake while slides play; at rest the TV may sleep on its own timer.
    var resting by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(MAX_RUN_MS); resting = true }
    val view = LocalView.current
    DisposableEffect(resting) {
        view.keepScreenOn = !resting
        onDispose { view.keepScreenOn = false }
    }

    var index by remember { mutableIntStateOf(0) }
    var slideNo by remember { mutableIntStateOf(0) }
    var slide by remember { mutableStateOf<SaverSlide?>(null) }
    var videoOn by remember { mutableStateOf(false) }
    val progress = remember { Animatable(0f) }

    LaunchedEffect(slides.isNotEmpty(), resting, player) {
        if (latest.isEmpty() || resting) {
            videoOn = false
            player.stop()
            slide = null
            return@LaunchedEffect
        }
        index = latest.indices.random() // a different first title each time
        while (isActive) {
            val list = latest
            val s = list[index % list.size]
            slide = s
            slideNo++
            videoOn = false
            progress.snapTo(0f)
            val url = s.videoUrl
            var shown = false
            if (videoAllowed && url != null) {
                delay(ART_LEAD_MS)
                player.play(url, s.videoStart)
                val first = withTimeoutOrNull(FIRST_FRAME_WAIT_MS) {
                    player.state.first { it != ScreensaverPlayer.State.Loading && it != ScreensaverPlayer.State.Idle }
                }
                if (first == ScreensaverPlayer.State.Playing) {
                    shown = true
                    videoOn = true
                    val length = if (s.videoDuration > 0) (s.videoDuration * 1_000).toLong() else MAX_CLIP_MS
                    val bar = launch { progress.animateTo(1f, tween(length.toInt(), easing = LinearEasing)) }
                    withTimeoutOrNull(length) {
                        player.state.first { it == ScreensaverPlayer.State.Ended || it == ScreensaverPlayer.State.Failed }
                    }
                    bar.cancel()
                    videoOn = false              // the art fades back in under the clip
                    delay(VIDEO_FADE_MS.toLong())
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
        if (s == null) {
            RestingLogo(dim = resting)
        } else {
            Crossfade(targetState = s, animationSpec = tween(1_100), label = "saverArt") { SlideArt(it, slideNo) }
            SaverVideo(player, videoOn)
            Scrims()
            val onLeft = slideNo % 2 == 1
            Crossfade(targetState = s to onLeft, animationSpec = tween(700), label = "saverInfo") { (shownSlide, left) ->
                Box(Modifier.fillMaxSize()) {
                    SlideInfo(shownSlide, progress.value, Modifier.align(if (left) Alignment.BottomStart else Alignment.BottomEnd))
                    UpNext(
                        upNext(latest, index),
                        Modifier.align(if (left) Alignment.BottomEnd else Alignment.BottomStart)
                    )
                }
            }
        }
        TopBar(Modifier.align(Alignment.TopCenter), showBrand = s != null)
        PressAnyButtonHint(Modifier.align(Alignment.BottomCenter))
    }
}

private fun upNext(list: List<SaverSlide>, index: Int): List<SaverSlide> =
    if (list.size < 2) emptyList() else (1..minOf(3, list.size - 1)).map { list[(index + it) % list.size] }

/** Backdrop (poster when there is none) with a slow push-in, alternating direction. */
@Composable
private fun SlideArt(s: SaverSlide, slideNo: Int) {
    val zoom = remember(s.key) { Animatable(1.0f) }
    LaunchedEffect(s.key) { zoom.animateTo(1.14f, tween(26_000, easing = LinearEasing)) }
    val dir = if (slideNo % 2 == 0) 1f else -1f
    Box(
        Modifier.fillMaxSize().clipToBounds().graphicsLayer {
            scaleX = zoom.value
            scaleY = zoom.value
            translationX = (zoom.value - 1f) * size.width * 0.35f * dir
        }
    ) {
        SizedImage(s.backdropUrl ?: s.posterUrl, 960.dp, 540.dp, Modifier.fillMaxSize(), crossfadeMs = 400)
    }
}

@UnstableApi
@Composable
private fun SaverVideo(player: ScreensaverPlayer, on: Boolean) {
    val alpha by animateFloatAsState(if (on) 1f else 0f, tween(VIDEO_FADE_MS), label = "saverVideo")
    val aspect by player.videoAspect.collectAsState()
    Box(Modifier.fillMaxSize().clipToBounds()) {
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).also { tv ->
                    player.attach(tv)
                    tv.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ -> cover(v as TextureView, player.videoAspect.value) }
                }
            },
            update = { cover(it, aspect) },
            onRelease = { player.detach(it) },
            modifier = Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }
        )
    }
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

@Composable
private fun Scrims() {
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x99000000), 0.18f to Color.Transparent)))
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color(0xF2000000))))
}

@Composable
private fun SlideInfo(s: SaverSlide, progress: Float, modifier: Modifier) {
    Row(
        modifier.padding(horizontal = 56.dp, vertical = 44.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        // The poster, like a card standing at the bottom of the screen.
        Box(
            Modifier.size(124.dp, 186.dp).clip(RoundedCornerShape(8.dp))
                .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(8.dp))
                .background(Tv.Surface)
        ) {
            SizedImage(s.posterUrl ?: s.backdropUrl, 124.dp, 186.dp, Modifier.fillMaxSize(), contentDescription = s.title)
        }
        Column(Modifier.widthIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val soon = s.isComingSoon
                Text(
                    SaverText.badge(s),
                    color = if (soon) Color.White else Color.Black,
                    fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.4.sp,
                    modifier = Modifier.clip(RoundedCornerShape(3.dp))
                        .background(if (soon) Tv.Red else Color.White)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
                val whenLine = SaverText.whenLine(s)
                if (whenLine.isNotBlank()) Text(whenLine, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
            TitleLogo(
                logoUrl = s.logoUrl,
                title = s.title,
                maxWidth = 380.dp,
                maxHeight = 112.dp,
                textStyle = TextStyle(color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 44.sp)
            )
            val meta = SaverText.meta(s)
            if (meta.isNotBlank()) Text(meta, color = Tv.TextSecondary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            val blurb = SaverText.blurb(s)
            if (blurb.isNotBlank()) {
                Text(blurb, color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp, lineHeight = 20.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            // How long this slide has left.
            Box(Modifier.padding(top = 6.dp).width(220.dp).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.22f))) {
                Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(3.dp).background(Tv.Red))
            }
        }
    }
}

@Composable
private fun UpNext(next: List<SaverSlide>, modifier: Modifier) {
    if (next.isEmpty()) return
    Column(modifier.padding(horizontal = 56.dp, vertical = 48.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("UP NEXT", color = Tv.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            next.forEachIndexed { i, n ->
                Box(
                    Modifier.size(54.dp, 81.dp).graphicsLayer { alpha = 0.85f - i * 0.2f }
                        .clip(RoundedCornerShape(4.dp)).background(Tv.Surface)
                ) {
                    SizedImage(n.posterUrl ?: n.backdropUrl, 54.dp, 81.dp, Modifier.fillMaxSize(), contentDescription = n.title)
                }
            }
        }
    }
}

/** The HomeFlix logo (top left) and the time (top right). */
@Composable
private fun TopBar(modifier: Modifier, showBrand: Boolean) {
    var now by remember { mutableStateOf(Date()) }
    LaunchedEffect(Unit) { while (true) { now = Date(); delay(15_000) } }
    val context = LocalContext.current
    val time = remember(now) { android.text.format.DateFormat.getTimeFormat(context).format(now) }
    val day = remember(now) { SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(now) }
    Row(modifier.fillMaxWidth().padding(horizontal = 56.dp, vertical = 36.dp), verticalAlignment = Alignment.Top) {
        if (showBrand) BrandWordmark(fontSize = 26.sp, markSize = 21.dp, modifier = Modifier.graphicsLayer { alpha = 0.92f })
        Spacer(Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.End) {
            Text(time, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Light)
            Text(day, color = Tv.TextSecondary, fontSize = 13.sp)
        }
    }
}

/** No slides (server unreachable) or resting: the HomeFlix logo drifting slowly over black. */
@Composable
private fun RestingLogo(dim: Boolean) {
    val x = remember { Animatable(0.3f) }
    val y = remember { Animatable(0.4f) }
    LaunchedEffect(Unit) {
        while (true) {
            val tx = (10..70).random() / 100f
            val ty = (20..75).random() / 100f
            launch { x.animateTo(tx, tween(14_000)) }
            y.animateTo(ty, tween(14_000))
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        BrandWordmark(
            fontSize = 44.sp, markSize = 34.dp,
            modifier = Modifier.offset(maxWidth * x.value, maxHeight * y.value)
                .graphicsLayer { alpha = if (dim) 0.35f else 0.85f }
        )
    }
}

@Composable
private fun PressAnyButtonHint(modifier: Modifier) {
    var visible by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { delay(6_000); visible = false }
    val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(800), label = "saverHint")
    Text(
        "Press any button to return to HomeFlix",
        color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp,
        modifier = modifier.padding(bottom = 14.dp).graphicsLayer { this.alpha = alpha }
    )
}
