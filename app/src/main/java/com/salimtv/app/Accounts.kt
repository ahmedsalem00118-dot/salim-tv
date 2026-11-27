package com.salimtv.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun hostOf(s: String) = s.removePrefix("http://").removePrefix("https://").trimEnd('/')

@Composable
fun AccountsOverlay() {
    BackHandler { App.showAccounts = false }
    var adding by remember { mutableStateOf(App.accounts.isEmpty()) }
    var server by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = Color.White, unfocusedTextColor = Color.White,
        focusedBorderColor = Gold, unfocusedBorderColor = Outline,
        focusedLabelColor = Gold, unfocusedLabelColor = Color.Gray, cursorColor = Gold
    )
    Box(
        Modifier.fillMaxSize().background(Color(0xE6000000)).pointerInput(Unit) { detectTapGestures { App.showAccounts = false } },
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxWidth(0.94f).heightIn(max = 640.dp)
                .background(Color(0xFF0B0C12), RoundedCornerShape(24.dp))
                .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(24.dp))
                .pointerInput(Unit) { detectTapGestures { } }
                .verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(40.dp).border(1.dp, Color(0xFF10B981), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    Text("+", color = Color(0xFF10B981), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                }
                Column(Modifier.weight(1f)) {
                    Text(tr("إدارة الحسابات", "Accounts"), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(tr("أضف أكتر من حساب Xtream وبدّل بينهم", "Add more than one Xtream account and switch between them"), color = Color.Gray, fontSize = 12.sp)
                }
                Text("✕", color = Color.White, fontSize = 20.sp, modifier = Modifier.tvClick("accounts", "close", shape = RoundedCornerShape(12.dp)) { App.showAccounts = false }.padding(10.dp))
            }
            App.accounts.toList().forEach { a ->
                val on = a.id == App.activeId
                Row(
                    Modifier.fillMaxWidth().background(if (on) Color(0xFF12313A) else Color(0xFF141418), RoundedCornerShape(14.dp))
                        .border(1.dp, if (on) Gold else Color(0x22FFFFFF), RoundedCornerShape(14.dp)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        Modifier.weight(1f).tvClick("accounts", "acc" + a.id, autoFocus = on, shape = RoundedCornerShape(14.dp)) {
                            if (!on) App.activate(a); App.showAccounts = false
                        }.padding(14.dp)
                    ) {
                        Text(a.user, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(hostOf(a.server), color = Color.Gray, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (on) Text(tr("نشط", "Active"), color = Gold, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 8.dp))
                    Text("🗑", fontSize = 18.sp, modifier = Modifier.tvClick("accounts", "del" + a.id, shape = RoundedCornerShape(12.dp)) {
                        App.removeAccount(a.id); if (App.accounts.isEmpty()) App.showAccounts = false
                    }.padding(12.dp))
                }
            }
            if (!adding) {
                Btn(tr("+ إضافة حساب", "+ Add account"), "accounts", "add") { adding = true }
            } else {
                val w = Modifier.fillMaxWidth()
                OutlinedTextField(server, { server = it }, w, singleLine = true, colors = fieldColors,
                    label = { Text(tr("رابط السيرفر (http://host:port)", "Server URL (http://host:port)")) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                OutlinedTextField(user, { user = it }, w, singleLine = true, colors = fieldColors, label = { Text(tr("اسم المستخدم", "Username")) })
                OutlinedTextField(pass, { pass = it }, w, singleLine = true, colors = fieldColors, label = { Text(tr("كلمة المرور", "Password")) },
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                if (error.isNotEmpty()) Text(error, color = Color(0xFFFF8A80))
                Btn(if (busy) tr("جاري التحقق...", "Checking...") else tr("اتصال وحفظ", "Connect and save"), "accounts", "connect") {
                    if (busy) return@Btn
                    val s = normalizeServer(server)
                    if (s.isEmpty() || user.isBlank() || pass.isEmpty()) { error = tr("املأ كل الحقول", "Fill all fields"); return@Btn }
                    busy = true; error = ""
                    scope.launch {
                        val api = Api(s, user.trim(), pass)
                        val r = runCatching { withContext(Dispatchers.IO) { api.login() } }
                        busy = false
                        if (r.isSuccess) { App.addAccount(s, user.trim(), pass); App.accountInfo = r.getOrDefault(""); App.showAccounts = false }
                        else error = tr("فشل الدخول: ", "Sign-in failed: ") + (r.exceptionOrNull()?.message ?: "")
                    }
                }
            }
        }
    }
}
