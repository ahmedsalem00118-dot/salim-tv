package com.salimtv.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 2.35: long-press OK on a category or item = move mode. Up/Down moves it, OK saves, hold OK sends it to the top, Back cancels. */
object MoveMode {
    var active by mutableStateOf(false)
    var key = ""
    var itemId by mutableStateOf("")
    var tick by mutableStateOf(0)
    private var ids: List<String> = emptyList()
    private var defaults: List<String> = emptyList()
    private var cols = 1
    private var snapshot: List<String>? = null
    private var pressed = false

    fun isMoving(orderKey: String, id: String) = active && key == orderKey && itemId == id

    fun start(orderKey: String, shown: List<String>, id: String, defaultIds: List<String>, columns: Int = 1) {
        if (active || shown.size < 2) return
        key = orderKey; ids = shown; itemId = id; defaults = defaultIds; cols = columns.coerceAtLeast(1)
        snapshot = App.order[orderKey]; pressed = false
        active = true; tick++
    }

    private fun setPos(to: Int) {
        val l = ids.toMutableList(); val i = l.indexOf(itemId); if (i < 0) return
        val t = to.coerceIn(0, l.size - 1); if (t == i) return
        l.removeAt(i); l.add(t, itemId)
        ids = l; App.order[key] = l; tick++
    }
    private fun moveBy(d: Int) { val i = ids.indexOf(itemId); if (i >= 0) setPos(i + d) }

    private fun commit() { App.store.saveOrder(App.order); active = false; tick++ }
    fun cancel() {
        if (!active) return
        val s = snapshot
        if (s == null) App.order.remove(key) else App.order[key] = s
        active = false; tick++
    }

    /** Called first for every key (root preview handler). Returns true when it consumed the key. */
    fun onKey(e: KeyEvent): Boolean {
        if (!active) return false
        val k = e.key
        val down = e.type == KeyEventType.KeyDown
        val up = e.type == KeyEventType.KeyUp
        if (k == Key.Back) { if (down) cancel(); return true }
        if (k == Key.Enter || k == Key.NumPadEnter || k == Key.DirectionCenter) {
            if (down) {
                val rc = e.nativeKeyEvent.repeatCount
                if (rc == 0) pressed = true
                else if (pressed) { pressed = false; setPos(0) }   // hold OK: to the top
            } else if (up) { if (pressed) { pressed = false; commit() } }
            return true
        }
        val rtl = App.lang.value == "ar"
        val step = when (k) {
            Key.DirectionUp -> -cols
            Key.DirectionDown -> cols
            Key.DirectionLeft -> if (cols > 1) (if (rtl) 1 else -1) else 0
            Key.DirectionRight -> if (cols > 1) (if (rtl) -1 else 1) else 0
            else -> null
        }
        if (step != null) { if (down && step != 0) moveBy(step); return true }
        if (k == Key.Menu || k == Key.Info) {   // back to the default order for this list
            if (down) { ids = defaults; App.order.remove(key); tick++ }
            return true
        }
        return false
    }
}

/** Long-press OK (held, repeatCount >= 1) triggers onLong and swallows the click that would follow. */
@Composable
fun Modifier.longPressOk(onLong: (() -> Unit)?): Modifier {
    if (onLong == null) return this
    var fired by remember { mutableStateOf(false) }
    return this.onPreviewKeyEvent { e ->
        val ok = e.key == Key.Enter || e.key == Key.NumPadEnter || e.key == Key.DirectionCenter
        if (!ok) return@onPreviewKeyEvent false
        if (e.type == KeyEventType.KeyDown) {
            if (e.nativeKeyEvent.repeatCount == 0) fired = false
            if (fired) return@onPreviewKeyEvent true
            if (e.nativeKeyEvent.repeatCount >= 1) { fired = true; onLong(); true } else false
        } else if (e.type == KeyEventType.KeyUp) { if (fired) { fired = false; true } else false } else false
    }
}

@Composable
fun MoveHint() {
    if (!MoveMode.active) return
    BackHandler(true) { MoveMode.cancel() }
    Box(Modifier.fillMaxSize().padding(bottom = 18.dp), contentAlignment = Alignment.BottomCenter) {
        Row(
            Modifier.background(Color(0xEB140E0B), RoundedCornerShape(30.dp)).border(1.dp, Color(0xFFBF9366), RoundedCornerShape(30.dp)).padding(horizontal = 22.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            Text("▲▼ " + tr("تحريك", "Move"), color = Color(0xFFE6C3A0), fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("OK " + tr("تثبيت", "Save"), color = Color(0xFFE6C3A0), fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("OK " + tr("مطولا: لأول القائمة", "hold: to top"), color = Color(0xFFE6C3A0), fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(tr("رجوع إلغاء", "Back cancels"), color = Color(0xFFE6C3A0), fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    }
}
