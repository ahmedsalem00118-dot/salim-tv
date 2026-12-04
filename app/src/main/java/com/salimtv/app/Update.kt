package com.salimtv.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/** Manual update check + download + install hand-off. Runs only when the user
 * presses the "تحديث" tile (plus one silent check per app start so the NEW badge
 * can appear). Test app reads the "test" pre-release; the published app reads
 * "latest". No key or secret is used: the repo's release info is public. */
object UpdateMgr {
    enum class Phase { IDLE, CHECKING, NONE, AVAILABLE, NEED_PERM, DOWNLOADING, READY, ERROR }
    data class Info(val version: String, val url: String, val sizeBytes: Long)

    var phase by mutableStateOf(Phase.IDLE)
    var info by mutableStateOf<Info?>(null)
    var progress by mutableStateOf(0f)
    var message by mutableStateOf("")
    private var job: Job? = null
    private var autoDone = false

    private val http = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()

    private fun channelUrl(): String {
        if (BuildConfig.UPDATE_URL.isNotEmpty()) return BuildConfig.UPDATE_URL
        val tag = if (BuildConfig.APPLICATION_ID.endsWith(".test")) "test" else "latest"
        return "https://api.github.com/repos/ahmedsalem00118-dot/salim-tv/releases/tags/$tag"
    }

    /** Plain version number such as 2.33 (no " test" suffix); sent to the licence server. */
    fun versionNumber(): String = installed().joinToString(".")

    private fun installed(): List<Int> =
        Regex("(\\d+(?:\\.\\d+)+)").find(BuildConfig.VERSION_NAME)?.value?.split(".")?.map { it.toInt() } ?: listOf(0)

    private fun newer(remote: List<Int>, local: List<Int>): Boolean {
        for (i in 0 until maxOf(remote.size, local.size)) {
            val r = remote.getOrElse(i) { 0 }; val l = local.getOrElse(i) { 0 }
            if (r != l) return r > l
        }
        return false
    }

    private fun parse(body: String): Info {
        val o = JSONObject(body)
        val version = Regex("version:\\s*([\\d.]+)").find(o.optString("body"))?.groupValues?.get(1)
            ?: Regex("(\\d+(?:\\.\\d+)+)").find(o.optString("name"))?.value
            ?: Regex("(\\d+(?:\\.\\d+)+)").find(o.optString("tag_name"))?.value
            ?: throw java.io.IOException("no version in release")
        val assets = o.getJSONArray("assets")
        var url = ""; var size = 0L
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            if (a.optString("name").endsWith(".apk")) { url = a.getString("browser_download_url"); size = a.optLong("size"); break }
        }
        if (url.isEmpty()) throw java.io.IOException("no apk asset")
        return Info(version, url, size)
    }

    /** Silent once-per-start check so the tile badge can show a waiting update. */
    fun autoCheck(scope: CoroutineScope) {
        if (autoDone) return
        autoDone = true
        scope.launch(Dispatchers.IO) {
            runCatching { parse(get(channelUrl())) }.onSuccess {
                if (newer(it.version.split(".").map { p -> p.toInt() }, installed())) { info = it; phase = Phase.AVAILABLE }
            }
        }
    }

    /** 2.36: server asked for a forced update. Ask the release channel silently; call onNewer only when a really newer version exists.
     * No network or any error = do nothing (the app just opens). */
    fun silentForceCheck(onNewer: () -> Unit) {
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { parse(get(channelUrl())) }.onSuccess {
                if (newer(it.version.split(".").map { p -> p.toInt() }, installed())) {
                    withContext(Dispatchers.Main) { info = it; phase = Phase.AVAILABLE; onNewer() }
                }
            }
        }
    }

    /** Manual check from the tile. Always asks the channel live. */
    fun check(scope: CoroutineScope) {
        if (phase == Phase.CHECKING || phase == Phase.DOWNLOADING) return
        phase = Phase.CHECKING; message = ""
        job = scope.launch(Dispatchers.IO) {
            runCatching { parse(get(channelUrl())) }
                .onSuccess {
                    info = it
                    phase = if (newer(it.version.split(".").map { p -> p.toInt() }, installed())) Phase.AVAILABLE else Phase.NONE
                }
                .onFailure { phase = Phase.ERROR; message = it.message ?: "network" }
        }
    }

    private fun get(url: String): String {
        val req = Request.Builder().url(url).header("User-Agent", "salimtv-app").build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw java.io.IOException("http " + r.code)
            return r.body?.string() ?: throw java.io.IOException("empty")
        }
    }

    fun download(ctx: android.content.Context, scope: CoroutineScope) {
        val i = info ?: return
        if (phase == Phase.DOWNLOADING) return
        if (!ctx.packageManager.canRequestPackageInstalls()) { phase = Phase.NEED_PERM; return }
        phase = Phase.DOWNLOADING; progress = 0f
        job = scope.launch(Dispatchers.IO) {
            try {
                val out = File(ctx.cacheDir, "salimtv-update.apk")
                val req = Request.Builder().url(i.url).header("User-Agent", "salimtv-app").build()
                http.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) throw java.io.IOException("http " + r.code)
                    val total = r.body?.contentLength() ?: i.sizeBytes
                    r.body?.byteStream()?.use { inp ->
                        out.outputStream().use { os ->
                            val buf = ByteArray(64 * 1024); var got = 0L; var n: Int
                            while (inp.read(buf).also { n = it } != -1) {
                                os.write(buf, 0, n); got += n
                                if (total > 0) progress = (got.toFloat() / total).coerceIn(0f, 1f)
                            }
                        }
                    }
                }
                withContext(Dispatchers.Main) { phase = Phase.READY; openInstaller(ctx, out) }
            } catch (e: Exception) { phase = Phase.ERROR; message = e.message ?: "download" }
        }
    }

    fun openPermSettings(ctx: android.content.Context) {
        val it = android.content.Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            android.net.Uri.parse("package:" + ctx.packageName)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(it) }
    }

    private fun openInstaller(ctx: android.content.Context, f: File) {
        val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".updatefiles", f)
        val it = android.content.Intent(android.content.Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(it)
    }

    fun dismiss() { if (phase != Phase.DOWNLOADING && phase != Phase.CHECKING) { phase = Phase.IDLE; message = "" } }
}

@Composable
fun UpdateOverlay() {
    val ph = UpdateMgr.phase
    if (ph == UpdateMgr.Phase.IDLE) return
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    BackHandler { UpdateMgr.dismiss() }
    Box(Modifier.fillMaxSize().background(Color(0xB32B211C)), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 480.dp).padding(24.dp)
                .background(CardBg, RoundedCornerShape(22.dp)).border(1.dp, Outline, RoundedCornerShape(22.dp)).padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(Modifier.size(60.dp).background(Chip, RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) { Glyph("download", Gold, 30.dp) }
            when (ph) {
                UpdateMgr.Phase.CHECKING -> Text(tr("بيدور على تحديث…", "Checking for an update…"), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                UpdateMgr.Phase.NONE -> {
                    Text(tr("التطبيق محدث", "You're up to date"), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                    Text(tr("عندك آخر إصدار ", "You have the latest version ") + BuildConfig.VERSION_NAME, color = Color(0xFFB8B0A6), fontSize = 13.sp)
                    Btn(tr("تمام", "OK"), "update", "ok", autoFocus = true) { UpdateMgr.dismiss() }
                }
                UpdateMgr.Phase.AVAILABLE -> {
                    Text(tr("فيه تحديث جديد", "New update available"), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                    Text(tr("الإصدار ", "Version ") + (UpdateMgr.info?.version ?: "") + tr(" نزل. تحب تنزله دلوقتي؟", " is out. Download it now?"), color = Color(0xFFB8B0A6), fontSize = 14.sp)
                    Row(Modifier.fillMaxWidth().background(ChipBg, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 9.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(tr("المثبت دلوقتي: ", "Installed: ") + BuildConfig.VERSION_NAME, color = Color(0xFF8A8078), fontSize = 12.sp)
                        Text(tr("الجديد: ", "New: ") + (UpdateMgr.info?.version ?: ""), color = Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.tvClick("update", "dl", autoFocus = true, shape = RoundedCornerShape(16.dp)) { UpdateMgr.download(ctx, scope) }
                            .background(Gold, RoundedCornerShape(16.dp)).padding(horizontal = 34.dp, vertical = 12.dp)) {
                            Text(tr("تحميل", "Download"), color = Color(0xFF1A1200), fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Btn(tr("لأ", "No"), "update", "no") { UpdateMgr.dismiss() }
                    }
                }
                UpdateMgr.Phase.NEED_PERM -> {
                    Text(tr("محتاج إذن التثبيت", "Install permission needed"), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                    Text(tr("أول مرة بس: اسمح لـ Salim TV يثبت التحديث من إعدادات التلفزيون، وبعدين ارجع دوس تحميل.", "First time only: allow Salim TV to install updates in the TV settings, then come back and tap Download."), color = Color(0xFFB8B0A6), fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.tvClick("update", "perm", autoFocus = true, shape = RoundedCornerShape(16.dp)) { UpdateMgr.openPermSettings(ctx) }
                            .background(Gold, RoundedCornerShape(16.dp)).padding(horizontal = 26.dp, vertical = 12.dp)) {
                            Text(tr("فتح الإعدادات", "Open settings"), color = Color(0xFF1A1200), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Btn(tr("إلغاء", "Cancel"), "update", "cancel") { UpdateMgr.dismiss() }
                    }
                }
                UpdateMgr.Phase.DOWNLOADING -> {
                    Text(tr("بيحمّل التحديث…", "Downloading…"), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Box(Modifier.fillMaxWidth().height(8.dp).background(Chip, RoundedCornerShape(50))) {
                        Box(Modifier.fillMaxWidth(UpdateMgr.progress).fillMaxHeight().background(Gold, RoundedCornerShape(50)))
                    }
                    Text((UpdateMgr.progress * 100).toInt().toString() + "%", color = Gold, fontSize = 13.sp, fontFamily = Mono, fontWeight = FontWeight.Bold)
                }
                UpdateMgr.Phase.READY -> Text(tr("اكتمل التحميل، أكّد التثبيت من شاشة النظام.", "Download complete, confirm the install in the system screen."), color = Color.White, fontSize = 15.sp)
                UpdateMgr.Phase.ERROR -> {
                    Text(tr("مش قادر يوصل للتحديث", "Couldn't reach the update"), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(tr("اتأكد من النت وجرب تاني.", "Check the connection and try again."), color = Color(0xFFB8B0A6), fontSize = 13.sp)
                    Btn(tr("تمام", "OK"), "update", "err-ok", autoFocus = true) { UpdateMgr.dismiss() }
                }
                else -> {}
            }
        }
    }
}

/** Blocking "must update" screen, shown instead of the app when the licence server flags this device.
 * Only the update button works: no back, no skip. If the update channel says we are already on the newest
 * version, the screen lifts (nothing newer to install). Uses the same download/install path as the update tile. */
@Composable
fun ForceUpdateScreen() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    BackHandler(true) { }
    LaunchedEffect(Unit) { if (UpdateMgr.info == null) UpdateMgr.check(scope) }  // 2.36: the silent check already found the newer version
    val ph = UpdateMgr.phase
    LaunchedEffect(ph) { if (ph == UpdateMgr.Phase.NONE) { LicenseMgr.forceUpdate = false; UpdateMgr.phase = UpdateMgr.Phase.IDLE } }  // 2.34: nothing newer, lift silently, no up-to-date popup
    Column(
        Modifier.fillMaxSize().background(glassBackdrop()).padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        NeonLogo(40.sp)
        Spacer(Modifier.height(18.dp))
        Column(
            Modifier.widthIn(max = 520.dp).clip(RoundedCornerShape(22.dp)).background(glassFill()).border(1.dp, GlassStroke, RoundedCornerShape(22.dp)).padding(26.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(tr("لازم تحدّث التطبيق عشان تكمل", "You must update to continue"), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(tr("في إصدار جديد جاهز", "A new version is ready"), color = Color.Gray, fontSize = 15.sp)
            Spacer(Modifier.height(18.dp))
            when (ph) {
                UpdateMgr.Phase.DOWNLOADING -> Text(tr("بينزل التحديث… ", "Downloading… ") + (UpdateMgr.progress * 100).toInt() + "%", color = Color.White, fontSize = 17.sp)
                UpdateMgr.Phase.NEED_PERM -> {
                    Text(tr("اسمح بتثبيت التطبيقات من المصدر ده وارجع", "Allow installing from this source, then come back"), color = Color.Gray, fontSize = 14.sp)
                    Spacer(Modifier.height(12.dp))
                    GBtn(tr("فتح الإعدادات", "Open settings"), "force", "perm", true, autoFocus = true) { UpdateMgr.openPermSettings(ctx) }
                    Spacer(Modifier.height(8.dp))
                    GBtn(tr("تحديث", "Update"), "force", "go2", false) { UpdateMgr.download(ctx, scope) }
                }
                UpdateMgr.Phase.AVAILABLE, UpdateMgr.Phase.READY -> {
                    GBtn(tr("تحديث", "Update"), "force", "go", true, autoFocus = true) { UpdateMgr.download(ctx, scope) }
                    Spacer(Modifier.height(14.dp))
                    Text(tr("الإصدار الحالي ", "Current ") + UpdateMgr.versionNumber() + tr(" ← المطلوب ", " → required ") + (UpdateMgr.info?.version ?: ""), color = Color.Gray, fontSize = 13.sp)
                }
                UpdateMgr.Phase.ERROR -> {
                    Text(tr("تأكد من الإنترنت وحاول تاني", "Check your internet and try again"), color = Color(0xFFDF9A94), fontSize = 14.sp)
                    Spacer(Modifier.height(12.dp))
                    GBtn(tr("إعادة المحاولة", "Retry"), "force", "retry", true, autoFocus = true) { UpdateMgr.check(scope) }
                }
                else -> Text(tr("جاري التحقق...", "Checking..."), color = Color.Gray, fontSize = 16.sp)
            }
        }
    }
}
