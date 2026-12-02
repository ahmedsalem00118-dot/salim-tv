package com.salimtv.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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

@Composable
fun ArrangeOverlay(req: ArrangeReq) {
    BackHandler { App.arrange = null }
    val labels = remember(req) { req.entries.toMap() }
    val shown = App.applyOrder(req.key, req.entries.map { it.first }) { it }
    Box(
        Modifier.fillMaxSize().background(Color(0xF02B211C)).pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.widthIn(max = 520.dp).fillMaxWidth().fillMaxHeight(0.9f).padding(12.dp)
                .clip(RoundedCornerShape(22.dp)).background(CardBg).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("↕ " + req.title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Btn(tr("تم", "Done"), "arrange-" + req.key, "done", autoFocus = true) { App.arrange = null }
                Btn(tr("الترتيب الافتراضي", "Reset to default"), "arrange-" + req.key, "reset") { App.resetOrder(req.key) }
            }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(shown, key = { _, id -> id }) { i, id ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(ChipBg).padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("${i + 1}", color = Gold, fontSize = 15.sp, modifier = Modifier.width(28.dp))
                        Text(labels[id] ?: id, color = Color.White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Btn(tr("أول", "Top"), "arrange-" + req.key, "top-$id") { App.moveTo(req.key, shown, i, 0) }
                        Btn("▲", "arrange-" + req.key, "up-$id") { App.moveOrder(req.key, shown, i, -1) }
                        Btn("▼", "arrange-" + req.key, "down-$id") { App.moveOrder(req.key, shown, i, 1) }
                        Btn(tr("آخر", "End"), "arrange-" + req.key, "end-$id") { App.moveTo(req.key, shown, i, shown.size) }
                    }
                }
            }
        }
    }
}
