package com.homeflix.tv.presentation.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import kotlinx.coroutines.delay

private const val CINEMATIC_IDLE_MS = 6_000L

/**
 * Full-bleed title page header shared by movie and series details: backdrop
 * that turns into the trailer (with sound), title treatment, meta, synopsis and an
 * action row. Leaves [peek] of space so the next row is visible below.
 */
@UnstableApi
@Composable
fun DetailHeader(
    previewKey: String,
    previewUrl: String?,
    previewActive: Boolean,
    backdropUrl: String,
    logoUrl: String?,
    title: String,
    meta: String,
    description: String?,
    modifier: Modifier = Modifier,
    progress: Float? = null,
    progressLabel: String? = null,
    credits: List<String> = emptyList(),
    peek: Dp = 120.dp,
    /**
     * Full-screen title page: once the trailer plays and nothing is pressed
     * for a few seconds, the text and scrims fade so the trailer fills the
     * screen; any key brings them back. Reported through [onImmersive].
     */
    cinematic: Boolean = false,
    onImmersive: (Boolean) -> Unit = {},
    belowHint: String? = null,
    actions: @Composable RowScope.() -> Unit
) {
    val preview = LocalPreviewPlayer.current
    val epoch by (preview?.epoch ?: remember { kotlinx.coroutines.flow.MutableStateFlow(0) }).collectAsState()
    LaunchedEffect(previewActive, previewKey, epoch) {
        val p = preview ?: return@LaunchedEffect
        if (previewActive) p.request(previewKey, previewUrl, revealDelayMs = 1_800, dwellMs = 600, withSound = true) else p.cancel(previewKey)
    }
    val visibleKey by (preview?.visibleKey ?: remember { kotlinx.coroutines.flow.MutableStateFlow<String?>(null) }).collectAsState()
    val trailerOn = visibleKey == previewKey
    var keyTick by remember { mutableIntStateOf(0) }
    var immersive by remember { mutableStateOf(false) }
    LaunchedEffect(cinematic, trailerOn, keyTick, previewActive) {
        immersive = false
        onImmersive(false)
        if (!cinematic || !trailerOn || !previewActive) return@LaunchedEffect
        delay(CINEMATIC_IDLE_MS)
        immersive = true
        onImmersive(true)
    }
    val infoAlpha by animateFloatAsState(if (immersive) 0f else 1f, tween(if (immersive) 900 else 250), label = "info")
    val screenH = LocalConfiguration.current.screenHeightDp.dp
    Box(
        modifier.fillMaxWidth().height(screenH - peek).clipToBounds()
            // Any key while immersed brings the info back (and still does its job).
            .onPreviewKeyEvent { keyTick++; false }
    ) {
        SizedImage(backdropUrl, 960.dp, 540.dp, Modifier.fillMaxSize(), alignment = Alignment.TopCenter, crossfadeMs = 300)
        PreviewVideo(previewKey, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = infoAlpha }.background(Tv.LeftScrim))
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = infoAlpha }.background(Tv.HeroBottomScrim))
        if (belowHint != null) {
            Text("▼  $belowHint", color = Tv.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp).graphicsLayer { alpha = infoAlpha })
        }
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(start = Tv.Keyline + 8.dp, bottom = if (belowHint != null) 52.dp else 24.dp)
                .fillMaxWidth(0.52f)
                .graphicsLayer { alpha = infoAlpha }
        ) {
            TitleLogo(
                logoUrl = logoUrl,
                title = title,
                maxWidth = 340.dp,
                maxHeight = 110.dp,
                textStyle = TextStyle(color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Black,
                    lineHeight = 38.sp, shadow = Shadow(Color.Black, blurRadius = 12f))
            )
            if (meta.isNotBlank()) {
                Text(meta, color = Tv.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, modifier = Modifier.padding(top = 14.dp))
            }
            if (progress != null && progress > 0f) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 10.dp)) {
                    Box(Modifier.width(180.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x55FFFFFF))) {
                        Box(Modifier.fillMaxWidth(progress.coerceIn(0.02f, 1f)).fillMaxHeight().background(Tv.Red))
                    }
                    progressLabel?.let { Text(it, color = Tv.TextSecondary, fontSize = 14.sp, modifier = Modifier.padding(start = 12.dp)) }
                }
            }
            description?.let {
                Text(it, color = Tv.TextSecondary, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 3,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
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
    }
}
