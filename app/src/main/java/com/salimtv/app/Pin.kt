package com.salimtv.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun PinOverlay(flow: PinFlow) {
    var pin by remember(flow) { mutableStateOf("") }
    var pin2 by remember(flow) { mutableStateOf("") }
    var err by remember(flow) { mutableStateOf("") }
    val confirm = flow == PinFlow.Create || flow == PinFlow.ChangeNew
    val fr = remember(flow) { FocusRequester() }
    BackHandler { App.pinFlow = null; App.openAfterPin = false }
    LaunchedEffect(flow) { delay(200); runCatching { fr.requestFocus() } }

    fun submit() {
        when (flow) {
            PinFlow.Create, PinFlow.ChangeNew -> {
                if (pin.length < 4) err = tr("الرقم السري 4 أرقام على الأقل", "PIN must be at least 4 digits")
                else if (pin != pin2) err = tr("الرقمان غير متطابقين", "PINs do not match")
                else { App.setPin(pin); App.pinFlow = null; afterPin() }
            }
            else -> {
                val r = App.checkPin(pin)
                if (r == null) {
                    when (flow) {
                        PinFlow.Unlock -> { App.unlocked = true; App.pinFlow = null; afterPin() }
                        PinFlow.ChangeVerify -> App.pinFlow = PinFlow.ChangeNew
                        PinFlow.RemoveVerify -> { App.removePin(); App.pinFlow = null }
                        else -> App.pinFlow = null
                    }
                } else err = if (r == "wait") tr("محاولات كثيرة، انتظر 30 ثانية", "Too many tries, wait 30 seconds") else tr("الرقم السري غلط", "Wrong PIN")
            }
        }
    }

    val title = when (flow) {
        PinFlow.Create -> tr("اختر رقم سري", "Choose a PIN")
        PinFlow.Unlock -> tr("اكتب الرقم السري", "Enter PIN")
        PinFlow.ChangeVerify -> tr("اكتب الرقم السري الحالي", "Enter current PIN")
        PinFlow.ChangeNew -> tr("اختر رقم سري جديد", "Choose a new PIN")
        PinFlow.RemoveVerify -> tr("اكتب الرقم السري لحذفه", "Enter PIN to remove it")
    }
    Box(
        Modifier.fillMaxSize().background(Color(0xF02B211C)).pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.widthIn(max = 380.dp).fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(22.dp)).background(CardBg).padding(22.dp)
                .focusProperties { exit = { FocusRequester.Cancel } }.focusGroup(),
            verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("🔒 $title", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            OutlinedTextField(
                pin, { if (it.length <= 8 && it.all { c -> c.isDigit() }) pin = it },
                Modifier.fillMaxWidth().focusRequester(fr), singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                label = { Text("PIN") }
            )
            if (confirm) OutlinedTextField(
                pin2, { if (it.length <= 8 && it.all { c -> c.isDigit() }) pin2 = it },
                Modifier.fillMaxWidth(), singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                label = { Text(tr("أعد كتابة الرقم", "Repeat PIN")) }
            )
            if (err.isNotEmpty()) Text(err, color = Color(0xFFDF9A94))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Btn(tr("تأكيد", "OK"), "pin", "ok") { submit() }
                Btn(tr("إلغاء", "Cancel"), "pin", "cancel") { App.pinFlow = null; App.openAfterPin = false }
            }
        }
    }
}

private fun afterPin() {
    if (App.openAfterPin) { App.openAfterPin = false; App.lockScreen = true }
}
