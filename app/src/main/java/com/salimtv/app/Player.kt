package com.salimtv.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun findAct(c: Context): MainActivity? { var x = c; while (x is ContextWrapper) { if (x is MainActivity) return x; x = x.baseContext }; return null }

private fun cycleAudio(p: ExoPlayer): String? {
    val groups = p.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO && it.isSupported }
    if (groups.size < 2) return null
    val cur = groups.indexOfFirst { it.isSelected }
    val next = groups[(cur + 1) % groups.size]
    p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
        .setOverrideForType(TrackSelectionOverride(next.mediaTrackGroup, 0)).build()
    return next.mediaTrackGroup.getFormat(0).language ?: "#${(cur + 1) % groups.size + 1}"
}

private fun cycleSubs(p: ExoPlayer): String? {
    val groups = p.currentTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT && it.isSupported }
    if (groups.isEmpty()) return null
    val cur = groups.indexOfFirst { it.isSelected }
    val b = p.trackSelectionParameters.buildUpon()
    return if (cur + 1 < groups.size) {
        val g = groups[cur + 1]
        b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, 0))
        p.trackSelectionParameters = b.build()
        g.mediaTrackGroup.getFormat(0).language ?: "#${cur + 2}"
    } else {
        b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        p.trackSelectionParameters = b.build()
        null
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun PlayerScreen(queue: List<PlayReq>, start: Int, embedded: Boolean = false, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var idx by remember { mutableIntStateOf(start) }
    val req = queue[idx]
    var useAlt by remember(idx) { mutableStateOf(false) }
    var error by remember(idx) { mutableStateOf<String?>(null) }
    var controls by remember { mutableStateOf(false) }
    var touch by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(true) }
    var buffering by remember { mutableStateOf(true) }
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    var msg by remember { mutableStateOf<String?>(null) }
    var reconnectMsg by remember { mutableStateOf<String?>(null) }
    var reconnectTry by remember { mutableIntStateOf(0) }
    val barScroll = rememberScrollState()
    LaunchedEffect(barScroll.value) { touch++ }
    var sleepMin by remember { mutableIntStateOf(0) }
    var sleepDlg by remember { mutableStateOf(false) }
    var locked by remember { mutableStateOf(false) }
    var lockHint by remember { mutableIntStateOf(0) }
    var speedIdx by remember(idx) { mutableIntStateOf(2) }
    val speeds = remember { floatArrayOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f) }
    var resumeAsk by remember(idx) { mutableStateOf(req.startMs > 5000 && !req.live) }
    var favTick by remember { mutableIntStateOf(0) }
    val resumeHold = remember { booleanArrayOf(false) }
    resumeHold[0] = resumeAsk
    val reconnectJob = remember { arrayOf<Job?>(null) }
    val stableJob = remember { arrayOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val idxS = rememberUpdatedState(idx)
    val reqS = rememberUpdatedState(req)
    val altS = rememberUpdatedState(useAlt)

    val player = remember {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(UA).setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15000).setReadTimeoutMs(20000)
        ExoPlayer.Builder(ctx)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(ctx, http)))
            .build()
    }

    // Volume boost (like the web app): x1 / x1.5 / x2 / x3 via LoudnessEnhancer on the
    // player audio session. Gain in millibels: 20*log10(mult)*100, capped at 1000.
    val boostMults = listOf(1f, 1.5f, 2f, 3f)
    val boostLabels = listOf("1x", "1.5x", "2x", "3x")
    var boostIdx by remember { mutableStateOf(0) }
    val booster = remember { arrayOf<android.media.audiofx.LoudnessEnhancer?>(null) }
    fun applyBoost(mult: Float) {
        runCatching {
            val sid = player.audioSessionId
            if (sid == 0 || sid == androidx.media3.common.C.AUDIO_SESSION_ID_UNSET) return@runCatching
            var le = booster[0]
            if (le == null) { le = android.media.audiofx.LoudnessEnhancer(sid); booster[0] = le }
            if (mult <= 1f) { le.setTargetGain(0); le.enabled = false }
            else { le.setTargetGain((20.0 * kotlin.math.log10(mult.toDouble()) * 100).toInt().coerceIn(0, 1000)); le.enabled = true }
        }
    }
    DisposableEffect(Unit) { onDispose { runCatching { booster[0]?.release() }; booster[0] = null } }

    // Live auto-reconnect: when a live stream ends or fails by itself, restart the same
    // channel automatically, up to 3 tries, with a reconnecting message. Live only:
    // movies, series and episode advance are untouched.
    fun startReconnect() {
        if (!reqS.value.live) return
        if (reconnectTry >= 3) {
            reconnectJob[0]?.cancel()
            reconnectMsg = tr("تعذر إعادة الاتصال تلقائياً، اضغط على القناة مرة أخرى", "Could not reconnect, tap the channel again")
            reconnectJob[0] = scope.launch { delay(7000); reconnectMsg = null; error = "reconnect" }
            return
        }
        if (reconnectJob[0]?.isActive == true) return
        reconnectTry += 1
        val n = reconnectTry
        reconnectMsg = tr("جاري إعادة الاتصال", "Reconnecting") + "... ($n/3)"
        reconnectJob[0] = scope.launch {
            delay(longArrayOf(1000L, 3000L, 6000L)[(n - 1).coerceIn(0, 2)])
            error = null
            val r = reqS.value
            val url = if (altS.value && r.altUrl != null) r.altUrl else r.url
            player.setMediaItem(MediaItem.fromUri(url))
            player.prepare()
            player.playWhenReady = true
            delay(25000)
            if (!player.isPlaying && reqS.value.live) { reconnectJob[0] = null; startReconnect() }
        }
    }

    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onPlayerError(e: PlaybackException) {
                val r = reqS.value
                if (r.live && !altS.value && r.altUrl != null) useAlt = true
                else if (r.live) startReconnect()
                else error = e.errorCodeName
            }
            override fun onPlaybackStateChanged(s: Int) {
                buffering = s == Player.STATE_BUFFERING
                if (s == Player.STATE_ENDED) {
                    if (reqS.value.live) startReconnect()
                    else {
                        App.saveProgress(reqS.value, 0, 0)
                        if (idxS.value < queue.lastIndex && reqS.value.key.startsWith("ep:")) idx = idxS.value + 1 else onClose()
                    }
                }
            }
            override fun onIsPlayingChanged(p: Boolean) {
                playing = p; App.playerPlaying = p; findAct(ctx)?.updatePip()
                if (p && reqS.value.live) {
                    reconnectMsg = null
                    stableJob[0]?.cancel()
                    stableJob[0] = scope.launch { delay(30000); reconnectTry = 0 }
                }
            }
        }
        player.addListener(l)
        App.playerActive = true
        App.pipPause = { player.pause() }
        val rcv = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) {
                when (i?.getStringExtra("c")) {
                    "toggle" -> if (player.playWhenReady) player.pause() else player.play()
                    "back" -> if (!reqS.value.live) player.seekTo((player.currentPosition - 10000).coerceAtLeast(0))
                    "fwd" -> if (!reqS.value.live) player.seekTo(player.currentPosition + 10000)
                }
            }
        }
        ContextCompat.registerReceiver(ctx, rcv, IntentFilter(MainActivity.PIP_ACTION), ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose {
            reconnectJob[0]?.cancel(); stableJob[0]?.cancel()
            findAct(ctx)?.requestedOrientation = restOrientation(ctx); App.playerActive = false; App.playerPlaying = false; App.pipPause = null; App.inPip = false
            runCatching { ctx.unregisterReceiver(rcv) }
            val d = player.duration
            if (!resumeHold[0]) App.saveProgress(reqS.value, player.currentPosition, if (d == C.TIME_UNSET) 0 else d)
            player.removeListener(l)
            player.release()
        }
    }

    LaunchedEffect(idx, useAlt) {
        if (idx != start) { reconnectJob[0]?.cancel(); reconnectMsg = null; reconnectTry = 0 }
        val url = if (useAlt && req.altUrl != null) req.altUrl else req.url
        error = null
        player.setMediaItem(MediaItem.fromUri(url))
        player.setPlaybackSpeed(1f)
        player.prepare()
        player.playWhenReady = !resumeAsk
    }
    LaunchedEffect(Unit) {
        var tick = 0
        while (true) {
            pos = player.currentPosition
            val d = player.duration
            dur = if (d == C.TIME_UNSET || d < 0) 0 else d
            tick++
            if (tick % 20 == 0 && !reqS.value.live && !resumeHold[0]) App.saveProgress(reqS.value, pos, dur)
            delay(500)
        }
    }
    LaunchedEffect(controls, touch) { if (controls) { delay(10_000); controls = false } }
    LaunchedEffect(msg) { if (msg != null) { delay(2000); msg = null } }
    LaunchedEffect(sleepMin) {
        if (sleepMin > 0) { delay(sleepMin * 60_000L); player.pause(); msg = tr("انتهى مؤقت النوم", "Sleep timer ended"); sleepMin = 0 }
    }
    LaunchedEffect(lockHint) { if (lockHint > 0) { delay(3000); lockHint = 0 } }

    val rootFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    var edgeVol by remember { mutableStateOf(-1f) }
    var edgeBri by remember { mutableStateOf(-1f) }
    LaunchedEffect(edgeVol) { if (edgeVol >= 0f) { delay(1200); edgeVol = -1f } }
    LaunchedEffect(edgeBri) { if (edgeBri >= 0f) { delay(1200); edgeBri = -1f } }
    LaunchedEffect(Unit) { delay(100); runCatching { rootFocus.requestFocus() } }
    val unlockFr = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(lockHint) { if (locked && lockHint > 0) { delay(120); runCatching { unlockFr.requestFocus() } } }
    val barFirstFr = remember { androidx.compose.ui.focus.FocusRequester() }
    val seekFr = remember { androidx.compose.ui.focus.FocusRequester() }
    var seekFoc by remember { mutableStateOf(false) }
    val resumeFr = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(controls, resumeAsk) {
        delay(if (resumeAsk) 150 else 80)
        if (resumeAsk) { repeat(5) { runCatching { resumeFr.requestFocus() }; delay(200) } }
        else if (controls) runCatching { playFocus.requestFocus() } else runCatching { rootFocus.requestFocus() }
    }

    fun startDownload() {
                            try {
                                val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as android.app.DownloadManager
                                val ext = req.url.substringAfterLast('.', "mp4").substringBefore('?').ifBlank { "mp4" }
                                val fn = req.title.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().ifBlank { "video" } + "." + ext
                                dm.enqueue(android.app.DownloadManager.Request(android.net.Uri.parse(req.url)).setTitle(req.title).setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED).setDestinationInExternalPublicDir(android.os.Environment.DIRECTORY_DOWNLOADS, fn))
                                msg = tr("بدأ التحميل", "Download started"); touch++
                            } catch (e: Exception) { msg = tr("تعذر التحميل", "Download failed") }
    }
    fun seekBy(ms: Long) {
        if (req.live) return
        val t = (player.currentPosition + ms).coerceAtLeast(0)
        player.seekTo(if (dur > 0) t.coerceAtMost(dur) else t)
        touch++
        msg = (if (ms > 0) "+" else "-") + "10s"
    }
    val isEp = req.key.startsWith("ep:")
    fun goNext() { if (idx < queue.lastIndex) { App.saveProgress(req, player.currentPosition, dur); idx += 1; touch++ } }
    fun goPrev() { if (idx > 0) { App.saveProgress(req, player.currentPosition, dur); idx -= 1; touch++ } }
    fun toggle() { if (player.playWhenReady) player.pause() else player.play(); touch++ }

    BackHandler { if (locked) lockHint++ else if (controls) controls = false else onClose() }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            Modifier.fillMaxSize().background(Color.Black)
                .focusRequester(rootFocus)
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    if (resumeAsk) {
                        if (BarFocus.n <= 0) { runCatching { resumeFr.requestFocus() }; return@onPreviewKeyEvent true }
                        return@onPreviewKeyEvent false
                    }
                    if (sleepDlg) return@onPreviewKeyEvent false
                    if (locked) {
                        if (lockHint > 0 && (e.key == Key.Enter || e.key == Key.NumPadEnter || e.key == Key.DirectionCenter || e.key == Key.Spacebar)) return@onPreviewKeyEvent false
                        if (e.key == Key.Enter || e.key == Key.NumPadEnter || e.key == Key.DirectionCenter || e.key == Key.Spacebar ||
                            e.key == Key.DirectionUp || e.key == Key.DirectionDown || e.key == Key.DirectionLeft || e.key == Key.DirectionRight) { lockHint++; return@onPreviewKeyEvent true }
                        return@onPreviewKeyEvent false
                    }
                    if (controls && e.key != Key.Back && e.key != Key.Escape) touch++
                    when (e.key) {
                        Key.MediaPlayPause -> { toggle(); true }
                        Key.MediaFastForward -> { seekBy(10000); true }
                        Key.MediaRewind -> { seekBy(-10000); true }
                        Key.MediaNext -> { goNext(); true }
                        Key.MediaPrevious -> { goPrev(); true }
                        Key.DirectionLeft -> if (!controls && !(embedded && req.live)) { seekBy(-10000); true } else false
                        Key.DirectionRight -> if (!controls && !(embedded && req.live)) { seekBy(10000); true } else false
                        Key.DirectionUp -> if (!controls) { controls = true; true } else false
                        Key.DirectionDown -> if (controls) { if (BarFocus.n <= 0) runCatching { barFirstFr.requestFocus() }; true } else true
                        Key.Enter, Key.NumPadEnter, Key.DirectionCenter, Key.Spacebar ->
                            if (!controls) { toggle(); controls = true; true } else false
                        else -> false
                    }
                }
                .focusable()
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { c ->
                    PlayerView(c).apply {
                        useController = false
                        this.player = player
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        keepScreenOn = true
                        isFocusable = false
                        isFocusableInTouchMode = false
                    }
                },
                update = { v ->
                    v.resizeMode = when (App.resize.value) {
                        1 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                        2 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                    }
                }
            )
            if (req.audio) Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("📻", fontSize = 72.sp)
                Text(req.title, color = Color.White, fontSize = 22.sp)
            }
            // Mouse click or touch on the video toggles play/pause
            if (!App.inPip) Box(Modifier.fillMaxSize().pointerInput(locked) {
                detectTapGestures(onTap = { if (locked) lockHint++ else if (controls) controls = false else { controls = true; touch++ } })
            }.pointerInput(locked) {
                if (!locked) {
                    var right = false; var acc = 0f
                    val am = ctx.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
                    detectVerticalDragGestures(
                        onDragStart = { o -> right = o.x > size.width / 2f; acc = 0f },
                        onDragEnd = { acc = 0f }
                    ) { _, dy ->
                        acc += -dy / size.height * 1.2f
                        if (right) {
                            val mx = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
                            if (kotlin.math.abs(acc) * mx >= 1f) {
                                val cur = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
                                val nv = (cur + (acc * mx).toInt()).coerceIn(0, mx)
                                am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, nv, 0); edgeVol = nv.toFloat() / mx
                                msg = tr("الصوت ", "Volume ") + "\u200F" + (nv * 100 / mx) + "%"; acc = 0f
                            }
                        } else {
                            findAct(ctx)?.let { a ->
                                val lp = a.window.attributes
                                val cur = if (lp.screenBrightness < 0) 0.5f else lp.screenBrightness
                                val nb = (cur + acc * 0.5f).coerceIn(0.02f, 1f)
                                lp.screenBrightness = nb; a.window.attributes = lp; edgeBri = nb
                                msg = tr("السطوع ", "Brightness ") + "\u200F" + (nb * 100).toInt() + "%"; acc = 0f
                            }
                        }
                    }
                }
            })
            if (buffering && error == null) {
                androidx.compose.material3.CircularProgressIndicator(color = Color(0xFFE2B98A), strokeWidth = 3.dp, modifier = Modifier.align(Alignment.Center).size(44.dp))
            }
            error?.let { err ->
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(tr("تعذر التشغيل", "Playback failed") + " ($err)", color = Color.White, fontSize = 18.sp)
                    Btn(tr("إعادة المحاولة", "Retry"), "player-err", "retry", autoFocus = true) {
                        error = null; reconnectMsg = null; reconnectTry = 0; player.prepare(); player.playWhenReady = true
                    }
                }
            }
            if (edgeVol >= 0f) Box(Modifier.align(Alignment.CenterEnd).padding(end = 6.dp).width(8.dp).height(150.dp).background(Color(0x592B211C), RoundedCornerShape(4.dp)).border(1.dp, Color(0x77FFFFFF), RoundedCornerShape(4.dp))) {
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(edgeVol.coerceIn(0f, 1f)).background(Brush.verticalGradient(listOf(Color(0xFFE2B98A), Color(0xFFBF9366))), RoundedCornerShape(4.dp)))
            }
            if (edgeBri >= 0f) Box(Modifier.align(Alignment.CenterStart).padding(start = 6.dp).width(8.dp).height(150.dp).background(Color(0x592B211C), RoundedCornerShape(4.dp)).border(1.dp, Color(0x77FFFFFF), RoundedCornerShape(4.dp))) {
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(edgeBri.coerceIn(0f, 1f)).background(Brush.verticalGradient(listOf(Color(0xFFF3E2C7), Color(0xFFD9B083))), RoundedCornerShape(4.dp)))
            }
            msg?.let {
                Text(it, color = Color.White, fontSize = 22.sp,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 40.dp).background(Color(0xAA000000), RoundedCornerShape(8.dp)).padding(12.dp))
            }
            reconnectMsg?.let {
                Text(it, color = Color.White, fontSize = 20.sp,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 40.dp).background(Color(0xAA000000), RoundedCornerShape(8.dp)).padding(12.dp))
            }
            if (sleepDlg) {
                var txt by remember { mutableStateOf(if (sleepMin > 0) sleepMin.toString() else "") }
                androidx.compose.ui.window.Dialog(onDismissRequest = { sleepDlg = false }) {
                    Column(Modifier.background(Color(0xFF3A2C26), RoundedCornerShape(16.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(tr("مؤقت النوم (بالدقائق)", "Sleep timer (minutes)"), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(15, 30, 60, 90).forEach { m ->
                                Btn("$m", "sleepdlg", "p$m") { sleepMin = m; msg = tr("مؤقت النوم ", "Sleep timer ") + m + tr(" دقيقة", " min"); sleepDlg = false }
                            }
                        }
                        androidx.compose.foundation.text.BasicTextField(
                            txt, { v -> txt = v.filter { it.isDigit() }.take(4) }, singleLine = true,
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                            textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 20.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                            cursorBrush = androidx.compose.ui.graphics.SolidColor(Gold),
                            modifier = Modifier.width(140.dp).background(Chip, RoundedCornerShape(10.dp)).padding(10.dp),
                            decorationBox = { inner -> Box(contentAlignment = Alignment.Center) { if (txt.isEmpty()) Text(tr("اكتب الدقائق", "Type minutes"), color = Color.Gray, fontSize = 14.sp); inner() } }
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Btn(tr("تشغيل", "Start"), "sleepdlg", "ok") {
                                val m = txt.toIntOrNull() ?: 0
                                if (m > 0) { sleepMin = m; msg = tr("مؤقت النوم ", "Sleep timer ") + m + tr(" دقيقة", " min") }
                                sleepDlg = false
                            }
                            Btn(tr("إيقاف", "Off"), "sleepdlg", "off") { sleepMin = 0; msg = tr("مؤقت النوم: إيقاف", "Sleep timer: off"); sleepDlg = false }
                        }
                    }
                }
            }
            if (locked && lockHint > 0) Box(Modifier.align(Alignment.CenterStart).padding(16.dp).size(56.dp).tvClick("player", "unlock", shape = RoundedCornerShape(50), extFr = unlockFr) { locked = false; lockHint = 0 }
                .background(Color(0xCC1E1814), RoundedCornerShape(50)), contentAlignment = Alignment.Center) { PIcon("unlock", 26.dp) }
            if (resumeAsk) Box(Modifier.fillMaxSize().background(Color(0xCC000000)), contentAlignment = Alignment.Center) {
                Column(Modifier.background(Color(0xFF3A2C26), RoundedCornerShape(18.dp)).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(tr("كنت واقف عند ", "You stopped at ") + fmtTime(req.startMs), color = Color.White, fontSize = 16.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PBtn(tr("تابع المشاهدة", "Resume"), "resume", 1f, extFr = resumeFr) { resumeAsk = false; player.seekTo(req.startMs); player.play() }
                        PBtn(tr("شاهد من البداية", "Start over"), "restart", 1f) { resumeAsk = false; player.seekTo(0); player.play() }
                    }
                }
            }
            androidx.compose.animation.AnimatedVisibility(controls && !locked && !resumeAsk && !App.inPip, Modifier.align(Alignment.BottomCenter), enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(100)), exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(80))) {
                val dm = ctx.resources.displayMetrics
                val sc = (minOf(dm.widthPixels, dm.heightPixels) / dm.density / 400f).coerceIn(0.7f, 1.3f)
                Column(
                    Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xE61E1612), Color(0xF20F0B09)))).padding((8 * sc).dp),
                    verticalArrangement = Arrangement.spacedBy((4 * sc).dp)
                ) {
                    MarqueeText(req.title, true, Color.White, (16 * sc).sp)
                    if (!req.live) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(fmtTime(pos), color = Color.White, fontSize = (12 * sc).sp)
                            Box(
                                Modifier.weight(1f).height((32 * sc).dp)
                                // 2.31: the seek bar is a remote (D-pad) focus stop: Up from the buttons lands here, Left/Right seek 20s, Up goes on to the pause button
                                .focusRequester(seekFr)
                                .onFocusChanged { seekFoc = it.isFocused }
                                .onPreviewKeyEvent { e ->
                                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    when (e.key) {
                                        Key.DirectionLeft -> { seekBy(-20000); touch++; true }
                                        Key.DirectionRight -> { seekBy(20000); touch++; true }
                                        Key.DirectionUp -> { runCatching { playFocus.requestFocus() }; true }
                                        else -> false
                                    }
                                }
                                .then(if (seekFoc) Modifier.border(2.dp, Color(0xFFE2B98A), RoundedCornerShape(10.dp)) else Modifier)
                                .focusable()
                                .pointerInput(dur) {
                                    detectTapGestures { o ->
                                        if (dur > 0) { player.seekTo((o.x / size.width * dur).toLong().coerceIn(0L, dur)); touch++ }
                                    }
                                }.pointerInput(dur) {
                                    detectHorizontalDragGestures(
                                        onDragStart = { o -> if (dur > 0) { player.seekTo((o.x / size.width * dur).toLong().coerceIn(0L, dur)); touch++ } }
                                    ) { change, _ ->
                                        if (dur > 0) { player.seekTo((change.position.x / size.width * dur).toLong().coerceIn(0L, dur)); touch++ }
                                    }
                                },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(Modifier.fillMaxWidth().height((16 * sc).dp).background(Color(0xFF6F5A4B), RoundedCornerShape(9.dp))) {
                                    Box(Modifier.fillMaxWidth().height((3 * sc).dp).align(Alignment.TopCenter).background(Color(0x66000000), RoundedCornerShape(9.dp)))
                                    Box(Modifier.fillMaxWidth().height((2 * sc).dp).align(Alignment.BottomCenter).background(Color(0x22FFFFFF), RoundedCornerShape(9.dp)))
                                    val f = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
                                    Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(Brush.verticalGradient(listOf(Color(0xFFE2B98A), Color(0xFFD9B083))), RoundedCornerShape(9.dp))) {
                                        Box(Modifier.fillMaxWidth().height((5 * sc).dp).align(Alignment.TopCenter).padding(horizontal = 4.dp).background(Brush.verticalGradient(listOf(Color(0x59FFFFFF), Color(0x00FFFFFF))), RoundedCornerShape(9.dp)))
                                        Box(Modifier.size((15 * sc).dp).align(Alignment.CenterEnd).offset(x = (7 * sc).dp).background(Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFFFF3E6))), RoundedCornerShape(50)).border(1.5.dp, Color(0xFFE2B98A), RoundedCornerShape(50)))
                                    }
                                }
                            }
                            Text(fmtTime(dur), color = Color.White, fontSize = (12 * sc).sp)
                        }
                    } else Text("LIVE", color = Gold, fontSize = (13 * sc).sp)
                    Row(Modifier.fillMaxWidth().horizontalScroll(barScroll).focusProperties { exit = { d -> if (d == androidx.compose.ui.focus.FocusDirection.Left || d == androidx.compose.ui.focus.FocusDirection.Right) androidx.compose.ui.focus.FocusRequester.Cancel else androidx.compose.ui.focus.FocusRequester.Default } }.focusGroup(), horizontalArrangement = Arrangement.spacedBy((8 * sc).dp), verticalAlignment = Alignment.CenterVertically) {
                        if (queue.size > 1 && idx > 0) PBtn(if (isEp) tr("⏮ الحلقة السابقة", "⏮ Previous episode") else "⏮", "prev", sc) { goPrev() }
                        // Live: back 10s only when the stream really keeps a buffer (seekable)
                        if (req.live && player.isCurrentMediaItemSeekable && player.isCurrentMediaItemDynamic && player.currentLiveOffset > 15000) PBtn("LIVE ●", "golive", sc) { player.seekToDefaultPosition(); touch++ }
                        if (queue.size > 1 && idx < queue.lastIndex) PBtn(if (isEp) tr("الحلقة التالية ⏭", "Next episode ⏭") else "⏭", "next", sc) { goNext() }
                        PFitBtn(sc, barFirstFr) { App.setResize((App.resize.value + 1) % 3); msg = when (App.resize.value) { 1 -> tr("ملء", "Fill"); 2 -> tr("تكبير", "Zoom"); else -> tr("ضبط الصورة", "Fit") }; touch++ }
                        if (UiFlags.SHOW_AUDIO_TRACK_BTN) PBtn(tr("صوت", "Audio"), "audio", sc) {
                            msg = cycleAudio(player)?.let { tr("الصوت: ", "Audio: ") + it } ?: tr("لا يوجد صوت آخر", "No other audio")
                        }
                        PBtn(tr("صوت ", "Vol ") + boostLabels[boostIdx], "boost", sc) {
                            boostIdx = (boostIdx + 1) % boostMults.size
                            applyBoost(boostMults[boostIdx])
                            msg = tr("رفع الصوت: ", "Volume boost: ") + boostLabels[boostIdx]; touch++
                        }
                        if (UiFlags.SHOW_SUBTITLE_BTN) PCcBtn(sc) {
                            val r = cycleSubs(player)
                            msg = if (r != null) tr("الترجمة: ", "Subtitles: ") + r else tr("الترجمة: إيقاف", "Subtitles: off")
                        }
                        if (!req.live) PBtn(speeds[speedIdx].toString().removeSuffix(".0") + "x", "speed", sc) { speedIdx = (speedIdx + 1) % speeds.size; player.setPlaybackSpeed(speeds[speedIdx]); touch++ }
                        PBtn(if (sleepMin > 0) "⏲ $sleepMin" else "⏲", "sleep", sc, round = sleepMin == 0) { sleepDlg = true; touch++ }
                        val favItem = remember(idx) { when { req.key.startsWith("live:") -> Item("live", req.key.removePrefix("live:"), req.title, req.icon); req.key.startsWith("vod:") -> Item("vod", req.key.removePrefix("vod:"), req.title, req.icon); else -> null } }
                        if (favItem != null) { val f = favTick >= 0 && App.isFav(favItem); PBtn(if (f) "★" else "☆", "fav", sc, round = true) { App.toggleFav(favItem); favTick++; touch++ } }
                        if (android.os.Build.VERSION.SDK_INT >= 26) PBtn("⧉", "pip", sc, round = true) { findAct(ctx)?.enterPip() }
                        if (UiFlags.SHOW_ROTATE_BTN) PBtn("⟳", "rotate", sc, round = true) { findAct(ctx)?.let { toggleRotate(it) } }
                    }
                }
            }
            if (controls && !locked && !resumeAsk && error == null && !App.inPip) Row(Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = 56.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                if (!(!req.live || player.isCurrentMediaItemSeekable)) Spacer(Modifier.size(52.dp))
                if (!req.live || player.isCurrentMediaItemSeekable) GlassOrb(52.dp, "back10c", { if (req.live) { player.seekTo((player.currentPosition - 10000).coerceAtLeast(0)); touch++ } else seekBy(-10000) }) { Row(verticalAlignment = Alignment.CenterVertically) { PIcon("rew", 16.dp); Text(" 10", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold) } }
                Box(Modifier.focusRequester(playFocus)) {
                    GlassOrb(72.dp, "ppc", { toggle() }) { PIcon(if (playing) "pause" else "play", 30.dp) }
                }
                if (req.live) Spacer(Modifier.size(52.dp))
                if (!req.live) GlassOrb(52.dp, "fwd10c", { seekBy(10000) }) { Row(verticalAlignment = Alignment.CenterVertically) { Text("10 ", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold); PIcon("fwd", 16.dp) } }
            }
            if (controls && !locked && !App.inPip) Box(Modifier.align(Alignment.TopStart).padding(start = 64.dp, top = 12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlassOrb(40.dp, "lock", { locked = true; controls = false; lockHint = 1 }) { PIcon("lock", 18.dp) }
                    if (!req.live) GlassOrb(40.dp, "download", { startDownload() }) { Text("⬇", color = Color(0xFFFFF3E6), fontSize = 18.sp, fontWeight = FontWeight.Bold) }
                }
            }
                        if (controls && !locked && !App.inPip) Box(Modifier.align(Alignment.TopStart).padding(12.dp).size(40.dp).tvClick("player", "close", shape = RoundedCornerShape(50)) { onClose() }
                .background(Color(0x99000000), RoundedCornerShape(50)), contentAlignment = Alignment.Center) { Text("✕", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold) }
        }
    }
}


@Composable
fun GlassOrb(size: androidx.compose.ui.unit.Dp, key: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.size(size)
            .tvClick("player", key, shape = RoundedCornerShape(50), onClick = onClick)
            .background(Brush.verticalGradient(listOf(Color(0x2CD7B491), Color(0x1ED7B491))), RoundedCornerShape(50))
            .border(1.5.dp, Brush.verticalGradient(listOf(Color(0xFAFFF0DE), Color(0x7DE6C3A0))), RoundedCornerShape(50)),
        contentAlignment = Alignment.Center
    ) {
        // glass sheen on the upper half: bright soft highlight fading out (no hard gloss blob)
        Box(Modifier.fillMaxSize().padding(3.dp).background(Brush.verticalGradient(listOf(Color(0x96FFF6EC), Color(0x00FFF6EC)), endY = size.value * 2.5f), RoundedCornerShape(50)))
        content()
    }
}

@Composable
fun PBtn(text: String, key: String, sc: Float, round: Boolean = false, extFr: androidx.compose.ui.focus.FocusRequester? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(if (round) 50 else 14)
    val h = (24 * sc).dp
    Box(
        (if (round) Modifier.size(h) else Modifier.height(h).widthIn(min = (40 * sc).dp))
            .p3d(key, shape, extFr, onClick)
            .padding(horizontal = if (round) 0.dp else (11 * sc).dp),
        contentAlignment = Alignment.Center
    ) { Text(text, color = Color.White, fontSize = (12 * sc).sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
}


/** Round icon-only button for picture fit: four corner brackets (screen frame), drawn so it never depends on a font glyph. */
@Composable
fun PFitBtn(sc: Float, extFr: androidx.compose.ui.focus.FocusRequester? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    val h = (24 * sc).dp
    Box(
        Modifier.size(h).p3d("resize", shape, extFr, onClick),
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.foundation.Canvas(Modifier.size((13 * sc).dp)) {
            val w = size.width; val L = w * 0.38f; val sw = w * 0.12f
            val c = Color.White
            fun ln(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(c, androidx.compose.ui.geometry.Offset(x1, y1), androidx.compose.ui.geometry.Offset(x2, y2), sw, androidx.compose.ui.graphics.StrokeCap.Round)
            ln(sw/2, sw/2, L, sw/2); ln(sw/2, sw/2, sw/2, L)
            ln(w - sw/2, sw/2, w - L, sw/2); ln(w - sw/2, sw/2, w - sw/2, L)
            ln(sw/2, w - sw/2, L, w - sw/2); ln(sw/2, w - sw/2, sw/2, w - L)
            ln(w - sw/2, w - sw/2, w - L, w - sw/2); ln(w - sw/2, w - sw/2, w - sw/2, w - L)
        }
    }
}

/** Round icon-only subtitles button: a "CC" caption box, same purple round style as PiP / fit. */
@Composable
fun PCcBtn(sc: Float, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    val h = (24 * sc).dp
    Box(
        Modifier.size(h).p3d("subs", shape, null, onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.size((16 * sc).dp, (12 * sc).dp).androidx_border(),
            contentAlignment = Alignment.Center
        ) { Text("CC", color = Color.White, fontSize = (7 * sc).sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false) }
    }
}
private fun Modifier.androidx_border(): Modifier = this.then(Modifier.border(androidx.compose.foundation.BorderStroke(2.dp, Color.White), RoundedCornerShape(3.dp)))


/** Glass look for player bar buttons: translucent smoked glass, light edge, no live blur (cheap on TV chips), orange fill + pop when focused. */
@Composable
fun Modifier.p3d(key: String, shape: androidx.compose.ui.graphics.Shape, extFr: androidx.compose.ui.focus.FocusRequester?, onClick: () -> Unit): Modifier {
    var foc by remember { mutableStateOf(false) }
    val pop by androidx.compose.animation.core.animateFloatAsState(if (foc) 1.14f else 1f, androidx.compose.animation.core.tween(80, easing = androidx.compose.animation.core.FastOutSlowInEasing), label = "pop3d")
    return this
        .graphicsLayer { scaleX = pop; scaleY = pop }
        .shadow(if (foc) 10.dp else 2.dp, shape)
        .tvClick("player", key, false, shape, onFocusChange = { foc = it; BarFocus.n += if (it) 1 else -1; if (BarFocus.n < 0) BarFocus.n = 0 }, extFr = extFr, onClick = onClick)
        .background(Color(0xCC15100D), shape)
        .background(if (foc) Brush.verticalGradient(listOf(Color(0xFFC9A480), Color(0xFFB0865A))) else Brush.verticalGradient(listOf(Color(0x40FFFFFF), Color(0x14FFFFFF))), shape)
        .drawBehind {
            drawRoundRect(
                Brush.verticalGradient(listOf(Color(0x55FFFFFF), Color(0x00FFFFFF)), endY = size.height * 0.6f),
                topLeft = androidx.compose.ui.geometry.Offset(3f, 2f),
                size = androidx.compose.ui.geometry.Size(size.width - 6f, size.height * 0.5f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)
            )
        }
}

object BarFocus { @Volatile var n = 0 }


/** Cappuccino-tan drawn icons (emoji glyphs render in fixed orange/yellow and cannot be tinted). */
@Composable
fun PIcon(kind: String, size: androidx.compose.ui.unit.Dp, tint: Color = Color(0xFFFFF3E6)) {
    androidx.compose.foundation.Canvas(Modifier.size(size)) {
      for (pass in 0..1) {
        val col = if (pass == 0) Color(0x78000000) else tint
        translate(0f, if (pass == 0) 1.5.dp.toPx() else 0f) {
        val w = this.size.width; val h = this.size.height
        fun tri(x0: Float, x1: Float, flip: Boolean) {
            val p = androidx.compose.ui.graphics.Path()
            if (!flip) { p.moveTo(x0, h * 0.15f); p.lineTo(x1, h * 0.5f); p.lineTo(x0, h * 0.85f) }
            else { p.moveTo(x1, h * 0.15f); p.lineTo(x0, h * 0.5f); p.lineTo(x1, h * 0.85f) }
            p.close(); drawPath(p, col)
        }
        when (kind) {
            "play" -> tri(w * 0.2f, w * 0.85f, false)
            "pause" -> {
                val r = androidx.compose.ui.geometry.CornerRadius(w * 0.05f)
                drawRoundRect(col, androidx.compose.ui.geometry.Offset(w * 0.22f, h * 0.15f), androidx.compose.ui.geometry.Size(w * 0.22f, h * 0.7f), r)
                drawRoundRect(col, androidx.compose.ui.geometry.Offset(w * 0.56f, h * 0.15f), androidx.compose.ui.geometry.Size(w * 0.22f, h * 0.7f), r)
            }
            "fwd" -> { tri(w * 0.02f, w * 0.52f, false); tri(w * 0.48f, w * 0.98f, false) }
            "rew" -> { tri(w * 0.02f, w * 0.52f, true); tri(w * 0.48f, w * 0.98f, true) }
            "lock", "unlock" -> {
                val sw = w * 0.11f
                val open = kind == "unlock"
                val arc = androidx.compose.ui.geometry.Rect(w * 0.27f, h * 0.05f, w * 0.73f, h * 0.7f)
                drawArc(col, 180f, if (open) 150f else 180f, false, arc.topLeft, arc.size, style = androidx.compose.ui.graphics.drawscope.Stroke(sw))
                drawRoundRect(col, androidx.compose.ui.geometry.Offset(w * 0.15f, h * 0.45f), androidx.compose.ui.geometry.Size(w * 0.7f, h * 0.5f), androidx.compose.ui.geometry.CornerRadius(w * 0.1f))
            }
        }
        }
      }
    }
}
