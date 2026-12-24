package com.kharcha.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.kharcha.app.capture.PaymentNotificationListener
import com.kharcha.app.capture.SmsInbox
import com.kharcha.app.capture.SmsSync
import com.kharcha.app.data.Settings
import com.kharcha.app.data.ThemeMode
import com.kharcha.app.domain.Category
import com.kharcha.app.ui.activity.ActivityScreen
import com.kharcha.app.ui.activity.ActivityViewModel
import com.kharcha.app.ui.budgets.BudgetsScreen
import com.kharcha.app.ui.budgets.BudgetsViewModel
import com.kharcha.app.ui.components.PrimaryButton
import com.kharcha.app.ui.home.HomeScreen
import com.kharcha.app.ui.home.HomeViewModel
import com.kharcha.app.ui.insights.InsightsScreen
import com.kharcha.app.ui.insights.InsightsViewModel
import com.kharcha.app.ui.onboarding.Logo
import com.kharcha.app.ui.onboarding.OnboardingScreen
import com.kharcha.app.ui.payees.PayeesScreen
import com.kharcha.app.ui.review.ReviewScreen
import com.kharcha.app.ui.settings.SettingsScreen
import com.kharcha.app.ui.theme.K
import com.kharcha.app.ui.theme.KType
import com.kharcha.app.ui.theme.KharchaTheme
import com.kharcha.app.ui.txn.AddTxnSheet
import com.kharcha.app.ui.txn.TxnSheet
import com.kharcha.app.update.Updates
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {

    private val openTxn = MutableStateFlow<Long?>(null)
    private val openUpdates = MutableStateFlow(false)
    private val locked = MutableStateFlow(true)
    private var settings: Settings? = null

    private val processObserver = object : DefaultLifecycleObserver {
        override fun onStop(owner: LifecycleOwner) { locked.value = true }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        val c = (application as KharchaApp).container
        splash.setKeepOnScreenCondition { settings == null }
        if (savedInstanceState == null) handleIntent(intent)
        ProcessLifecycleOwner.get().lifecycle.addObserver(processObserver)

        setContent {
            val s by c.prefs.settings.collectAsStateWithLifecycle(initialValue = null)
            settings = s
            LaunchedEffect(s?.appLock) {
                if (s?.appLock == true) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            }
            val current = s ?: return@setContent
            KharchaTheme(current.theme) {
                val isLocked by locked.collectAsStateWithLifecycle()
                when {
                    !current.onboarded -> OnboardingScreen(c, onDone = { locked.value = false })
                    current.appLock && isLocked -> LockScreen(onUnlock = ::authenticate)
                    else -> AppRoot(c, openTxn, openUpdates)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val c = (application as KharchaApp).container
        c.refreshMonth()
        // Cheap catch-up on every open: only reads SMS newer than the last one processed.
        c.appScope.launch {
            val s = c.prefs.current()
            if (!s.appLock) locked.value = false
            if (s.onboarded && SmsInbox.hasPermission(this@MainActivity)) {
                runCatching { c.repository.reprocessIfNeeded() }
                SmsSync.run(this@MainActivity)
                SmsSync.schedule(this@MainActivity)
            }
            PaymentNotificationListener.ensureBound(this@MainActivity)
        }
        c.appScope.launch { runCatching { Updates.onAppOpen(applicationContext, c) } }
    }

    override fun onResume() {
        super.onResume()
        if (settings?.appLock == true && locked.value) authenticate()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onDestroy() {
        ProcessLifecycleOwner.get().lifecycle.removeObserver(processObserver)
        super.onDestroy()
    }

    private fun handleIntent(intent: Intent?) {
        val id = intent?.getLongExtra(EXTRA_TXN, -1L) ?: -1L
        if (id > 0) openTxn.value = id
        if (intent?.getBooleanExtra(EXTRA_UPDATES, false) == true) openUpdates.value = true
    }

    private var prompting = false
    private fun authenticate() {
        if (prompting) return
        prompting = true
        val prompt = BiometricPrompt(
            this, ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { prompting = false; locked.value = false }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    prompting = false
                    if (errorCode == BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL || errorCode == BiometricPrompt.ERROR_HW_NOT_PRESENT
                    ) {
                        val c = (application as KharchaApp).container
                        c.appScope.launch { c.prefs.setAppLock(false) }
                        locked.value = false
                    }
                }
            },
        )
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("Unlock Kharcha")
                .setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
                .build(),
        )
    }

    companion object {
        const val EXTRA_TXN = "txn_id"
        const val EXTRA_UPDATES = "open_updates"
    }
}

@Composable
private fun LockScreen(onUnlock: () -> Unit) {
    val k = K.c
    Column(
        Modifier.fillMaxSize().background(k.bg).windowInsetsPadding(WindowInsets.systemBars).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Logo(64.dp)
        Text("Kharcha is locked", style = KType.title, color = k.ink, modifier = Modifier.padding(top = 20.dp))
        Text("Unlock to see your spending", style = KType.small, color = k.muted, modifier = Modifier.padding(top = 4.dp, bottom = 28.dp))
        PrimaryButton("Unlock", onUnlock)
    }
}

private enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    HOME("home", "Home", Icons.Rounded.Home),
    ACTIVITY("activity", "Activity", Icons.AutoMirrored.Rounded.FormatListBulleted),
    INSIGHTS("insights", "Insights", Icons.Rounded.BarChart),
    BUDGETS("budgets", "Budgets", Icons.Rounded.TrackChanges),
}

@Composable
private fun AppRoot(c: AppContainer, openTxn: MutableStateFlow<Long?>, openUpdates: MutableStateFlow<Boolean>) {
    val k = K.c
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route?.substringBefore('?')
    val tab = Tab.entries.firstOrNull { it.route == route }
    val txnId by openTxn.collectAsStateWithLifecycle()
    val wantsUpdates by openUpdates.collectAsStateWithLifecycle()
    val prefs by c.prefs.settings.collectAsStateWithLifecycle(initialValue = Settings())
    var adding by rememberSaveable { mutableStateOf(false) }
    var prefillPaise by rememberSaveable { mutableStateOf<Long?>(null) }
    var prefillNote by rememberSaveable { mutableStateOf<String?>(null) }
    var prefillAt by rememberSaveable { mutableStateOf<Long?>(null) }
    var reviewId by rememberSaveable { mutableStateOf<Long?>(null) }
    fun addBlank() { prefillPaise = null; prefillNote = null; prefillAt = null; reviewId = null; adding = true }
    val context = androidx.compose.ui.platform.LocalContext.current
    var hasSms by remember { mutableStateOf(SmsInbox.hasPermission(context)) }
    val smsLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions(),
    ) { res ->
        hasSms = SmsInbox.hasPermission(context)
        if (hasSms) c.appScope.launch { SmsSync.run(context, sinceOverride = java.time.ZonedDateTime.now().minusMonths(6).toInstant().toEpochMilli()); SmsSync.schedule(context) }
    }

    val openCaptureSettings: () -> Unit = {
        runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
    }

    Scaffold(
        containerColor = k.bg,
        contentWindowInsets = WindowInsets(0),
        bottomBar = { if (tab != null) BottomBar(tab) { t -> nav.switchTab(t.route) } },
        floatingActionButton = {
            if (tab == Tab.ACTIVITY) {
                FloatingActionButton(
                    onClick = ::addBlank, containerColor = k.inverse, contentColor = k.onInverse,
                    shape = RoundedCornerShape(20.dp),
                ) { Icon(Icons.Rounded.Add, "Add expense") }
            }
        },
    ) { inner ->
        val pad = PaddingValues(bottom = inner.calculateBottomPadding())
        NavHost(nav, startDestination = Tab.HOME.route, modifier = Modifier.fillMaxSize().background(k.bg).statusBarsPadding()) {
            composable(Tab.HOME.route) {
                HomeScreen(
                    vm = viewModel { HomeViewModel(c) }, hasSms = hasSms, contentPadding = pad,
                    onOpenTxn = { openTxn.value = it },
                    onSeeAll = { cat -> nav.switchTab("activity?cat=${cat?.name ?: ""}") },
                    onSearch = { nav.switchTab("activity?search=true") },
                    onSettings = { nav.navigate("settings") },
                    onReview = { nav.navigate("review") },
                    onBudgets = { nav.switchTab(Tab.BUDGETS.route) },
                    onGrantSms = { smsLauncher.launch(arrayOf(android.Manifest.permission.READ_SMS, android.Manifest.permission.RECEIVE_SMS)) },
                    onAdd = ::addBlank,
                    onOpenPayees = { nav.navigate("payees") },
                    onEnableCapture = openCaptureSettings,
                    update = prefs.update?.takeIf { it.build != prefs.dismissedUpdate },
                    onOpenUpdate = { nav.navigate("settings?updates=true") },
                    onDismissUpdate = { build -> c.appScope.launch { c.prefs.setDismissedUpdate(build) } },
                )
            }
            composable(
                "activity?cat={cat}&search={search}",
                arguments = listOf(
                    navArgument("cat") { type = NavType.StringType; defaultValue = "" },
                    navArgument("search") { type = NavType.BoolType; defaultValue = false },
                ),
            ) { e ->
                val vm = viewModel { ActivityViewModel(c) }
                val cat = e.arguments?.getString("cat").orEmpty()
                LaunchedEffect(cat) { vm.category.value = cat.takeIf { it.isNotBlank() }?.let { Category.of(it) } }
                ActivityScreen(vm, pad, focusSearch = e.arguments?.getBoolean("search") == true, onOpenTxn = { openTxn.value = it }, onReview = { nav.navigate("review") })
            }
            composable(Tab.INSIGHTS.route) { InsightsScreen(viewModel { InsightsViewModel(c) }, pad, onEnableCapture = openCaptureSettings) }
            composable(Tab.BUDGETS.route) { BudgetsScreen(viewModel { BudgetsViewModel(c) }, pad) }
            composable(
                "settings?updates={updates}",
                arguments = listOf(navArgument("updates") { type = NavType.BoolType; defaultValue = false }),
            ) { e ->
                Box(Modifier.navigationBarsPadding()) {
                    SettingsScreen(c, onBack = { nav.popBackStack() }, onReview = { nav.navigate("review") }, onOpenPayees = { nav.navigate("payees") }, updatesFirst = e.arguments?.getBoolean("updates") == true)
                }
            }
            composable("payees") { Box(Modifier.navigationBarsPadding()) { PayeesScreen(c, onBack = { nav.popBackStack() }) } }
            composable("review") {
                Box(Modifier.navigationBarsPadding()) {
                    ReviewScreen(c, onBack = { nav.popBackStack() }, onAddFrom = { r ->
                        prefillPaise = r.amountPaise; prefillNote = "From ${r.sender} SMS"; prefillAt = r.timestamp; reviewId = r.id; adding = true
                    })
                }
            }
        }
        // After NavHost, so the graph exists. Set by the "update available" notification.
        LaunchedEffect(wantsUpdates) {
            if (wantsUpdates) {
                openUpdates.value = false
                nav.navigate("settings?updates=true") { launchSingleTop = true }
            }
        }
    }

    txnId?.let { id -> TxnSheet(c, id, onDismiss = { openTxn.value = null }) }
    if (adding) {
        val fromReview = reviewId
        AddTxnSheet(
            c, onDismiss = { adding = false }, prefillPaise = prefillPaise, prefillNote = prefillNote, prefillAt = prefillAt,
            onSaved = { fromReview?.let { c.repository.dismissReview(it) } },
        )
    }
}

private fun NavHostController.switchTab(route: String) {
    // Home is the start destination. Navigating to it with restoreState would restore the
    // back stack saved under Home's id (i.e. the tab we just left), so the Home tab looked dead.
    // Popping back to it is the correct way home.
    if (route == Tab.HOME.route) {
        if (!popBackStack(graph.findStartDestination().id, inclusive = false)) navigate(route) { launchSingleTop = true }
        return
    }
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = !route.contains('?') }
        launchSingleTop = true
        restoreState = !route.contains('?')
    }
}

@Composable
private fun BottomBar(current: Tab, onSelect: (Tab) -> Unit) {
    val k = K.c
    Column(Modifier.background(k.surface)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(k.line))
        Row(Modifier.fillMaxWidth().navigationBarsPadding().height(72.dp), verticalAlignment = Alignment.CenterVertically) {
            Tab.entries.forEach { t ->
                val sel = t == current
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                        .semantics { selected = sel }
                        .clickable(role = Role.Tab) { onSelect(t) }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.size(width = 56.dp, height = 30.dp).clip(RoundedCornerShape(15.dp)).background(if (sel) k.inverse else androidx.compose.ui.graphics.Color.Transparent),
                        contentAlignment = Alignment.Center,
                    ) { Icon(t.icon, null, tint = if (sel) k.onInverse else k.muted, modifier = Modifier.size(22.dp)) }
                    Spacer(Modifier.height(4.dp))
                    Text(t.label, style = KType.tiny.copy(fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal), color = if (sel) k.ink else k.muted)
                }
            }
        }
    }
}
