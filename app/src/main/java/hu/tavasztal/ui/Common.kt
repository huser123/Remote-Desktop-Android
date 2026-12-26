package hu.tavasztal.ui

import android.app.Activity
import android.app.KeyguardManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import hu.tavasztal.App
import hu.tavasztal.R
import hu.tavasztal.session.Login
import hu.tavasztal.session.Prompt
import hu.tavasztal.session.Prompter
import hu.tavasztal.session.TrustAnswer
import hu.tavasztal.tr

@Composable
fun PasswordField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, hint: String? = null, onDone: (() -> Unit)? = null) {
    var show by remember { mutableStateOf(false) }
    OutlinedTextField(
        value, onChange, modifier.fillMaxWidth(),
        label = { Text(label) },
        supportingText = hint?.let { { Text(it) } },
        singleLine = true,
        visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = if (onDone != null) ImeAction.Go else ImeAction.Next),
        keyboardActions = if (onDone != null) KeyboardActions(onGo = { onDone() }) else KeyboardActions.Default,
        trailingIcon = {
            IconButton({ show = !show }) {
                Icon(if (show) Icons.Default.VisibilityOff else Icons.Default.Visibility, if (show) tr(R.string.password_hide) else tr(R.string.password_show))
            }
        },
    )
}

@Composable
fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit, note: String? = null, enabled: Boolean = true) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, enabled, Role.Switch, onValueChange = onChange).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (note != null) Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, null, enabled = enabled)
    }
}

// Fekvő telefonon kevés a magasság: a rendszer keskeny alapszélessége helyett a rendelkezésre álló helyet használjuk.
private val wide = Modifier.padding(horizontal = 24.dp)
private val wideWindow = DialogProperties(usePlatformDefaultWidth = false)

/** A munkamenetek és az SSH-kapcsolatok kérdései: belépés, ujjlenyomat, megerősítés. */
@Composable
fun PromptDialog(prompter: Prompter) {
    when (val p = prompter.current.collectAsStateWithLifecycle().value) {
        null -> Unit
        is Prompt.Confirm -> AlertDialog(
            onDismissRequest = { p.answer.complete(false) }, modifier = wide, properties = wideWindow,
            title = { Text(p.title) }, text = { Text(p.text) },
            confirmButton = { TextButton({ p.answer.complete(true) }) { Text(p.yes) } },
            dismissButton = { TextButton({ p.answer.complete(false) }) { Text(tr(R.string.cancel)) } },
        )
        is Prompt.Credentials -> CredentialsDialog(p)
        is Prompt.Certificate -> CertificateDialog(p)
    }
}

@Composable
private fun CredentialsDialog(p: Prompt.Credentials) {
    var user by remember(p) { mutableStateOf(p.user) }
    var domain by remember(p) { mutableStateOf(p.domain.orEmpty()) }
    var pass by remember(p) { mutableStateOf("") }
    var keep by remember(p) { mutableStateOf(false) }
    val first = remember(p) { FocusRequester() }
    val askUser = p.needUser && p.user.isBlank()
    LaunchedEffect(p) { first.requestFocus() }
    val ok = { if (!p.needUser || user.isNotBlank()) p.answer.complete(Login(user.trim(), pass, domain.trim(), keep)) }
    AlertDialog(
        onDismissRequest = {}, // egy véletlen koppintás ne szakítsa meg a belépést
        modifier = wide, properties = wideWindow,
        title = { Text(p.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                if (p.retry) Text(p.problem ?: tr(R.string.bad_login), color = MaterialTheme.colorScheme.error)
                if (p.needUser) PlainField(user, { user = it }, tr(R.string.user_name), if (askUser) Modifier.focusRequester(first) else Modifier)
                if (p.domain != null) PlainField(domain, { domain = it }, tr(R.string.domain_optional))
                PasswordField(pass, { pass = it }, tr(R.string.password), if (askUser) Modifier else Modifier.focusRequester(first), onDone = { ok() })
                SwitchRow(tr(R.string.password_keep), keep, { keep = it })
            }
        },
        confirmButton = { TextButton({ ok() }, enabled = !p.needUser || user.isNotBlank()) { Text(tr(R.string.sign_in)) } },
        dismissButton = { TextButton({ p.answer.complete(null) }) { Text(tr(R.string.cancel)) } },
    )
}

@Composable
fun PlainField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, error: String? = null, hint: String? = null, number: Boolean = false, uri: Boolean = false) =
    OutlinedTextField(
        value, onChange, modifier.fillMaxWidth(),
        label = { Text(label) }, singleLine = true, isError = error != null,
        supportingText = (error ?: hint)?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = if (number) KeyboardType.Number else if (uri) KeyboardType.Uri else KeyboardType.Text, imeAction = ImeAction.Next),
    )

@Composable
private fun CertificateDialog(p: Prompt.Certificate) {
    val changed = p.previous != null
    AlertDialog(
        onDismissRequest = {}, modifier = wide, properties = wideWindow,
        title = { Text(if (changed) tr(R.string.cert_changed_title, p.what) else tr(R.string.cert_unknown_title, p.what)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
                Text(
                    if (changed) tr(R.string.cert_changed_text, p.address)
                    else tr(R.string.cert_unknown_text, p.address),
                    color = if (changed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
                p.details.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                Fingerprint(tr(R.string.fingerprint_sha256), p.fingerprint)
                p.previous?.let { Fingerprint(tr(R.string.fingerprint_previous), it) }
            }
        },
        confirmButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton({ p.answer.complete(TrustAnswer.ONCE) }) { Text(tr(R.string.trust_once)) }
                if (changed) TextButton({ p.answer.complete(TrustAnswer.ALWAYS) }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text(tr(R.string.trust_replace)) }
                else TextButton({ p.answer.complete(TrustAnswer.ALWAYS) }) { Text(tr(R.string.trust_always)) }
            }
        },
        dismissButton = { TextButton({ p.answer.complete(TrustAnswer.REJECT) }) { Text(tr(R.string.cancel)) } },
    )
}

@Composable
private fun Fingerprint(title: String, value: String) = Column {
    Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
}

/** Bekapcsolt alkalmazászárnál csak ujjlenyomat vagy képernyőzár után mutatja a tartalmat. */
@Composable
fun LockGate(content: @Composable () -> Unit) {
    val activity = LocalActivity.current ?: return
    val app = App.of(activity)
    // A tartalom zárolva kikerül a képernyőről (a nyitott ablakai is), de az állapota megmarad: a félbehagyott szerkesztés nem vész el.
    val keeper = rememberSaveableStateHolder()
    if (!app.settings.appLock || app.unlocked) return keeper.SaveableStateProvider("tartalom", content)
    val ask = { authenticate(activity) { app.unlocked = true } }
    LaunchedEffect(Unit) { ask() }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Text(tr(R.string.app_locked), style = MaterialTheme.typography.titleLarge)
            Button(ask, Modifier.heightIn(min = 48.dp)) { Text(tr(R.string.unlock)) }
        }
    }
}

fun canAuthenticate(a: Activity) = a.getSystemService(KeyguardManager::class.java).isDeviceSecure

fun authenticate(a: Activity, onOk: () -> Unit) {
    if (!canAuthenticate(a)) return onOk() // közben kikapcsolták a képernyőzárat: ne zárjuk ki a felhasználót
    val b = BiometricPrompt.Builder(a).setTitle(tr(R.string.unlock_title)).setSubtitle(tr(R.string.unlock_subtitle))
    if (Build.VERSION.SDK_INT >= 30) b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
    else @Suppress("DEPRECATION") b.setDeviceCredentialAllowed(true)
    b.build().authenticate(CancellationSignal(), a.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = onOk()
    })
}
