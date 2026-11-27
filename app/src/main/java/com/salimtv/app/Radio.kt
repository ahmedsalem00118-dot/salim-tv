package com.salimtv.app

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray

data class Station(val id: String, val ar: String, val en: String, val cat: String, val url: String)

fun loadStations(ctx: Context): List<Station> = try {
    val a = JSONArray(ctx.assets.open("radio.json").bufferedReader().use { it.readText() })
    (0 until a.length()).map { a.getJSONObject(it) }.map {
        Station(it.optString("id"), it.optString("ar"), it.optString("en").ifBlank { it.optString("ar") }, it.optString("cat"), it.optString("url"))
    }.filter { it.url.isNotBlank() }
} catch (e: Exception) { emptyList() }

fun radioCatName(c: String) = when (c) {
    "all" -> tr("الكل", "All")
    "quran" -> tr("القرآن الكريم", "Quran")
    "egypt" -> tr("مصر", "Egypt")
    "saudi" -> tr("السعودية", "Saudi Arabia")
    else -> c
}

fun Station.toItem() = Item("radio", id, if (App.lang.value == "ar") ar else en, null, url)

@Composable
fun RadioTab(onOpen: (Item) -> Unit) {
    val ctx = LocalContext.current
    val all = remember { loadStations(ctx) }
    var cat by remember { mutableStateOf("all") }
    val baseCats = remember(all) { all.map { it.cat }.distinct() }
    val cats = listOf("all") + App.applyOrder("cats:radio", baseCats) { it }
    var q by remember { mutableStateOf("") }
    val shown = remember(all, cat, q) { (if (cat == "all") all else all.filter { it.cat == cat }).filter { q.isBlank() || matchesSearch(it.ar, q) || matchesSearch(it.en, q) } }
    Column(Modifier.fillMaxSize()) {
        SearchBox(q, { q = it }, tr("ابحث في الراديو", "Search radio"))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(cats, key = { it }) { c ->
                Chip(radioCatName(c), c == cat, "radio-cat", c, accent = Color(0xFFC0392B)) { cat = c }
            }
            item {
                Chip(tr("↕ ترتيب التصنيفات", "↕ Reorder categories"), false, "radio-cat", "arrangebtn", accent = Color(0xFF5B6478)) {
                    App.arrange = ArrangeReq("cats:radio", tr("ترتيب التصنيفات", "Reorder categories"), baseCats.map { it to radioCatName(it) })
                }
            }
        }
        if (shown.isEmpty()) {
            Center { Text(tr("لا توجد محطات", "No stations"), color = Color.White) }
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown, key = { it.id }) { st ->
                val item = st.toItem()
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.weight(1f).tvClick("radio-list", st.id) { onOpen(item) }.background(CardBg).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(Modifier.size(40.dp).background(Color(0xFF5A1A14), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) { Text("📻", fontSize = 20.sp) }
                        Text(item.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Box(
                        Modifier.tvClick("radio-list", "fav" + st.id) { App.toggleFav(item) }.background(CardBg).padding(horizontal = 14.dp, vertical = 10.dp)
                    ) { Text(if (App.isFav(item)) "★" else "☆", color = Gold, fontSize = 22.sp) }
                }
            }
        }
    }
}
