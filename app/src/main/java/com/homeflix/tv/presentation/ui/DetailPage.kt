package com.homeflix.tv.presentation.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi

/** Space above the title logo, under the top bar. */
private val TopInset = Tv.NavHeight + 28.dp

/** The logo always gets this box, so nothing under it moves when the logo loads or is missing. */
private val LogoBoxHeight = 104.dp

/** Height of the soft fade where rows slide out under the title block. */
private val EdgeFade = 28.dp

/**
 * Title page shared by movies and shows, laid out like Netflix on TV.
 *
 * Three layers that never fight each other:
 * 1. the artwork / trailer fills the screen and stays put (it doesn't scroll,
 *    zoom or take over the screen, and the text never fades out on a timer);
 * 2. the title logo, meta line and quality labels sit at a fixed spot top-left;
 * 3. below them, a clipped list holds the synopsis + buttons and then the rows
 *    ([rows]). Moving ▼ scrolls only this list, so rows slide up under the
 *    title block (with a soft fade) and can never cover the logo.
 *
 * [atTop] is true while focus is on the buttons: the trailer plays and the art
 * is bright. Lower down the art dims so the rows read clearly.
 */
@UnstableApi
@Composable
fun DetailPage(
    listState: LazyListState,
    atTop: Boolean,
    previewKey: String,
    previewUrl: String?,
    backdropUrl: String,
    logoUrl: String?,
    title: String,
    meta: String,
    labels: List<String>,
    description: String?,
    modifier: Modifier = Modifier,
    progress: Float? = null,
    progressLabel: String? = null,
    credits: List<String> = emptyList(),
    /** How much of the first row shows under the buttons before ▼ is pressed. */
    peek: Dp = 40.dp,
    belowHint: String? = null,
    infoModifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit,
    rows: LazyListScope.() -> Unit
) {
    val preview = LocalPreviewPlayer.current
    val epoch by (preview?.epoch ?: remember { kotlinx.coroutines.flow.MutableStateFlow(0) }).collectAsState()
    LaunchedEffect(atTop, previewKey, previewUrl, epoch) {
        val p = preview ?: return@LaunchedEffect
        if (atTop) p.request(previewKey, previewUrl, revealDelayMs = 1_800, dwellMs = 600, withSound = true) else p.cancel(previewKey)
    }
    StopPreviewOnLeave(previewKey, requesting = atTop)
    val dim by animateFloatAsState(if (atTop) 0f else 0.55f, tween(Tv.ScrollMotionMs, easing = Tv.Ease), label = "dim")
    val infoAlpha by animateFloatAsState(if (atTop) 1f else 0f, tween(if (atTop) 220 else 160), label = "info")

    Box(modifier.fillMaxSize()) {
        // 1. Fixed artwork + trailer.
        SizedImage(backdropUrl, 960.dp, 540.dp, Modifier.fillMaxSize(), alignment = Alignment.TopCenter, crossfadeMs = 300)
        PreviewVideo(previewKey, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Tv.LeftScrim))
        Box(Modifier.fillMaxSize().background(Tv.HeroBottomScrim))
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = dim }.background(Color.Black))

        Column(Modifier.fillMaxSize()) {
            Spacer(Modifier.height(TopInset))
            // 2. Fixed title block.
            Column(Modifier.padding(start = Tv.Keyline + 8.dp).fillMaxWidth(0.55f)) {
                Box(Modifier.height(LogoBoxHeight).fillMaxWidth(), contentAlignment = Alignment.BottomStart) {
                    TitleLogo(
                        logoUrl = logoUrl,
                        title = title,
                        maxWidth = 340.dp,
                        maxHeight = LogoBoxHeight,
                        textStyle = TextStyle(color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Black,
                            lineHeight = 38.sp, shadow = Shadow(Color.Black, blurRadius = 12f))
                    )
                }
                MetaLine(meta, labels, Modifier.padding(top = 12.dp))
            }

            // 3. Scrolling area, clipped below the title block.
            BoxWithConstraints(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        // Soft top edge: rows fade out as they slide under the title.
                        drawRect(
                            // Past endY the gradient clamps to opaque, so the rest shows as is.
                            Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, startY = 0f, endY = EdgeFade.toPx()),
                            blendMode = BlendMode.DstIn
                        )
                    }
            ) {
                val viewport = maxHeight
                ManualFocusScroll {
                    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                        item(key = "info") {
                            Column(Modifier.fillMaxWidth().height((viewport - peek).coerceAtLeast(160.dp))) {
                                Column(
                                    Modifier
                                        .padding(start = Tv.Keyline + 8.dp, top = EdgeFade / 2)
                                        .fillMaxWidth(0.52f)
                                        .graphicsLayer { alpha = infoAlpha }
                                        .then(infoModifier)
                                ) {
                                    if (progress != null && progress > 0f) {
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 10.dp)) {
                                            Box(Modifier.width(180.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x55FFFFFF))) {
                                                Box(Modifier.fillMaxWidth(progress.coerceIn(0.02f, 1f)).fillMaxHeight().background(Tv.Red))
                                            }
                                            progressLabel?.let { Text(it, color = Tv.TextSecondary, fontSize = 14.sp, modifier = Modifier.padding(start = 12.dp)) }
                                        }
                                    }
                                    description?.let {
                                        Text(it, color = Tv.TextSecondary, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 3,
                                            overflow = TextOverflow.Ellipsis)
                                    }
                                    credits.forEach {
                                        Text(it, color = Tv.TextMuted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(top = 4.dp))
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(top = 18.dp),
                                        content = actions
                                    )
                                }
                                Spacer(Modifier.weight(1f))
                                if (belowHint != null) {
                                    Text("▼  $belowHint", color = Tv.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 12.dp)
                                            .graphicsLayer { alpha = infoAlpha })
                                }
                            }
                        }
                        rows()
                        // Room for the last row to scroll up to the top of this area.
                        item(key = "pad") { Spacer(Modifier.height(viewport * 0.6f)) }
                    }
                }
            }
        }
    }
}

/** "2024  •  PG-13  •  2h 10m" followed by outlined quality labels ("4K", "Dolby Vision", "5.1"). */
@Composable
fun MetaLine(meta: String, labels: List<String>, modifier: Modifier = Modifier) {
    if (meta.isBlank() && labels.isEmpty()) return
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (meta.isNotBlank()) {
            Text(meta, color = Tv.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(end = 4.dp))
        }
        labels.take(5).forEach { QualityLabel(it) }
    }
}

@Composable
private fun QualityLabel(text: String) {
    val shape = RoundedCornerShape(3.dp)
    // Brand formats get a filled chip, plain specs an outline, as on Netflix.
    val filled = text.startsWith("Dolby") || text == "4K" || text.startsWith("HDR") || text == "DTS:X"
    Text(
        text,
        color = if (filled) Color.Black else Color(0xFFE6E6E6),
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.4.sp,
        maxLines = 1,
        modifier = Modifier
            .clip(shape)
            .then(if (filled) Modifier.background(Color(0xE6FFFFFF)) else Modifier.border(1.dp, Color(0x99FFFFFF), shape))
            .padding(horizontal = 5.dp, vertical = 1.dp)
    )
}
