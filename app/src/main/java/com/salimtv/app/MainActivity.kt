package com.salimtv.app

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.Intent
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.lifecycle.Lifecycle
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

    private fun act(code: Int, cmd: String, icon: Int, title: String): RemoteAction {
        val i = Intent(PIP_ACTION).setPackage(packageName).putExtra("c", cmd)
        val pi = PendingIntent.getBroadcast(this, code, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return RemoteAction(Icon.createWithResource(this, icon), title, title, pi)
    }

    private fun pipParams(): PictureInPictureParams {
        val b = PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9))
        val acts = ArrayList<RemoteAction>()
        acts.add(act(1, "back", android.R.drawable.ic_media_rew, "-10s"))
        acts.add(act(2, "toggle", if (App.playerPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play, "Play/Pause"))
        acts.add(act(3, "fwd", android.R.drawable.ic_media_ff, "+10s"))
        b.setActions(acts)
        return b.build()
    }

    fun updatePip() {
        if (Build.VERSION.SDK_INT >= 26 && App.playerActive) runCatching { setPictureInPictureParams(pipParams()) }
    }

    fun enterPip() {
        if (Build.VERSION.SDK_INT >= 26 && App.playerActive) runCatching { enterPictureInPictureMode(pipParams()) }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (App.playerActive && App.playerPlaying) enterPip()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        App.inPip = isInPictureInPictureMode
        // PiP window closed with its X: the activity is stopped, so stop playback too
        if (!isInPictureInPictureMode && !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) App.pipPause?.invoke()
    }

    companion object { const val PIP_ACTION = "com.salimtv.app.PIP_CMD" }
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
                Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                    if (App.api == null) LoginScreen() else Root()
                    App.arrange?.let { ArrangeOverlay(it) }
                    if (App.showAccounts) AccountsOverlay()
                    if (App.lockScreen) LockedCategoriesOverlay()
                    App.pinFlow?.let { PinOverlay(it) }
                }
            }
        }
    }
}

/** TV/landscape: live channel plays in a panel beside the channel list (BroadcastPro style). */
@Composable
fun WideLivePlay(queue: List<PlayReq>, index: Int, catSel: MutableMap<String, String>, onClose: () -> Unit, onSwitch: (PlayReq) -> Unit) {
    val api = App.api ?: return
    Loaded("live" + api.user + api.server, { api.categories("live") }) { cats ->
        val visible = App.applyOrder("cats:live", arabicFirst(cats.filter { !App.catHidden("live", it.id) }) { it.name }) { it.id }
        val favList = App.favs.filter { it.kind == "live" && !App.itemHidden(it) }
        val sel = catSel["live"]?.takeIf { s -> s == "__fav" || visible.any { it.id == s } }
            ?: (if (favList.isNotEmpty()) "__fav" else visible.firstOrNull()?.id)
        if (sel == null) { PlayerScreen(queue, index, onClose = onClose); return@Loaded }
        @Composable fun row(list: List<Item>) {
            Row(Modifier.fillMaxSize().background(Bg)) {
                Box(Modifier.weight(0.36f).fillMaxHeight().background(CardBg)) {
                    LiveList(list) { ch ->
                        onSwitch(PlayReq(api.liveUrl(ch.id), ch.name, "live:" + ch.id, true, ch.icon, api.liveUrl(ch.id, "ts")))
                    }
                }
                Box(Modifier.weight(0.64f).fillMaxHeight()) {
                    key(queue.getOrNull(index)?.key) { PlayerScreen(queue, index, embedded = true, onClose = onClose) }
                }
            }
        }
        if (sel == "__fav") row(favList)
        else Loaded("live" + sel + api.user, { api.items("live", sel) }) { list -> row(arabicFirst(list) { it.name }) }
    }
}

enum class Tab(val ar: String, val en: String) {
    Home("الرئيسية", "Home"), Live("مباشر", "Live"), Movies("أفلام", "Movies"),
    Series("مسلسلات", "Series"), Radio("راديو", "Radio"), Search("بحث", "Search"), Settings("الإعدادات", "Settings")
}

@Composable
fun Root() {
    val stack = remember { mutableStateListOf<Screen>() }
    var tab by remember { mutableStateOf(Tab.Home) }
    val catSel = remember { mutableStateMapOf<String, String>() }
    val top = stack.lastOrNull()
    val tabs = (listOf(Tab.Home) + App.applyOrder("tabs", Tab.values().filter { it != Tab.Home && it != Tab.Search }) { it.name }).filter { t ->
        when (t) { Tab.Live -> !App.secHidden("live"); Tab.Movies -> !App.secHidden("vod"); Tab.Series -> !App.secHidden("series"); Tab.Radio -> !App.secHidden("radio"); else -> true }
    }
    LaunchedEffect(tabs.size, tab) { if (tab !in tabs) tab = Tab.Home }

    BackHandler(enabled = stack.isNotEmpty() || tab != Tab.Home) {
        if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) else tab = Tab.Home
    }

    fun play(queue: List<PlayReq>, index: Int) { stack.add(Screen.Play(queue, index)) }
    fun open(item: Item) {
        val api = App.api ?: return
        if (item.kind == "radio") {
            play(listOf(PlayReq(item.ext, item.name, "radio:${item.id}", true, null, audio = true)), 0)
        } else if (item.kind == "live") {
            play(listOf(PlayReq(api.liveUrl(item.id), item.name, "live:${item.id}", true, item.icon, api.liveUrl(item.id, "ts"))), 0)
        } else stack.add(Screen.Detail(item))
    }

    when (top) {
        is Screen.Play -> {
            val cfg = androidx.compose.ui.platform.LocalConfiguration.current
            val first = top.queue.getOrNull(top.index)
            if (cfg.screenWidthDp >= 800 && first?.live == true && !first.audio) {
                WideLivePlay(top.queue, top.index, catSel,
                    onClose = { stack.removeAt(stack.lastIndex) },
                    onSwitch = { r -> stack[stack.lastIndex] = Screen.Play(listOf(r), 0) })
            } else PlayerScreen(top.queue, top.index) { stack.removeAt(stack.lastIndex) }
        }
        is Screen.Detail -> DetailScreen(top.item, onBack = { stack.removeAt(stack.lastIndex) }, onPlay = ::play)
        null -> Column(Modifier.fillMaxSize().background(Bg)) {
            if (tab == Tab.Home) WebHeader { tab = Tab.Search }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    Tab.Home -> HomeTab(::open, ::play) { tab = it }
                    Tab.Live -> CatalogTab("live", catSel, ::open, ::play)
                    Tab.Movies -> CatalogTab("vod", catSel, ::open, ::play)
                    Tab.Series -> CatalogTab("series", catSel, ::open, ::play)
                    Tab.Radio -> RadioTab(::open)
                    Tab.Search -> SearchTab(::open)
                    Tab.Settings -> SettingsTab()
                }
            }
            WebBottomBar(tabs, tab) { tab = it }
        }
    }
}

fun tabAccent(t: Tab): Color = when (t) {
    Tab.Home -> Color(0xFF2F6BFF)
    Tab.Live -> Color(0xFF1D6FE0)
    Tab.Movies -> Color(0xFFD98E0B)
    Tab.Series -> Color(0xFF8B3FE0)
    Tab.Radio -> Color(0xFFC0392B)
    Tab.Search -> Color(0xFF0EA5A5)
    Tab.Settings -> Color(0xFF5B6478)
}
