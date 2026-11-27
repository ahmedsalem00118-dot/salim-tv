package com.salimtv.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight

sealed class Screen {
    data class Detail(val item: Item) : Screen()
    data class Play(val queue: List<PlayReq>, val index: Int) : Screen()
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        App.init(this)
        setContent { SalimApp() }
    }
}

@Composable
fun SalimApp() {
    val dir = if (App.lang.value == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr
    val backOwner = LocalOnBackPressedDispatcherOwner.current
    CompositionLocalProvider(LocalLayoutDirection provides dir) {
        MaterialTheme(colorScheme = darkColorScheme(primary = Gold, background = Bg, surface = Bg)) {
            Surface(
                Modifier
                    .fillMaxSize()
                    // Escape and Backspace act as Back (text fields consume Backspace first)
                    .onKeyEvent { e ->
                        if (e.type == KeyEventType.KeyDown && (e.key == Key.Escape || e.key == Key.Backspace)) {
                            backOwner?.onBackPressedDispatcher?.onBackPressed(); true
                        } else false
                    },
                color = Bg
            ) {
                Box(Modifier.fillMaxSize()) {
                    if (App.api == null) LoginScreen() else Root()
                    App.arrange?.let { ArrangeOverlay(it) }
                    if (App.lockScreen) LockedCategoriesOverlay()
                    App.pinFlow?.let { PinOverlay(it) }
                }
            }
        }
    }
}

enum class Tab(val ar: String, val en: String) {
    Home("الرئيسية", "Home"), Live("مباشر", "Live"), Movies("أفلام", "Movies"),
    Series("مسلسلات", "Series"), Search("بحث", "Search"), Settings("الإعدادات", "Settings")
}

@Composable
fun Root() {
    val stack = remember { mutableStateListOf<Screen>() }
    var tab by remember { mutableStateOf(Tab.Home) }
    val catSel = remember { mutableStateMapOf<String, String>() }
    val top = stack.lastOrNull()
    val tabs = (listOf(Tab.Home) + App.applyOrder("tabs", Tab.values().filter { it != Tab.Home }) { it.name }).filter { t ->
        when (t) { Tab.Live -> !App.secHidden("live"); Tab.Movies -> !App.secHidden("vod"); Tab.Series -> !App.secHidden("series"); else -> true }
    }
    LaunchedEffect(tabs.size, tab) { if (tab !in tabs) tab = Tab.Home }

    BackHandler(enabled = stack.isNotEmpty() || tab != Tab.Home) {
        if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) else tab = Tab.Home
    }

    fun play(queue: List<PlayReq>, index: Int) { stack.add(Screen.Play(queue, index)) }
    fun open(item: Item) {
        val api = App.api ?: return
        if (item.kind == "live") {
            play(listOf(PlayReq(api.liveUrl(item.id), item.name, "live:${item.id}", true, item.icon, api.liveUrl(item.id, "ts"))), 0)
        } else stack.add(Screen.Detail(item))
    }

    when (top) {
        is Screen.Play -> PlayerScreen(top.queue, top.index) { stack.removeAt(stack.lastIndex) }
        is Screen.Detail -> DetailScreen(top.item, onBack = { stack.removeAt(stack.lastIndex) }, onPlay = ::play)
        null -> Column(Modifier.fillMaxSize().background(Bg)) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(Modifier.padding(end = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(34.dp).background(Brush.linearGradient(listOf(Color(0xFF7C3AED), Color(0xFF22D3EE))), RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                        Text("▶", color = Color.White, fontSize = 14.sp)
                    }
                    Column {
                        Row {
                            Text("SALIM", color = Gold, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                            Text(" TV", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Text("SMART TV EDITION", color = Color.Gray, fontSize = 9.sp)
                    }
                }
                tabs.forEach { t ->
                    Chip(tr(t.ar, t.en), t == tab, "tabs", t.name, autoFocus = t == Tab.Home, accent = tabAccent(t)) { tab = t }
                }
                if (App.pinSet) {
                    Chip(if (App.unlocked) "🔓" else "🔒", App.unlocked, "tabs", "lock", accent = Color(0xFF5B6478)) {
                        if (App.unlocked) App.lockNow() else App.pinFlow = PinFlow.Unlock
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    Tab.Home -> HomeTab(::open, ::play) { tab = it }
                    Tab.Live -> CatalogTab("live", catSel, ::open)
                    Tab.Movies -> CatalogTab("vod", catSel, ::open)
                    Tab.Series -> CatalogTab("series", catSel, ::open)
                    Tab.Search -> SearchTab(::open)
                    Tab.Settings -> SettingsTab()
                }
            }
        }
    }
}

fun tabAccent(t: Tab): Color = when (t) {
    Tab.Home -> Color(0xFF22D3EE)
    Tab.Live -> Color(0xFF1D6FE0)
    Tab.Movies -> Color(0xFFD98E0B)
    Tab.Series -> Color(0xFF8B3FE0)
    Tab.Search -> Color(0xFF0EA5A5)
    Tab.Settings -> Color(0xFF5B6478)
}
