package com.kharcha.app.ui.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kharcha.app.AppContainer
import com.kharcha.app.BuildConfig
import com.kharcha.app.capture.PaymentNotificationListener
import com.kharcha.app.capture.SmsInbox
import com.kharcha.app.capture.SmsSync
import com.kharcha.app.data.Settings as AppSettings
import com.kharcha.app.data.ThemeMode
import com.kharcha.app.domain.Money
import com.kharcha.app.ui.components.KCard
import com.kharcha.app.ui.components.KChip
import com.kharcha.app.ui.components.KProgress
import com.kharcha.app.ui.components.PrimaryButton
import com.kharcha.app.ui.theme.K
import com.kharcha.app.ui.theme.KType
import com.kharcha.app.update.CheckResult
import com.kharcha.app.update.InstallState
import com.kharcha.app.update.UpdateInstaller
import com.kharcha.app.update.Updates
import com.kharcha.app.util.CsvExport
import com.kharcha.app.util.Months
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZonedDateTime

@Composable
fun SettingsScreen(c: AppContainer, onBack: () -> Unit, onReview: () -> Unit, onOpenPayees: () -> Unit, updatesFirst: Boolean = false) {
    val k = K.c
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = c.prefs.settings.collectAsStateWithLifecycle(AppSettings()).value
    val accounts = c.db.txn().observeAccounts().collectAsStateWithLifecycle(emptyList()).value
    val reviewCount = c.db.review().observeCount().collectAsStateWithLifecycle(0).value

    var sms by remember { mutableStateOf(SmsInbox.hasPermission(context)) }
    var listener by remember { mutableStateOf(PaymentNotificationListener.isEnabled(context)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) { sms = SmsInbox.hasPermission(context); listener = PaymentNotificationListener.isEnabled(context) }
        }
        lifecycle.addObserver(obs); onDispose { lifecycle.removeObserver(obs) }
    }
    val smsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { sms = SmsInbox.hasPermission(context) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        // Not this screen's scope: with app lock on, coming back from the file picker removes the screen.
        val app = context.applicationContext
        if (uri != null) c.appScope.launch {
            val n = runCatching { CsvExport.write(app, c, uri) }.getOrNull()
            val message = if (n != null) "Exported $n transaction${if (n == 1) "" else "s"}" else "Export failed. The file isn't complete, please try again."
            withContext(Dispatchers.Main) { Toast.makeText(app, message, Toast.LENGTH_LONG).show() }
        }
    }
    var scanning by remember { mutableStateOf(false) }
    var confirmWipe by remember { mutableStateOf(false) }
    var showKeepAlive by remember { mutableStateOf(false) }
    var rescanMonths by remember { mutableStateOf<Int?>(null) }

    LazyColumn(Modifier.fillMaxSize().background(k.bg), contentPadding = PaddingValues(bottom = 32.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 20.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = k.ink) }
                Text("Settings", style = KType.title, color = k.ink)
            }
        }

        // Arriving from the update card or notification: show that section first.
        if (updatesFirst) item(key = "updates") { UpdatesSection(c, settings) }

        item { Group("Where transactions come from") }
        item {
            KCard(Modifier.padding(horizontal = 20.dp), padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                StatusRow(
                    "Bank SMS", if (sms) "Reading new bank messages as they arrive" else "Off: allow SMS access to track automatically", sms,
                    action = if (sms) null else "Allow",
                ) { smsLauncher.launch(arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)) }
                HorizontalDivider(color = k.line)
                StatusRow(
                    "Payment-app alerts", if (listener) "GPay, PhonePe, Paytm and bank apps: catches payments with no SMS" else "Off: small UPI payments without an SMS will be missed", listener,
                    action = if (listener) "Manage" else "Turn on",
                ) { runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } }
                if (!listener && Build.VERSION.SDK_INT >= 33) {
                    Text(
                        "Blocked as a “restricted setting”? Open App info › ⋮ › Allow restricted settings, then try again.",
                        style = KType.tiny, color = k.muted, modifier = Modifier.padding(bottom = 4.dp),
                    )
                    TextButton(onClick = { openAppInfo(context) }) { Text("Open App info", style = KType.smallM, color = k.green) }
                }
            }
        }
        item {
            KCard(Modifier.padding(horizontal = 20.dp).padding(top = 10.dp), padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                LinkRow("Scan inbox again", if (scanning) "Scanning…" else "Finds anything missed. Duplicates are skipped.") { if (sms && !scanning) rescanMonths = 6 }
                HorizontalDivider(color = k.line)
                LinkRow("Name your payees", "Give UPI IDs a real name once; past and future payments update", onClick = onOpenPayees)
                HorizontalDivider(color = k.line)
                LinkRow("Needs review", if (reviewCount == 0) "Nothing waiting" else "$reviewCount bank message${if (reviewCount > 1) "s" else ""} we couldn't fully read", onClick = onReview)
                HorizontalDivider(color = k.line)
                LinkRow("Keep Kharcha running", "Stop your phone's battery saver from blocking new SMS", trailing = if (showKeepAlive) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown) { showKeepAlive = !showKeepAlive }
                if (showKeepAlive) KeepAliveGuide(context)
            }
        }

        if (accounts.isNotEmpty()) {
            item { Group("Accounts and cards") }
            item {
                KCard(Modifier.padding(horizontal = 20.dp), padding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
                    accounts.forEachIndexed { i, a ->
                        if (i > 0) HorizontalDivider(color = k.line)
                        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${a.bank ?: "Account"} ••${a.last4}", style = KType.smallM, color = k.ink)
                                Text("${a.channel.label} · ${a.count} transaction${if (a.count == 1) "" else "s"} · last ${Months.dayHeader(Months.date(a.timestamp))}", style = KType.tiny, color = k.muted)
                            }
                            a.balancePaise?.let { Text(Money.format(it, smartDecimals = true), style = KType.amount, color = k.ink) }
                        }
                    }
                    Text("Balances are from the latest bank SMS.", style = KType.tiny, color = k.muted, modifier = Modifier.padding(vertical = 8.dp))
                }
            }
        }

        item { Group("Look and security") }
        item {
            KCard(Modifier.padding(horizontal = 20.dp), padding = PaddingValues(16.dp)) {
                Text("Theme", style = KType.smallM, color = k.ink)
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(ThemeMode.SYSTEM to "System", ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark").forEach { (m, l) ->
                        KChip(l, settings.theme == m, onClick = { scope.launch { c.prefs.setTheme(m) } })
                    }
                }
                val canLock = remember { BiometricManager.from(context).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS }
                ToggleRow("App lock", if (canLock) "Ask for fingerprint, face or screen lock when opening" else "Set up a screen lock on your phone first", settings.appLock, enabled = canLock) {
                    scope.launch { c.prefs.setAppLock(it) }
                }
            }
        }

        item { Group("Notifications") }
        item {
            KCard(Modifier.padding(horizontal = 20.dp), padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                val needPerm = Build.VERSION.SDK_INT >= 33 &&
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
                ToggleRow("New transaction", "A quiet note each time a payment is recorded, tap to recategorise", settings.txnAlerts) {
                    if (it && needPerm) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    scope.launch { c.prefs.setTxnAlerts(it) }
                }
                HorizontalDivider(color = k.line)
                ToggleRow("Budget alerts", "At 80% and 100% of a budget", settings.budgetAlerts) {
                    if (it && needPerm) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    scope.launch { c.prefs.setBudgetAlerts(it) }
                }
            }
        }

        item { Group("Your data") }
        item {
            KCard(Modifier.padding(horizontal = 20.dp), padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                LinkRow("Export to CSV", "Save every transaction to a file you choose") { exportLauncher.launch("kharcha-${LocalDate.now()}.csv") }
                HorizontalDivider(color = k.line)
                LinkRow("Load sample data", "Six months of example transactions, clearly marked") {
                    scope.launch {
                        val n = c.repository.loadDemo()
                        Toast.makeText(context, "Added $n sample transactions", Toast.LENGTH_SHORT).show()
                    }
                }
                HorizontalDivider(color = k.line)
                LinkRow("Remove sample data", "Keeps your real transactions") { scope.launch { c.repository.removeDemo() } }
                HorizontalDivider(color = k.line)
                LinkRow("Delete everything", "Transactions, budgets and learned categories", danger = true) { confirmWipe = true }
            }
        }
        if (!updatesFirst) item(key = "updates") { UpdatesSection(c, settings) }
        item {
            Column(Modifier.padding(horizontal = 24.dp).padding(top = 22.dp)) {
                Text("Private by design", style = KType.smallM, color = k.ink)
                Text(
                    "Your messages and spending never leave this phone. The only time Kharcha goes online is to check GitHub for app updates — and only if you allow it. It's excluded from cloud backups too.",
                    style = KType.small, color = k.muted, modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }

    rescanMonths?.let { current ->
        AlertDialog(
            onDismissRequest = { rescanMonths = null }, containerColor = k.surface,
            title = { Text("Scan how far back?", style = KType.section) },
            text = {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf(1, 3, 6, 12, 24)) { m -> KChip(if (m < 12) "$m mo" else "${m / 12} yr", current == m, onClick = { rescanMonths = m }) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val m = current; rescanMonths = null; scanning = true
                    scope.launch {
                        val since = ZonedDateTime.now(Months.zone).minusMonths(m.toLong()).toInstant().toEpochMilli()
                        val r = SmsSync.run(context, sinceOverride = since)
                        scanning = false
                        Toast.makeText(context, "Scanned ${r.scanned} bank messages, added ${r.added} new", Toast.LENGTH_LONG).show()
                    }
                }) { Text("Scan", color = k.ink) }
            },
            dismissButton = { TextButton(onClick = { rescanMonths = null }) { Text("Cancel", color = k.muted) } },
        )
    }
    if (confirmWipe) {
        AlertDialog(
            onDismissRequest = { confirmWipe = false }, containerColor = k.surface,
            title = { Text("Delete everything?", style = KType.section) },
            text = { Text("All transactions, budgets and learned categories are removed from this phone. Your settings stay as they are. Your SMS inbox is not touched, so you can scan it again later.", style = KType.small) },
            confirmButton = { TextButton(onClick = { confirmWipe = false; scope.launch { c.repository.wipeAll() } }) { Text("Delete", color = k.warn) } },
            dismissButton = { TextButton(onClick = { confirmWipe = false }) { Text("Cancel", color = k.ink) } },
        )
    }
}

@Composable
private fun UpdatesSection(c: AppContainer, settings: AppSettings) {
    val k = K.c
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val install = UpdateInstaller.state.collectAsStateWithLifecycle().value
    var checking by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var askPermission by remember { mutableStateOf(false) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val update = settings.update
    // Picks up a download that is still waiting for Android's install prompt.
    LaunchedEffect(Unit) { UpdateInstaller.restore(context) }

    Column {
        Group("App updates")
        KCard(Modifier.padding(horizontal = 20.dp), padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            Text("Version ${BuildConfig.VERSION_NAME}", style = KType.smallM, color = k.ink, modifier = Modifier.padding(vertical = 14.dp))
            HorizontalDivider(color = k.line)
            ToggleRow(
                "Check for updates automatically", "Once a day, only asks GitHub for the latest version. No personal data is sent.",
                settings.autoUpdateCheck, enabled = !BuildConfig.DEBUG,
            ) { on ->
                if (on && Build.VERSION.SDK_INT >= 33 &&
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
                ) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                scope.launch {
                    c.prefs.setAutoUpdateCheck(on)
                    Updates.schedule(context.applicationContext, on)
                }
            }
            HorizontalDivider(color = k.line)
            LinkRow(
                "Check for updates now",
                when {
                    checking -> "Checking…"
                    status != null -> status.orEmpty()
                    update != null -> "Version ${update.version} is available"
                    else -> "Asks GitHub for the latest version"
                },
            ) {
                if (!checking) {
                    checking = true
                    scope.launch {
                        status = when (val r = Updates.check(c)) {
                            is CheckResult.Available -> "Version ${r.info.version} is available"
                            CheckResult.UpToDate -> "You're on the latest version"
                            is CheckResult.Error -> r.msg
                        }
                        checking = false
                    }
                }
            }
            if (update != null) {
                HorizontalDivider(color = k.line)
                Column(Modifier.padding(vertical = 14.dp)) {
                    Text("What's new in ${update.version}", style = KType.smallM, color = k.ink)
                    if (update.notes.isNotBlank()) {
                        Text(update.notes, style = KType.small, color = k.muted, maxLines = 6, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                    }
                    Spacer(Modifier.height(12.dp))
                    when (install) {
                        is InstallState.Downloading -> {
                            Text("Downloading… ${install.pct}%", style = KType.small, color = k.muted, modifier = Modifier.padding(bottom = 8.dp))
                            KProgress(install.pct / 100f, k.green)
                        }
                        is InstallState.Installing -> {
                            val confirm = install.confirm
                            if (confirm == null) Text("Installing…", style = KType.small, color = k.muted)
                            else PrimaryButton("Continue installing", { runCatching { context.startActivity(confirm) } })
                        }
                        else -> {
                            if (install is InstallState.Failed) {
                                Text(install.msg, style = KType.small, color = k.warn, modifier = Modifier.padding(bottom = 8.dp))
                            }
                            PrimaryButton("Download & install", {
                                if (context.packageManager.canRequestPackageInstalls()) UpdateInstaller.start(context, update)
                                else askPermission = true
                            })
                        }
                    }
                    Text("Your transactions and settings stay on this phone when you update.", style = KType.tiny, color = k.muted, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
    }

    if (askPermission) {
        AlertDialog(
            onDismissRequest = { askPermission = false }, containerColor = k.surface,
            title = { Text("Allow Kharcha to install updates", style = KType.section) },
            text = { Text("Android needs your permission before an app can install its own update. Turn on “Allow from this source”, come back, and tap Download & install again.", style = KType.small) },
            confirmButton = {
                TextButton(onClick = { askPermission = false; runCatching { context.startActivity(UpdateInstaller.permissionIntent(context)) } }) {
                    Text("Open settings", color = k.ink)
                }
            },
            dismissButton = { TextButton(onClick = { askPermission = false }) { Text("Cancel", color = k.muted) } },
        )
    }
}

private fun openAppInfo(context: Context) = runCatching {
    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
}

@Composable
private fun KeepAliveGuide(context: Context) {
    val k = K.c
    val maker = Build.MANUFACTURER.lowercase()
    val tip = when {
        "xiaomi" in maker || "redmi" in maker || "poco" in maker -> "Xiaomi / Redmi / POCO: App info › Autostart: on, and Battery saver › No restrictions."
        "oppo" in maker || "realme" in maker || "oneplus" in maker -> "Oppo / Realme / OnePlus: App info › Battery usage › Allow background activity and Allow auto launch."
        "vivo" in maker || "iqoo" in maker -> "Vivo / iQOO: Settings › Battery › Background power consumption › Kharcha: allow. Also enable Autostart."
        "samsung" in maker -> "Samsung: App info › Battery › Unrestricted, and make sure Kharcha isn't in Sleeping apps."
        "huawei" in maker || "honor" in maker -> "Huawei / Honor: App launch › Kharcha › Manage manually, enable all three switches."
        else -> "App info › Battery › Unrestricted (or “Don't optimise”)."
    }
    Column(Modifier.padding(bottom = 12.dp)) {
        Text(
            "Kharcha uses almost no battery: it only wakes when an SMS or payment alert arrives, and re-checks the inbox twice a day. Some phones still block apps that aren't open. On your phone:",
            style = KType.small, color = k.muted,
        )
        Text(tip, style = KType.smallM, color = k.ink, modifier = Modifier.padding(top = 8.dp))
        Row(Modifier.padding(top = 4.dp)) {
            TextButton(onClick = { openAppInfo(context) }) { Text("Open App info", style = KType.smallM, color = k.green) }
            TextButton(onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } }) {
                Text("Battery settings", style = KType.smallM, color = k.green)
            }
        }
    }
}

@Composable
private fun Group(title: String) {
    Text(title, style = KType.smallM, color = K.c.muted, modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 10.dp))
}

@Composable
private fun StatusRow(title: String, body: String, on: Boolean, action: String?, onAction: () -> Unit) {
    val k = K.c
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(if (on) k.green else k.warn))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = KType.smallM, color = k.ink)
            Text(body, style = KType.small, color = k.muted)
        }
        if (action != null) TextButton(onClick = onAction) { Text(action, style = KType.smallM, color = k.green) }
    }
}

@Composable
private fun LinkRow(title: String, body: String, danger: Boolean = false, trailing: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: () -> Unit) {
    val k = K.c
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 60.dp).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = KType.smallM, color = if (danger) k.warn else k.ink)
            Text(body, style = KType.small, color = k.muted)
        }
        if (trailing != null) Icon(trailing, null, tint = k.muted)
    }
}

@Composable
private fun ToggleRow(title: String, body: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val k = K.c
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = KType.smallM, color = if (enabled) k.ink else k.muted)
            Text(body, style = KType.small, color = k.muted)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked, onCheckedChange = onChange, enabled = enabled,
            colors = SwitchDefaults.colors(checkedTrackColor = k.green, checkedThumbColor = Color.White, uncheckedTrackColor = k.track, uncheckedBorderColor = k.line, uncheckedThumbColor = k.muted),
        )
    }
}
