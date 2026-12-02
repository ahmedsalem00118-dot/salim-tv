package com.salimtv.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

data class Account(val id: String, val server: String, val user: String, val pass: String)

class Store(ctx: Context) {
    private val sp = ctx.getSharedPreferences("salimtv", Context.MODE_PRIVATE)
    var server: String
        get() = sp.getString("server", "") ?: ""
        set(v) { sp.edit().putString("server", v).apply() }
    var user: String
        get() = sp.getString("user", "") ?: ""
        set(v) { sp.edit().putString("user", v).apply() }
    var pass: String
        get() = Secrets.dec(sp.getString("pass", "") ?: "")
        set(v) { sp.edit().putString("pass", Secrets.enc(v)).apply() }
    var activeId: String
        get() = sp.getString("activeId", "") ?: ""
        set(v) { sp.edit().putString("activeId", v).apply() }
    fun loadAccounts(): List<Account> = try {
        val a = JSONArray(Secrets.dec(sp.getString("accounts", "[]") ?: "[]"))
        (0 until a.length()).map { a.getJSONObject(it) }.map { Account(it.optString("id"), it.optString("s"), it.optString("u"), it.optString("p")) }
    } catch (e: Exception) { emptyList() }
    fun saveAccounts(l: List<Account>) {
        val a = JSONArray(); l.forEach { a.put(JSONObject().put("id", it.id).put("s", it.server).put("u", it.user).put("p", it.pass)) }
        sp.edit().putString("accounts", Secrets.enc(a.toString())).apply()
    }
    private fun k(b: String) = if (activeId.isEmpty() || activeId == "a1") b else b + "_" + activeId
    var lang: String
        get() = sp.getString("lang", "ar") ?: "ar"
        set(v) { sp.edit().putString("lang", v).apply() }
    var resize: Int
        get() = sp.getInt("resize", 0)
        set(v) { sp.edit().putInt("resize", v).apply() }

    var pinHash: String
        get() = sp.getString("pin", "") ?: ""
        set(v) { sp.edit().putString("pin", v).apply() }
    var pinFails: Int
        get() = sp.getInt("pinFails", 0)
        set(v) { sp.edit().putInt("pinFails", v).apply() }
    var pinLockedUntil: Long
        get() = sp.getLong("pinLockedUntil", 0L)
        set(v) { sp.edit().putLong("pinLockedUntil", v).apply() }
    fun saveLocked(l: List<String>) { sp.edit().putString("locked", JSONArray(l).toString()).apply() }
    fun loadLocked(): List<String> = try {
        val a = JSONArray(sp.getString("locked", "[]")); (0 until a.length()).map { a.getString(it) }
    } catch (e: Exception) { emptyList() }

    fun saveOrder(m: Map<String, List<String>>) {
        val o = JSONObject(); m.forEach { (k, v) -> o.put(k, JSONArray(v)) }
        sp.edit().putString("order", o.toString()).apply()
    }
    fun loadOrder(): Map<String, List<String>> = try {
        val o = JSONObject(sp.getString("order", "{}")); val out = HashMap<String, List<String>>()
        for (k in o.keys()) { val a = o.getJSONArray(k); out[k] = (0 until a.length()).map { a.getString(it) } }
        out
    } catch (e: Exception) { emptyMap() }

    fun clearLogin() { sp.edit().remove("server").remove("user").remove("pass").apply() }
    fun clearUserData() { sp.edit().remove(k("favs")).remove(k("resume")).remove(k("watched")).apply() }

    private fun itemJson(i: Item) = JSONObject().put("k", i.kind).put("i", i.id).put("n", i.name).put("c", i.icon ?: "").put("e", i.ext).put("x", i.extra).put("g", i.cat)
    private fun jsonItem(o: JSONObject) = Item(o.optString("k"), o.optString("i"), o.optString("n"), o.optString("c").ifBlank { null }, o.optString("e"), o.optString("x"), o.optString("g"))
    private fun reqJson(r: PlayReq) = JSONObject().put("u", r.url).put("t", r.title).put("k", r.key).put("l", r.live).put("c", r.icon ?: "").put("a", r.altUrl ?: "")
    private fun jsonReq(o: JSONObject) = PlayReq(o.optString("u"), o.optString("t"), o.optString("k"), o.optBoolean("l"), o.optString("c").ifBlank { null }, o.optString("a").ifBlank { null })

    fun saveFavs(l: List<Item>) {
        val a = JSONArray(); l.forEach { a.put(itemJson(it)) }
        sp.edit().putString(k("favs"), a.toString()).apply()
    }
    fun loadFavs(): List<Item> = try {
        val a = JSONArray(sp.getString(k("favs"), "[]")); (0 until a.length()).map { jsonItem(a.getJSONObject(it)) }
    } catch (e: Exception) { emptyList() }

    fun loadWatched(): MutableSet<String> = (sp.getString(k("watched"), "") ?: "").split(",").filter { it.isNotBlank() }.toMutableSet()
    fun saveWatched(s: Set<String>) { sp.edit().putString(k("watched"), s.toList().takeLast(3000).joinToString(",")).apply() }

    fun saveResume(l: List<Resume>) {
        val a = JSONArray(); l.forEach { a.put(JSONObject().put("r", reqJson(it.req)).put("p", it.pos).put("d", it.dur)) }
        sp.edit().putString(k("resume"), Secrets.enc(a.toString())).apply()
    }
    fun loadResume(): List<Resume> = try {
        val a = JSONArray(Secrets.dec(sp.getString(k("resume"), "[]") ?: "[]"))
        (0 until a.length()).map { a.getJSONObject(it) }.map { Resume(jsonReq(it.getJSONObject("r")), it.optLong("p"), it.optLong("d")) }
    } catch (e: Exception) { emptyList() }
}

/** 2.32: buttons the user asked to hide. The code stays; set a flag to true to bring a button back. */
object UiFlags {
    const val SHOW_SUBTITLE_BTN = false      // player: subtitles (CC) button
    const val SHOW_AUDIO_TRACK_BTN = false   // player: audio-track button (the volume boost button stays)
    const val SHOW_HOME_ROTATE_BTN = false   // home header: rotate icon
    const val SHOW_ROTATE_BTN = false        // player: screen-rotate button
}

object App {
    /** 2.30: the movie list the user opened a film from, so the movie player can offer previous/next film */
    var navList: List<Item> = emptyList()
    val accounts = mutableStateListOf<Account>()
    var activeId by mutableStateOf("")
    var showAccounts by mutableStateOf(false)
    fun activate(a: Account) {
        store.activeId = a.id; activeId = a.id
        store.server = a.server; store.user = a.user; store.pass = a.pass
        favs.clear(); favs.addAll(store.loadFavs())
        resume.clear(); resume.addAll(store.loadResume()); watched.clear(); watched.addAll(store.loadWatched())
        acct = null; accountInfo = ""
        api = Api(a.server, a.user, a.pass)
    }
    fun addAccount(server: String, user: String, pass: String) {
        val ex = accounts.indexOfFirst { it.server == server && it.user == user }
        val acc = if (ex >= 0) accounts[ex].copy(pass = pass).also { accounts[ex] = it }
        else Account("a" + System.currentTimeMillis(), server, user, pass).also { accounts.add(it) }
        store.saveAccounts(accounts)
        activate(acc)
    }
    fun removeAccount(id: String) {
        val wasActive = id == activeId
        accounts.removeAll { it.id == id }
        store.saveAccounts(accounts)
        if (wasActive) {
            if (accounts.isNotEmpty()) activate(accounts.first())
            else { store.clearLogin(); store.activeId = ""; activeId = ""; api = null; accountInfo = ""; acct = null; favs.clear(); resume.clear() }
        }
    }
    var inPip by mutableStateOf(false)
    /** 2.29: bumped by "تحديث المحتوى" so every screen reloads its lists from the server. */
    var contentEpoch by mutableStateOf(0)
    var playerActive = false
    var playerPlaying = false
    var pipPause: (() -> Unit)? = null
    lateinit var store: Store
    var api by mutableStateOf<Api?>(null)
    var accountInfo by mutableStateOf("")
    var acct by mutableStateOf<AccountInfo?>(null)
    val lang = mutableStateOf("ar")
    val resize = mutableStateOf(0)
    val favs = mutableStateListOf<Item>()
    val resume = mutableStateListOf<Resume>()
    var pinSet by mutableStateOf(false)
    var unlocked by mutableStateOf(false)
    val locked = mutableStateListOf<String>()
    var pinFlow by mutableStateOf<PinFlow?>(null)
    val order = mutableStateMapOf<String, List<String>>()
    var lockScreen by mutableStateOf(false)
    var openAfterPin by mutableStateOf(false)
    fun openLockScreen() {
        if (!pinSet) { openAfterPin = true; pinFlow = PinFlow.Create }
        else if (!unlocked) { openAfterPin = true; pinFlow = PinFlow.Unlock }
        else lockScreen = true
    }
    var arrange by mutableStateOf<ArrangeReq?>(null)

    /** User order wins; unknown ids keep their (default) relative order at the end. */
    fun <T> applyOrder(key: String, list: List<T>, id: (T) -> String): List<T> {
        val o = order[key] ?: return list
        val pos = HashMap<String, Int>(); o.forEachIndexed { i, v -> pos[v] = i }
        return list.sortedBy { pos[id(it)] ?: Int.MAX_VALUE }
    }
    fun moveOrder(key: String, shown: List<String>, index: Int, delta: Int) {
        val to = index + delta
        if (to < 0 || to >= shown.size) return
        val l = shown.toMutableList(); val t = l[index]; l[index] = l[to]; l[to] = t
        order[key] = l; store.saveOrder(order)
    }
    fun moveTo(key: String, shown: List<String>, index: Int, to: Int) {
        if (index !in shown.indices) return
        val l = shown.toMutableList(); val t = l.removeAt(index); l.add(to.coerceIn(0, l.size), t)
        order[key] = l; store.saveOrder(order)
    }
    fun resetOrder(key: String) { order.remove(key); store.saveOrder(order) }
    var lockedUntil: Long
        get() = store.pinLockedUntil
        set(v) { store.pinLockedUntil = v }

    val hiding: Boolean get() = pinSet && !unlocked
    private fun isHidden(key: String) = hiding && locked.contains(key)
    fun secHidden(kind: String) = isHidden("sec:$kind")
    fun catHidden(kind: String, id: String) = isHidden("cat:$kind:$id")
    fun itemHidden(i: Item) = secHidden(i.kind) || (i.cat.isNotEmpty() && catHidden(i.kind, i.cat))
    fun resumeHidden(r: Resume) = when {
        r.req.key.startsWith("live:") -> secHidden("live")
        r.req.key.startsWith("vod:") -> secHidden("vod")
        r.req.key.startsWith("ep:") -> secHidden("series")
        else -> false
    }
    fun isLocked(key: String) = locked.contains(key)
    fun toggleLock(key: String) {
        if (locked.contains(key)) locked.remove(key) else locked.add(key)
        store.saveLocked(locked)
    }
    /** Hide or show something: needs a PIN and an unlocked session. */
    fun tryToggleLock(key: String) {
        if (!pinSet) pinFlow = PinFlow.Create
        else if (!unlocked) pinFlow = PinFlow.Unlock
        else toggleLock(key)
    }
    fun setPin(pin: String) { store.pinHash = PinCrypto.hash(pin); pinSet = true; unlocked = true }
    /** Returns null when the PIN is right, else an error key. */
    fun checkPin(pin: String): String? {
        val now = System.currentTimeMillis()
        if (now < lockedUntil) return "wait"
        if (PinCrypto.verify(pin, store.pinHash)) {
            store.pinFails = 0
            if (PinCrypto.isLegacy(store.pinHash)) store.pinHash = PinCrypto.hash(pin) // silent upgrade to the stronger hash
            return null
        }
        val f = store.pinFails + 1
        if (f >= 5) { store.pinFails = 0; lockedUntil = now + 30_000; return "wait" }
        store.pinFails = f
        return "wrong"
    }
    fun removePin() { store.pinHash = ""; pinSet = false; unlocked = false; locked.clear(); store.saveLocked(locked) }
    fun lockNow() { unlocked = false }

    fun init(ctx: Context) {
        store = Store(ctx.applicationContext)
        lang.value = store.lang
        resize.value = store.resize
        // 2.32: init() can run more than once in the same process (activity recreated) while this object keeps its lists,
        // which doubled the accounts (and favourites/resume) every time. Reload from scratch and drop same-id duplicates.
        accounts.clear(); favs.clear(); resume.clear()
        run { val seen = HashSet<String>(); accounts.addAll(store.loadAccounts().filter { seen.add(it.id) }) }
        if (accounts.isEmpty() && store.server.isNotBlank() && store.user.isNotBlank()) {
            accounts.add(Account("a1", store.server, store.user, store.pass)); store.saveAccounts(accounts); store.activeId = "a1"
        }
        if (accounts.isNotEmpty() && accounts.none { it.id == store.activeId }) store.activeId = accounts.first().id
        activeId = store.activeId
        favs.addAll(store.loadFavs().distinctBy { it.kind + ":" + it.id })
        resume.addAll(store.loadResume().distinctBy { it.req.key })
        watched.clear(); watched.addAll(store.loadWatched())
        locked.addAll(store.loadLocked())
        order.putAll(store.loadOrder())
        pinSet = store.pinHash.isNotBlank()
        if (accounts.isNotEmpty()) store.saveAccounts(accounts)
        if (store.pass.isNotEmpty()) store.pass = store.pass
        store.saveResume(resume)
        accounts.firstOrNull { it.id == activeId }?.let { api = Api(it.server, it.user, it.pass) }
    }

    fun setLang(l: String) { lang.value = l; store.lang = l }
    fun setResize(v: Int) { resize.value = v; store.resize = v }
    fun isFav(i: Item) = favs.any { it.kind == i.kind && it.id == i.id }
    fun toggleFav(i: Item) {
        val ix = favs.indexOfFirst { it.kind == i.kind && it.id == i.id }
        if (ix >= 0) favs.removeAt(ix) else favs.add(0, i)
        store.saveFavs(favs)
    }

    val watched = mutableStateListOf<String>()
    fun isWatched(key: String) = watched.contains(key)
    fun markWatched(key: String) { if (!watched.contains(key)) { watched.add(key); store.saveWatched(watched.toSet()) } }
    fun resumePos(key: String): Long = resume.firstOrNull { it.req.key == key }?.pos ?: 0L

    fun saveProgress(req: PlayReq, pos: Long, dur: Long) {
        if (req.live) return
        val ix = resume.indexOfFirst { it.req.key == req.key }
        if (ix >= 0) resume.removeAt(ix)
        val finished = dur > 0 && pos > dur * 95 / 100
        if (finished && req.key.startsWith("ep:")) markWatched(req.key)
        if (!finished && pos > 5000) resume.add(0, Resume(req, pos, dur))
        while (resume.size > 20) resume.removeAt(resume.size - 1)
        store.saveResume(resume)
    }

    fun logout() { removeAccount(activeId) }
    fun clearData() { favs.clear(); resume.clear(); store.clearUserData() }
}

fun tr(ar: String, en: String) = if (App.lang.value == "ar") ar else en

enum class PinFlow { Create, Unlock, ChangeVerify, ChangeNew, RemoveVerify }

data class ArrangeReq(val key: String, val title: String, val entries: List<Pair<String, String>>)

/** Arabic content first: Arabic letters in the name, or an AR/Arabic tag. Stable, so provider order is kept inside each group. */
private val arabicWordRe = Regex("(?i)(^|[^a-z])(ar|arab|arabic)([^a-z]|$)")
fun isArabic(name: String): Boolean =
    name.any { it in '\u0600'..'\u06FF' } || arabicWordRe.containsMatchIn(name)
fun <T> arabicFirst(list: List<T>, name: (T) -> String): List<T> = list.sortedBy { if (isArabic(name(it))) 0 else 1 }

private val adultLatin = Regex("(?i)(^|[^a-z])(adults?|xxx|porn|porno|sex|erotic|hentai|nsfw|playboy|brazzers|18 ?plus)([^a-z]|$)")
private val adultArabic = listOf("للكبار", "اباحي", "إباحي", "اباحية", "إباحية", "جنس", "سكس", "بالغين", "للبالغين", "+١٨", "١٨+", "عاري")
fun looksAdult(name: String): Boolean {
    val n = name.lowercase()
    return adultLatin.containsMatchIn(n) || n.contains("18+") || n.contains("+18") || adultArabic.any { n.contains(it) }
}
