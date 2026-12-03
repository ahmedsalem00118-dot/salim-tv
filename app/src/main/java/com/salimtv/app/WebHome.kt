package com.salimtv.app

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private val http = OkHttpClient()
private val RIYADH: TimeZone = TimeZone.getTimeZone("Asia/Riyadh")
private fun prefs(ctx: Context) = ctx.getSharedPreferences("salimtv_web", Context.MODE_PRIVATE)
private fun fetch(url: String): String? = runCatching {
    http.newCall(Request.Builder().url(url).header("User-Agent", "SalimTV/2.14").build()).execute().use { if (it.isSuccessful) it.body?.string() else null }
}.getOrNull()

private fun fmt(p: String, ms: Long): String {
    val loc = if (App.lang.value == "ar") Locale.forLanguageTag("ar-u-nu-latn") else Locale.US
    return SimpleDateFormat(p, loc).apply { timeZone = RIYADH }.format(Date(ms))
}

private fun fmtTz(tz: TimeZone, ms: Long): String {
    val loc = if (App.lang.value == "ar") Locale.forLanguageTag("ar-u-nu-latn") else Locale.US
    return SimpleDateFormat("h:mm a", loc).apply { timeZone = tz }.format(Date(ms))
}

/** Riyadh weather from Open-Meteo, cached 30 minutes. */
object Weather {
    suspend fun get(ctx: Context): Pair<Int, Int>? = withContext(Dispatchers.IO) {
        val sp = prefs(ctx)
        val ts = sp.getLong("wx_ts", 0)
        if (System.currentTimeMillis() - ts > 30 * 60_000L) {
            val body = fetch("https://api.open-meteo.com/v1/forecast?latitude=24.7136&longitude=46.6753&current=temperature_2m,weather_code&timezone=Asia%2FRiyadh")
            val cur = runCatching { JSONObject(body ?: "").getJSONObject("current") }.getOrNull()
            if (cur != null) sp.edit().putInt("wx_t", Math.round(cur.getDouble("temperature_2m")).toInt()).putInt("wx_c", cur.getInt("weather_code")).putLong("wx_ts", System.currentTimeMillis()).apply()
        }
        if (sp.contains("wx_t")) sp.getInt("wx_t", 0) to sp.getInt("wx_c", 0) else null
    }
    fun icon(c: Int) = when {
        c == 0 -> "☀️"; c <= 3 -> "⛅"; c in 45..48 -> "🌫️"; c in 51..67 -> "🌧️"; c in 71..77 -> "❄️"; c in 80..82 -> "🌦️"; c >= 95 -> "⛈️"; else -> "☁️"
    }
}

/** Approximate location from the internet connection (geojs.io, one request per day at most, cached).
 *  No location permission needed. Falls back to the last known location, then Riyadh. */
object Loc {
    data class L(val lat: Double, val lon: Double, val tz: String, val city: String, val method: Int)

    /** Aladhan calculation method per country. */
    private fun methodFor(cc: String) = when (cc.uppercase(Locale.US)) {
        "SA", "BH" -> 4; "KW" -> 9; "QA" -> 10; "AE" -> 16; "EG" -> 5
        "US", "CA" -> 2; "TR" -> 13; "TN" -> 18; "DZ" -> 19; "MA" -> 21
        "SG" -> 11; "MY" -> 17; "ID" -> 20; "RU" -> 14; "FR" -> 12
        else -> 3
    }

    /** geojs.io: lat, lon, tz, city, country code. */
    private fun geojs(): Array<String>? = runCatching {
        val j = JSONObject(fetch("https://get.geojs.io/v1/ip/geo.json") ?: return null)
        arrayOf(j.getString("latitude"), j.getString("longitude"), j.optString("timezone"),
            j.optString("city").ifBlank { j.optString("country") }, j.optString("country_code"))
    }.getOrNull()?.takeIf { it[0].toDoubleOrNull() != null && it[1].toDoubleOrNull() != null }

    /** ipapi.co fallback: same fields, different JSON shape. */
    private fun ipapi(): Array<String>? = runCatching {
        val j = JSONObject(fetch("https://ipapi.co/json/") ?: return null)
        arrayOf(j.getDouble("latitude").toString(), j.getDouble("longitude").toString(), j.optString("timezone"),
            j.optString("city").ifBlank { j.optString("country_name") }, j.optString("country_code"))
    }.getOrNull()

    suspend fun get(ctx: Context): L = withContext(Dispatchers.IO) {
        val sp = prefs(ctx)
        if (System.currentTimeMillis() - sp.getLong("loc_ts", 0) > 24 * 3_600_000L) {
            val found = geojs() ?: ipapi()
            if (found != null) {
                sp.edit()
                    .putString("loc_lat", found[0]).putString("loc_lon", found[1])
                    .putString("loc_tz", found[2]).putString("loc_city", found[3])
                    .putInt("loc_method", methodFor(found[4]))
                    .putLong("loc_ts", System.currentTimeMillis()).apply()
            } else android.util.Log.w("SalimTV", "IP location lookup failed on both providers; using last known or Riyadh")
        }
        val lat = sp.getString("loc_lat", null)?.toDoubleOrNull()
        val lon = sp.getString("loc_lon", null)?.toDoubleOrNull()
        if (lat != null && lon != null) {
            L(lat, lon, sp.getString("loc_tz", null)?.ifBlank { null } ?: "Asia/Riyadh",
                sp.getString("loc_city", "") ?: "", sp.getInt("loc_method", 4))
        } else L(24.7136, 46.6753, "Asia/Riyadh", "", 4)
    }
}

/** Prayer times from Aladhan for the viewer's internet location: one request per day, cached. */
object Prayer {
    val order = listOf("Fajr", "Dhuhr", "Asr", "Maghrib", "Isha")
    fun nameOf(k: String) = when (k) {
        "Fajr" -> tr("الفجر", "Fajr"); "Dhuhr" -> tr("الظهر", "Dhuhr"); "Asr" -> tr("العصر", "Asr")
        "Maghrib" -> tr("المغرب", "Maghrib"); else -> tr("العشاء", "Isha")
    }
    private fun dayStr(tz: TimeZone, offset: Int): String =
        SimpleDateFormat("dd-MM-yyyy", Locale.US).apply { timeZone = tz }.format(Date(System.currentTimeMillis() + offset * 86_400_000L))

    private fun key(l: Loc.L, day: String) = "pt_" + "%.3f".format(Locale.US, l.lat) + "," + "%.3f".format(Locale.US, l.lon) + "_" + day

    private fun timesFor(ctx: Context, l: Loc.L, day: String): Map<String, String>? {
        val sp = prefs(ctx)
        var js = sp.getString(key(l, day), null)
        if (js == null) {
            val body = fetch("https://api.aladhan.com/v1/timings/$day?latitude=${l.lat}&longitude=${l.lon}&method=${l.method}")
            val d = runCatching { JSONObject(body ?: "").getJSONObject("data") }.getOrNull() ?: return null
            val t = d.getJSONObject("timings")
            val o = JSONObject(); order.forEach { o.put(it, t.getString(it).take(5)) }
            o.put("_tz", d.getJSONObject("meta").optString("timezone").ifBlank { l.tz })
            js = o.toString()
            sp.edit().apply { sp.all.keys.filter { it.startsWith("pt_") }.forEach { remove(it) } }.putString(key(l, day), js).apply()
        }
        val o = JSONObject(js)
        return order.associateWith { o.getString(it) } + ("_tz" to o.optString("_tz").ifBlank { l.tz })
    }

    private fun epoch(day: String, hhmm: String, tz: TimeZone): Long =
        SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.US).apply { timeZone = tz }.parse("$day $hhmm")!!.time

    data class Next(val key: String, val at: Long, val tz: TimeZone, val city: String)

    /** Next prayer, or null when offline with nothing cached. */
    suspend fun next(ctx: Context): Next? = withContext(Dispatchers.IO) {
        val l = Loc.get(ctx)
        val ltz = TimeZone.getTimeZone(l.tz)
        val now = System.currentTimeMillis()
        val d0 = dayStr(ltz, 0)
        val today = timesFor(ctx, l, d0)
        if (today != null) {
            val tz = TimeZone.getTimeZone(today.getValue("_tz"))
            for (k in order) { val t = epoch(d0, today.getValue(k), tz); if (t > now) return@withContext Next(k, t, tz, l.city) }
        }
        val d1 = dayStr(ltz, 1)
        val tom = timesFor(ctx, l, d1) ?: return@withContext null
        val tz = TimeZone.getTimeZone(tom.getValue("_tz"))
        Next("Fajr", epoch(d1, tom.getValue("Fajr"), tz), tz, l.city)
    }
}

@Composable
fun WebLogo() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier.size(40.dp).background(Chip, RoundedCornerShape(12.dp)).border(1.dp, GlassStroke, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) { Glyph("play", Gold, 16.dp) }
        Column {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
                Row {
                    Text("SALIM", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                    Text(" TV", color = Gold, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
            Text("SMART TV EDITION", color = Color(0xFF9C938B), fontSize = 9.sp, letterSpacing = 1.sp)
        }
    }
}

@Composable
private fun Pill(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.background(ChipBg, RoundedCornerShape(50)).border(1.dp, Outline, RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), content = content
    )
}

@Composable
fun WebHeader(onSearch: () -> Unit) {
    val ctx = LocalContext.current.applicationContext
    val wx by produceState<Pair<Int, Int>?>(null) { value = Weather.get(ctx); while (true) { delay(30 * 60_000L); value = Weather.get(ctx) } }
    val now by produceState(System.currentTimeMillis()) { while (true) { value = System.currentTimeMillis(); delay(15_000) } }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        WebLogo()
        run {
            val updScope = rememberCoroutineScope()
            val waiting = UpdateMgr.phase == UpdateMgr.Phase.AVAILABLE && UpdateMgr.info != null
            Row(Modifier.tvClick("home-top", "update", shape = RoundedCornerShape(50)) { UpdateMgr.check(updScope) }
                .background(ChipBg, RoundedCornerShape(50)).border(1.dp, if (waiting) Color(0xFFBF9366) else Outline, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(tr("تحديث", "Update"), color = if (waiting) Color(0xFFE6C3A0) else Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                if (waiting) Text(tr("جديد", "NEW"), color = Color(0xFFBF9366), fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.weight(1f))
        run {
            val rctx = LocalContext.current
            Row(Modifier.tvClick("home-top", "refresh-content", shape = RoundedCornerShape(50)) { refreshContent(rctx) }
                .background(ChipBg, RoundedCornerShape(50)).border(1.dp, Outline, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(tr("تحديث المحتوى", "Refresh content"), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
        wx?.let { (t, c) ->
            Pill { Text(Weather.icon(c), fontSize = 14.sp); Column { Text("$t°", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold); Text(tr("الرياض", "Riyadh"), color = Color.Gray, fontSize = 9.sp) } }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(fmt("h:mm a", now), color = Color.White, fontSize = 17.sp, fontFamily = Mono, fontWeight = FontWeight.Bold)
            Text(fmt("EEEE، d MMMM", now), color = Color.Gray, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (UiFlags.SHOW_HOME_ROTATE_BTN) RotateIconBtn(activityOf(LocalContext.current))
        Box(Modifier.tvClick("home-top", "search", shape = RoundedCornerShape(50)) { onSearch() }.padding(8.dp)) { Glyph("search", Color.White, 18.dp) }
        if (App.pinSet) {
            Box(Modifier.tvClick("home-top", "lock", shape = RoundedCornerShape(50)) {
                if (App.unlocked) App.lockNow() else App.pinFlow = PinFlow.Unlock
            }.padding(8.dp)) { Glyph(if (App.unlocked) "unlock" else "lock", Color.White, 18.dp) }
        }
    }
}

@Composable
fun PrayerCard(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current.applicationContext
    val next by produceState<Prayer.Next?>(null) {
        while (true) {
            val n = Prayer.next(ctx)
            value = n
            delay(if (n == null) 60_000L else (n.at - System.currentTimeMillis()).coerceIn(1_000L, 3_600_000L) + 1_000L)
        }
    }
    var tick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); tick = System.currentTimeMillis() } }
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier.background(CardBg, shape).border(1.dp, Outline, shape).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.size(44.dp).background(Chip, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) { Glyph("prayer", Gold, 22.dp) }
        Column(Modifier.weight(1f)) {
            Text(tr("الصلاة القادمة", "Next prayer"), color = Color.Gray, fontSize = 11.sp)
            Text(next?.let { Prayer.nameOf(it.key) } ?: "…", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            Text(next?.let { fmtTz(it.tz, it.at) } ?: "", color = Color.Gray, fontSize = 11.sp)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(tr("المتبقي", "Remaining"), color = Color.Gray, fontSize = 11.sp)
            val left = next?.let { ((it.at - tick) / 1000).coerceAtLeast(0) }
            Text(if (left == null) "--:--:--" else "%02d:%02d:%02d".format(left / 3600, (left % 3600) / 60, left % 60),
                color = Color.White, fontSize = 22.sp, fontFamily = Mono, fontWeight = FontWeight.Bold)
            Text(next?.city?.takeIf { it.isNotBlank() } ?: tr("الرياض", "Riyadh"), color = Gold, fontSize = 10.sp)
        }
    }
}

@Composable
fun RadioMiniCard(onPlay: (Item) -> Unit, onOpenRadio: () -> Unit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val list = remember { loadStations(ctx).filter { it.cat == "quran" }.ifEmpty { loadStations(ctx) } }
    if (list.isEmpty()) return
    var idx by remember { mutableIntStateOf(0) }
    val st = list[idx % list.size]
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier.background(CardBg, shape).border(1.dp, Outline, shape).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(Modifier.size(44.dp).background(Chip, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) { Glyph("radio", Gold, 20.dp) }
        Column(Modifier.weight(1f).tvClick("home-radio", "open", shape = RoundedCornerShape(10.dp)) { onOpenRadio() }) {
            Text(tr("الراديو", "Radio"), color = Color.Gray, fontSize = 10.sp)
            Text(if (App.lang.value == "ar") st.ar else st.en, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(tr("اضغط لعرض كل الإذاعات", "Tap to see all stations"), color = Color.Gray, fontSize = 10.sp)
        }
        Box(Modifier.tvClick("home-radio", "prev", shape = RoundedCornerShape(50)) { idx = (idx - 1 + list.size) % list.size }.padding(8.dp)) { Glyph("next", Color.White, 18.dp) }  // 2.34: arrows point outward
        Box(Modifier.size(44.dp).tvClick("home-radio", "play", shape = RoundedCornerShape(50)) { onPlay(st.toItem()) }
            .background(Brush.horizontalGradient(listOf(Color(0xFFC9A480), Color(0xFFBF9366))), RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
            Glyph("play", Color.White, 18.dp)
        }
        Box(Modifier.tvClick("home-radio", "next", shape = RoundedCornerShape(50)) { idx = (idx + 1) % list.size }.padding(8.dp)) { Glyph("prev", Color.White, 18.dp) }
    }
}

@Composable
fun WebBottomBar(tabs: List<Tab>, current: Tab, onTab: (Tab) -> Unit) {
    val den = LocalDensity.current
    var barRootX by remember { mutableStateOf<Float?>(null) }
    val slots = remember { mutableStateMapOf<Tab, Pair<Float, Float>>() } // center-x and width relative to the bar, px
    val bubbleX = remember { Animatable(0f) }
    val bubbleW = remember { Animatable(0f) }
    val targetX = barRootX?.let { rx -> slots[current]?.let { it.first - rx } }
    val targetW = slots[current]?.second
    LaunchedEffect(current, targetX, targetW) {
        val cx = targetX ?: return@LaunchedEffect
        val w = targetW ?: return@LaunchedEffect
        if (bubbleW.value <= 0f) { bubbleX.snapTo(cx); bubbleW.snapTo(w) }
        else {
            // liquid slide: position moves fast, width lags a touch so the bubble stretches while moving
            launch { bubbleX.animateTo(cx, tween(160, easing = FastOutSlowInEasing)) }
            launch { bubbleW.animateTo(w, tween(240, easing = FastOutSlowInEasing)) }
        }
    }
    Box(Modifier.fillMaxWidth().background(ChipBg).border(1.dp, Color(0x22FFFFFF))
        .onGloballyPositioned { barRootX = it.positionInRoot().x }) {
        if (targetX != null && bubbleW.value > 0f) {
            val bubbleH = 50.dp
            androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
                val h = bubbleH.toPx()
                val w = (bubbleW.value - with(den) { 8.dp.toPx() }).coerceAtLeast(with(den) { 24.dp.toPx() })
                val left = bubbleX.value - bubbleW.value / 2f + with(den) { 4.dp.toPx() }
                drawRoundRect(
                    Brush.horizontalGradient(listOf(Color(0xFFC9A480), Color(0xFFBF9366))),
                    topLeft = androidx.compose.ui.geometry.Offset(left, (size.height - h) / 2f),
                    size = androidx.compose.ui.geometry.Size(w, h),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(h / 2f, h / 2f)
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)) {
        tabs.forEach { t ->
            val sel = t == current
            val icon = when (t) { Tab.Home -> "home"; Tab.Live -> "live"; Tab.Movies -> "movies"; Tab.Series -> "series"; Tab.Radio -> "radio"; Tab.Search -> "search"; Tab.Settings -> "settings" }
            Column(
                Modifier.weight(1f).padding(horizontal = 2.dp)
                    .onGloballyPositioned { c -> slots[t] = (c.positionInRoot().x + c.size.width / 2f) to c.size.width.toFloat() }
                    .tvClick("tabs", t.name, autoFocus = t == Tab.Home, shape = RoundedCornerShape(14.dp)) { onTab(t) }
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Glyph(icon, if (sel) Color.White else Color(0xFF9AA0B4), 18.dp)
                Spacer(Modifier.height(2.dp))
                Text(tr(t.ar, t.en), color = if (sel) Color.White else Color(0xFF9AA0B4), fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
        }
    }
}
