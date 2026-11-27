package com.salimtv.app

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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

val Gold = Color(0xFFFFC107)
val Bg = Color(0xFF0E1117)
val CardBg = Color(0xFF1B212C)
val ChipBg = Color(0xFF2A3140)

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
    shape: Shape = RoundedCornerShape(10.dp),
    onHighlight: (() -> Unit)? = null,
    onClick: () -> Unit
): Modifier {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val hovered by src.collectIsHoveredAsState()
    val on = focused || hovered
    val scale by animateFloatAsState(if (on) 1.07f else 1f, label = "focusScale")
    val fr = remember { FocusRequester() }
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
    return this
        .scale(scale)
        .border(if (on) 3.dp else 0.dp, if (on) Gold else Color.Transparent, shape)
        .clip(shape)
        .focusRequester(fr)
        .hoverable(src)
        .clickable(interactionSource = src, indication = null, onClick = onClick)
}

@Composable
fun Chip(text: String, selected: Boolean, screen: String, key: String, autoFocus: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier
            .tvClick(screen, key, autoFocus, RoundedCornerShape(20.dp), onClick = onClick)
            .background(if (selected) Gold else ChipBg)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = if (selected) Color.Black else Color.White, fontSize = 15.sp, maxLines = 1)
    }
}

@Composable
fun Btn(text: String, screen: String, key: String, autoFocus: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier
            .tvClick(screen, key, autoFocus, RoundedCornerShape(12.dp), onClick = onClick)
            .background(ChipBg)
            .padding(horizontal = 22.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) { Text(text, color = Color.White, fontSize = 17.sp, maxLines = 1) }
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
fun PosterCard(item: Item, screen: String, autoFocus: Boolean = false, progress: Float = 0f, width: Int = 130, onClick: () -> Unit) {
    Column(
        Modifier
            .width(width.dp)
            .tvClick(screen, item.kind + item.id, autoFocus, RoundedCornerShape(10.dp), onClick = onClick)
            .background(CardBg)
    ) {
        Poster(item.icon, Modifier.fillMaxWidth().aspectRatio(0.68f))
        if (progress > 0f) {
            Box(Modifier.fillMaxWidth().height(4.dp).background(ChipBg)) {
                Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(4.dp).background(Gold))
            }
        }
        Text(
            item.name, color = Color.White, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(8.dp).heightIn(min = 36.dp)
        )
    }
}

@Composable
fun Center(content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center, content = content)
}

@Composable
fun <T> Loaded(key: Any?, block: suspend () -> T, content: @Composable (T) -> Unit) {
    val st by produceState<Result<T>?>(null, key) {
        value = null
        value = runCatching { withContext(Dispatchers.IO) { block() } }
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
