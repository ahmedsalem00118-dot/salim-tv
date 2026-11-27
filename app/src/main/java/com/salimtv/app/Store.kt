package com.salimtv.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

class Store(ctx: Context) {
    private val sp = ctx.getSharedPreferences("salimtv", Context.MODE_PRIVATE)
    var server: String
        get() = sp.getString("server", "") ?: ""
        set(v) { sp.edit().putString("server", v).apply() }
    var user: String
        get() = sp.getString("user", "") ?: ""
        set(v) { sp.edit().putString("user", v).apply() }
    var pass: String
        get() = sp.getString("pass", "") ?: ""
        set(v) { sp.edit().putString("pass", v).apply() }
    var lang: String
        get() = sp.getString("lang", "ar") ?: "ar"
        set(v) { sp.edit().putString("lang", v).apply() }

    fun clearLogin() { sp.edit().remove("server").remove("user").remove("pass").apply() }
    fun clearUserData() { sp.edit().remove("favs").remove("resume").apply() }

    private fun itemJson(i: Item) = JSONObject().put("k", i.kind).put("i", i.id).put("n", i.name).put("c", i.icon ?: "").put("e", i.ext).put("x", i.extra)
    private fun jsonItem(o: JSONObject) = Item(o.optString("k"), o.optString("i"), o.optString("n"), o.optString("c").ifBlank { null }, o.optString("e"), o.optString("x"))
    private fun reqJson(r: PlayReq) = JSONObject().put("u", r.url).put("t", r.title).put("k", r.key).put("l", r.live).put("c", r.icon ?: "").put("a", r.altUrl ?: "")
    private fun jsonReq(o: JSONObject) = PlayReq(o.optString("u"), o.optString("t"), o.optString("k"), o.optBoolean("l"), o.optString("c").ifBlank { null }, o.optString("a").ifBlank { null })

    fun saveFavs(l: List<Item>) {
        val a = JSONArray(); l.forEach { a.put(itemJson(it)) }
        sp.edit().putString("favs", a.toString()).apply()
    }
    fun loadFavs(): List<Item> = try {
        val a = JSONArray(sp.getString("favs", "[]")); (0 until a.length()).map { jsonItem(a.getJSONObject(it)) }
    } catch (e: Exception) { emptyList() }

    fun saveResume(l: List<Resume>) {
        val a = JSONArray(); l.forEach { a.put(JSONObject().put("r", reqJson(it.req)).put("p", it.pos).put("d", it.dur)) }
        sp.edit().putString("resume", a.toString()).apply()
    }
    fun loadResume(): List<Resume> = try {
        val a = JSONArray(sp.getString("resume", "[]"))
        (0 until a.length()).map { a.getJSONObject(it) }.map { Resume(jsonReq(it.getJSONObject("r")), it.optLong("p"), it.optLong("d")) }
    } catch (e: Exception) { emptyList() }
}

object App {
    lateinit var store: Store
    var api by mutableStateOf<Api?>(null)
    var accountInfo by mutableStateOf("")
    val lang = mutableStateOf("ar")
    val favs = mutableStateListOf<Item>()
    val resume = mutableStateListOf<Resume>()

    fun init(ctx: Context) {
        store = Store(ctx.applicationContext)
        lang.value = store.lang
        favs.addAll(store.loadFavs())
        resume.addAll(store.loadResume())
        if (store.server.isNotBlank() && store.user.isNotBlank()) api = Api(store.server, store.user, store.pass)
    }

    fun setLang(l: String) { lang.value = l; store.lang = l }
    fun isFav(i: Item) = favs.any { it.kind == i.kind && it.id == i.id }
    fun toggleFav(i: Item) {
        val ix = favs.indexOfFirst { it.kind == i.kind && it.id == i.id }
        if (ix >= 0) favs.removeAt(ix) else favs.add(0, i)
        store.saveFavs(favs)
    }

    fun saveProgress(req: PlayReq, pos: Long, dur: Long) {
        if (req.live) return
        val ix = resume.indexOfFirst { it.req.key == req.key }
        if (ix >= 0) resume.removeAt(ix)
        val finished = dur > 0 && pos > dur * 95 / 100
        if (!finished && pos > 5000) resume.add(0, Resume(req, pos, dur))
        while (resume.size > 20) resume.removeAt(resume.size - 1)
        store.saveResume(resume)
    }

    fun logout() { store.clearLogin(); api = null; accountInfo = "" }
    fun clearData() { favs.clear(); resume.clear(); store.clearUserData() }
}

fun tr(ar: String, en: String) = if (App.lang.value == "ar") ar else en
