package com.salimtv.app

import androidx.compose.ui.draw.alpha
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date

@Composable
fun LoginScreen() {
    var server by remember { mutableStateOf(App.store.server) }
    var user by remember { mutableStateOf(App.store.user) }
    var pass by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    Column(
        Modifier.fillMaxSize().background(Bg).verticalScroll(rememberScrollState()).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        NeonLogo(44.sp)
        Spacer(Modifier.height(20.dp))
        val w = Modifier.widthIn(max = 460.dp).fillMaxWidth()
        OutlinedTextField(server, { server = it }, w, singleLine = true,
            label = { Text(tr("رابط السيرفر", "Server URL")) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(user, { user = it }, w, singleLine = true, label = { Text(tr("اسم المستخدم", "Username")) })
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(pass, { pass = it }, w, singleLine = true, label = { Text(tr("كلمة المرور", "Password")) },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        Spacer(Modifier.height(16.dp))
        if (error.isNotEmpty()) {
            Text(error, color = Color(0xFFDF9A94)); Spacer(Modifier.height(10.dp))
        }
        Btn(if (busy) tr("جاري الدخول...", "Signing in...") else tr("دخول", "Sign in"), "login", "go") {
            if (busy) return@Btn
            val s = normalizeServer(server)
            if (s.isEmpty() || user.isBlank() || pass.isEmpty()) {
                error = tr("املأ كل الحقول", "Fill all fields"); return@Btn
            }
            busy = true; error = ""
            scope.launch {
                val api = Api(s, user.trim(), pass)
                val r = runCatching { withContext(Dispatchers.IO) { api.login() } }
                busy = false
                if (r.isSuccess) {
                    App.addAccount(s, user.trim(), pass)
                    App.accountInfo = r.getOrDefault("")
                } else error = tr("فشل الدخول: ", "Sign-in failed: ") + (r.exceptionOrNull()?.message ?: "")
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("العربية", App.lang.value == "ar", "login", "ar") { App.setLang("ar") }
            Chip("English", App.lang.value == "en", "login", "en") { App.setLang("en") }
        }
    }
}

@Composable
fun SectionTitle(t: String) {
    Text(t, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp))
}

@Composable
fun HomeTab(onOpen: (Item) -> Unit, onPlay: (List<PlayReq>, Int) -> Unit, onTab: (Tab) -> Unit) {
    val resume = App.resume.filter { !App.resumeHidden(it) }
    val favs = App.favs.filter { !App.itemHidden(it) }
    val homeApi = App.api
    LaunchedEffect(homeApi) {
        if (homeApi != null) runCatching { withContext(Dispatchers.IO) { homeApi.accountInfo() } }.onSuccess { App.acct = it }
    }
    val cLive by rememberCounts("live"); val cVod by rememberCounts("vod"); val cSer by rememberCounts("series")
    val radioCtx = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val nRadio = remember { loadStations(radioCtx).size }
    fun cnt(m: Map<String, Int>, w: String) = m.values.sum().let { if (it > 0) fmtNum(it) + " " + w else "" }
    LazyColumn(Modifier.fillMaxSize(), state = ScrollMem.list("home")) {
        item {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val wide = maxWidth >= 640.dp
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (wide) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            RadioMiniCard(onPlay = onOpen, onOpenRadio = { onTab(Tab.Radio) }, modifier = Modifier.weight(1f))
                            PrayerCard(Modifier.weight(1f))
                        }
                    } else {
                        RadioMiniCard(onPlay = onOpen, onOpenRadio = { onTab(Tab.Radio) }, modifier = Modifier.fillMaxWidth())
                        PrayerCard(Modifier.fillMaxWidth())
                    }
                    val sections = App.applyOrder("tabs", listOf(Tab.Live, Tab.Movies, Tab.Series, Tab.Radio)) { it.name }
                        .filter { !App.secHidden(when (it) { Tab.Live -> "live"; Tab.Movies -> "vod"; Tab.Series -> "series"; else -> "radio" }) }
                    @Composable fun tile(i: Int, t: Tab, m: Modifier) {
                        when (t) {
                                Tab.Live -> MenuTile("live", tr("مباشر", "Live TV"), tr("قنوات البث المباشر · Live Broadcasts", "Live Broadcasts · البث المباشر"),
                                    "home-tiles", "live", autoFocus = i == 0, modifier = m, count = cnt(cLive, tr("قناة", "ch"))) { onTab(Tab.Live) }
                                Tab.Movies -> MenuTile("movies", tr("أفلام", "Movies"), tr("مكتبة الأفلام والسينما · VOD Cinema", "VOD Cinema · الأفلام"),
                                    "home-tiles", "vod", autoFocus = i == 0, modifier = m, count = cnt(cVod, tr("فيلم", "movies"))) { onTab(Tab.Movies) }
                                Tab.Radio -> MenuTile("radio", tr("راديو", "Radio & Quran"), tr("إذاعات القرآن والراديو المباشر · Live Radio", "Live Radio · إذاعات القرآن والراديو"),
                                    "home-tiles", "radio", autoFocus = i == 0, modifier = m, count = "$nRadio Stations") { onTab(Tab.Radio) }
                                else -> MenuTile("series", tr("مسلسلات", "Series"), tr("المسلسلات والحلقات · TV Shows", "TV Shows · المسلسلات"),
                                    "home-tiles", "series", autoFocus = i == 0, modifier = m, count = cnt(cSer, tr("مسلسل", "series"))) { onTab(Tab.Series) }
                            }
                    }
                    val updScope = rememberCoroutineScope()
                    val updCtx = androidx.compose.ui.platform.LocalContext.current
                    LaunchedEffect(Unit) { UpdateMgr.autoCheck(updScope) }
                    @Composable fun updTile(m: Modifier) {
                        val waiting = UpdateMgr.phase == UpdateMgr.Phase.AVAILABLE && UpdateMgr.info != null
                        MenuTile("download", tr("تحديث", "Update"),
                            if (waiting) tr("فيه إصدار جديد جاهز", "A new version is ready") else tr("دور على آخر إصدار للتطبيق", "Check for the latest version"),
                            "home-tiles", "update", modifier = m, count = if (waiting) tr("جديد ", "NEW ") + UpdateMgr.info!!.version else "") { UpdateMgr.check(updScope) }
                    }
                    if (wide) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) { sections.forEachIndexed { i, t -> tile(i, t, Modifier.weight(1f)) } }
                    else { sections.forEachIndexed { i, t -> tile(i, t, Modifier.fillMaxWidth()) } }
                }
            }
        }
        item { SalimSubCard() }
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.weight(1f)) { SubscriptionCard() }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.tvClick("home-add", "add", shape = RoundedCornerShape(50)) { App.showAccounts = true }.padding(8.dp)) {
                    Box(Modifier.size(48.dp).background(Chip, RoundedCornerShape(50)).border(1.dp, GlassStroke, RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
                        Glyph("plus", Color.White, 22.dp)
                    }
                    Text(tr("حسابات", "ADD"), color = Color.Gray, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        if (favs.isNotEmpty()) {
            item {
                SectionTitle(tr("المفضلة", "Favorites"))
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(favs.toList(), key = { it.kind + it.id }) { f ->
                        PosterCard(f, "home-fav") { onOpen(f) }
                    }
                }
            }
        }
    }
}

/** Per-category item counts, built from the same section index the search uses (loaded once, cached for 24 h). */
@Composable
fun rememberCounts(kind: String): State<Map<String, Int>> {
    val api = App.api
    val ctx = androidx.compose.ui.platform.LocalContext.current.applicationContext
    return produceState<Map<String, Int>>(emptyMap(), api?.server, api?.user, kind) {
        val a = api ?: return@produceState
        val ck = a.server + a.user + kind
        var list = sectionCache[ck]
        if (list == null) {
            val disk = withContext(Dispatchers.IO) { readIndex(ctx, ck) }
            if (disk != null) { list = disk.second; sectionCache[ck] = list }
        }
        if (list == null) {
            val cats = withContext(Dispatchers.IO) { runCatching { a.categories(kind) } }.getOrNull().orEmpty()
            val acc = ArrayList<Item>()
            val sem = kotlinx.coroutines.sync.Semaphore(8)
            for (chunk in cats.chunked(8)) {
                val parts = withContext(Dispatchers.IO) {
                    coroutineScope { chunk.map { c -> async { sem.acquire(); try { runCatching { a.items(kind, c.id) } } finally { sem.release() } } }.map { it.await() } }
                }
                parts.forEach { pr -> pr.onSuccess { acc.addAll(it) } }
                val m = HashMap<String, Int>(); acc.forEach { m[it.cat] = (m[it.cat] ?: 0) + 1 }
                value = m
            }
            val res = acc.distinctBy { it.id }
            if (res.isNotEmpty()) { sectionCache[ck] = res; withContext(Dispatchers.IO) { writeIndex(ctx, ck, res) } }
            list = res
        }
        val m = HashMap<String, Int>(); list.forEach { m[it.cat] = (m[it.cat] ?: 0) + 1 }
        value = m
    }
}

fun fmtNum(n: Int) = java.text.NumberFormat.getIntegerInstance(java.util.Locale.US).format(n)

@Composable
fun CatalogTab(kind: String, catSel: MutableMap<String, String>, onOpen: (Item) -> Unit, onPlay: (List<PlayReq>, Int) -> Unit = { _, _ -> }) {
    val api = App.api ?: return
    val counts by rememberCounts(kind)
    var catQ by remember(kind) { mutableStateOf("") }
    Loaded(kind + api.user + api.server, { api.categories(kind) }) { cats ->
        if (cats.isEmpty()) {
            Center { Text(tr("لا توجد تصنيفات", "No categories"), color = Color.White) }
            return@Loaded
        }
        val defaultCats = arabicFirst(cats.filter { !App.catHidden(kind, it.id) }) { it.name }
        val visible = App.applyOrder("cats:$kind", defaultCats) { it.id }
        if (visible.isEmpty()) {
            Center { Text(tr("لا توجد تصنيفات", "No categories"), color = Color.White) }
            return@Loaded
        }
        val favList = App.favs.filter { it.kind == kind && !App.itemHidden(it) }
        val prefix = when (kind) { "vod" -> "vod:"; "series" -> "ep:"; else -> "live:" }
        val contList = if (kind == "live") emptyList() else App.resume.filter { it.req.key.startsWith(prefix) && !App.resumeHidden(it) }
        val special = catSel[kind]?.takeIf { it == "__fav" || it == "__cont" }
        val selected = special ?: catSel[kind]?.takeIf { s -> visible.any { it.id == s } }
            ?: (if (contList.isNotEmpty()) "__cont" else if (favList.isNotEmpty()) "__fav" else visible.first().id)
        val isSpecial = selected == "__fav" || selected == "__cont"
        var q by remember(kind) { mutableStateOf("") }
        var showSearch by remember(kind) { mutableStateOf(false) }
        var gridFocusReq by remember(kind) { mutableStateOf(0) }
        val selRowFr = remember { FocusRequester() }
        val escapeToSidebar: () -> Unit = { runCatching { selRowFr.requestFocus() } }
        val total = counts.values.sum()
        val selName = when (selected) { "__fav" -> tr("المفضلة", "Favorites"); "__cont" -> tr("متابعة المشاهدة", "Continue watching"); else -> visible.firstOrNull { it.id == selected }?.name ?: "" }
        val selCount = when (selected) { "__fav" -> favList.size; "__cont" -> contList.size; else -> counts[selected] }
        val kindLabel = when (kind) { "live" -> tr("قناة", "channels"); "vod" -> tr("فيلم", "movies"); else -> tr("مسلسل", "series") }
        val sideBg = CardBg
        val phoneUi = isPhone(androidx.compose.ui.platform.LocalContext.current)
        val portraitUi = androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT
        var showCats by remember(kind) { mutableStateOf(false) }
        LaunchedEffect(selected) { showCats = false }
        Column(Modifier.fillMaxSize().background(Bg)) {
            // top bar
            Row(Modifier.fillMaxWidth().height(56.dp).background(ChipBg).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                // 2.14: section-category search + reorder live here, opposite the lens
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (phoneUi && portraitUi) Glyph("menu", Color.White, 18.dp,
                        modifier = Modifier.tvClick("cat-top-$kind", "cats", shape = RoundedCornerShape(10.dp)) { showCats = !showCats }
                            .background(Brush.verticalGradient(listOf(Color(0xFFC9A480), Color(0xFFBF9366))), RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 6.dp))
                }
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    Text(selName, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (selCount != null) Text(" ($selCount)", color = Gold, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
                Glyph("search", Color.White, 17.dp,
                    modifier = Modifier.tvClick("cat-top-$kind", "search", shape = RoundedCornerShape(50)) { showSearch = !showSearch; if (!showSearch) q = "" }.padding(10.dp))
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x22FFFFFF)))
            if (showSearch) {
                BackHandler { showSearch = false; q = "" }
                Column(Modifier.fillMaxSize()) {
                    SearchBox(q, { q = it }, tr("ابحث في هذا القسم", "Search this section"))
                    Box(Modifier.weight(1f)) { if (q.isNotBlank()) SectionResults(kind, q, selected, onOpen) }
                }
            } else Row(Modifier.fillMaxSize()) {
                // sidebar
                Column((if (phoneUi && portraitUi) (if (showCats) Modifier.fillMaxHeight().fillMaxWidth(0.55f) else Modifier.fillMaxHeight().width(0.dp))
                       else if (phoneUi) Modifier.fillMaxHeight().fillMaxWidth(0.23f).widthIn(min = 130.dp)
                       else Modifier.fillMaxHeight().fillMaxWidth(0.19f).widthIn(min = 130.dp, max = 280.dp)).clipToBounds().background(if (phoneUi) sideBg else Color(0xE61A1411))) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).background(ChipBg, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(kindLabel, color = Color.Gray, fontSize = 11.sp)
                        Text(if (total > 0) fmtNum(total) else "…", color = Gold, fontSize = 12.sp, fontFamily = Mono, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(6.dp))
                    val shownCats = visible.filter { catQ.isBlank() || it.name.contains(catQ, true) }
                    val sideState = ScrollMem.list("side-$kind")
                    LaunchedEffect(MoveMode.tick) {
                        if (MoveMode.active && MoveMode.key == "cats:$kind") {
                            val idx = shownCats.indexOfFirst { it.id == MoveMode.itemId } + (if (kind != "live") 2 else 1)
                            val vis = sideState.layoutInfo.visibleItemsInfo
                            if (idx >= 1 && (vis.isEmpty() || idx < vis.first().index || idx > vis.last().index)) sideState.animateScrollToItem(idx)
                        }
                    }
                    LazyColumn(Modifier.weight(1f), state = sideState) {
                        item { SideRow("☆ " + tr("المفضلة", "Favorites"), favList.size.toString(), selected == "__fav", "cat-$kind", "__fav", extFr = if (selected == "__fav") selRowFr else null) { catSel[kind] = "__fav"; gridFocusReq++ } }
                        if (kind != "live") item { SideRow("▶ " + tr("متابعة المشاهدة", "Continue watching"), contList.size.toString(), selected == "__cont", "cat-$kind", "__cont", extFr = if (selected == "__cont") selRowFr else null) { catSel[kind] = "__cont"; gridFocusReq++ } }
                        items(shownCats, key = { it.id }) { c ->
                            val lk = App.isLocked("cat:$kind:${c.id}")
                            SideRow((if (lk) "🔒 " else "") + c.name, counts[c.id]?.toString() ?: "", c.id == selected, "cat-$kind", c.id, extFr = if (c.id == selected) selRowFr else null,
                                onLong = { MoveMode.start("cats:$kind", visible.map { it.id }, c.id, defaultCats.map { it.id }) },
                                moving = MoveMode.isMoving("cats:$kind", c.id)) { catSel[kind] = c.id; gridFocusReq++ }
                        }
                    }
                }
                Box(Modifier.fillMaxHeight().width(1.dp).background(Color(0x22FFFFFF)))
                // content
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    if (selected == "__fav") {
                        if (favList.isEmpty()) Center { Text(tr("لا توجد مفضلة بعد. اضغط ☆ في صفحة العنصر", "No favorites yet. Tap ☆ on an item's page"), color = Color.White) }
                        else PosterGrid(favList, kind, kind + "-__fav", focusFirstSignal = gridFocusReq, onEdgeEscape = escapeToSidebar, onOpen = onOpen)
                        return@Box
                    }
                    if (selected == "__cont") {
                        if (contList.isEmpty()) Center { Text(tr("لا شيء للمتابعة", "Nothing to continue"), color = Color.White) }
                        else { val contScope = rememberCoroutineScope(); PosterGrid(contList.map { Item("resume", it.req.key, it.req.title, it.req.icon) }, "cont-$kind", kind + "-__cont", focusFirstSignal = gridFocusReq, onEdgeEscape = escapeToSidebar) { it ->
                            contList.firstOrNull { r -> r.req.key == it.id }?.let { r ->
                                val one = listOf(r.req.copy(startMs = r.pos))
                                if (!r.req.key.startsWith("ep:")) onPlay(one, 0)
                                else contScope.launch {
                                    // 2.30: find the whole series so previous/next episode buttons work from Continue watching
                                    val q = withContext(Dispatchers.IO) { runCatching {
                                        val nm = r.req.title.replace(Regex(" S\\d+E\\d+$"), "")
                                        val ser = api.items("series", null).firstOrNull { x -> x.name == nm } ?: return@runCatching null
                                        val flat = api.seriesInfo(ser.id).seasons.toSortedMap().flatMap { e -> e.value }
                                        val at = flat.indexOfFirst { e -> "ep:${e.id}" == r.req.key }
                                        if (at < 0 || flat.size < 2) null
                                        else Pair(flat.mapIndexed { i, x -> if (i == at) r.req.copy(startMs = r.pos) else PlayReq(api.episodeUrl(x.id, x.ext), "$nm S${x.season}E${x.num}", "ep:${x.id}", false, ser.icon, startMs = App.resumePos("ep:${x.id}")) }, at)
                                    }.getOrNull() }
                                    if (q != null) onPlay(q.first, q.second) else onPlay(one, 0)
                                }
                            }
                        } }
                        return@Box
                    }
                    Loaded(kind + selected + api.user, { api.items(kind, selected) }) { list ->
                        val sorted = remember(list) { arabicFirst(list) { it.name } }
                        val itemKey = "ord:${api.user}@${api.server}:$kind:$selected"
                        val ordered = App.applyOrder(itemKey, sorted) { it.id }
                        if (sorted.isEmpty()) Center { Text(tr("فارغ", "Empty"), color = Color.White) }
                        else PosterGrid(ordered, kind, kind + "-" + selected, focusFirstSignal = gridFocusReq, onEdgeEscape = escapeToSidebar, orderKey = itemKey, defaultIds = sorted.map { it.id }, onOpen = onOpen)
                    }
                }
            }
        }
    }
}

@Composable
fun SideRow(label: String, count: String, selected: Boolean, screen: String, key: String, extFr: androidx.compose.ui.focus.FocusRequester? = null, onLong: (() -> Unit)? = null, moving: Boolean = false, onClick: () -> Unit) {
    var foc by remember { mutableStateOf(false) }
    val ph = isPhone(androidx.compose.ui.platform.LocalContext.current)
    val sc = uiScale(androidx.compose.ui.platform.LocalContext.current)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = if (ph) 2.dp else 1.dp).clip(RoundedCornerShape(10.dp))
            .longPressOk(onLong)
            .tvClick(screen, key, shape = RoundedCornerShape(10.dp), onFocusChange = { foc = it }, extFr = extFr, onClick = onClick)
            .then(if (moving) Modifier.background(Color(0xFFBF9366), RoundedCornerShape(10.dp)) else Modifier)
            .background(if (ph) Brush.verticalGradient(if (selected) listOf(Color(0xFFC9A480), Color(0xFFBF9366)) else listOf(Color(0xFF3E3029), Color(0xFF312620))) else (if (selected) Brush.verticalGradient(listOf(Color(0x66C1976D), Color(0x33C1976D))) else glassFill()))
            .padding(horizontal = if (ph) 8.dp else 12.dp, vertical = if (ph) 7.dp else 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (moving) Text("▲▼", color = Color(0xFF1A1200), fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
        MarqueeText(label, foc || ph, color = Color.White, fontSize = if (ph) (11 * sc).sp else 15.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f))
        if (count.isNotEmpty()) Text(count, color = Color(0xFFD8CFC6), fontSize = if (ph) (8.5f * sc).sp else 11.sp, fontFamily = Mono, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
    }
}

@Composable
fun PosterGrid(list: List<Item>, kind: String, stateKey: String = kind, focusFirstSignal: Int = 0, onEdgeEscape: (() -> Unit)? = null, onNearEnd: (() -> Unit)? = null, orderKey: String? = null, defaultIds: List<String> = emptyList(), onOpen: (Item) -> Unit) {
    val firstFr = remember { FocusRequester() }
    var handledSignal by remember(stateKey) { mutableStateOf(0) }
    LaunchedEffect(focusFirstSignal, list) {
        if (focusFirstSignal > handledSignal && list.isNotEmpty()) {
            handledSignal = focusFirstSignal
            delay(180)
            runCatching { firstFr.requestFocus() }
        }
    }
    val gridScope = rememberCoroutineScope()
    val edgeKey = if (LocalLayoutDirection.current == LayoutDirection.Rtl) Key.DirectionRight else Key.DirectionLeft
    // some servers list the same item twice; duplicate keys would crash the grid
    val uniq = remember(list) { if (list.size < 2) list else list.distinctBy { it.id } }
    val gctx = androidx.compose.ui.platform.LocalContext.current
    val gph = isPhone(gctx)
    val gland = androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val pgState = ScrollMem.grid("grid-$stateKey")
    if (onNearEnd != null) {
        LaunchedEffect(pgState, uniq.size) {
            androidx.compose.runtime.snapshotFlow { pgState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
                .collect { last -> if (last >= uniq.size - 15) onNearEnd() }
        }
    }
    if (orderKey != null) {
        LaunchedEffect(MoveMode.tick) {
            if (MoveMode.active && MoveMode.key == orderKey) {
                val idx = uniq.indexOfFirst { it.id == MoveMode.itemId }
                val vis = pgState.layoutInfo.visibleItemsInfo
                if (idx >= 0 && (vis.isEmpty() || idx < vis.first().index || idx > vis.last().index)) pgState.animateScrollToItem(idx)
            }
        }
    }
    LazyVerticalGrid(
        state = pgState,
        columns = if (gph) GridCells.Fixed(if (gland) 5 else 3) else GridCells.Adaptive(if (kind == "live") 110.dp else 120.dp),
        contentPadding = PaddingValues(if (gph) 8.dp else 12.dp),
        horizontalArrangement = Arrangement.spacedBy(if (gph) 7.dp else 10.dp),
        verticalArrangement = Arrangement.spacedBy(if (gph) 8.dp else 10.dp),
        modifier = Modifier.fillMaxSize().then(
            if (onEdgeEscape == null) Modifier
            else Modifier.onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.key == edgeKey) {
                    val before = FocusMem.get("grid-$kind")
                    gridScope.launch {
                        delay(150)
                        if (FocusMem.get("grid-$kind") == before) onEdgeEscape.invoke()
                    }
                }
                false
            }
        )
    ) {
        gridItems(uniq, key = { it.id }) { it ->
            val lng: (() -> Unit)? = if (orderKey == null) null else ({
                val vis = pgState.layoutInfo.visibleItemsInfo
                val c = if (vis.isEmpty()) 1 else vis.count { v -> v.offset.y == vis.first().offset.y }
                MoveMode.start(orderKey, uniq.map { x -> x.id }, it.id, defaultIds, c)
            })
            PosterCard(it, "grid-$kind", width = 400, extFr = if (uniq.firstOrNull()?.id == it.id) firstFr else null, onLong = lng, moving = orderKey != null && MoveMode.isMoving(orderKey, it.id)) { if (kind == "vod") App.navList = uniq; onOpen(it) }
        }
    }
}

@Composable
fun LiveList(list: List<Item>, onOpen: (Item) -> Unit) {
    val api = App.api ?: return
    var shown by remember { mutableStateOf<Item?>(null) }
    val epg by produceState<List<EpgItem>>(emptyList(), shown) {
        val s = shown
        value = emptyList()
        if (s != null) {
            delay(350)
            value = withContext(Dispatchers.IO) { runCatching { api.epg(s.id) }.getOrDefault(emptyList()) }
        }
    }
    val fmt = remember { SimpleDateFormat("HH:mm") }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(20.dp)).background(CardBg).padding(horizontal = 16.dp, vertical = 10.dp).heightIn(min = 64.dp)) {
            Text(shown?.name ?: tr("اختر قناة", "Pick a channel"), color = Gold, fontSize = 16.sp, maxLines = 1)
            if (epg.isEmpty()) {
                Text(tr("لا يوجد دليل برامج", "No program guide"), color = Color.Gray, fontSize = 13.sp)
            } else {
                epg.take(2).forEachIndexed { i, e ->
                    val label = if (i == 0) tr("الآن", "Now") else tr("التالي", "Next")
                    Text("$label  ${fmt.format(Date(e.start * 1000))}-${fmt.format(Date(e.end * 1000))}  ${e.title}",
                        color = Color.White, fontSize = 13.sp, fontFamily = Mono, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        LazyColumn(Modifier.fillMaxSize(), state = ScrollMem.list("live-list"), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list, key = { it.id }) { ch ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.weight(1f)
                            .tvClick("live-list", ch.id, onHighlight = { shown = ch }) { onOpen(ch) }
                            .background(CardBg).padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Poster(ch.icon, Modifier.size(width = 64.dp, height = 40.dp))
                        MarqueeText(ch.name, isPhone(androidx.compose.ui.platform.LocalContext.current), Color.White, 16.sp, FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    }
                    val fav = App.isFav(ch)
                    Box(
                        Modifier.tvClick("live-list", "fav" + ch.id, shape = RoundedCornerShape(16.dp)) { App.toggleFav(ch) }
                            .background(CardBg).padding(horizontal = 14.dp, vertical = 10.dp)
                    ) { Text(if (fav) "★" else "☆", color = Gold, fontSize = 22.sp) }
                }
            }
        }
    }
}

@Composable
fun SearchTab(onOpen: (Item) -> Unit) {
    val api = App.api ?: return
    val appCtx = androidx.compose.ui.platform.LocalContext.current.applicationContext
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Item>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    val cache = remember { HashMap<String, List<Item>>() }
    LaunchedEffect(q) {
        if (q.trim().length < 2) { results = emptyList(); return@LaunchedEffect }
        delay(450)
        busy = true
        val found = withContext(Dispatchers.IO) {
            runCatching {
                val out = ArrayList<Item>()
                for (k in listOf("live", "vod", "series")) {
                    val all = cache.getOrPut(k) { api.items(k, null) }
                    out.addAll(arabicFirst(all.filter { it.name.contains(q.trim(), ignoreCase = true) }) { it.name }.take(40))
                }
                val q2 = q.trim()
                out.addAll(loadStations(appCtx).filter { it.ar.contains(q2, true) || it.en.contains(q2, true) }.map { it.toItem() })
                out as List<Item>
            }.getOrDefault(emptyList())
        }
        results = found
        busy = false
    }
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(16.dp), singleLine = true,
            label = { Text(tr("ابحث في القنوات والأفلام والمسلسلات", "Search channels, movies and series")) })
        if (busy) Text(tr("جاري البحث...", "Searching..."), color = Color.Gray, modifier = Modifier.padding(horizontal = 16.dp))
        LazyVerticalGrid(
            state = ScrollMem.grid("search"),
            columns = GridCells.Adaptive(130.dp), contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            gridItems(results.filter { !App.itemHidden(it) }, key = { it.kind + it.id }) { it ->
                val tag = when (it.kind) { "live" -> tr("مباشر", "Live"); "vod" -> tr("فيلم", "Movie"); "radio" -> tr("راديو", "Radio"); else -> tr("مسلسل", "Series") }
                PosterCard(it.copy(name = "[$tag] ${it.name}"), "search") { onOpen(it) }
            }
        }
    }
}

@Composable
fun SettingsTab() {
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(tr("اللغة", "Language"), color = Color.White, fontSize = 18.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Chip("العربية", App.lang.value == "ar", "settings", "ar", autoFocus = true) { App.setLang("ar") }
            Chip("English", App.lang.value == "en", "settings", "en") { App.setLang("en") }
        }
        Text(tr("حالة الاشتراك", "Subscription"), color = Color.White, fontSize = 18.sp)
        Text(LicenseMgr.statusLine(), color = Color.Gray)
        if (!LicenseMgr.isLifetime()) Btn(tr("إدخال كود تفعيل", "Enter activation code"), "settings", "license-code") { LicenseMgr.error = ""; LicenseMgr.showEntry = true }
        Btn(tr("↕ ترتيب الأقسام", "↕ Reorder sections"), "settings", "arrange-tabs") {
            val others = Tab.values().filter { it != Tab.Home }
            App.arrange = ArrangeReq("tabs", tr("ترتيب الأقسام", "Reorder sections"), others.map { it.name to tr(it.ar, it.en) })
        }
        Btn(tr("إعادة ترتيب القنوات والأفلام للافتراضي", "Reset channel/movie order to default"), "settings", "reset-item-order") {
            App.order.keys.filter { it.startsWith("ord:") }.forEach { App.order.remove(it) }; App.store.saveOrder(App.order)
        }
        Text(tr("إخفاء المحتوى بالرقم السري", "Hide content with a PIN"), color = Color.White, fontSize = 18.sp)
        if (!App.pinSet) {
            Text(tr("اعمل رقم سري عشان تقدر تخفي أقسام وتصنيفات.", "Set a PIN to hide sections and categories."), color = Color.Gray)
            Btn(tr("إنشاء رقم سري", "Set PIN"), "settings", "pin-create") { App.pinFlow = PinFlow.Create }
            Btn(tr("🔒 التصنيفات المقفولة", "🔒 Locked categories"), "settings", "locked-cats0") { App.openLockScreen() }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Btn(if (App.unlocked) tr("🔓 قفل الآن", "🔓 Lock now") else tr("🔒 فتح", "🔒 Unlock"), "settings", "pin-toggle") {
                    if (App.unlocked) App.lockNow() else App.pinFlow = PinFlow.Unlock
                }
                Btn(tr("تغيير الرقم", "Change PIN"), "settings", "pin-change") { App.pinFlow = PinFlow.ChangeVerify }
                Btn(tr("حذف الرقم", "Remove PIN"), "settings", "pin-remove") { App.pinFlow = PinFlow.RemoveVerify }
            }
            Btn(tr("🔒 التصنيفات المقفولة", "🔒 Locked categories"), "settings", "locked-cats") { App.openLockScreen() }
            Text(tr("إخفاء قسم كامل:", "Hide a whole section:"), color = Color.Gray)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("live" to tr("مباشر", "Live"), "vod" to tr("أفلام", "Movies"), "series" to tr("مسلسلات", "Series"), "radio" to tr("راديو", "Radio")).forEach { (k, label) ->
                    val lk = App.isLocked("sec:$k")
                    Chip((if (lk) "🔒 " else "") + label, lk, "settings", "sec-$k") { App.tryToggleLock("sec:$k") }
                }
            }
            Text(tr("لقفل التصنيفات استخدم التصنيفات المقفولة من فوق، أو زر إخفاء التصنيف داخل القسم.", "To lock categories use Locked categories above, or the Hide category button inside a section."), color = Color.Gray)
        }
        val api = App.api
        if (api != null) {
            Text(tr("السيرفر: ", "Server: ") + api.server, color = Color.Gray)
            Text(tr("المستخدم: ", "User: ") + api.user, color = Color.Gray)
            if (App.accountInfo.isNotEmpty()) Text(tr("ينتهي الاشتراك: ", "Expires: ") + App.accountInfo, color = Color.Gray)
        }
        Btn(tr("👥 إدارة الحسابات", "👥 Accounts"), "settings", "accounts") { App.showAccounts = true }
        Btn(tr("مسح المفضلة وإكمال المشاهدة", "Clear favorites and continue watching"), "settings", "clear") { App.clearData() }
        Btn(tr("تسجيل خروج من هذا الحساب", "Sign out this account"), "settings", "logout") { App.logout() }
        Text("Salim TV 2.14", color = Color.DarkGray)
    }
}

@Composable
fun DetailScreen(item: Item, onBack: () -> Unit, onPlay: (List<PlayReq>, Int) -> Unit) {
    val api = App.api ?: return
    val scr = "detail-${item.kind}-${item.id}"
    var fav by remember { mutableStateOf(App.isFav(item)) }
    Column(Modifier.fillMaxSize().background(Bg).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Btn(tr("رجوع", "Back"), scr, "back", onClick = onBack)
            Btn(if (fav) tr("★ في المفضلة", "★ Favorite") else tr("☆ أضف للمفضلة", "☆ Add to favorites"), scr, "fav") {
                App.toggleFav(item); fav = App.isFav(item)
            }
        }
        if (item.kind == "vod") {
            val info by produceState(VodInfo()) {
                value = withContext(Dispatchers.IO) { runCatching { api.vodInfo(item.id) }.getOrDefault(VodInfo()) }
            }
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Poster(item.icon, Modifier.width(180.dp).aspectRatio(0.68f).clip(RoundedCornerShape(16.dp)))
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(item.name, color = Color.White, fontSize = 24.sp)
                    if (info.meta.isNotBlank()) Text(info.meta, color = Color.Gray, fontSize = 14.sp)
                    if (info.plot.isNotBlank()) Text(info.plot, color = Color.White, fontSize = 15.sp)
                    Btn(tr("تشغيل", "Play"), scr, "play", autoFocus = true) {
                        val ext = info.ext.ifBlank { item.ext.ifBlank { "mp4" } }
                        val me = PlayReq(api.movieUrl(item.id, ext), item.name, "vod:${item.id}", false, item.icon, startMs = App.resumePos("vod:${item.id}"))
                        val nl = App.navList
                        val at = nl.indexOfFirst { it.id == item.id }
                        if (at < 0 || nl.size < 2) onPlay(listOf(me), 0)
                        else {
                            val lo = (at - 200).coerceAtLeast(0); val hi = (at + 200).coerceAtMost(nl.lastIndex)
                            val q = (lo..hi).map { i -> if (i == at) me else nl[i].let { m -> PlayReq(api.movieUrl(m.id, m.ext.ifBlank { "mp4" }), m.name, "vod:${m.id}", false, m.icon, startMs = App.resumePos("vod:${m.id}")) } }
                            onPlay(q, at - lo)
                        }
                    }
                }
            }
        } else {
            val det by produceState<SeriesDetail?>(null) {
                value = withContext(Dispatchers.IO) { runCatching { api.seriesInfo(item.id) }.getOrNull() }
            }
            var season by remember { mutableStateOf<Int?>(null) }
            val d = det
            if (d == null) Center { androidx.compose.material3.CircularProgressIndicator(color = Gold) }
            else {
                val cur = season ?: d.seasons.keys.firstOrNull() ?: 1
                val flat = d.seasons.toSortedMap().flatMap { it.value }
                MarqueeText(item.name, true, Color.White, 22.sp, modifier = Modifier.fillMaxWidth())
                val landPhone = isPhone(androidx.compose.ui.platform.LocalContext.current) && androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                if (d.plot.isNotBlank() && !landPhone) Text(d.plot, color = Color.Gray, fontSize = 14.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                val eps = d.seasons[cur].orEmpty()
                val sctx = androidx.compose.ui.platform.LocalContext.current
                val sc = uiScale(sctx)
                val land = androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                val cols = if (isPhone(sctx) && !land) 3 else 5
                // last episode touched (in progress or finished) in the whole series
                val lastIdx = flat.indexOfLast { x -> App.isWatched("ep:${x.id}") || App.resumePos("ep:${x.id}") > 0 }
                val inProg = lastIdx >= 0 && App.resumePos("ep:${flat[lastIdx].id}") > 0
                val focusId = if (lastIdx < 0) eps.firstOrNull()?.id else (if (inProg) flat[lastIdx] else flat[(lastIdx + 1).coerceAtMost(flat.lastIndex)]).id
                val gstate = ScrollMem.grid("eps-" + item.id + "-" + cur)
                LaunchedEffect(cur, focusId) {
                    val ix = eps.indexOfFirst { it.id == focusId }
                    if (ix >= 0) gstate.scrollToItem((ix / cols) * cols)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (lastIdx >= 0) {
                        val ce = flat.getOrNull(if (inProg) lastIdx else (lastIdx + 1).coerceAtMost(flat.lastIndex))
                        if (ce != null) Btn("▶ " + tr("متابعة مشاهدة", "Continue watching"), scr, "continue") {
                            val reqs = flat.map { x -> PlayReq(api.episodeUrl(x.id, x.ext), "${item.name} S${x.season}E${x.num}", "ep:${x.id}", false, item.icon, startMs = App.resumePos("ep:${x.id}")) }
                            onPlay(reqs, flat.indexOfFirst { it.id == ce.id }.coerceAtLeast(0))
                        }
                    }
                    LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(d.seasons.keys.toList()) { s ->
                            Chip(tr("الموسم $s", "Season $s"), s == cur, scr, "s$s") { season = s }
                        }
                    }
                }
                androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                    state = gstate, columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(cols),
                    modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    gridItems(eps, key = { it.id }) { e ->
                        val key = "ep:${e.id}"
                        val gi = flat.indexOfFirst { it.id == e.id }
                        val prog = App.resumePos(key)
                        val isCur = e.id == focusId
                        val done = App.isWatched(key) || (lastIdx >= 0 && gi in 0 until lastIdx)
                        val shape = RoundedCornerShape(12.dp)
                        val frac = App.resume.firstOrNull { it.req.key == key }?.let { r -> if (r.dur > 0) (r.pos.toFloat() / r.dur).coerceIn(0f, 1f) else 0f } ?: 0f
                        Box(
                            Modifier.fillMaxWidth().height((70 * sc).dp)
                                .tvClick(scr, "e${e.id}", autoFocus = e.id == focusId, shape = shape) {
                                    val reqs = flat.map { x ->
                                        PlayReq(api.episodeUrl(x.id, x.ext), "${item.name} S${x.season}E${x.num}", "ep:${x.id}", false, item.icon, startMs = App.resumePos("ep:${x.id}"))
                                    }
                                    onPlay(reqs, gi.coerceAtLeast(0))
                                }
                                .background(Brush.verticalGradient(if (isCur && prog > 0) listOf(Color(0xFFC9A480), Color(0xFFBF9366)) else listOf(Color(0xFF3E3029), Color(0xFF312620))), shape)
                                .padding(horizontal = 6.dp, vertical = 8.dp)
                        ) {
                            val label = tr("حلقة ", "Episode ") + e.num + (if (e.title.isNotBlank() && e.title.trim() != (tr("حلقة ", "Episode ") + e.num).trim()) " - " + e.title.trim() else "")
                            Column(Modifier.align(Alignment.Center).fillMaxWidth().then(if (done) Modifier.alpha(0.6f) else Modifier), horizontalAlignment = Alignment.CenterHorizontally) {
                                MarqueeText(label, true, Color.White, (12 * sc).sp, FontWeight.Bold, modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
                            }
                            if (done) Text("✓", color = Color(0xFF3DDC84), fontSize = (15 * sc).sp, fontWeight = FontWeight.Black, modifier = Modifier.align(Alignment.TopStart))
                            if (frac > 0f && !done) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color(0x44FFFFFF), RoundedCornerShape(3.dp))) {
                                Box(Modifier.fillMaxWidth(frac).fillMaxHeight().background(Gold, RoundedCornerShape(3.dp)))
                            }
                        }
                    }
                }
            }
        }
    }
}


fun normSearch(t: String): String {
    val sb = StringBuilder(t.length)
    for (ch in java.text.Normalizer.normalize(t, java.text.Normalizer.Form.NFD)) {
        val c = ch.code
        if (c in 0x064B..0x065F || c == 0x0670 || c == 0x0640 || c in 0x0300..0x036F) continue
        sb.append(when (ch) {
            'أ', 'إ', 'آ', 'ٱ' -> 'ا'
            'ى' -> 'ي'
            'ة' -> 'ه'
            else -> ch.lowercaseChar()
        })
    }
    return sb.toString().trim()
}

fun matchesSearch(name: String, q: String): Boolean {
    val n = normSearch(name)
    return normSearch(q).split(' ').filter { it.isNotEmpty() }.all { n.contains(it) }
}

@Composable
fun SearchBox(q: String, onChange: (String) -> Unit, label: String) {
    OutlinedTextField(
        q, onChange, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), singleLine = true,
        label = { Text(label) },
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
            focusedTextColor = Color.White, unfocusedTextColor = Color.White,
            focusedBorderColor = Gold, unfocusedBorderColor = Outline,
            focusedLabelColor = Gold, unfocusedLabelColor = Color.Gray, cursorColor = Gold
        )
    )
}

private val sectionCache = HashMap<String, List<Item>>()

/** 2.29 "تحديث المحتوى": forget every cached list (memory + disk indexes) and reload all screens from the server. */
fun refreshContent(ctx: android.content.Context) {
    sectionCache.clear(); loadCache.clear()
    runCatching { ctx.cacheDir.listFiles { f -> f.name.startsWith("idx_") }?.forEach { it.delete() } }
    App.contentEpoch++
    android.widget.Toast.makeText(ctx, tr("جاري تحديث المحتوى...", "Refreshing content..."), android.widget.Toast.LENGTH_SHORT).show()
}
private const val INDEX_TTL_MS = 24L * 3600 * 1000

private fun indexFile(ctx: android.content.Context, ck: String) =
    java.io.File(ctx.cacheDir, "idx_" + Integer.toHexString(ck.hashCode()) + ".json")

private fun readIndex(ctx: android.content.Context, ck: String): Pair<Long, List<Item>>? = runCatching {
    val f = indexFile(ctx, ck)
    if (!f.exists()) return null
    val o = org.json.JSONObject(f.readText())
    val a = o.getJSONArray("items")
    val out = ArrayList<Item>(a.length())
    for (i in 0 until a.length()) {
        val x = a.getJSONArray(i)
        out.add(Item(x.getString(0), x.getString(1), x.getString(2), x.optString(3).ifBlank { null }, x.optString(4), x.optString(5), x.optString(6)))
    }
    o.getLong("ts") to out as List<Item>
}.getOrNull()

private fun writeIndex(ctx: android.content.Context, ck: String, items: List<Item>) {
    runCatching {
        val a = org.json.JSONArray()
        items.forEach { a.put(org.json.JSONArray(listOf(it.kind, it.id, it.name, it.icon ?: "", it.ext, it.extra, it.cat))) }
        indexFile(ctx, ck).writeText(org.json.JSONObject().put("ts", System.currentTimeMillis()).put("items", a).toString())
    }
}

@Composable
fun SectionResults(kind: String, q: String, selectedCat: String, onOpen: (Item) -> Unit) {
    val api = App.api ?: return
    val ctx = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val ck = api.server + api.user + kind + "#2"
    var all by remember(ck) { mutableStateOf(sectionCache[ck]) }
    var err by remember(ck) { mutableStateOf<String?>(null) }
    var tries by remember(ck) { mutableIntStateOf(0) }
    var progress by remember(ck) { mutableStateOf("") }
    var loading by remember(ck) { mutableStateOf(false) }
    LaunchedEffect(ck, tries) {
        err = null
        var fresh = false
        if (tries == 0) {
            val disk = withContext(Dispatchers.IO) { readIndex(ctx, ck) }
            if (disk != null) {
                all = disk.second; sectionCache[ck] = disk.second
                fresh = System.currentTimeMillis() - disk.first < INDEX_TTL_MS
            }
        }
        if (fresh) return@LaunchedEffect
        loading = true
        val hadCache = all != null
        // 2.28: one request for the whole section first (what the global search does); per-category loading is the fallback.
        val whole = withContext(Dispatchers.IO) { runCatching { api.items(kind, null) } }.getOrNull()?.takeIf { it.isNotEmpty() }
        if (whole != null) {
            all = whole; sectionCache[ck] = whole
            withContext(Dispatchers.IO) { writeIndex(ctx, ck, whole) }
            loading = false
            return@LaunchedEffect
        }
        val cats = withContext(Dispatchers.IO) { runCatching { api.categories(kind) } }.getOrNull().orEmpty()
        val acc = ArrayList<Item>()
        var fails = 0
        var done = 0
        val sem = kotlinx.coroutines.sync.Semaphore(8)
        // Load categories in parallel, publish partial results as each batch lands.
        for (chunk in cats.chunked(8)) {
            val parts = withContext(Dispatchers.IO) {
                coroutineScope {
                    chunk.map { c -> async { sem.acquire(); try { runCatching { api.items(kind, c.id) } } finally { sem.release() } } }.map { it.await() }
                }
            }
            parts.forEach { pr -> pr.onSuccess { acc.addAll(it) }.onFailure { fails++ } }
            done += chunk.size
            progress = "$done/${cats.size}"
            if (!hadCache && acc.isNotEmpty()) all = ArrayList(acc)
        }
        var result: List<Item>? = acc.distinctBy { it.id }.takeIf { it.isNotEmpty() }
        if (result == null) {
            val r = withContext(Dispatchers.IO) { runCatching { api.items(kind, null) } }
            result = r.getOrNull()?.takeIf { it.isNotEmpty() }
            if (result == null) err = r.exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName } ?: "empty ($fails failed)"
        }
        if (result != null) {
            all = result
            // a partial index (some categories failed) is shown but not cached, so the next search retries
            if (fails == 0) { sectionCache[ck] = result; withContext(Dispatchers.IO) { writeIndex(ctx, ck, result) } }
        }
        loading = false
    }
    val list = all
    if (list == null) {
        Center {
            if (err != null) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("تعذر تحميل القسم", "Could not load section") + " ($err)", color = Color.White)
                Btn(tr("إعادة المحاولة", "Retry"), "sr-$kind", "retry") { tries++ }
            } else Text(tr("جاري تحميل القسم للبحث...", "Loading section for search...") + " " + progress, color = Color.White)
        }
        return
    }
    // Pre-normalize the index once, off the main thread.
    var index by remember(list) { mutableStateOf<List<Pair<Item, String>>?>(null) }
    LaunchedEffect(list) { index = withContext(Dispatchers.Default) { list.map { it to normSearch(it.name) } } }
    var found by remember(list) { mutableStateOf<List<Item>>(emptyList()) }
    var limit by remember(q) { mutableIntStateOf(100) }
    LaunchedEffect(index, q) {
        val idx = index ?: return@LaunchedEffect
        delay(250) // debounce typing
        found = withContext(Dispatchers.Default) {
            val words = normSearch(q).split(' ').filter { it.isNotEmpty() }
            val allm = idx.filter { (_, n) -> words.all { n.contains(it) } }.map { it.first }
            val res = if (allm.isNotEmpty()) arabicFirst(allm) { it.name }
            else {
                val w2 = words.filter { it.length > 1 }
                idx.map { it.first to w2.count { w -> it.second.contains(w) } }
                    .filter { it.second > 0 }.sortedByDescending { it.second }.map { it.first }
            }
            res.filter { !App.itemHidden(it) }.take(1000)
        }
    }
    Column(Modifier.fillMaxSize()) {
        if (loading) Text(tr("جاري تحديث القائمة... ", "Updating list... ") + progress, color = Color.Gray, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp))
        Box(Modifier.weight(1f)) {
            if (index == null) Center { androidx.compose.material3.CircularProgressIndicator(color = Gold) }
            else if (found.isEmpty()) Center { Text(tr("لا توجد نتائج", "No results") + " (" + tr("تم البحث في ", "searched ") + list.size + tr(" عنصر", " items") + ")", color = Color.White) }
            else Column(Modifier.fillMaxSize()) {
                if (found.size > limit) Btn(tr("عرض المزيد (${found.size - limit})", "Show more (${found.size - limit})"), "sr-$kind", "more") { limit += 100 }
                val shown = found.take(limit)
                PosterGrid(shown, kind, "sr-$kind-" + q, onOpen = onOpen)
            }
        }
    }
}


@Composable
fun SubscriptionCard() {
    val a = App.acct ?: return
    val nowMs = System.currentTimeMillis()
    val days = a.exp?.let { Math.floorDiv(it * 1000 - nowMs, 86_400_000L) }
    val expired = (a.exp != null && a.exp * 1000 < nowMs) || a.status.equals("expired", true)
    val (col, text) = when {
        expired -> NeonRed to tr("انتهى الاشتراك", "Subscription expired")
        a.exp == null -> NeonGreen to tr("الاشتراك: بدون تاريخ انتهاء", "Subscription: no expiry date")
        else -> {
            val d = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(a.exp * 1000))
            (if (days!! <= 7) Color(0xFFCCAA87) else NeonGreen) to
                tr("ينتهي: $d  ·  المتبقي: ${days} يوم", "Expires: $d  ·  ${days} days left")
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).background(CardBg, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("●", color = col, fontSize = 14.sp)
        Text(text, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        if (a.status.isNotBlank()) Text(a.status, color = Color.Gray, fontSize = 13.sp)
        if (a.max != null && a.max > 0) Text(tr("الاتصالات: ", "Connections: ") + (a.active ?: 0) + "/" + a.max, color = Color.Gray, fontSize = 13.sp)
    }
}


