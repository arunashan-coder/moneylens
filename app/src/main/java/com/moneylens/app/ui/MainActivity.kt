package com.moneylens.app.ui

import android.os.Bundle
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import com.moneylens.app.ui.components.BrandMark
import com.moneylens.app.ui.components.Wordmark
import com.moneylens.app.ui.theme.LocalFin
import com.moneylens.app.ui.theme.MLIcons
import com.moneylens.app.ui.theme.Palette
import com.moneylens.app.ui.theme.ThemeMode
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.moneylens.app.ingest.Sync
import android.os.Build
import androidx.compose.runtime.CompositionLocalProvider
import com.moneylens.app.security.AppLock
import com.moneylens.app.security.AuthController
import com.moneylens.app.security.LocalAuth
import com.moneylens.app.security.LockScreen
import com.moneylens.app.security.PinDialog
import com.moneylens.app.security.SecuritySetupScreen
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.moneylens.app.ui.screens.AccountsScreen
import com.moneylens.app.ui.screens.AssistantScreen
import com.moneylens.app.ui.screens.DetailScreen
import com.moneylens.app.ui.screens.DiagnosticsScreen
import com.moneylens.app.ui.screens.HomeScreen
import com.moneylens.app.ui.screens.ImportScreen
import com.moneylens.app.ui.screens.InsightsScreen
import com.moneylens.app.ui.screens.OnboardingScreen
import com.moneylens.app.ui.screens.ReviewScreen
import com.moneylens.app.ui.screens.SettingsScreen
import com.moneylens.app.ui.screens.TransactionsScreen
import com.moneylens.app.ui.theme.MoneyLensTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : FragmentActivity() {
    private val vm: MainViewModel by viewModels()
    private lateinit var auth: AuthController
    private var autoPrompt = true
    private var introDone by mutableStateOf(introShownThisProcess)

    companion object {
        /** The intro plays once per app process (cold start), never when returning from the background. */
        @Volatile var introShownThisProcess = false
    }

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        // System splash: brand mark on midnight, held only until settings are loaded (a few frames).
        val splash = installSplashScreen()
        splash.setKeepOnScreenCondition { vm.settings.value == null }
        super.onCreate(savedInstanceState)
        // Secure by default from the very first frame: no screenshots, no Recents thumbnail, no tapjacking.
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= 31) window.setHideOverlayWindows(true)
        enableEdgeToEdge()
        window.decorView.filterTouchesWhenObscured = true
        val prefs = com.moneylens.app.di.AppGraph.get(this).prefs
        auth = AuthController(this, prefs)
        lifecycleScope.launch {
            prefs.migrateSensitive()
            // Finish (or discard) a restore interrupted after its database step.
            runCatching { com.moneylens.app.di.AppGraph.get(this@MainActivity).backup.resumePendingRestore() }
        }
        setContent {
            val settings by vm.settings.collectAsStateWithLifecycle()
            val unlocked by AppLock.unlocked.collectAsStateWithLifecycle()
            val s = settings
            LaunchedEffect(s?.pinConfigured) { auth.setPinConfigured(s?.pinConfigured == true) }
            LaunchedEffect(s?.screenshotProtection, unlocked) {
                // While locked the window is always secure, whatever the user's screenshot preference.
                val secure = !unlocked || s?.screenshotProtection != false
                if (secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!secure)
            }
            val mode = runCatching { ThemeMode.valueOf(s?.themeMode ?: "DARK") }.getOrDefault(ThemeMode.DARK)
            MoneyLensTheme(privacy = s?.privacyMode == true, themeMode = mode, compact = s?.compactDensity == true) {
                CompositionLocalProvider(LocalAuth provides auth) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        // Locking is never animated: financial UI leaves the composition at once.
                        if (s != null && s.onboardingDone && s.securitySetupDone && !unlocked) LockScreen(auth, s.pinConfigured)
                        else androidx.compose.animation.Crossfade(
                            targetState = when {
                                s == null -> "loading"
                                !s.onboardingDone -> "onboarding"
                                !s.securitySetupDone -> "setup"
                                else -> "app"
                            },
                            animationSpec = androidx.compose.animation.core.tween(380),
                            label = "gate",
                        ) { gate ->
                            when (gate) {
                                "loading" -> Box(Modifier.fillMaxSize())
                                "onboarding" -> OnboardingScreen(onDone = { vm.finishOnboarding() })
                                "setup" -> SecuritySetupScreen(auth, prefs, s?.pinConfigured == true, s?.lockTimeoutMs ?: 60_000L)
                                else -> {
                                    val width = calculateWindowSizeClass(this@MainActivity).widthSizeClass
                                    AppShell(expanded = width != WindowWidthSizeClass.Compact, landing = s?.landingTab ?: "home",
                                        showTour = s?.tourDone == false, onTourDone = { lifecycleScope.launch { prefs.setTourDone(true) } })
                                }
                            }
                        }
                        PinDialog(auth)
                        // Branded intro on a cold start: the mark draws itself, then the wordmark settles (about 1.2 s).
                        if (!introDone) BrandIntro(onFinished = { introDone = true; introShownThisProcess = true; maybeAutoPrompt() })
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Relock after the chosen timeout, or immediately if the phone screen was turned off.
        AppLock.onForeground(vm.settings.value?.lockTimeoutMs ?: 0L)
        autoPrompt = true
        Sync.reconcileNow(this) // catch up on anything missed while closed (runs whether locked or not)
        com.moneylens.app.data.DataEvents.bump()
        lifecycleScope.launch {
            val s = vm.settingsOnce()
            if (s.onboardingDone && s.recheckedVersion < Sync.RECHECK_VERSION) Sync.recheck(this@MainActivity)
        }
    }

    override fun onResume() {
        super.onResume()
        maybeAutoPrompt()
    }

    /** Offers the unlock prompt once per return to the app (not in a loop after a cancel), after the intro. */
    private fun maybeAutoPrompt() {
        if (!introDone || !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) return
        val s = vm.settings.value
        if (autoPrompt && s != null && s.onboardingDone && s.securitySetupDone && !AppLock.unlocked.value) {
            autoPrompt = false
            if (auth.systemUsable() || auth.deviceSecure()) auth.unlockApp()
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) AppLock.onBackground()
    }
}

private data class Tab(val route: String, val label: String, val icon: ImageVector, val selectedIcon: ImageVector)
private val tabs = listOf(
    Tab("home", "Home", MLIcons.home, MLIcons.homeFill),
    Tab("transactions", "Transactions", MLIcons.receiptLong, MLIcons.receiptLongFill),
    Tab("accounts", "Accounts", MLIcons.accountBalanceWallet, MLIcons.accountBalanceWalletFill),
    Tab("insights", "Insights", MLIcons.insights, MLIcons.insightsFill),
    Tab("assistant", "Ask", MLIcons.autoAwesome, MLIcons.autoAwesomeFill),
)

object Routes {
    fun txns(cat: String? = null, period: String? = null, review: Boolean = false, account: Long? = null) =
        "transactions?cat=${cat ?: ""}&period=${period ?: ""}&review=${if (review) "1" else ""}&account=${account ?: ""}"
    fun detail(id: Long) = "detail/$id"
}

@Composable
fun AppShell(expanded: Boolean, landing: String = "home", showTour: Boolean = false, onTourDone: () -> Unit = {}) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val current = entry?.destination?.route?.substringBefore('?')?.substringBefore('/')
    val start = remember { if (tabs.any { it.route == landing }) landing else "home" }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    fun go(route: String) {
        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
        nav.navigate(route) {
            popUpTo(start) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    if (expanded) {
        Row(Modifier.fillMaxSize()) {
            MLNavRail(current) { go(it) }
            Box(Modifier.weight(1f)) { AppNavHost(nav, twoPane = true, start = start) }
        }
    } else {
        Scaffold(containerColor = MaterialTheme.colorScheme.background, bottomBar = { MLBottomBar(current) { go(it) } }) { pad ->
            Box(Modifier.padding(pad)) { AppNavHost(nav, twoPane = false, start = start) }
        }
    }
    if (showTour) QuickTour(onTourDone)
}

/** One-time guided tour of the five tabs, shown after the first unlock. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun QuickTour(onDone: () -> Unit) {
    val fin = LocalFin.current
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDone, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(horizontal = 22.dp).padding(bottom = 24.dp).navigationBarsPadding()) {
            Text("A quick tour", style = MaterialTheme.typography.headlineSmall)
            Text("Five places, one clear picture.", style = MaterialTheme.typography.bodyMedium, color = fin.muted, modifier = Modifier.padding(bottom = 12.dp))
            listOf(
                Triple(MLIcons.homeFill, "Home", "This period at a glance: real spending, health score and what needs a look."),
                Triple(MLIcons.receiptLongFill, "Ledger", "Every recorded payment, searchable. Tap one to fix its category."),
                Triple(MLIcons.accountBalanceWalletFill, "Accounts", "Accounts and cards found in your alerts, with last reported balances."),
                Triple(MLIcons.insightsFill, "Insights", "Trends, what changed, and where the money went."),
                Triple(MLIcons.autoAwesomeFill, "Ask RupeeThread", "Questions about your money in plain English, calculated privately on the phone."),
            ).forEach { (icon, title, body) ->
                Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    com.moneylens.app.ui.components.IconTile(icon, fin.brand, size = 42.dp, iconSize = 22.dp)
                    Spacer(Modifier.width(14.dp))
                    Column { Text(title, style = MaterialTheme.typography.titleMedium); Text(body, style = MaterialTheme.typography.bodySmall, color = fin.muted) }
                }
            }
            Spacer(Modifier.height(12.dp))
            com.moneylens.app.ui.components.PrimaryButton("Let's go", onClick = onDone)
        }
    }
}

/** Bottom navigation: rounded bar with a sliding mint pill behind the selected tab. */
@Composable
private fun MLBottomBar(current: String?, onSelect: (String) -> Unit) {
    val fin = LocalFin.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
        .background(MaterialTheme.colorScheme.surfaceContainer)
        .border(1.dp, fin.stroke, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
        .navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            tabs.forEach { t ->
                val selected = current == t.route
                val bg by animateColorAsState(if (selected) fin.brand.copy(alpha = 0.16f) else Color.Transparent, tween(250), label = "navbg")
                val fg by animateColorAsState(if (selected) fin.brand else fin.muted, tween(250), label = "navfg")
                Column(
                    Modifier.weight(1f).testTag("nav_" + t.route).clip(RoundedCornerShape(20.dp)).background(bg)
                        .clickable(role = Role.Tab) { onSelect(t.route) }
                        .semantics { this.selected = selected }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(if (selected) t.selectedIcon else t.icon, null, tint = fg, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.height(4.dp))
                    Text(if (t.route == "transactions") "Ledger" else t.label,
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp), color = fg,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 2)
                }
            }
        }
    }
}

/** Navigation rail for unfolded / large screens, with the brand mark on top. */
@Composable
private fun MLNavRail(current: String?, onSelect: (String) -> Unit) {
    val fin = LocalFin.current
    Column(Modifier.fillMaxHeight().width(96.dp).background(MaterialTheme.colorScheme.surfaceContainerLow)
        .border(1.dp, fin.stroke).statusBarsPadding().padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BrandMark(Modifier.size(40.dp))
        Spacer(Modifier.height(18.dp))
        tabs.forEach { t ->
            val selected = current == t.route
            val bg by animateColorAsState(if (selected) fin.brand.copy(alpha = 0.16f) else Color.Transparent, tween(250), label = "railbg")
            val fg = if (selected) fin.brand else fin.muted
            Column(Modifier.width(76.dp).testTag("nav_" + t.route).clip(RoundedCornerShape(20.dp)).background(bg)
                .clickable(role = Role.Tab) { onSelect(t.route) }.semantics { this.selected = selected }.padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(if (selected) t.selectedIcon else t.icon, null, tint = fg, modifier = Modifier.size(24.dp))
                Spacer(Modifier.height(4.dp))
                Text(if (t.route == "transactions") "Ledger" else t.label,
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp), color = fg,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 2)
            }
        }
    }
}

/** Branded cold-start intro: the lens draws, bars rise, the spark lands, then the wordmark and line appear. */
@Composable
private fun BrandIntro(onFinished: () -> Unit) {
    // Cold start only (warm starts skip it). Runs over the lock screen, so no financial data is ever shown behind it.
    // About 1.1 s in total, a tap skips it, and reduced-motion settings get a brief static frame instead.
    val reduced = com.moneylens.app.ui.components.reducedMotion()
    val draw = remember { Animatable(if (reduced) 1f else 0f) }
    val word = remember { Animatable(if (reduced) 1f else 0f) }
    val tag = remember { Animatable(if (reduced) 1f else 0f) }
    val out = remember { Animatable(1f) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var finished by remember { mutableStateOf(false) }
    fun finish() { if (!finished) { finished = true; onFinished() } }
    LaunchedEffect(Unit) {
        if (!reduced) {
            draw.animateTo(1f, tween(620, easing = FastOutSlowInEasing))   // thread forms, stem joins
            launch { word.animateTo(1f, tween(220)) }
            kotlinx.coroutines.delay(110)
            tag.animateTo(1f, tween(220))                                     // "Every rupee has a story."
        } else kotlinx.coroutines.delay(250)
        out.animateTo(0f, tween(if (reduced) 1 else 200))
        finish()
    }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = out.value }.background(Palette.Midnight)
        .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {
            scope.launch { out.animateTo(0f, tween(120)); finish() }
        }.semantics { contentDescription = "RupeeThread. Every rupee has a story." },
        contentAlignment = Alignment.Center) {
        MoneyLensTheme(themeMode = ThemeMode.DARK) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                BrandMark(Modifier.size(120.dp), progress = draw.value, tile = true)
                Spacer(Modifier.height(24.dp))
                Wordmark(Modifier.graphicsLayer { alpha = word.value; translationY = (1f - word.value) * 12f }, style = MaterialTheme.typography.displaySmall)
                Spacer(Modifier.height(8.dp))
                Text(com.moneylens.app.ui.components.BrandCopy.TAGLINE, Modifier.graphicsLayer { alpha = tag.value },
                    style = MaterialTheme.typography.bodyLarge, color = Palette.Slate)
            }
        }
    }
}

@Composable
private fun AppNavHost(nav: NavHostController, twoPane: Boolean, start: String) {
    val open: (String) -> Unit = { nav.navigate(it) }
    val back: () -> Unit = { nav.popBackStack() }
    NavHost(
        nav, startDestination = start,
        enterTransition = { fadeIn(tween(240)) + slideInVertically(tween(260)) { it / 28 } },
        exitTransition = { fadeOut(tween(160)) },
        popEnterTransition = { fadeIn(tween(220)) },
        popExitTransition = { fadeOut(tween(160)) + slideOutVertically(tween(200)) { it / 28 } },
    ) {
        composable("home") { HomeScreen(open, wide = twoPane) }
        composable(
            "transactions?cat={cat}&period={period}&review={review}&account={account}",
            arguments = listOf("cat", "period", "review", "account").map { n -> navArgument(n) { type = NavType.StringType; defaultValue = "" } },
        ) { TransactionsScreen(open, twoPane) }
        composable("detail/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { DetailScreen(back, open) }
        composable("accounts") { AccountsScreen(open) }
        composable("insights") { InsightsScreen(open) }
        composable("assistant") { AssistantScreen(open) }
        composable("review") { ReviewScreen(back, open) }
        composable("diagnostics") { DiagnosticsScreen(back, open) }
        composable("settings") { SettingsScreen(back, open) }
        composable("import") { ImportScreen(back) }
        composable("statement") { com.moneylens.app.ui.screens.StatementScreen(back) }
        composable("security") { com.moneylens.app.ui.screens.SecurityCentreScreen(back) }
        composable("datahealth") { com.moneylens.app.ui.screens.DataHealthScreen(back, open) }
    }
}
