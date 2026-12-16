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
    private var unlocked by mutableStateOf(false)
    private var backgroundedAt = 0L
    private val lockAfterMs = 60_000L

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        unlocked = savedInstanceState?.getBoolean("unlocked") ?: false
        setContent {
            val settings by vm.settings.collectAsStateWithLifecycle()
            val s = settings
            LaunchedEffect(s?.screenshotProtection) {
                if (s?.screenshotProtection != false) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            MoneyLensTheme(privacy = s?.privacyMode == true) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    when {
                        s == null -> Box(Modifier.fillMaxSize())
                        s.appLock && !unlocked -> LockScreen { authenticate() }
                        !s.onboardingDone -> OnboardingScreen(onDone = { vm.finishOnboarding() })
                        else -> {
                            val width = calculateWindowSizeClass(this@MainActivity).widthSizeClass
                            AppShell(expanded = width != WindowWidthSizeClass.Compact)
                        }
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("unlocked", unlocked)
    }

    override fun onStart() {
        super.onStart()
        // Lock again after a minute in the background. Folding/unfolding does not count.
        if (backgroundedAt != 0L && SystemClock.elapsedRealtime() - backgroundedAt > lockAfterMs) unlocked = false
        Sync.reconcileNow(this) // catch up on anything missed while closed
        com.moneylens.app.data.DataEvents.bump()
        // One-time clean-up of existing data when the rules have improved since the last check.
        lifecycleScope.launch {
            val s = vm.settingsOnce()
            if (s.onboardingDone && s.recheckedVersion < Sync.RECHECK_VERSION) Sync.recheck(this@MainActivity)
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) backgroundedAt = SystemClock.elapsedRealtime()
    }

    private fun authenticate() {
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (BiometricManager.from(this).canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) {
            // No screen lock set up on the phone: cannot protect the app, so let the user in and tell them in Settings.
            unlocked = true
            return
        }
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { unlocked = true }
        })
        prompt.authenticate(BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock MoneyLens")
            .setAllowedAuthenticators(authenticators)
            .build())
    }
}

@Composable
private fun LockScreen(onUnlock: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Default.Lock, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(12.dp))
        Text("MoneyLens is locked", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(20.dp))
        Button(onClick = onUnlock) { Text("Unlock") }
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
                    NavigationRailItem(selected = current == t.route, onClick = { go(t.route) }, icon = { Icon(t.icon, t.label) }, label = { Text(t.label) })
                }
            }
            Box(Modifier.weight(1f)) { AppNavHost(nav, twoPane = true) }
        }
    } else {
        Scaffold(bottomBar = {
            NavigationBar {
                tabs.forEach { t ->
                    NavigationBarItem(selected = current == t.route, onClick = { go(t.route) }, icon = { Icon(t.icon, t.label) }, label = { Text(t.label, maxLines = 1) })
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
    }
}
