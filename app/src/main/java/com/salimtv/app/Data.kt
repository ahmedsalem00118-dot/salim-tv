package com.salimtv.app

import android.util.Base64
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

const val UA = "SalimTV/1.0 (Android)"

data class Category(val id: String, val name: String)

/** kind: live, vod or series */
data class Item(
    val kind: String,
    val id: String,
    val name: String,
    val icon: String?,
    val ext: String = "",
    val extra: String = "",
    val cat: String = ""
)

data class PlayReq(
    val url: String,
    val title: String,
    val key: String,
    val live: Boolean,
    val icon: String?,
    val altUrl: String? = null,
    val startMs: Long = 0,
    val audio: Boolean = false
)

data class Resume(val req: PlayReq, val pos: Long, val dur: Long)
data class Episode(val id: String, val title: String, val season: Int, val num: Int, val ext: String, val image: String?)
data class SeriesDetail(val plot: String, val seasons: Map<Int, List<Episode>>)
data class VodInfo(val plot: String = "", val meta: String = "", val ext: String = "")
data class EpgItem(val title: String, val start: Long, val end: Long)

private fun JSONObject.s(k: String): String {
    val v = optString(k, "")
    return if (v == "null") "" else v
}

private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

data class AccountInfo(val status: String, val exp: Long?, val active: Int?, val max: Int?, val trial: Boolean)

class Api(val server: String, val user: String, val pass: String) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .build()

    private fun get(params: String): String {
        val url = "$server/player_api.php?username=${enc(user)}&password=${enc(pass)}$params"
        val req = Request.Builder().url(url).header("User-Agent", UA).build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw java.io.IOException("HTTP ${r.code}")
            return r.body?.string() ?: ""
        }
    }

    /** Returns account summary text, throws on failure. */
    fun login(): String {
        val o = JSONObject(get(""))
        val ui = o.optJSONObject("user_info") ?: throw java.io.IOException("Bad response")
        if (ui.s("auth") != "1") throw java.io.IOException("Auth failed")
        if (ui.s("status").isNotEmpty() && ui.s("status").lowercase() != "active") throw java.io.IOException("Account " + ui.s("status"))
        val exp = ui.s("exp_date").toLongOrNull()
        val expText = if (exp != null) java.text.SimpleDateFormat("yyyy-MM-dd").format(java.util.Date(exp * 1000)) else ""
        return expText
    }

    fun accountInfo(): AccountInfo {
        val ui = JSONObject(get("")).optJSONObject("user_info") ?: throw java.io.IOException("Bad response")
        val exp = ui.s("exp_date").toLongOrNull()?.takeIf { it > 0 }
        return AccountInfo(ui.s("status"), exp, ui.s("active_cons").toIntOrNull(), ui.s("max_connections").toIntOrNull(), ui.s("is_trial") == "1")
    }

    private fun arr(text: String): JSONArray {
        val t = text.trim()
        return if (t.startsWith("[")) JSONArray(t) else JSONArray()
    }

    fun categories(kind: String): List<Category> {
        val action = when (kind) { "live" -> "get_live_categories"; "vod" -> "get_vod_categories"; else -> "get_series_categories" }
        val a = arr(get("&action=$action"))
        return (0 until a.length()).map { a.getJSONObject(it) }.map { Category(it.s("category_id"), it.s("category_name")) }
    }

    /** 2.28.1: streamed with JsonReader. The old version read the whole 10-30 MB response into one String
     *  and built a JSONArray of 16k+ objects, which can run a phone out of memory on a big library. */
    fun items(kind: String, cat: String?): List<Item> {
        val action = when (kind) { "live" -> "get_live_streams"; "vod" -> "get_vod_streams"; else -> "get_series" }
        val extra = if (!cat.isNullOrEmpty()) "&category_id=${enc(cat)}" else ""
        val url = "$server/player_api.php?username=${enc(user)}&password=${enc(pass)}&action=$action$extra"
        val req = Request.Builder().url(url).header("User-Agent", UA).build()
        val out = ArrayList<Item>()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw java.io.IOException("HTTP ${r.code}")
            val body = r.body ?: return out
            android.util.JsonReader(java.io.BufferedReader(body.charStream(), 64 * 1024)).use { jr ->
                if (jr.peek() != android.util.JsonToken.BEGIN_ARRAY) return out
                jr.beginArray()
                while (jr.hasNext()) {
                    if (jr.peek() != android.util.JsonToken.BEGIN_OBJECT) { jr.skipValue(); continue }
                    val f = HashMap<String, String>(12)
                    jr.beginObject()
                    while (jr.hasNext()) {
                        val k = jr.nextName()
                        when (jr.peek()) {
                            android.util.JsonToken.STRING, android.util.JsonToken.NUMBER -> {
                                val v = jr.nextString()
                                if (k == "stream_id" || k == "series_id" || k == "name" || k == "stream_icon" || k == "cover" || k == "epg_channel_id" ||
                                    k == "container_extension" || k == "rating" || k == "category_id") f[k] = if (v == "null") "" else v
                            }
                            else -> jr.skipValue()
                        }
                    }
                    jr.endObject()
                    fun g(k: String) = f[k] ?: ""
                    when (kind) {
                        "live" -> out.add(Item("live", g("stream_id"), g("name"), g("stream_icon").ifBlank { null }, "", g("epg_channel_id"), g("category_id")))
                        "vod" -> out.add(Item("vod", g("stream_id"), g("name"), g("stream_icon").ifBlank { null }, g("container_extension").ifBlank { "mp4" }, g("rating"), g("category_id")))
                        else -> out.add(Item("series", g("series_id"), g("name"), g("cover").ifBlank { null }, "", g("rating"), g("category_id")))
                    }
                }
                jr.endArray()
            }
        }
        return out
    }

    fun vodInfo(id: String): VodInfo {
        val o = JSONObject(get("&action=get_vod_info&vod_id=${enc(id)}"))
        val info = o.optJSONObject("info")
        val md = o.optJSONObject("movie_data")
        val plot = info?.s("plot").orEmpty().ifBlank { info?.s("description").orEmpty() }
        val meta = listOf(info?.s("releasedate").orEmpty(), info?.s("genre").orEmpty(), info?.s("duration").orEmpty())
            .filter { it.isNotBlank() }.joinToString("  |  ")
        return VodInfo(plot, meta, md?.s("container_extension").orEmpty())
    }

    fun seriesInfo(id: String): SeriesDetail {
        val o = JSONObject(get("&action=get_series_info&series_id=${enc(id)}"))
        val plot = o.optJSONObject("info")?.s("plot").orEmpty()
        val seasons = sortedMapOf<Int, List<Episode>>()
        val eps = o.opt("episodes")
        if (eps is JSONObject) {
            for (key in eps.keys()) {
                val a = eps.optJSONArray(key) ?: continue
                val list = (0 until a.length()).map { a.getJSONObject(it) }.map { e ->
                    Episode(
                        e.s("id"), e.s("title"),
                        e.s("season").toIntOrNull() ?: key.toIntOrNull() ?: 1,
                        e.s("episode_num").toIntOrNull() ?: 0,
                        e.s("container_extension").ifBlank { "mp4" },
                        e.optJSONObject("info")?.s("movie_image")?.ifBlank { null }
                    )
                }.sortedBy { it.num }
                seasons[key.toIntOrNull() ?: 1] = list
            }
        } else if (eps is JSONArray) {
            for (i in 0 until eps.length()) {
                val a = eps.optJSONArray(i) ?: continue
                val list = (0 until a.length()).map { a.getJSONObject(it) }.map { e ->
                    Episode(e.s("id"), e.s("title"), e.s("season").toIntOrNull() ?: (i + 1), e.s("episode_num").toIntOrNull() ?: 0,
                        e.s("container_extension").ifBlank { "mp4" }, e.optJSONObject("info")?.s("movie_image")?.ifBlank { null })
                }.sortedBy { it.num }
                seasons[i + 1] = list
            }
        }
        return SeriesDetail(plot, seasons)
    }

    fun epg(streamId: String): List<EpgItem> {
        val o = JSONObject(get("&action=get_short_epg&stream_id=${enc(streamId)}&limit=3"))
        val a = o.optJSONArray("epg_listings") ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it) }.map {
            EpgItem(decode(it.s("title")), it.s("start_timestamp").toLongOrNull() ?: 0, it.s("stop_timestamp").toLongOrNull() ?: 0)
        }
    }

    private fun decode(t: String): String {
        if (t.isEmpty() || t.length % 4 != 0 || !Regex("^[A-Za-z0-9+/=]+$").matches(t)) return t
        return try {
            val s = String(Base64.decode(t, Base64.DEFAULT), Charsets.UTF_8)
            if (s.any { it == '\uFFFD' }) t else s
        } catch (e: Exception) { t }
    }

    fun liveUrl(id: String, ext: String = "m3u8") = "$server/live/${enc(user)}/${enc(pass)}/$id.$ext"
    fun movieUrl(id: String, ext: String) = "$server/movie/${enc(user)}/${enc(pass)}/$id.$ext"
    fun episodeUrl(id: String, ext: String) = "$server/series/${enc(user)}/${enc(pass)}/$id.$ext"
}

fun normalizeServer(raw: String): String {
    var s = raw.trim()
    if (s.isEmpty()) return s
    if (!s.startsWith("http://") && !s.startsWith("https://")) s = "http://$s"
    s = s.substringBefore("/player_api.php").substringBefore("/c/").trimEnd('/')
    return s
}
