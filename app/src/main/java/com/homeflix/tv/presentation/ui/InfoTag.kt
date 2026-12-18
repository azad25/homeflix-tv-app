package com.homeflix.tv.presentation.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** One line of the top-left tag: a red label ("COMING SOON") and what it's about ("Atlas Falls"). */
data class InfoTag(val label: String, val text: String)

/** How a tag deck moves. Coming Soon is brisk, the screen saver is slower and calmer. */
data class TagPace(
    /** Wait before the first tag (lets the picture settle). */
    val startMs: Long = 300,
    /** How long one tag stays fully in. */
    val holdMs: Long = 3_200,
    /** Empty time between two tags. */
    val gapMs: Long = 450,
    /** Rest after the whole deck has played, before it plays again. */
    val restMs: Long = 14_000,
    /** How many times the deck plays for one title (finite, so a title doesn't nag forever). */
    val cycles: Int = 2
)

/** BOXED: red label box + dark title slab (Coming Soon). BAR: a thick red bar beside plain white text (screen saver). */
enum class TagStyle { BOXED, BAR }

private const val TAG_IN_MS = 650
private const val TAG_OUT_MS = 380

/**
 * The thick red tag at the top left, like Netflix clips on social media:
 * a red bar wipes in from the left, its label and the title beside it fade
 * in, it holds, fades away, and the next tag takes its place. Plays [tags]
 * in order, [TagPace.cycles] times per [key], then stays out of the way.
 *
 * Cheap on TV boxes: one Animatable drives everything through graphicsLayer,
 * so the text is laid out once per tag and never recomposed per frame.
 */
@Composable
fun InfoTagDeck(
    tags: List<InfoTag>,
    key: Any?,
    modifier: Modifier = Modifier,
    scale: Float = 1f,
    pace: TagPace = TagPace(),
    style: TagStyle = TagStyle.BOXED
) {
    val latest by rememberUpdatedState(tags)
    var shown by remember(key) { mutableStateOf<InfoTag?>(null) }
    val enter = remember(key) { Animatable(0f) }
    val leave = remember(key) { Animatable(0f) }

    LaunchedEffect(key) {
        delay(pace.startMs)
        repeat(pace.cycles.coerceAtLeast(1)) { cycle ->
            if (cycle > 0) delay(pace.restMs)
            var i = 0
            while (i < latest.size) {
                shown = latest.getOrNull(i) ?: break
                leave.snapTo(0f)
                enter.snapTo(0f)
                enter.animateTo(1f, tween(TAG_IN_MS, easing = LinearOutSlowInEasing))
                delay(pace.holdMs)
                leave.animateTo(1f, tween(TAG_OUT_MS))
                shown = null
                delay(pace.gapMs)
                i++
            }
        }
    }

    val tag = shown ?: return
    val density = LocalDensity.current
    val slidePx = with(density) { (14 * scale).dp.toPx() }
    if (style == TagStyle.BAR) {
        BarTag(tag, modifier, scale, slidePx, { enter.value }, { leave.value })
        return
    }
    val barH = (28 * scale).dp
    Row(
        modifier
            .testTag("info_tag")
            .height(IntrinsicSize.Min)
            .graphicsLayer {
                alpha = 1f - leave.value
                translationY = -leave.value * slidePx * 0.5f
            }
    ) {
        // The red bar: wipes open from the left, then its label fades in.
        Box(
            Modifier.height(barH)
                .graphicsLayer {
                    scaleX = (enter.value / 0.5f).coerceIn(0f, 1f)
                    transformOrigin = TransformOrigin(0f, 0.5f)
                }
                .background(Tv.Red)
                .padding(horizontal = (10 * scale).dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                tag.label, color = Color.White, fontSize = (10 * scale).sp, fontWeight = FontWeight.Black,
                letterSpacing = (1.3 * scale).sp, maxLines = 1,
                modifier = Modifier.graphicsLayer { alpha = ((enter.value - 0.35f) / 0.4f).coerceIn(0f, 1f) }
            )
        }
        // The title, on a dark slab so it reads over any trailer.
        if (tag.text.isNotBlank()) {
            Box(
                Modifier.fillMaxHeight()
                    .graphicsLayer {
                        val a = ((enter.value - 0.45f) / 0.55f).coerceIn(0f, 1f)
                        alpha = a
                        translationX = -(1f - a) * slidePx
                    }
                    .background(Color(0xD90B0B0B))
                    .padding(horizontal = (11 * scale).dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    tag.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(color = Color.White, fontSize = (12 * scale).sp, fontWeight = FontWeight.Bold,
                        shadow = Shadow(Color.Black, blurRadius = 6f)),
                    modifier = Modifier.widthIn(max = (420 * scale).dp)
                )
            }
        }
    }
}

/**
 * A staged reveal: counts from 0 up to [steps], one step every [stepMs], each
 * time [key] changes. [skip] jumps straight to the end (the viewer pressed a
 * key and wants it all now). Pair with [Modifier.revealStep].
 */
@Composable
fun rememberRevealStage(key: Any?, steps: Int, stepMs: Long, startMs: Long = 0, skip: Boolean = false): State<Int> {
    val stage = remember(key) { mutableIntStateOf(if (skip) steps else 0) }
    LaunchedEffect(key, skip) {
        if (skip) { stage.intValue = steps; return@LaunchedEffect }
        if (stage.intValue >= steps) return@LaunchedEffect
        delay(startMs)
        while (stage.intValue < steps) {
            stage.intValue += 1
            if (stage.intValue < steps) delay(stepMs)
        }
    }
    return stage
}

/**
 * Fades and lifts this element in once [stage] reaches [step]. When the stage
 * starts over (a new title) it vanishes at once, so the next title's details
 * never flash in whole before their turn. Reads the stage in the draw layer,
 * so the layout never jumps while it reveals.
 */
fun Modifier.revealStep(stage: State<Int>, step: Int, rise: Dp = 18.dp, durationMs: Int = 520): Modifier = composed {
    val on = stage.value >= step
    val a = remember { Animatable(if (on) 1f else 0f) }
    LaunchedEffect(on) { if (on) a.animateTo(1f, tween(durationMs, easing = Tv.Ease)) else a.snapTo(0f) }
    val risePx = with(LocalDensity.current) { rise.toPx() }
    graphicsLayer {
        val v = if (stage.value >= step) a.value else 0f
        alpha = v
        translationY = (1f - v) * risePx
    }
}

/**
 * The screen saver's tag: a short, thick red bar standing beside two lines of
 * white text (the small label over the title), with a soft shadow so it reads
 * over any picture. No boxes behind the text.
 */
@Composable
private fun BarTag(tag: InfoTag, modifier: Modifier, scale: Float, slidePx: Float, enter: () -> Float, leave: () -> Float) {
    val shadow = Shadow(Color.Black.copy(alpha = 0.85f), offset = androidx.compose.ui.geometry.Offset(0f, 2f), blurRadius = 10f)
    Row(
        modifier
            .testTag("info_tag")
            .height(IntrinsicSize.Min)
            .graphicsLayer {
                alpha = 1f - leave()
                translationY = -leave() * slidePx * 0.5f
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        // The bar grows from its middle, then the words slide in beside it.
        Box(
            Modifier.width((5 * scale).dp).fillMaxHeight()
                .graphicsLayer {
                    scaleY = (enter() / 0.45f).coerceIn(0f, 1f)
                    transformOrigin = TransformOrigin(0.5f, 0.5f)
                }
                .background(Tv.Red)
        )
        Column(
            Modifier.padding(start = (12 * scale).dp, top = (2 * scale).dp, bottom = (2 * scale).dp)
                .graphicsLayer {
                    val a = ((enter() - 0.3f) / 0.6f).coerceIn(0f, 1f)
                    alpha = a
                    translationX = -(1f - a) * slidePx
                }
        ) {
            Text(
                tag.label, maxLines = 1,
                style = TextStyle(color = Color.White.copy(alpha = 0.92f), fontSize = (11 * scale).sp, fontWeight = FontWeight.Black,
                    letterSpacing = (1.6 * scale).sp, shadow = shadow)
            )
            if (tag.text.isNotBlank()) {
                Text(
                    tag.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(color = Color.White, fontSize = (17 * scale).sp, fontWeight = FontWeight.Bold, shadow = shadow),
                    modifier = Modifier.widthIn(max = (460 * scale).dp)
                )
            }
        }
    }
}
