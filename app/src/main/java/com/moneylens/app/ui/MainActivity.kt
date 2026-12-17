package com.moneylens.app.ui

import android.os.Bundle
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

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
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
            MoneyLensTheme(privacy = s?.privacyMode == true) {
                CompositionLocalProvider(LocalAuth provides auth) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        when {
                            s == null -> Box(Modifier.fillMaxSize())
                            !s.onboardingDone -> OnboardingScreen(onDone = { vm.finishOnboarding() })
                            !s.securitySetupDone -> SecuritySetupScreen(auth, prefs, s.pinConfigured, s.lockTimeoutMs)
                            !unlocked -> LockScreen(auth, s.pinConfigured)
                            else -> {
                                val width = calculateWindowSizeClass(this@MainActivity).widthSizeClass
                                AppShell(expanded = width != WindowWidthSizeClass.Compact)
                            }
                        }
                        PinDialog(auth)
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
        // Offer the unlock prompt once per return to the app (not in a loop after a cancel).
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

private data class Tab(val route: String, val label: String, val icon: ImageVector)
private val tabs = listOf(
    Tab("home", "Home", Icons.Default.Home),
    Tab("transactions", "Transactions", Icons.Default.List),
    Tab("accounts", "Accounts", Icons.Default.AccountBox),
    Tab("insights", "Insights", Icons.Default.Info),
    Tab("assistant", "Ask", Icons.Default.Search),
)

object Routes {
    fun txns(cat: String? = null, period: String? = null, review: Boolean = false, account: Long? = null) =
        "transactions?cat=${cat ?: ""}&period=${period ?: ""}&review=${if (review) "1" else ""}&account=${account ?: ""}"
    fun detail(id: Long) = "detail/$id"
}

@Composable
fun AppShell(expanded: Boolean) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val current = entry?.destination?.route?.substringBefore('?')?.substringBefore('/')
    fun go(route: String) = nav.navigate(route) {
        popUpTo("home") { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
    if (expanded) {
        Row(Modifier.fillMaxSize()) {
            NavigationRail(Modifier.padding(top = 24.dp)) {
                tabs.forEach { t ->
                    NavigationRailItem(modifier = Modifier.testTag("nav_" + t.route), selected = current == t.route, onClick = { go(t.route) }, icon = { Icon(t.icon, t.label) }, label = { Text(t.label) })
                }
            }
            Box(Modifier.weight(1f)) { AppNavHost(nav, twoPane = true) }
        }
    } else {
        Scaffold(bottomBar = {
            NavigationBar {
                tabs.forEach { t ->
                    NavigationBarItem(modifier = Modifier.testTag("nav_" + t.route), selected = current == t.route, onClick = { go(t.route) }, icon = { Icon(t.icon, t.label) }, label = { Text(t.label, maxLines = 1) })
                }
            }
        }) { pad -> Box(Modifier.padding(pad)) { AppNavHost(nav, twoPane = false) } }
    }
}

@Composable
private fun AppNavHost(nav: NavHostController, twoPane: Boolean) {
    val open: (String) -> Unit = { nav.navigate(it) }
    val back: () -> Unit = { nav.popBackStack() }
    NavHost(nav, startDestination = "home") {
        composable("home") { HomeScreen(open) }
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
        composable("security") { com.moneylens.app.ui.screens.SecurityCentreScreen(back) }
        composable("datahealth") { com.moneylens.app.ui.screens.DataHealthScreen(back, open) }
    }
}
