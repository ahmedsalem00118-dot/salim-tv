package com.salimtv.app

import android.content.Context
import android.provider.Settings
import android.util.Base64
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

/** Checks only at app start (and when the cached answer expires while nothing is playing). Playback code is not touched. */
object LicenseVerify {
    /** RSA PKCS#1 v1.5 + SHA-256, same as the Worker signs with. */
    fun verify(payload: ByteArray, sig: ByteArray, pubX509: ByteArray): Boolean = try {
        val pk = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(pubX509))
        Signature.getInstance("SHA256withRSA").run { initVerify(pk); update(payload); verify(sig) }
    } catch (e: Exception) { false }
}

object LicenseMgr {
    enum class S { Checking, Trial, Active, Locked, NeedsInternet }

    var status by mutableStateOf(S.Checking)
    var expiresAt by mutableStateOf(0L)
    var showEntry by mutableStateOf(false)
    /** Server asked this device to update (signed flag). Decided once per app start. */
    var forceUpdate by mutableStateOf(false)
    private var forceDone = false
    var busy by mutableStateOf(false)
    var error by mutableStateOf("")

    private lateinit var ctx: Context
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private const val DAY = 86400000L
    private val pub: ByteArray by lazy { Base64.decode(BuildConfig.LICENSE_PUB, Base64.NO_WRAP) }
    private val prefs get() = ctx.getSharedPreferences("license", Context.MODE_PRIVATE)

    val deviceId: String by lazy {
        val saved = prefs.getString("did", null)
        if (saved != null) saved else {
            val aid = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ANDROID_ID)
            val id = if (aid.isNullOrBlank() || aid == "9774d56d682e549c") java.util.UUID.randomUUID().toString().replace("-", "")
            else MessageDigest.getInstance("SHA-256").digest(("salimtv:$aid").toByteArray()).joinToString("") { "%02x".format(it) }.take(32)
            prefs.edit().putString("did", id).apply(); id
        }
    }
    /** Short code shown on the lock screen, e.g. A7F3-92BD. */
    val shortId: String get() = deviceId.take(8).uppercase().let { it.take(4) + "-" + it.drop(4) }

    val daysLeft: Int get() = ((expiresAt - System.currentTimeMillis() + DAY - 1) / DAY).toInt().coerceAtLeast(0)
    private const val LIFETIME = 4102444800000L
    fun isLifetime() = status == S.Active && expiresAt >= LIFETIME
    /** One line for Settings, e.g. "تجربة مجانية: باقي 15 يوم (حتى 2026-12-15)". */
    fun statusLine(): String {
        val d = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(expiresAt))
        val n = daysLeft
        val ar = when { n == 1 -> "يوم واحد"; n == 2 -> "يومين"; n in 3..10 -> "$n أيام"; else -> "$n يوم" }
        return when {
            isLifetime() -> tr("مفعّل مدى الحياة", "Active for life")
            status == S.Active -> tr("مفعّل حتى $d", "Active until $d")
            status == S.Trial -> tr("تجربة مجانية: باقي $ar (حتى $d)", "Free trial: $n days left (until $d)")
            else -> tr("غير مفعّل", "Not active")
        }
    }
    fun blocking() = forceUpdate || status == S.Checking || status == S.NeedsInternet || status == S.Locked || showEntry
    fun bannerVisible() = status == S.Trial && daysLeft <= 7 && !App.playerActive && !showEntry

    fun start(c: Context) {
        ctx = c.applicationContext
        scope.launch { refresh() }
        scope.launch {
            while (true) {
                delay(60_000)
                if (!App.playerActive && !(status == S.Locked || status == S.Checking)) {
                    val p = prefs.getString("payload", null)
                    val due = status == S.NeedsInternet || (expiresAt in 1 until System.currentTimeMillis()) ||
                        (p != null && runCatching { JSONObject(p).getLong("valid_until") }.getOrDefault(0L) < System.currentTimeMillis())
                    if (due) refresh()
                }
            }
        }
    }

    fun retry() { status = S.Checking; scope.launch { refresh() } }

    private suspend fun call(path: String, body: JSONObject): Pair<Int, String> = withContext(Dispatchers.IO) {
        val con = URL(BuildConfig.LICENSE_URL + path).openConnection() as HttpURLConnection
        try {
            con.requestMethod = "POST"; con.connectTimeout = 10000; con.readTimeout = 10000; con.doOutput = true
            con.setRequestProperty("content-type", "application/json")
            con.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = con.responseCode
            val text = (if (code < 400) con.inputStream else con.errorStream)?.bufferedReader()?.readText() ?: ""
            code to text
        } finally { con.disconnect() }
    }

    private fun base(): JSONObject = JSONObject().put("device_id", deviceId).put("platform", "android").put("app_version", UpdateMgr.versionNumber())

    private suspend fun refresh() {
        val r = runCatching { call("/v1/status", base()) }.getOrNull()
        if (r != null && r.first == 200 && accept(r.second, true)) return
        // offline or server trouble: fall back to the last signed answer, if it is still inside its window
        val p = prefs.getString("payload", null); val s = prefs.getString("sig", null)
        if (p != null && s != null && accept(JSONObject().put("payload", p).put("sig", s).toString(), false)) return
        status = S.NeedsInternet
    }

    /** Verifies the signature and applies the answer. Returns false if it is not trustworthy. */
    private fun accept(raw: String, online: Boolean): Boolean {
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return false
        val payload = o.optString("payload"); val sig = o.optString("sig")
        if (payload.isEmpty() || sig.isEmpty()) return false
        val ok = runCatching { LicenseVerify.verify(payload.toByteArray(), Base64.decode(sig, Base64.NO_WRAP), pub) }.getOrDefault(false)
        if (!ok) return false
        val p = JSONObject(payload)
        if (p.optString("device_id") != deviceId) return false
        val now = System.currentTimeMillis()
        val serverTime = p.getLong("server_time"); val validUntil = p.getLong("valid_until"); val exp = p.getLong("expires_at")
        if (!online && (now > validUntil || now < serverTime - DAY)) return false // stale cache or clock turned back
        if (online) prefs.edit().putString("payload", payload).putString("sig", sig).apply()
        expiresAt = exp
        if (!forceDone) { if (p.optBoolean("force_update", false)) UpdateMgr.silentForceCheck { forceUpdate = true }; if (online) forceDone = true }  // 2.36: check silently, block only when a newer version really exists
        val state = p.getString("state")
        status = when {
            state == "active" && exp > now -> S.Active
            state == "trial" && exp > now -> S.Trial
            else -> S.Locked
        }
        if (status != S.Locked) showEntry = false
        return true
    }

    fun redeem(code: String) {
        if (busy) return
        busy = true; error = ""
        scope.launch {
            val r = runCatching { call("/v1/redeem", base().put("code", code)) }.getOrNull()
            busy = false
            if (r == null) { error = tr("تأكد من الإنترنت وحاول تاني", "Check your internet and try again"); return@launch }
            if (r.first == 200 && accept(r.second, true)) return@launch
            val e = runCatching { JSONObject(r.second).optString("error") }.getOrDefault("")
            error = when (e) {
                "used_code" -> tr("الكود مستخدم على جهاز آخر", "This code is used on another device")
                "revoked_code" -> tr("الكود منتهي", "This code is no longer valid")
                "rate_limited" -> tr("محاولات كتير، حاول بعد ساعة", "Too many attempts, try again in an hour")
                else -> tr("كود غير صحيح", "Invalid code")
            }
        }
    }
}

@Composable
fun TrialBanner() {
    val d = LicenseMgr.daysLeft
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clip(RoundedCornerShape(14.dp))
            .background(if (d <= 3) Color(0xFFB03A2E) else Color(0xFF1E5FA8)).padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(tr("تجربتك المجانية: باقي " + when { d == 1 -> "يوم واحد"; d == 2 -> "يومين"; d in 3..10 -> "$d أيام"; else -> "$d يوم" }, "Free trial: $d days left"), color = Color.White, fontSize = 14.sp)
        Btn(tr("تفعيل", "Activate"), "trial", "activate") { LicenseMgr.showEntry = true; LicenseMgr.error = "" }
    }
}

@Composable
fun LicenseGate() {
    if (LicenseMgr.forceUpdate) { ForceUpdateScreen(); return }
    val st = LicenseMgr.status
    androidx.activity.compose.BackHandler(enabled = LicenseMgr.showEntry && st != LicenseMgr.S.Locked) { LicenseMgr.showEntry = false }
    Column(
        Modifier.fillMaxSize().background(glassBackdrop()).verticalScroll(rememberScrollState()).padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        NeonLogo(40.sp)
        Spacer(Modifier.height(18.dp))
        Column(
            Modifier.widthIn(max = 520.dp).clip(RoundedCornerShape(22.dp)).background(glassFill()).border(1.dp, GlassStroke, RoundedCornerShape(22.dp)).padding(26.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
        when {
            st == LicenseMgr.S.Checking && !LicenseMgr.showEntry -> Text(tr("جاري التحقق...", "Checking..."), color = Color.Gray, fontSize = 16.sp)
            st == LicenseMgr.S.NeedsInternet && !LicenseMgr.showEntry -> {
                Text(tr("محتاج اتصال بالإنترنت للتحقق", "An internet connection is needed to verify"), color = Color.White, fontSize = 18.sp)
                Spacer(Modifier.height(14.dp))
                GBtn(tr("إعادة المحاولة", "Retry"), "license", "retry", true, autoFocus = true) { LicenseMgr.retry() }
            }
            else -> {
                var code by remember { mutableStateOf("") }
                if (st == LicenseMgr.S.Locked) Text(tr("انتهت الفترة التجريبية", "Your trial has ended"), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                else Text(tr("تفعيل الاشتراك", "Activate"), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(tr("أدخل كود التفعيل للمتابعة", "Enter your activation code to continue"), color = Color.Gray, fontSize = 14.sp)
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(code, { v -> code = v.uppercase().filter { it.isLetterOrDigit() || it == '-' }.take(14) },
                    Modifier.widthIn(max = 360.dp).fillMaxWidth(), singleLine = true,
                    placeholder = { Text("XXXX-XXXX-XXXX") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, keyboardType = KeyboardType.Ascii))
                if (LicenseMgr.error.isNotEmpty()) { Spacer(Modifier.height(8.dp)); Text(LicenseMgr.error, color = Color(0xFFDF9A94)) }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GBtn(if (LicenseMgr.busy) tr("جاري...", "Working...") else tr("تفعيل", "Activate"), "license", "go", true) { LicenseMgr.redeem(code) }
                    if (st != LicenseMgr.S.Locked) GBtn(tr("رجوع", "Back"), "license", "back", false) { LicenseMgr.showEntry = false }
                }
                Spacer(Modifier.height(20.dp))
                Text(tr("كود الجهاز: ", "Device code: ") + LicenseMgr.shortId, color = Color.Gray, fontSize = 13.sp)
            }
        }
        }
    }
}

/** Always-visible Salim TV subscription line on Home, labelled so it is not confused with the IPTV provider line. */
@Composable
fun SalimSubCard() {
    val st = LicenseMgr.status
    if (st != LicenseMgr.S.Trial && st != LicenseMgr.S.Active) return
    val d = LicenseMgr.daysLeft
    val col = when { st == LicenseMgr.S.Trial && d <= 3 -> Color(0xFFC4695D); st == LicenseMgr.S.Trial && d <= 7 -> Color(0xFFCCAA87); else -> Color(0xFF2ECC71) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).background(Chip, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("●", color = col, fontSize = 14.sp)
        Text(tr("اشتراك Salim TV", "Salim TV subscription"), color = Color.Gray, fontSize = 13.sp)
        Text(LicenseMgr.statusLine(), color = Color.White, fontSize = 15.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
    }
}

/** Glass-style button for the activation screen: orange pill when primary, smoked glass otherwise. */
@Composable
fun GBtn(text: String, screen: String, key: String, primary: Boolean, autoFocus: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier.tvClick(screen, key, autoFocus, shape, onClick = onClick)
            .background(if (primary) Brush.verticalGradient(listOf(Color(0xFFFFC27A), Color(0xFFFF9D1C))) else glassFill())
            .padding(horizontal = 30.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) { Text(text, color = if (primary) Color(0xFF2A1700) else Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
}
