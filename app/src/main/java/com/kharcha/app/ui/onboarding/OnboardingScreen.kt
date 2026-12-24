package com.kharcha.app.ui.onboarding

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.SouthEast
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kharcha.app.AppContainer
import com.kharcha.app.capture.PaymentNotificationListener
import com.kharcha.app.capture.SmsInbox
import com.kharcha.app.capture.SmsSync
import com.kharcha.app.domain.Money
import com.kharcha.app.ui.components.KChip
import com.kharcha.app.ui.components.PrimaryButton
import com.kharcha.app.ui.theme.Grotesk
import com.kharcha.app.ui.theme.K
import com.kharcha.app.ui.theme.KType
import kotlinx.coroutines.launch
import java.time.ZonedDateTime
import com.kharcha.app.util.Months

private enum class Step { WELCOME, PAYMENT_APPS, IMPORT }

@Composable
fun OnboardingScreen(c: AppContainer, onDone: () -> Unit) {
    var step by rememberSaveable { mutableStateOf(Step.WELCOME) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val smsPerms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res[Manifest.permission.READ_SMS] == true) step = Step.PAYMENT_APPS
    }
    val k = K.c
    Box(Modifier.fillMaxSize().background(k.bg).safeDrawingPadding()) {
        AnimatedContent(step, label = "onboarding") { s ->
            when (s) {
                Step.WELCOME -> Welcome(
                    onAllow = {
                        val perms = buildList {
                            add(Manifest.permission.READ_SMS); add(Manifest.permission.RECEIVE_SMS)
                            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        if (SmsInbox.hasPermission(context)) step = Step.PAYMENT_APPS else smsPerms.launch(perms.toTypedArray())
                    },
                    onSkip = { scope.launch { c.prefs.setOnboarded(true); onDone() } },
                )
                Step.PAYMENT_APPS -> PaymentApps(onNext = { step = Step.IMPORT })
                Step.IMPORT -> Import(c, onDone = { scope.launch { c.prefs.setOnboarded(true); onDone() } })
            }
        }
    }
}

@Composable
private fun Welcome(onAllow: () -> Unit, onSkip: () -> Unit) {
    val k = K.c
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Logo(36.dp)
            Spacer(Modifier.width(10.dp))
            Text("Kharcha", style = KType.section.copy(fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 20.sp), color = k.ink)
        }
        // Illustration: an SMS turning into a tidy transaction.
        Box(Modifier.fillMaxWidth().padding(top = 36.dp).height(172.dp)) {
            Column(
                Modifier.width(262.dp).clip(RoundedCornerShape(18.dp, 18.dp, 18.dp, 6.dp)).background(k.surface)
                    .border(1.dp, k.line, RoundedCornerShape(18.dp, 18.dp, 18.dp, 6.dp)).padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Text("AX-HDFCBK", style = KType.tiny.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp), color = k.faint)
                Text("Sent Rs.486.00 From HDFC Bank A/C *4821 To SWIGGY On 18/12/26…", style = KType.small, color = k.muted)
            }
            Icon(Icons.Rounded.SouthEast, null, tint = k.green, modifier = Modifier.offset(x = 120.dp, y = 84.dp).size(28.dp))
            Row(
                Modifier.align(Alignment.BottomEnd).width(214.dp).clip(RoundedCornerShape(18.dp)).background(k.inverse).padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(Color(0xFFE3713A)), contentAlignment = Alignment.Center) {
                    Text("Sw", style = KType.monogram.copy(fontSize = 14.sp), color = Color(0xFF15181A))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Swiggy", style = KType.smallM.copy(fontSize = 14.sp), color = k.onInverse)
                    Text("Food & dining", style = KType.tiny.copy(fontSize = 11.sp), color = k.onInverseMuted)
                }
                Text("−₹486", style = KType.amount, color = k.onInverse)
            }
        }
        Text(
            "Your bank already texts you every rupee.", style = KType.title.copy(fontSize = 34.sp, lineHeight = 38.sp, letterSpacing = (-1).sp),
            color = k.ink, modifier = Modifier.padding(top = 36.dp),
        )
        Text(
            "Kharcha turns those SMS into a clear monthly picture, with no manual entry and no bank login.",
            style = KType.body.copy(fontSize = 16.sp, lineHeight = 24.sp), color = k.muted, modifier = Modifier.padding(top = 12.dp),
        )
        Column(Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Promise(Icons.Rounded.Lock, "Never leaves your phone", "Your messages and spending are never uploaded. It only goes online for app updates, if you allow it.")
            Promise(Icons.Rounded.ChatBubbleOutline, "Only bank messages are read", "Personal chats and OTPs are skipped and never stored.")
        }
        Spacer(Modifier.weight(1f).heightIn(min = 28.dp))
        PrimaryButton("Allow SMS access", onAllow)
        TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth().padding(top = 6.dp).heightIn(min = 44.dp)) {
            Text("I'll add expenses myself", style = KType.smallM.copy(fontSize = 14.sp), color = k.muted)
        }
    }
}


@Composable
private fun Promise(icon: ImageVector, title: String, body: String) {
    val k = K.c
    Row(verticalAlignment = Alignment.Top) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(k.green.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = k.green, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, style = KType.section, color = k.ink)
            Text(body, style = KType.small, color = k.muted, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

@Composable
private fun PaymentApps(onNext: () -> Unit) {
    val k = K.c
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(PaymentNotificationListener.isEnabled(context)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) enabled = PaymentNotificationListener.isEnabled(context) }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp)) {
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(18.dp)).background(k.green.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.NotificationsActive, null, tint = k.green, modifier = Modifier.size(28.dp))
        }
        Text("Catch payments that never send an SMS", style = KType.title.copy(fontSize = 30.sp, lineHeight = 34.sp), color = k.ink, modifier = Modifier.padding(top = 24.dp))
        Text(
            "Many banks skip SMS for small UPI payments. Kharcha can also read the “Paid ₹40 to …” confirmations from Google Pay, PhonePe, Paytm, BHIM, CRED and bank apps, and merges them with the SMS so nothing is counted twice.",
            style = KType.body.copy(lineHeight = 23.sp), color = k.muted, modifier = Modifier.padding(top = 12.dp),
        )
        Text(
            "Only payment-app notifications are looked at. Messages from WhatsApp and other apps are ignored.",
            style = KType.small, color = k.muted, modifier = Modifier.padding(top = 12.dp),
        )
        if (Build.VERSION.SDK_INT >= 33 && !enabled) {
            Column(Modifier.padding(top = 20.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(k.surface2).padding(16.dp)) {
                Text("If Android says “Restricted setting”", style = KType.smallM, color = k.ink)
                Text(
                    "This happens with apps installed outside the Play Store. Open App info, tap ⋮ (top right) › Allow restricted settings, then come back and try again.",
                    style = KType.small, color = k.muted, modifier = Modifier.padding(top = 4.dp),
                )
                TextButton(onClick = {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }, modifier = Modifier.padding(top = 4.dp)) { Text("Open App info", color = k.green, style = KType.smallM) }
            }
        }
        Spacer(Modifier.weight(1f).heightIn(min = 28.dp))
        if (enabled) {
            Text("Payment-app capture is on.", style = KType.smallM, color = k.green, modifier = Modifier.padding(bottom = 12.dp))
            PrimaryButton("Continue", onNext)
        } else {
            PrimaryButton("Turn on payment-app capture", {
                runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            })
            TextButton(onClick = onNext, modifier = Modifier.fillMaxWidth().padding(top = 6.dp).heightIn(min = 44.dp)) {
                Text("Skip for now", style = KType.smallM.copy(fontSize = 14.sp), color = k.muted)
            }
        }
    }
}

@Composable
private fun Import(c: AppContainer, onDone: () -> Unit) {
    val k = K.c
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var months by rememberSaveable { mutableIntStateOf(6) }
    var running by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var result by remember { mutableStateOf<SmsSync.Result?>(null) }
    var spent by remember { mutableStateOf(0L) }
    LaunchedEffect(result) {
        if (result != null) {
            val (from, to) = Months.rangeOf(System.currentTimeMillis())
            spent = c.db.txn().sum(from, to, "DEBIT")
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp)) {
        Text(if (result == null) "How far back should we look?" else "You're all set", style = KType.title.copy(fontSize = 30.sp, lineHeight = 34.sp), color = k.ink, modifier = Modifier.padding(top = 24.dp))
        val r = result
        if (r == null) {
            Text("Older messages give better insights. Everything is processed on this phone in a few seconds.", style = KType.body, color = k.muted, modifier = Modifier.padding(top = 12.dp))
            Row(Modifier.padding(top = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(3, 6, 12, 24).forEach { m -> KChip(if (m < 12) "$m months" else "${m / 12} year${if (m > 12) "s" else ""}", months == m, onClick = { if (!running) months = m }) }
            }
            if (running) {
                LinearProgressIndicator(progress = { progress }, color = k.green, trackColor = k.track, modifier = Modifier.fillMaxWidth().padding(top = 28.dp))
                Text("Reading bank messages…", style = KType.small, color = k.muted, modifier = Modifier.padding(top = 8.dp))
            }
        } else {
            Text(
                "Found ${r.added} transactions in ${r.scanned} bank messages." + if (spent > 0) " You've spent ${Money.format(spent)} so far this month." else "",
                style = KType.body, color = k.muted, modifier = Modifier.padding(top = 12.dp),
            )
            Text(
                "New messages are picked up the moment they arrive. Tip: if you use a Xiaomi, Oppo, Vivo or Realme phone, allow Kharcha to auto-start (Settings › Keep Kharcha running).",
                style = KType.small, color = k.muted, modifier = Modifier.padding(top = 16.dp),
            )
        }
        Spacer(Modifier.weight(1f).heightIn(min = 28.dp))
        if (r == null) {
            PrimaryButton(if (running) "Importing…" else "Import", enabled = !running, onClick = {
                running = true
                scope.launch {
                    val since = ZonedDateTime.now(Months.zone).minusMonths(months.toLong()).toInstant().toEpochMilli()
                    result = SmsSync.run(context, sinceOverride = since) { done, total -> progress = if (total > 0) done.toFloat() / total else 1f }
                    SmsSync.schedule(context)
                    running = false
                }
            })
        } else {
            PrimaryButton("See my dashboard", onDone)
        }
    }
}

@Composable
fun Logo(size: androidx.compose.ui.unit.Dp) {
    val k = K.c
    androidx.compose.foundation.Canvas(Modifier.size(size)) {
        val s = this.size.minDimension
        drawRoundRect(k.inverse, cornerRadius = androidx.compose.ui.geometry.CornerRadius(s * 0.29f))
        val sw = s * 0.075f
        val p = androidx.compose.ui.graphics.Path().apply {
            moveTo(s * 0.3125f, s * 0.29f); lineTo(s * 0.3125f, s * 0.71f)
            moveTo(s * 0.3125f, s * 0.52f); lineTo(s * 0.52f, s * 0.29f)
            moveTo(s * 0.385f, s * 0.448f); lineTo(s * 0.5625f, s * 0.71f)
        }
        drawPath(p, k.onInverse, style = androidx.compose.ui.graphics.drawscope.Stroke(sw, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        drawCircle(Color(0xFF3CCB94), radius = s * 0.073f, center = androidx.compose.ui.geometry.Offset(s * 0.698f, s * 0.656f))
    }
}
