package com.salimtv.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class CatRow(val kind: String, val id: String, val name: String)

@Composable
fun LockedCategoriesOverlay() {
    val api = App.api
    BackHandler { App.lockScreen = false }
    val rows by produceState<Result<List<CatRow>>?>(null) {
        value = runCatching {
            withContext(Dispatchers.IO) {
                listOf("live", "vod", "series").flatMap { k ->
                    arabicFirst(api!!.categories(k)) { it.name }.map { CatRow(k, it.id, it.name) }
                }
            }
        }
    }
    var review by remember { mutableStateOf<List<CatRow>?>(null) }
    val picked = remember { mutableStateListOf<String>() }
    var none by remember { mutableStateOf(false) }

    Box(
        Modifier.fillMaxSize().background(Color(0xF02B211C)).pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().fillMaxHeight(0.92f).padding(12.dp)
                .clip(RoundedCornerShape(22.dp)).background(CardBg).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("🔒 " + tr("التصنيفات المقفولة", "Locked categories"), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            val r = rows
            val list = r?.getOrNull()
            val rv = review
            if (rv != null) {
                Text(tr("راجع التصنيفات اللي اتعرفت كأنها للكبار، وشيل علامة أي تصنيف مش عايز تقفله:", "Review the categories detected as adult. Untick any you do not want to lock:"), color = Color.Gray, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Btn(tr("قفل المحدد (${picked.size})", "Lock selected (${picked.size})"), "lockscr", "apply", autoFocus = true) {
                        rv.filter { picked.contains(it.kind + ":" + it.id) }.forEach {
                            if (!App.isLocked("cat:${it.kind}:${it.id}")) App.toggleLock("cat:${it.kind}:${it.id}")
                        }
                        review = null
                    }
                    Btn(tr("إلغاء", "Cancel"), "lockscr", "cancel-review") { review = null }
                }
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(rv.size, key = { rv[it].kind + ":" + rv[it].id }) { i ->
                        val c = rv[i]; val k = c.kind + ":" + c.id
                        CatLine(c, picked.contains(k), "lockscr-review") { if (picked.contains(k)) picked.remove(k) else picked.add(k) }
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Btn(tr("تم", "Done"), "lockscr", "done", autoFocus = true) { App.lockScreen = false }
                    Btn(tr("🔒 اقفل تصنيفات الكبار", "🔒 Lock adult categories"), "lockscr", "detect") {
                        val found = list.orEmpty().filter { looksAdult(it.name) && !App.isLocked("cat:${it.kind}:${it.id}") }
                        none = found.isEmpty()
                        if (found.isNotEmpty()) { picked.clear(); picked.addAll(found.map { it.kind + ":" + it.id }); review = found }
                    }
                }
                if (none) Text(tr("مفيش تصنيفات جديدة اتعرفت كأنها للكبار.", "No new adult categories were detected."), color = Color.Gray, fontSize = 13.sp)
                when {
                    r == null -> androidx.compose.material3.CircularProgressIndicator(color = Color.White)
                    list == null -> Text(tr("تعذر تحميل التصنيفات", "Could not load categories"), color = Color(0xFFDF9A94))
                    else -> LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(list.size, key = { list[it].kind + ":" + list[it].id }) { i ->
                            val c = list[i]
                            val head = i == 0 || list[i - 1].kind != c.kind
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (head) Text(
                                    when (c.kind) { "live" -> tr("مباشر", "Live"); "vod" -> tr("أفلام", "Movies"); else -> tr("مسلسلات", "Series") },
                                    color = Gold, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp)
                                )
                                val key = "cat:${c.kind}:${c.id}"
                                CatLine(c, App.isLocked(key), "lockscr") { App.toggleLock(key) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CatLine(c: CatRow, on: Boolean, screen: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().tvClick(screen, c.kind + c.id, onClick = onClick).background(ChipBg).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Glyph(if (on) "lock" else "unlock", Color.White, 18.dp)
        Text(c.name, color = Color.White, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    }
}
