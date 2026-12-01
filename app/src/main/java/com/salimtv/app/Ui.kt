package com.salimtv.app

import androidx.compose.ui.graphics.graphicsLayer

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.basicMarquee
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

val Gold = Color(0xFF2F6BFF) // accent blue (BroadcastPro look)
val Orange = Color(0xFFFF9D1C) // selection / focus highlight (BroadcastPro look)
val OrangeText = Color(0xFF1A1200) // dark text on the orange pill
val Bg = Color(0xFF0B1230)
val CardBg = Color(0xFF0F1738)
val ChipBg = Color(0xFF0A0F26)
val Outline = Color(0xFF1B2550)
val GlassTop = Color(0xFF2A211C)
val GlassBot = Color(0xFF0F0B09)
val GlassStroke = Color(0x40FFFFFF)
val GlassOrange = Color(0xFFFF8A2B)
fun glassFill() = Brush.verticalGradient(listOf(Color(0x33FFFFFF), Color(0x14FFFFFF)))
fun glassBackdrop() = Brush.radialGradient(listOf(Color(0xFF3A2C22), Color(0xFF17110D), GlassBot), radius = 1400f)
val Mono = androidx.compose.ui.text.font.FontFamily.Monospace

/** Remembers list/grid scroll positions so Back returns to the same spot (list keeps its place). */
object ScrollMem {
    private val grids = HashMap<String, androidx.compose.foundation.lazy.grid.LazyGridState>()
    private val lists = HashMap<String, androidx.compose.foundation.lazy.LazyListState>()
    fun grid(k: String) = grids.getOrPut(k) { androidx.compose.foundation.lazy.grid.LazyGridState(0, 0) }
    fun list(k: String) = lists.getOrPut(k) { androidx.compose.foundation.lazy.LazyListState(0, 0) }
}

/** Session cache for Loaded() so going Back shows the list instantly, without a spinner or refetch. */
val loadCache = HashMap<String, Any?>()

/** Remembers which item was focused last on each screen so Back returns to it. */
object FocusMem {
    private val map = HashMap<String, String>()
    fun get(screen: String) = map[screen]
    fun set(screen: String, key: String) { map[screen] = key }
}

/**
 * Click + focus + hover in one modifier. Focus and hover show the same highlight
 * (gold border and slight scale). Works with remote, keyboard, mouse and touch.
 */
@Composable
fun Modifier.tvClick(
    screen: String = "",
    key: String? = null,
    autoFocus: Boolean = false,
    shape: Shape = RoundedCornerShape(16.dp),
    onHighlight: (() -> Unit)? = null,
    onFocusChange: ((Boolean) -> Unit)? = null,
    extFr: FocusRequester? = null,
    onClick: () -> Unit
): Modifier {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val hovered by src.collectIsHoveredAsState()
    val on = focused || hovered
    val scale by animateFloatAsState(if (on) 1.07f else 1f, androidx.compose.animation.core.tween(80, easing = androidx.compose.animation.core.FastOutSlowInEasing), label = "focusScale")
    val ownFr = remember { FocusRequester() }
    val fr = extFr ?: ownFr
    if (key != null) {
        LaunchedEffect(Unit) {
            val want = FocusMem.get(screen)
            if ((want == null && autoFocus) || want == key) {
                delay(120)
                runCatching { fr.requestFocus() }
            }
        }
        LaunchedEffect(focused) { if (focused) FocusMem.set(screen, key) }
    }
    LaunchedEffect(on) { if (on) onHighlight?.invoke() }
    LaunchedEffect(focused) { onFocusChange?.invoke(focused) }
    return this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .border(if (on) 3.dp else 1.dp, if (on) Orange else Outline, shape)
        .clip(shape)
        .focusRequester(fr)
        .hoverable(src)
        .clickable(interactionSource = src, indication = null, onClick = onClick)
}

@Composable
fun Chip(text: String, selected: Boolean, screen: String, key: String, autoFocus: Boolean = false, accent: Color = Gold, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier
            .tvClick(screen, key, autoFocus, shape, onClick = onClick)
            .background(if (selected) Brush.horizontalGradient(listOf(accent, accent.copy(alpha = 0.55f))) else Brush.horizontalGradient(listOf(ChipBg, ChipBg)))
            .padding(horizontal = 18.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun Btn(text: String, screen: String, key: String, autoFocus: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier
            .tvClick(screen, key, autoFocus, RoundedCornerShape(16.dp), onClick = onClick)
            .background(ChipBg)
            .padding(horizontal = 22.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) { Text(text, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
}

@Composable
fun Poster(url: String?, modifier: Modifier = Modifier) {
    Box(modifier.background(CardBg)) {
        if (!url.isNullOrBlank()) {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
fun PosterCard(item: Item, screen: String, autoFocus: Boolean = false, progress: Float = 0f, width: Int = 130, extFr: FocusRequester? = null, onClick: () -> Unit) {
    val pctx = androidx.compose.ui.platform.LocalContext.current
    if (width >= 400 && isPhone(pctx)) { PhonePosterCard(item, screen, autoFocus, progress, extFr, uiScale(pctx), onClick); return }
    val shape = RoundedCornerShape(12.dp)
    val isLive = item.kind == "live" || item.kind == "radio"
    val rating = item.extra.toDoubleOrNull()?.takeIf { it > 0 && (item.kind == "vod" || item.kind == "series") }
    Column(
        (if (width >= 400) Modifier.fillMaxWidth() else Modifier.width(width.dp))
            .tvClick(screen, item.kind + item.id, autoFocus, shape, extFr = extFr, onClick = onClick)
            .background(CardBg)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(if (isLive) 1.1f else 0.72f).background(ChipBg)) {
            if (!item.icon.isNullOrBlank()) {
                AsyncImage(model = item.icon, contentDescription = null, contentScale = if (isLive) ContentScale.Fit else ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().padding(if (isLive) 14.dp else 0.dp))
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(44.dp).background(Color(0xFF141C40), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                        Text(when (item.kind) { "live" -> "📺"; "series" -> "🗂"; "radio" -> "📻"; else -> "🎬" }, fontSize = 20.sp)
                    }
                }
            }
            if (rating != null) {
                Text("★ " + (if (rating > 10) 10 else Math.round(rating)).toString() + "/10", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp).background(Gold, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
            }
        }
        if (progress > 0f) {
            Box(Modifier.fillMaxWidth().height(4.dp).background(ChipBg)) {
                Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(4.dp).background(Gold))
            }
        }
        Text(
            item.name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp).heightIn(min = 36.dp)
        )
    }
}

@Composable
fun Center(content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center, content = content)
}

@Composable
fun <T> Loaded(key: Any?, block: suspend () -> T, content: @Composable (T) -> Unit) {
    val ck = key.toString()
    @Suppress("UNCHECKED_CAST")
    val cached = loadCache[ck] as? T
    val st by produceState<Result<T>?>(cached?.let { Result.success(it) }, key) {
        val c = loadCache[ck] as? T
        if (c != null) { value = Result.success(c); return@produceState }
        value = runCatching { withContext(Dispatchers.IO) { block() } }
        value?.onSuccess { loadCache[ck] = it }
    }
    val r = st
    when {
        r == null -> Center { CircularProgressIndicator(color = Gold) }
        r.isFailure -> Center {
            Text(tr("حدث خطأ: ", "Error: ") + (r.exceptionOrNull()?.message ?: ""), color = Color.White, modifier = Modifier.padding(24.dp))
        }
        else -> content(r.getOrThrow())
    }
}

fun fmtTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
}

@Composable
fun MenuTile(emoji: String, title: String, sub: String, accent: Color, dark: Color, screen: String, key: String, autoFocus: Boolean = false, modifier: Modifier = Modifier, count: String = "", onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    val ph = isPhone(androidx.compose.ui.platform.LocalContext.current)
    Column(
        modifier
            .tvClick(screen, key, autoFocus, shape, onClick = onClick)
            .background(Brush.linearGradient(listOf(dark, accent)))
            .border(1.5.dp, accent.copy(alpha = 0.9f), shape)
            .padding(if (ph) 9.dp else 16.dp),
        verticalArrangement = Arrangement.spacedBy(if (ph) 4.dp else 8.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Box(Modifier.size(if (ph) 30.dp else 44.dp).background(Color(0x33FFFFFF), RoundedCornerShape(12.dp)).border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                Text(emoji, fontSize = if (ph) 16.sp else 22.sp)
            }
            if (count.isNotEmpty()) Text(count, color = Gold, fontSize = 11.sp, fontFamily = Mono, fontWeight = FontWeight.Bold,
                modifier = Modifier.background(Color(0x99000000), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 5.dp))
        }
        MarqueeText(title, ph, Color.White, if (ph) 17.sp else 26.sp, FontWeight.ExtraBold)
        MarqueeText(sub, ph, Color(0xCCFFFFFF), if (ph) 10.sp else 12.sp)
    }
}

val NeonBlue = Color(0xFF2D9CFF)
val NeonRed = Color(0xFFFF3B5C)
val NeonGreen = Color(0xFF39FF88)

/** "Salim TV" in glowing neon blue, red and green letters. */
@Composable
fun NeonLogo(size: androidx.compose.ui.unit.TextUnit = 22.sp, modifier: Modifier = Modifier) {
    val cols = listOf(NeonBlue, NeonRed, NeonGreen)
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr
    ) {
        Row(modifier) {
            var k = 0
            "Salim TV".forEach { ch ->
                if (ch == ' ') Spacer(Modifier.width((size.value * 0.35f).dp))
                else {
                    val c = cols[k % 3]; k++
                    Text(
                        ch.toString(),
                        style = androidx.compose.ui.text.TextStyle(
                            color = c, fontSize = size, fontWeight = FontWeight.ExtraBold,
                            shadow = androidx.compose.ui.graphics.Shadow(c, androidx.compose.ui.geometry.Offset.Zero, 22f)
                        )
                    )
                }
            }
        }
    }
}


/** One-line text that scrolls sideways (marquee) only while [active]; otherwise plain ellipsis. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun MarqueeText(
    text: String,
    active: Boolean,
    color: Color,
    fontSize: androidx.compose.ui.unit.TextUnit,
    fontWeight: FontWeight? = null,
    fontFamily: androidx.compose.ui.text.font.FontFamily? = null,
    modifier: Modifier = Modifier
) {
    Text(
        text, color = color, fontSize = fontSize, fontWeight = fontWeight, fontFamily = fontFamily,
        maxLines = 1, overflow = if (active) TextOverflow.Clip else TextOverflow.Ellipsis,
        modifier = modifier.clipToBounds().then(if (active) Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 500) else Modifier)
    )
}


/** Phone = small screen and not a TV. Tablets and TVs keep the big layout. */
fun isPhone(ctx: android.content.Context): Boolean {
    val c = ctx.resources.configuration
    val tv = (c.uiMode and android.content.res.Configuration.UI_MODE_TYPE_MASK) == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION
    return !tv && c.smallestScreenWidthDp < 600
}

fun toggleRotate(a: android.app.Activity) {
    val land = a.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    a.requestedOrientation = if (land) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
}

/** Orientation the app rests in: landscape on phones, system choice elsewhere. */
fun restOrientation(ctx: android.content.Context): Int =
    if (isPhone(ctx)) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED

@Composable
fun RotateIconBtn(act: android.app.Activity?, modifier: Modifier = Modifier) {
    Box(modifier.size(38.dp).tvClick("home-top", "rotate", shape = RoundedCornerShape(50)) { act?.let { toggleRotate(it) } }
        .background(Brush.verticalGradient(listOf(Color(0xFF9B6DFF), Color(0xFF6D3FE0))), RoundedCornerShape(50)),
        contentAlignment = Alignment.Center) { Text("⟳", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold) }
}

fun activityOf(c: android.content.Context): android.app.Activity? { var x = c; while (x is android.content.ContextWrapper) { if (x is android.app.Activity) return x; x = x.baseContext }; return null }


/** Text/size scale from the smallest screen dimension (400dp = 1.0). */
fun uiScale(ctx: android.content.Context): Float {
    val dm = ctx.resources.displayMetrics
    return (minOf(dm.widthPixels, dm.heightPixels) / dm.density / 400f).coerceIn(0.75f, 1.4f)
}

@Composable
private fun PhonePosterCard(item: Item, screen: String, autoFocus: Boolean, progress: Float, extFr: FocusRequester?, sc: Float, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    val isLive = item.kind == "live" || item.kind == "radio"
    val rating = item.extra.toDoubleOrNull()?.takeIf { it > 0 && (item.kind == "vod" || item.kind == "series") }
    var foc by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().tvClick(screen, item.kind + item.id, autoFocus, shape, extFr = extFr, onFocusChange = { foc = it }, onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(if (isLive) 1.1f else 0.68f).clip(shape).background(if (isLive) CardBg else ChipBg)) {
            if (!item.icon.isNullOrBlank()) {
                AsyncImage(model = item.icon, contentDescription = null, contentScale = if (isLive) ContentScale.Fit else ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().padding(if (isLive) 10.dp else 0.dp))
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(when (item.kind) { "live" -> "📺"; "series" -> "🗂"; "radio" -> "📻"; else -> "🎬" }, fontSize = (18 * sc).sp)
                }
            }
            if (rating != null) {
                Text("★ " + String.format(java.util.Locale.US, "%.1f", rating.coerceAtMost(10.0)), color = Gold, fontSize = (9 * sc).sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(3.dp).background(Color(0xBB000000), RoundedCornerShape(5.dp)).padding(horizontal = 4.dp, vertical = 1.dp))
            }
            if (progress > 0f) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(progress.coerceIn(0f, 1f)).height(3.dp).background(Gold))
        }
        MarqueeText(item.name, true, Color(0xFFDFE6F5), (10 * sc).sp, modifier = Modifier.fillMaxWidth().padding(top = 3.dp))
    }
}
