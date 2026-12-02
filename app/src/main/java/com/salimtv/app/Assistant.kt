package com.salimtv.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** المستشار الذكي: asks the Worker (Workers AI) to turn a spoken/typed question
 * into a structured search intent, then searches the user's own Xtream library
 * locally and shows poster cards. No library data or credentials leave the app:
 * the Worker only ever sees the question text. */
object AssistMgr {
    enum class Phase { IDLE, LISTENING, THINKING, RESULTS, ERROR }
    var phase by mutableStateOf(Phase.IDLE)
    var question by mutableStateOf("")
    var reply by mutableStateOf("")
    var results by mutableStateOf<List<Item>>(emptyList())
    var message by mutableStateOf("")
    var typed = mutableStateOf("")

    private val http = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()

    private fun url(): String =
        BuildConfig.AI_URL.ifEmpty { BuildConfig.LICENSE_URL.trimEnd('/') + "/ai/consult" }

    fun open() { if (phase == Phase.IDLE) { typed.value = ""; phase = Phase.LISTENING } }
    fun dismiss() { phase = Phase.IDLE; results = emptyList(); message = "" }

    fun consult(q: String, scope: CoroutineScope, appCtx: Context) {
        val api = App.api ?: return
        question = q; phase = Phase.THINKING; message = ""
        scope.launch(Dispatchers.IO) {
            try {
                val body = JSONObject().put("text", q).put("lang", "ar").toString()
                    .toRequestBody("application/json; charset=utf-8".toMediaType())
                val req = Request.Builder().url(url()).header("User-Agent", "salimtv-app").post(body).build()
                val o = http.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) throw java.io.IOException("http " + r.code)
                    JSONObject(r.body?.string() ?: "{}")
                }
                val kind = o.optString("kind", "movie")
                val query = o.optString("query", q)
                reply = o.optString("reply", "")
                val maxMin = if (o.has("max_minutes") && !o.isNull("max_minutes")) o.optInt("max_minutes") else null
                val found = search(api, appCtx, kind, query, maxMin)
                withContext(Dispatchers.Main) {
                    results = found
                    phase = if (found.isEmpty() && kind != "none") Phase.ERROR.also { message = "empty" } else Phase.RESULTS
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { phase = Phase.ERROR; message = e.message ?: "network" }
            }
        }
    }

    /** Normalize for keyword matching: lowercase, unify alef/ya/ta-marbuta forms,
     * strip tatweel and harakat so أ/إ/آ/ا and ى/ي and ة/ه spellings all match. */
    private fun norm(s: String): String {
        val sb = StringBuilder()
        for (c in s.lowercase()) {
            when (c) {
                'أ', 'إ', 'آ', 'ٱ' -> sb.append('ا')
                'ة' -> sb.append('ه')
                'ى' -> sb.append('ي')
                'ؤ' -> sb.append('و')
                'ئ' -> sb.append('ي')
                'ـ' -> {}
                in 'ً'..'ْ' -> {}
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    /** True when a and b are within `max` edits (bounded Levenshtein, early exit). */
    private fun near(a: String, b: String, max: Int): Boolean {
        if (kotlin.math.abs(a.length - b.length) > max) return false
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            var rowMin = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
                if (cur[j] < rowMin) rowMin = cur[j]
            }
            if (rowMin > max) return false
            prev = cur
        }
        return prev[b.length] <= max
    }

    private fun search(api: Api, appCtx: Context, kind: String, query: String, maxMin: Int?): List<Item> {
        val words = norm(query).split(Regex("\\s+")).filter { it.length > 1 }
        fun match(items: List<Item>): List<Item> {
            val scored = items.mapNotNull { it ->
                val n = norm(it.name)
                val tokens = n.split(Regex("\\s+"))
                var sc = 0
                for (w in words) {
                    when {
                        n.contains(w) -> sc += 2
                        w.length > 2 && tokens.any { t -> near(w, t, if (w.length > 4) 2 else 1) } -> sc += 1
                    }
                }
                if (sc > 0 || words.isEmpty()) it to sc else null
            }.sortedByDescending { it.second }.map { it.first }
            return arabicFirst(scored) { it.name }
        }
        return when (kind) {
            "channel", "live" -> match(runCatching { api.items("live", null) }.getOrDefault(emptyList())).take(12)
            "series" -> match(runCatching { api.items("series", null) }.getOrDefault(emptyList())).take(12)
            "none" -> emptyList()
            else -> {
                var vod = match(runCatching { api.items("vod", null) }.getOrDefault(emptyList())).take(12)
                if (maxMin != null) vod = vod.filter { it ->
                    runCatching {
                        val secs = Regex("(\\d+):(\\d+):(\\d+)").find(api.vodInfo(it.id).meta)?.let { m ->
                            m.groupValues[1].toInt() * 3600 + m.groupValues[2].toInt() * 60 + m.groupValues[3].toInt()
                        } ?: 0
                        secs == 0 || secs <= maxMin * 60
                    }.getOrDefault(true)
                }
                vod
            }
        }
    }
}

/** Thin wrapper around SpeechRecognizer; null when recognition is unavailable. */
class Ear(ctx: Context, private val onPartial: (String) -> Unit, private val onFinal: (String) -> Unit, private val onFail: (String) -> Unit) {
    private val sr = SpeechRecognizer.createSpeechRecognizer(ctx)
    private var done = false
    init {
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onResults(b: Bundle) {
                if (done) return; done = true
                val t = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
                if (t.isBlank()) onFail("empty") else onFinal(t)
            }
            override fun onPartialResults(b: Bundle) {
                b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { onPartial(it) }
            }
            override fun onError(e: Int) { if (!done) { done = true; onFail("mic $e") } }
            override fun onReadyForSpeech(p: Bundle) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) {}
            override fun onBufferReceived(b: ByteArray) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(i: Int, b: Bundle) {}
        })
    }
    fun start(ctx: Context) {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar")
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        sr.startListening(i)
    }
    fun stop() { runCatching { sr.stopListening(); sr.destroy() } }
}

@Composable
fun AssistantOverlay(onOpen: (Item) -> Unit) {
    val ph = AssistMgr.phase
    if (ph == AssistMgr.Phase.IDLE) return
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val appCtx = ctx.applicationContext
    val scope = rememberCoroutineScope()
    var ear by remember { mutableStateOf<Ear?>(null) }
    var partial by remember { mutableStateOf("") }
    var micErr by remember { mutableStateOf("") }
    val micAvail = remember { SpeechRecognizer.isRecognitionAvailable(ctx) }
    val permLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val e = Ear(ctx, { partial = it }, { txt -> ear?.stop(); ear = null; partial = ""; AssistMgr.consult(txt, scope, appCtx) }, { err -> ear = null; micErr = err; AssistMgr.phase = AssistMgr.Phase.RESULTS })
            ear = e; e.start(ctx)
        } else micErr = "denied"
    }
    fun mic() {
        if (!micAvail) { micErr = "unavailable"; return }
        if (ear != null) { ear?.stop(); ear = null; return }
        partial = ""
        if (androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            val e = Ear(ctx, { partial = it }, { txt -> ear?.stop(); ear = null; partial = ""; AssistMgr.consult(txt, scope, appCtx) }, { err -> ear = null; micErr = err })
            ear = e; e.start(ctx)
        } else permLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
    }
    DisposableEffect(Unit) { onDispose { ear?.stop() } }
    BackHandler { AssistMgr.dismiss() }

    Box(Modifier.fillMaxSize().background(Color(0xB32B211C)), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.padding(top = 90.dp).widthIn(max = 660.dp).fillMaxWidth().padding(24.dp)
                .background(CardBg, RoundedCornerShape(22.dp)).border(1.dp, Outline, RoundedCornerShape(22.dp)).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(52.dp).background(if (ear != null) Gold else Chip, RoundedCornerShape(16.dp))
                    .tvClick("assist", "mic", shape = RoundedCornerShape(16.dp)) { mic() },
                    contentAlignment = Alignment.Center) { Glyph("mic", if (ear != null) Color(0xFF1A1200) else Gold, 26.dp) }
                Column {
                    Text(tr("المستشار الذكي", "Smart Advisor"), color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        when {
                            ear != null -> if (partial.isEmpty()) tr("أنا سامعك…", "Listening…") else partial
                            ph == AssistMgr.Phase.THINKING -> tr("بدوّر في مكتبتك…", "Searching your library…")
                            micErr == "unavailable" -> tr("الميكروفون مش متاح هنا، اكتب سؤالك", "Mic unavailable here, type your question")
                            micErr.isNotEmpty() -> tr("الميكروفون مشتغلش، اكتب سؤالك", "Mic failed, type your question")
                            else -> tr("اسأل بصوتك أو اكتب", "Ask by voice or type")
                        },
                        color = if (ear != null) Gold else Color(0xFF8A8078), fontSize = 13.sp)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                var q by AssistMgr.typed
                androidx.compose.foundation.text.BasicTextField(
                    q, { q = it }, singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 15.sp),
                    cursorBrush = SolidColor(Gold),
                    modifier = Modifier.weight(1f).background(Chip, RoundedCornerShape(12.dp)).border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 11.dp),
                    decorationBox = { inner -> Box { if (q.isEmpty()) Text(tr("اكتب سؤالك…", "Type your question…"), color = Color.Gray, fontSize = 13.sp); inner() } }
                )
                Box(Modifier.tvClick("assist", "ask", shape = RoundedCornerShape(12.dp)) { if (q.isNotBlank()) AssistMgr.consult(q.trim(), scope, appCtx) }
                    .background(Gold, RoundedCornerShape(12.dp)).padding(horizontal = 20.dp, vertical = 11.dp)) {
                    Text(tr("اسأل", "Ask"), color = Color(0xFF1A1200), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
            when (ph) {
                AssistMgr.Phase.THINKING -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Glyph("search", Gold, 18.dp)
                    Text(tr("بدوّر في مكتبتك…", "Searching your library…"), color = Color(0xFFB8B0A6), fontSize = 14.sp)
                }
                AssistMgr.Phase.ERROR -> Text(tr("مش لاقي إجابة، جرب بكلمات تانية.", "No answer found, try different words."), color = Color(0xFFB8B0A6), fontSize = 14.sp)
                AssistMgr.Phase.RESULTS -> {
                    if (AssistMgr.question.isNotEmpty()) Text(AssistMgr.question, color = Color(0xFF8A8078), fontSize = 12.sp,
                        modifier = Modifier.background(ChipBg, RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 6.dp))
                    if (AssistMgr.reply.isNotEmpty()) Text(AssistMgr.reply, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    if (AssistMgr.results.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(AssistMgr.results, key = { it.kind + it.id }) { it ->
                                Box(Modifier.width(140.dp)) {
                                    PosterCard(it, "assist", autoFocus = AssistMgr.results.firstOrNull()?.id == it.id) { AssistMgr.dismiss(); onOpen(it) }
                                }
                            }
                        }
                    } else if (micErr.isEmpty()) Text(tr("مفيش نتايج من مكتبتك.", "No results from your library."), color = Color(0xFFB8B0A6), fontSize = 14.sp)
                }
                else -> {}
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Btn(tr("قفل", "Close"), "assist", "close") { AssistMgr.dismiss() }
            }
        }
    }
}
