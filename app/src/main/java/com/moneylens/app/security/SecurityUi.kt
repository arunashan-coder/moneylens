package com.moneylens.app.security

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.moneylens.app.data.Prefs
import com.moneylens.core.security.LockPolicy
import com.moneylens.core.security.LockPolicy.AuthResult
import kotlinx.coroutines.launch

/** Shown whenever the app is locked. Contains no financial information. */
@Composable
fun LockScreen(auth: AuthController, pinConfigured: Boolean) {
    val fin = com.moneylens.app.ui.theme.LocalFin.current
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(
        androidx.compose.ui.graphics.Brush.radialGradient(listOf(fin.brand.copy(alpha = 0.14f), MaterialTheme.colorScheme.background), radius = 1300f))) {
        Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            com.moneylens.app.ui.components.BrandMark(Modifier.size(96.dp))
            Spacer(Modifier.height(24.dp))
            Text("RupeeThread is locked", style = MaterialTheme.typography.headlineMedium)
            Text("Your financial data is encrypted on this phone.", style = MaterialTheme.typography.bodyMedium, color = fin.muted, modifier = Modifier.padding(top = 6.dp))
            auth.status?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = fin.warning, modifier = Modifier.padding(top = 12.dp)) }
            Spacer(Modifier.height(32.dp))
            if (auth.systemUsable() || auth.deviceSecure())
                com.moneylens.app.ui.components.PrimaryButton("Unlock", Modifier.fillMaxWidth().widthIn(max = 420.dp), icon = com.moneylens.app.ui.theme.MLIcons.fingerprint) { auth.unlockApp() }
            if (pinConfigured) {
                Spacer(Modifier.height(12.dp))
                com.moneylens.app.ui.components.SecondaryButton("Use app PIN", Modifier.fillMaxWidth().widthIn(max = 420.dp), icon = com.moneylens.app.ui.theme.MLIcons.lock) {
                    auth.askPin("Unlock RupeeThread") { r -> AppLock.unlock(r); auth.status = if (r is AuthResult.Success) null else auth.describe(r) }
                }
            }
            if (!pinConfigured && !auth.systemUsable() && !auth.deviceSecure()) {
                Text("No screen lock or app PIN is available on this phone. Set a screen lock in Android Settings, then return. Your data stays encrypted and locked.",
                    style = MaterialTheme.typography.bodySmall, color = fin.muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 12.dp))
            }
        }
    }
}

/** PIN entry for unlocking or for a sensitive action; enforces the rate limit. */
@Composable
fun PinDialog(auth: AuthController) {
    val req = auth.pinRequest ?: return
    var pin by remember(req) { mutableStateOf("") }
    var msg by remember(req) { mutableStateOf<String?>(null) }
    var busy by remember(req) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(req) { val w = auth.pinWaitSeconds(); if (w > 0) msg = "Too many attempts. Try again in ${w}s." }
    AlertDialog(
        onDismissRequest = { auth.dismissPin() },
        title = { Text(req.reason) },
        text = {
            Column {
                OutlinedTextField(pin, { v -> if (v.length <= 12 && v.all { it.isDigit() }) pin = v }, label = { Text("App PIN") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                msg?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(enabled = pin.length >= 6 && !busy, onClick = {
                busy = true
                scope.launch {
                    val r = auth.checkPin(pin.toCharArray())
                    pin = ""
                    busy = false
                    when (r) {
                        is AuthResult.Success -> { req.onResult(r) }
                        AuthResult.LockedOut -> { msg = "Too many attempts. Try again in ${auth.pinWaitSeconds()}s." }
                        else -> { msg = "Wrong PIN." }
                    }
                }
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = { auth.dismissPin() }) { Text("Cancel") } },
    )
}

/** Creates or changes the app PIN (entered twice, weak PINs refused). */
@Composable
fun PinCreateDialog(prefs: Prefs, onDone: (Boolean) -> Unit) {
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = { onDone(false) },
        title = { Text("Create app PIN") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("6 to 12 digits. Used when fingerprint/face is unavailable, and on phones without a screen lock.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(a, { v -> if (v.length <= 12 && v.all { it.isDigit() }) a = v }, label = { Text("New PIN") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                OutlinedTextField(b, { v -> if (v.length <= 12 && v.all { it.isDigit() }) b = v }, label = { Text("Repeat PIN") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                msg?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val problem = LockPolicy.pinProblem(a)
                when {
                    problem != null -> { msg = problem }
                    a != b -> { msg = "The two PINs do not match." }
                    else -> { scope.launch {
                        val rec = PinVault.newRecord(a.toCharArray())
                        prefs.setPin(rec.first, rec.second, rec.third)
                        a = ""; b = ""
                        onDone(true)
                    } }
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = { onDone(false) }) { Text("Cancel") } },
    )
}

private fun timeoutLabel(ms: Long) = when (ms) { 0L -> "Immediately"; 30_000L -> "30 seconds"; 60_000L -> "1 minute"; else -> "${ms / 60_000} minutes" }

/** Mandatory first-time security setup. Nothing financial is shown until it is complete. */
@Composable
fun SecuritySetupScreen(auth: AuthController, prefs: Prefs, pinConfigured: Boolean, timeoutMs: Long) {
    var creatingPin by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val system = auth.systemUsable() || auth.deviceSecure()
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Secure RupeeThread", style = MaterialTheme.typography.headlineMedium)
        Text("RupeeThread now always asks you to unlock it. Bank alerts keep being recorded in the background while it is locked.")
        if (system) {
            Text("Recommended: your phone's fingerprint, face or screen lock.", style = MaterialTheme.typography.titleMedium)
            Button(onClick = {
                auth.authenticate("Confirm it's you") { r ->
                    if (LockPolicy.unlocks(r)) { scope.launch { prefs.setSecuritySetupDone(true); AppLock.unlock(r) } }
                    else { auth.status = auth.describe(r) }
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("Use fingerprint / face / screen lock") }
        } else {
            Text("This phone has no screen lock. Create an app PIN to protect RupeeThread (setting a phone screen lock is also strongly recommended).",
                style = MaterialTheme.typography.bodyMedium)
        }
        OutlinedButton(onClick = { creatingPin = true }, modifier = Modifier.fillMaxWidth()) {
            Text(if (pinConfigured) "App PIN is set (change it)" else if (system) "Also create an app PIN (backup method)" else "Create an app PIN")
        }
        if (pinConfigured && !system) Button(onClick = {
            auth.askPin("Confirm your new PIN") { r ->
                if (LockPolicy.unlocks(r)) { scope.launch { prefs.setSecuritySetupDone(true); AppLock.unlock(r) } } else { auth.status = auth.describe(r) }
            }
        }, modifier = Modifier.fillMaxWidth()) { Text("Finish setup with app PIN") }
        Text("Lock automatically after leaving the app:", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LockPolicy.timeoutChoicesMs.forEach { t -> FilterChip(timeoutMs == t, { scope.launch { prefs.setLockTimeout(t) } }, { Text(timeoutLabel(t)) }) }
        }
        Text("It also locks immediately whenever the phone screen turns off.", style = MaterialTheme.typography.bodySmall)
        auth.status?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
    if (creatingPin) PinCreateDialog(prefs) { creatingPin = false }
}

fun lockTimeoutLabel(ms: Long) = timeoutLabel(ms)
