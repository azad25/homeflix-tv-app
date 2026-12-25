package com.homeflix.tv.presentation.ui

import androidx.compose.animation.AnimatedContent
import kotlinx.coroutines.flow.first
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.key
import androidx.compose.foundation.lazy.LazyListPrefetchStrategy
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.withFrameNanos
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Check
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import coil.imageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What a feed can ask the app to do. */
interface TileActions {
    fun open(tile: Tile)
    fun play(tile: Tile)
}

private val TileShape = RoundedCornerShape(Tv.TileCorner)

// ----------------------------------------------------------------------------------- buttons

/** Netflix TV pill button: white when focused, translucent otherwise. */
@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    focusRequester: FocusRequester? = null,
    compact: Boolean = false
) {
    var focused by remember { mutableStateOf(false) }
    val bg = if (focused) Tv.PillFocused else Tv.PillIdle
    val fg = if (focused) Color.Black else Color.White
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = if (compact) 14.dp else 16.dp, vertical = if (compact) 6.dp else 7.dp)
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(if (compact) 16.dp else 18.dp))
        Text(text, color = fg, fontSize = if (compact) 13.sp else 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

// ----------------------------------------------------------------------------------- tile

private fun tileHeightFor(style: RowStyle): Dp = when (style) {
    RowStyle.LANDSCAPE -> 150.dp
    RowStyle.CHANNEL -> 112.dp
    RowStyle.COMING -> 150.dp
    else -> Tv.TileHeight
}

/** How long focus must rest on a tile before it widens and starts its trailer. */
private const val ExpandDwellMs = 650L

private fun posterWidth(h: Dp): Dp = h * (2f / 3f)
private fun landscapeWidth(h: Dp): Dp = h * (16f / 9f)

/**
 * A Coming Soon title: backdrop card with the date line, a "Season 3" /
 * "New Series" chip and a bell when Notify Me is on. Resting on it ~700 ms
 * plays its trailer muted inside the card (the shared preview player).
 */
@UnstableApi
@Composable
fun ComingSoonTile(tile: Tile, focusKey: String, registry: FocusRegistry, onFocused: () -> Unit, onClick: () -> Unit) {
    val preview = LocalPreviewPlayer.current
    var focused by remember { mutableStateOf(false) }
    val h = tileHeightFor(RowStyle.COMING)
    val w = landscapeWidth(h)
    LaunchedEffect(focused) {
        val p = preview ?: return@LaunchedEffect
        if (focused && tile.previewUrl != null) p.request(tile.key, tile.previewUrl, revealDelayMs = 0, dwellMs = 700)
        else p.cancel(tile.key)
    }
    StopPreviewOnLeave(tile.key, requesting = focused && tile.previewUrl != null)
    val scale by animateFloatAsState(if (focused) 1.05f else 1f, tween(Tv.FocusMotionMs, easing = Tv.Ease), label = "csScale")
    Box(
        modifier = Modifier
            .width(w)
            .height(h)
            .registerFocus(registry, focusKey)
            .testTag("tile:$focusKey")
            .onFocusChanged {
                if (it.isFocused != focused) {
                    focused = it.isFocused
                    if (it.isFocused) onFocused()
                }
            }
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .clip(TileShape)
            .background(Tv.Surface)
    ) {
        SizedImage(tile.backdropUrl, w, h, Modifier.fillMaxSize())
        if (focused) PreviewVideo(tile.key, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Tv.BottomScrim))
        Column(Modifier.align(Alignment.BottomStart).padding(start = 10.dp, end = 10.dp, bottom = 10.dp)) {
            Text(tile.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            tile.subtitle?.takeIf { it.isNotBlank() }?.let {
                Text(it, color = Color(0xFFFFC94D), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
        tile.badge?.let {
            Text(it, color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp).clip(RoundedCornerShape(3.dp))
                    .background(Color.White).padding(horizontal = 5.dp, vertical = 1.dp))
        }
        if (tile.bell) {
            Icon(androidx.compose.material.icons.Icons.Filled.NotificationsActive, "Notify Me is on", tint = Color.White,
                modifier = Modifier.align(Alignment.TopEnd).padding(7.dp).size(20.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape).background(Color(0x99000000)).padding(3.dp))
        }
        if (focused) Box(Modifier.fillMaxSize().border(3.dp, Tv.FocusRing, TileShape))
    }
}

/**
 * A Live TV channel: the logo on a dark card, the channel number and a red
 * LIVE dot (the first tile, id 0, is "Live TV": the last channel). No trailer.
 */
@Composable
fun ChannelTile(tile: Tile, focusKey: String, registry: FocusRegistry, onFocused: () -> Unit, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val h = tileHeightFor(RowStyle.CHANNEL)
    val scale by animateFloatAsState(if (focused) 1.06f else 1f, tween(Tv.FocusMotionMs, easing = Tv.Ease), label = "chScale")
    Box(
        modifier = Modifier
            .width(landscapeWidth(h))
            .height(h)
            .registerFocus(registry, focusKey)
            .testTag("tile:$focusKey")
            .onFocusChanged {
                if (it.isFocused != focused) {
                    focused = it.isFocused
                    if (it.isFocused) onFocused()
                }
            }
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .clip(TileShape)
            .background(if (tile.channelId == null) Color(0xFF3A0A0D) else Color(0xFF1C1C1E))
            .then(if (focused) Modifier.border(3.dp, Tv.FocusRing, TileShape) else Modifier)
    ) {
        if (tile.channelId == null) {
            Column(Modifier.align(Alignment.CenterStart).padding(start = 16.dp)) {
                Text("Live TV", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(tile.subtitle ?: "Watch now", color = Color(0xCCFFFFFF), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        } else {
            Box(Modifier.align(Alignment.Center).padding(horizontal = 30.dp, vertical = 22.dp).fillMaxSize(), contentAlignment = Alignment.Center) {
                if (tile.posterUrl.isNotBlank()) {
                    coil.compose.AsyncImage(model = tile.posterUrl, contentDescription = tile.title,
                        contentScale = androidx.compose.ui.layout.ContentScale.Fit, modifier = Modifier.fillMaxSize())
                } else {
                    Text(tile.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Text(tile.id.toString(), color = Color(0xCCFFFFFF), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp))
        }
        Row(Modifier.align(Alignment.BottomStart).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Tv.Red))
            Text(" LIVE", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/**
 * A browse tile. Portrait poster at rest; once focus *settles* on it (so a held
 * D-pad never triggers it) it widens to a 16:9 backdrop with the title logo,
 * and the shared preview player starts the trailer on top of it.
 */
@UnstableApi
@Composable
fun BrowseTile(
    tile: Tile,
    style: RowStyle,
    focusKey: String,
    registry: FocusRegistry,
    onFocused: () -> Unit,
    onSettled: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    previewsEnabled: Boolean = true
) {
    val preview = LocalPreviewPlayer.current
    val epoch by (preview?.epoch ?: remember { kotlinx.coroutines.flow.MutableStateFlow(0) }).collectAsState()
    var focused by remember { mutableStateOf(false) }
    var settled by remember { mutableStateOf(false) }
    val h = tileHeightFor(style)
    val expandable = style != RowStyle.LANDSCAPE
    val expanded = expandable && settled

    LaunchedEffect(focused) {
        if (focused) {
            // Only expand once the user rests on a tile: while they move along
            // the row every tile keeps its size, so each press is one clean slide.
            delay(ExpandDwellMs)
            settled = true
            delay(Tv.FocusMotionMs.toLong() + 20)
            onSettled()
        } else {
            settled = false
        }
    }
    // Shows preview their newest uploaded episode (resolved only once focus rests here).
    val previewUrl by com.homeflix.tv.core.rememberPreviewUrl(tile, active = settled && previewsEnabled && expandable)
    LaunchedEffect(settled, epoch, previewUrl) {
        val p = preview ?: return@LaunchedEffect
        if (settled && previewsEnabled && expandable) p.request(tile.key, previewUrl, revealDelayMs = 900)
        else p.cancel(tile.key)
    }
    StopPreviewOnLeave(tile.key, requesting = settled && previewsEnabled && expandable)

    val baseW = if (style == RowStyle.LANDSCAPE) landscapeWidth(h) else posterWidth(h)
    val width by animateDpAsState(
        targetValue = if (expanded) landscapeWidth(h) else baseW,
        animationSpec = tween(Tv.FocusMotionMs, easing = Tv.Ease),
        label = "tileWidth"
    )
    val ring by animateFloatAsState(if (focused) 1f else 0f, tween(120), label = "ring")

    Box(
        modifier = modifier
            .width(width)
            .height(h)
            .registerFocus(registry, focusKey)
            .testTag("tile:$focusKey")
            .onFocusChanged {
                if (it.isFocused != focused) {
                    focused = it.isFocused
                    if (it.isFocused) onFocused()
                }
            }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .clip(TileShape)
            .background(Tv.Surface)
    ) {
        // Poster (or still for landscape rows) is always underneath.
        if (style == RowStyle.LANDSCAPE) {
            SizedImage(tile.backdropUrl, landscapeWidth(h), h, Modifier.fillMaxSize())
        } else {
            SizedImage(tile.posterUrl, posterWidth(h), h, Modifier.fillMaxSize())
        }
        if (expanded) {
            SizedImage(tile.backdropUrl, landscapeWidth(h), h, Modifier.fillMaxSize(), crossfadeMs = 220)
            PreviewVideo(tile.key, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Tv.BottomScrim))
            TitleLogo(
                logoUrl = tile.logoUrl,
                title = tile.title,
                maxWidth = landscapeWidth(h) * 0.5f,
                maxHeight = h * 0.32f,
                textStyle = TextStyle(color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    shadow = Shadow(Color.Black, blurRadius = 8f)),
                modifier = Modifier.align(Alignment.BottomStart).padding(12.dp)
            )
        }
        if (style == RowStyle.LANDSCAPE) {
            Box(Modifier.fillMaxSize().background(Tv.BottomScrim))
            Column(Modifier.align(Alignment.BottomStart).padding(start = 10.dp, end = 10.dp, bottom = 12.dp)) {
                Text(tile.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                tile.subtitle?.let {
                    Text(it, color = Tv.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        tile.progress?.let { p ->
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color(0x66FFFFFF))) {
                Box(Modifier.fillMaxWidth(p.coerceIn(0.02f, 1f)).fillMaxHeight().background(Tv.Red))
            }
        }
        if (style == RowStyle.TOP10 && tile.rank != null && !expanded) {
            Text(
                tile.rank.toString(),
                color = Color.White,
                fontSize = 64.sp,
                fontWeight = FontWeight.Black,
                style = TextStyle(shadow = Shadow(Color.Black, blurRadius = 14f)),
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 6.dp)
            )
        }
        if (tile.badge != null && style != RowStyle.LANDSCAPE && !expanded) {
            Text(
                tile.badge,
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 8.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Tv.Red)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        if (ring > 0f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = ring }
                    .border(3.dp, Tv.FocusRing, TileShape)
            )
        }
    }
}

// ----------------------------------------------------------------------------------- row

private val InfoBlockHeight = 66.dp

/** Tiles a row composes ahead of time as it scrolls into view (about one screen width of posters). */
private const val RowPrefetchCount = 7

/**
 * A titled row whose focused tile is pinned to the left keyline while the row
 * glides underneath it. The focused title's meta line and synopsis show below
 * the row (Netflix 2025 layout); the space is reserved on every row so rows
 * never change height and vertical scrolling stays perfectly smooth.
 */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@UnstableApi
@Composable
fun TileRow(
    row: ContentRow,
    active: Boolean,
    registry: FocusRegistry,
    actions: TileActions,
    onTileFocused: (focusKey: String) -> Unit,
    modifier: Modifier = Modifier,
    topPadding: Dp = 18.dp
) {
    // Nested prefetch: while the page scrolls toward this row, compose and start
    // loading its first tiles in idle frame time, so a ▼ lands on a ready row
    // instead of building ~7 tiles (and decoding their posters) in one frame.
    // Saved per row (as before) so a row keeps its scroll spot when you come back.
    val state = key(row.id) {
        rememberLazyListState(prefetchStrategy = remember { LazyListPrefetchStrategy(nestedPrefetchItemCount = RowPrefetchCount) })
    }
    val throttle = remember { Modifier.throttleKeyRepeat() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val density = LocalDensity.current
    var focusedIndex by rememberSaveable(row.id) { mutableIntStateOf(0) }
    val preview = LocalPreviewPlayer.current
    val previewsEnabled = preview?.tilePreviewsEnabled ?: false

    // The server can list a title twice; duplicate keys crash a lazy row.
    val tiles = remember(row.tiles) { row.tiles.distinctBy { it.key } }
    Column(modifier.fillMaxWidth().padding(top = topPadding)) {
        Text(
            row.title,
            color = if (active) Tv.TextPrimary else Tv.TextSecondary,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = Tv.Keyline, bottom = 8.dp)
        )
        ManualFocusScroll {
            LazyRow(
                state = state,
                contentPadding = PaddingValues(start = Tv.Keyline, end = Tv.Keyline * 4),
                horizontalArrangement = Arrangement.spacedBy(Tv.TileGap),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(tileHeightFor(row.style))
                    // Entering a row (▲/▼) lands on its remembered tile — the one
                    // pinned at the keyline — never on whatever sits under the
                    // previous row's (possibly expanded) tile.
                    .focusProperties {
                        enter = {
                            val idx = focusedIndex.coerceIn(0, (tiles.size - 1).coerceAtLeast(0))
                            val composed = state.layoutInfo.visibleItemsInfo.any { it.index == idx }
                            val tile = tiles.getOrNull(idx)
                            if (composed && tile != null) registry.requesterFor("${row.id}|${tile.key}")
                            else FocusRequester.Default
                        }
                    }
                    .focusGroup()
                    .then(throttle)
            ) {
                itemsIndexed(tiles, key = { _, t -> t.key }, contentType = { _, _ -> row.style }) { index, tile ->
                    val focusKey = "${row.id}|${tile.key}"
                    if (row.style == RowStyle.COMING) {
                        ComingSoonTile(
                            tile = tile,
                            focusKey = focusKey,
                            registry = registry,
                            onFocused = {
                                val from = focusedIndex
                                focusedIndex = index
                                onTileFocused(focusKey)
                                val basePx = with(density) { landscapeWidth(tileHeightFor(row.style)).roundToPx() }
                                scope.launch { state.slideTo(index, from, basePx) }
                            },
                            onClick = { actions.open(tile) }
                        )
                        return@itemsIndexed
                    }
                    if (row.style == RowStyle.CHANNEL) {
                        ChannelTile(
                            tile = tile,
                            focusKey = focusKey,
                            registry = registry,
                            onFocused = {
                                val from = focusedIndex
                                focusedIndex = index
                                onTileFocused(focusKey)
                                val basePx = with(density) { landscapeWidth(tileHeightFor(row.style)).roundToPx() }
                                scope.launch { state.slideTo(index, from, basePx) }
                            },
                            onClick = { actions.open(tile) }
                        )
                        return@itemsIndexed
                    }
                    BrowseTile(
                        tile = tile,
                        style = row.style,
                        focusKey = focusKey,
                        registry = registry,
                        previewsEnabled = previewsEnabled,
                        onFocused = {
                            val from = focusedIndex
                            focusedIndex = index
                            onTileFocused(focusKey)
                            val basePx = with(density) {
                                val h = tileHeightFor(row.style)
                                (if (row.style == RowStyle.LANDSCAPE || row.style == RowStyle.CHANNEL || row.style == RowStyle.COMING) landscapeWidth(h) else posterWidth(h)).roundToPx()
                            }
                            scope.launch { state.slideTo(index, from, basePx) }
                            // Warm the next tiles' stills + trailers so moving on is instant.
                            val h = tileHeightFor(row.style)
                            val w = with(density) { landscapeWidth(h).roundToPx() }
                            val hp = with(density) { h.roundToPx() }
                            for (n in listOf(index + 1, index - 1, index + 2)) {
                                tiles.getOrNull(n)?.let { t ->
                                    context.imageLoader.enqueue(ImageRequest.Builder(context).data(t.backdropUrl).size(w, hp).build())
                                }
                            }
                            if (previewsEnabled) {
                                preview?.prefetch(listOfNotNull(
                                    tiles.getOrNull(index + 1)?.previewUrl,
                                    tiles.getOrNull(index - 1)?.previewUrl
                                ))
                            }
                        },
                        // The tile grows to the right from the keyline; only near the
                        // end of a row can it run past the screen edge — reveal it then.
                        onSettled = { scope.launch { state.revealItem(index) } },
                        onClick = {
                            if (row.style == RowStyle.LANDSCAPE) actions.play(tile) else actions.open(tile)
                        }
                    )
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(InfoBlockHeight).padding(start = Tv.Keyline, top = 10.dp)) {
            val tile = if (active) tiles.getOrNull(focusedIndex) else null
            AnimatedContent(
                targetState = tile,
                transitionSpec = { fadeIn(tween(200, delayMillis = 60)) togetherWith fadeOut(tween(90)) },
                contentKey = { it?.key },
                label = "rowInfo"
            ) { t ->
                if (t != null) InfoBlock(t) else Spacer(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun InfoBlock(tile: Tile) {
    Column(Modifier.fillMaxWidth(0.62f)) {
        val meta = listOfNotNull(tile.subtitle?.takeIf { tile.progress != null }, tile.meta.takeIf { it.isNotBlank() })
            .joinToString("  •  ")
        if (meta.isNotBlank()) {
            Text(meta, color = Tv.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
        }
        tile.description?.let {
            Text(it, color = Tv.TextSecondary, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 2,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
        }
    }
}

// ----------------------------------------------------------------------------------- hero

/**
 * Full-bleed billboard that rotates through [tiles] (newest + recommended).
 * While the page is at the top the current title's trailer autoplays; when the
 * clip ends (or after a short hold for titles without one) the next title
 * crossfades in. The buttons never leave composition, so focus stays put.
 */
@UnstableApi
@Composable
fun HeroBillboard(
    tiles: List<Tile>,
    active: Boolean,
    playRequester: FocusRequester,
    onPlay: (Tile) -> Unit,
    onMoreInfo: (Tile) -> Unit,
    modifier: Modifier = Modifier,
    playLabel: (Tile) -> String = { "Play" },
    notifyOn: (Tile) -> Boolean = { it.bell },
    onNotify: (Tile) -> Unit = onMoreInfo
) {
    if (tiles.isEmpty()) return
    val preview = LocalPreviewPlayer.current
    val epoch by (preview?.epoch ?: remember { kotlinx.coroutines.flow.MutableStateFlow(0) }).collectAsState()
    var index by rememberSaveable { mutableIntStateOf(0) }
    val tile = tiles[index.mod(tiles.size)]
    val heroKey = "hero:${tile.key}"

    // One slot per title, so a title can never inherit the previous one's clip.
    val heroPreview by androidx.compose.runtime.key(tile.key) { com.homeflix.tv.core.rememberPreviewUrl(tile, active = active) }
    LaunchedEffect(active, heroKey, epoch, heroPreview) {
        val p = preview ?: return@LaunchedEffect
        if (active) p.request(heroKey, heroPreview, revealDelayMs = 1_800, dwellMs = 600, withSound = true) else p.cancel(heroKey)
    }
    StopPreviewOnLeave(heroKey, requesting = active)
    // Rotation: after the trailer finishes, or ~10 s for titles without one.
    LaunchedEffect(active, heroKey, epoch, tiles.size) {
        if (!active || tiles.size < 2) return@LaunchedEffect
        val p = preview
        val hasPreview = tile.previewUrl != null || tile.kind == TileKind.SERIES
        val playing = if (p != null && hasPreview) {
            kotlinx.coroutines.withTimeoutOrNull(7_000) { p.visibleKey.first { it == heroKey } }
        } else null
        if (playing == null) {
            delay(if (p != null && hasPreview) 3_000 else 9_000)
        } else {
            kotlinx.coroutines.withTimeoutOrNull(60_000) { p!!.endedKey.first { it == heroKey } }
            delay(1_200) // let the still settle back in before moving on
        }
        index = (index + 1).mod(tiles.size)
    }

    // More Info goes away on a Coming Soon slide: keep focus on the first button.
    var moreInfoFocused by remember { mutableStateOf(false) }
    LaunchedEffect(tile.kind) {
        if (tile.kind == TileKind.COMING && moreInfoFocused) {
            moreInfoFocused = false
            withFrameNanos { }
            runCatching { playRequester.requestFocus() }
        }
    }

    val screenH = LocalConfiguration.current.screenHeightDp.dp
    Box(modifier.fillMaxWidth().height(screenH - 132.dp).clipToBounds()) {
        Crossfade(targetState = tile, animationSpec = tween(600), label = "heroArt") { t ->
            SizedImage(t.backdropUrl, 960.dp, 540.dp, Modifier.fillMaxSize(), alignment = Alignment.TopCenter, crossfadeMs = 0)
        }
        PreviewVideo(heroKey, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Tv.LeftScrim))
        Box(Modifier.fillMaxSize().background(Tv.HeroBottomScrim))
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(start = Tv.Keyline, bottom = 18.dp)
                .fillMaxWidth(0.46f)
        ) {
            Crossfade(targetState = tile, animationSpec = tween(450), label = "heroText") { t ->
                Column {
                    TitleLogo(
                        logoUrl = t.logoUrl,
                        title = t.title,
                        maxWidth = 340.dp,
                        maxHeight = 110.dp,
                        textStyle = TextStyle(color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Black,
                            lineHeight = 38.sp, shadow = Shadow(Color.Black, blurRadius = 12f))
                    )
                    val coming = t.kind == TileKind.COMING
                    if (coming) ComingSoonHeroTag(t.releaseDate, Modifier.padding(top = 14.dp))
                    // Coming Soon: the date is in the tag, so the line keeps studio and genres.
                    val meta = if (coming && t.releaseDate != null) {
                        t.meta.removePrefix(t.releaseDate).trimStart(' ', '•')
                    } else t.meta
                    if (meta.isNotBlank()) {
                        Text(meta, color = Tv.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            maxLines = 1, modifier = Modifier.padding(top = if (coming) 8.dp else 12.dp))
                    }
                    Text(t.description.orEmpty(), color = Tv.TextSecondary, fontSize = 14.sp, lineHeight = 19.sp,
                        maxLines = 3, minLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 14.dp)
            ) {
                if (tile.kind == TileKind.COMING) {
                    // Coming Soon slides: only Notify Me, on the same focus target as Play.
                    val on = notifyOn(tile)
                    PillButton(if (on) "We'll Notify You" else "Notify Me", { onNotify(tile) },
                        icon = if (on) Icons.Filled.Check else Icons.Filled.NotificationsNone,
                        focusRequester = playRequester)
                } else {
                    PillButton(playLabel(tile), { onPlay(tile) }, icon = Icons.Filled.PlayArrow, focusRequester = playRequester)
                    PillButton("More Info", { onMoreInfo(tile) }, icon = Icons.Filled.Info,
                        modifier = Modifier.onFocusChanged { moreInfoFocused = it.isFocused })
                }
                if (tiles.size > 1) {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.padding(start = 14.dp)) {
                        tiles.indices.forEach { i ->
                            val on = i == index.mod(tiles.size)
                            Box(
                                Modifier
                                    .size(width = if (on) 16.dp else 6.dp, height = 6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(if (on) Color.White else Color(0x66FFFFFF))
                            )
                        }
                    }
                }
            }
        }
    }
}

/** "COMING SOON" beside a red bar (the screen saver's tag style), with the release date under it. */
@Composable
private fun ComingSoonHeroTag(releaseDate: String?, modifier: Modifier = Modifier) {
    val shadow = Shadow(Color.Black.copy(alpha = 0.85f), offset = androidx.compose.ui.geometry.Offset(0f, 2f), blurRadius = 10f)
    Row(modifier.height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(5.dp).fillMaxHeight().background(Tv.Red))
        Column(Modifier.padding(start = 12.dp, top = 2.dp, bottom = 2.dp)) {
            Text("COMING SOON", maxLines = 1,
                style = TextStyle(color = Color.White.copy(alpha = 0.92f), fontSize = 11.sp, fontWeight = FontWeight.Black,
                    letterSpacing = 1.6.sp, shadow = shadow))
            if (!releaseDate.isNullOrBlank()) {
                Text(releaseDate, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, shadow = shadow))
            }
        }
    }
}

// ----------------------------------------------------------------------------------- feed

/**
 * The scrolling page used by Home / Shows / Movies / My HomeFlix.
 * Each section scrolls itself to the top keyline when it receives focus, so
 * the page moves in one eased glide per D-pad press with no focus/scroll fight.
 */
@UnstableApi
@Composable
fun BrowseFeed(
    feed: Feed,
    listState: LazyListState,
    registry: FocusRegistry,
    heroPlayRequester: FocusRequester,
    activeSection: Int,
    onSectionFocused: (Int) -> Unit,
    onTileFocused: (String) -> Unit,
    actions: TileActions,
    modifier: Modifier = Modifier,
    topInset: Dp = Tv.NavHeight,
    heroPlayLabel: (Tile) -> String = { "Play" },
    heroNotifyOn: (Tile) -> Boolean = { it.bell },
    onHeroNotify: ((Tile) -> Unit)? = null
) {
    val scope = rememberCoroutineScope()
    val heroes = remember(feed) { feed.heroList }
    val hasHero = heroes.isNotEmpty()
    // Built once per feed, not on every focus move (this recomposes on each ▲/▼).
    val rows = remember(feed) { feed.rows.distinctBy { it.id } }
    val verticalThrottle = remember { Modifier.throttleKeyRepeat(minIntervalMs = 120L, verticalOnly = true) }
    val context = LocalContext.current
    val density = LocalDensity.current
    // Warm the posters of the row below the focused one, so ▼ shows art at once.
    LaunchedEffect(activeSection, rows) {
        delay(150) // only once focus rests on a row
        val next = rows.getOrNull(activeSection + 1 - if (hasHero) 1 else 0) ?: return@LaunchedEffect
        val h = tileHeightFor(next.style)
        val landscape = next.style == RowStyle.LANDSCAPE || next.style == RowStyle.CHANNEL || next.style == RowStyle.COMING
        val w = with(density) { (if (landscape) landscapeWidth(h) else posterWidth(h)).roundToPx() }
        val hp = with(density) { h.roundToPx() }
        next.tiles.take(RowPrefetchCount).forEach { t ->
            val url = if (landscape) t.backdropUrl else t.posterUrl
            if (url.isNotBlank()) context.imageLoader.enqueue(ImageRequest.Builder(context).data(url).size(w, hp).build())
        }
    }
    ManualFocusScroll {
        LazyColumn(
            state = listState,
            modifier = modifier.fillMaxSize().background(Tv.Background).then(verticalThrottle),
            contentPadding = PaddingValues(bottom = 200.dp)
        ) {
            if (hasHero) {
                item(key = "hero", contentType = "hero") {
                    HeroBillboard(
                        tiles = heroes,
                        active = activeSection == 0,
                        playRequester = heroPlayRequester,
                        onPlay = { actions.play(it) },
                        onMoreInfo = { actions.open(it) },
                        playLabel = heroPlayLabel,
                        notifyOn = heroNotifyOn,
                        onNotify = onHeroNotify ?: { actions.open(it) },
                        modifier = Modifier.onFocusChanged {
                            if (it.hasFocus) {
                                onSectionFocused(0)
                                scope.launch { listState.glideTo(0) }
                            }
                        }
                    )
                }
            }
            itemsIndexed(rows, key = { _, r -> r.id }, contentType = { _, r -> r.style }) { i, row ->
                val section = i + if (hasHero) 1 else 0
                TileRow(
                    row = row,
                    active = activeSection == section,
                    registry = registry,
                    actions = actions,
                    onTileFocused = onTileFocused,
                    topPadding = if (!hasHero && i == 0) topInset + 8.dp else 18.dp,
                    modifier = Modifier.onFocusChanged {
                        if (it.hasFocus) {
                            onSectionFocused(section)
                            scope.launch { listState.glideTo(section) }
                        }
                    }
                )
            }
        }
    }
}

/** Keeps a little gradient under the top nav so it stays legible over the hero. */
val NavScrim: Brush = Brush.verticalGradient(0f to Color(0xCC000000), 1f to Color.Transparent)
