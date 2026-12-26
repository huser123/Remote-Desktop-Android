package hu.tavasztal.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import hu.tavasztal.App
import hu.tavasztal.BuildConfig
import hu.tavasztal.Language
import hu.tavasztal.R
import hu.tavasztal.Texts
import hu.tavasztal.tr
import hu.tavasztal.trn
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(nav: Nav, snack: SnackbarHostState, say: (String) -> Unit) {
    val activity: Activity = LocalActivity.current ?: return
    val app = App.of(activity)
    val s = app.settings
    var lock by remember { mutableStateOf(s.appLock) }
    var secure by remember { mutableStateOf(s.secureScreen) }
    var landscape by remember { mutableStateOf(s.landscape) }
    var invert by remember { mutableStateOf(s.invertScroll) }
    var haptics by remember { mutableStateOf(s.haptics) }
    var sensitivity by remember { mutableStateOf(s.sensitivity.toFloat()) }
    var trusted by remember { mutableStateOf(app.trust.all()) }
    var importText by remember { mutableStateOf<String?>(null) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) runCatching { activity.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(app.profiles.export().toByteArray()) } }
            .fold({ say(tr(R.string.export_done)) }, { say(tr(R.string.export_failed, it.message)) })
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching { activity.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }
            .fold({ importText = it }, { say(tr(R.string.file_unreadable, it.message)) })
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        topBar = { TopAppBar({ Text(tr(R.string.settings)) }, navigationIcon = { IconButton({ nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr(R.string.back)) } }) },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(4.dp)) {
            Head(tr(R.string.language))
            Language.entries.forEach { l ->
                Row(
                    Modifier.fillMaxWidth().selectable(s.language == l, role = Role.RadioButton) { if (s.language != l) { app.setLanguage(l); activity.recreate() } }.padding(vertical = 4.dp),
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                ) {
                    RadioButton(s.language == l, null, Modifier.size(40.dp))
                    // A két nyelv a saját nevén szerepel, hogy idegen nyelvű felületen is megtalálható legyen.
                    Text(when (l) { Language.SYSTEM -> tr(R.string.language_system); Language.HUNGARIAN -> "Magyar"; Language.ENGLISH -> "English" })
                }
            }
            Text(tr(R.string.language_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Head(tr(R.string.head_security))
            SwitchRow(tr(R.string.app_lock), lock, { want ->
                if (want && !canAuthenticate(activity)) say(tr(R.string.app_lock_needs_lock))
                else authenticate(activity) { s.appLock = want; lock = want; app.unlocked = true }
            }, tr(R.string.app_lock_note))
            SwitchRow(tr(R.string.block_screenshots), secure, {
                secure = it; s.secureScreen = it
                activity.window.run { if (it) addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE) else clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE) }
            }, tr(R.string.block_screenshots_note))
            Head(tr(R.string.head_session))
            SwitchRow(tr(R.string.landscape), landscape, { landscape = it; s.landscape = it })
            SwitchRow(tr(R.string.reverse_scroll), invert, { invert = it; s.invertScroll = it }, tr(R.string.reverse_scroll_note))
            SwitchRow(tr(R.string.long_press_vibration), haptics, { haptics = it; s.haptics = it })
            Text(tr(R.string.trackpad_sensitivity, sensitivity.toInt()), Modifier.padding(top = 8.dp))
            Slider(sensitivity, { sensitivity = (it / 10).toInt() * 10f }, valueRange = 50f..250f, steps = 19, onValueChangeFinished = { s.sensitivity = sensitivity.toInt() })
            Head(tr(R.string.head_transfer))
            Text(tr(R.string.transfer_note), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(12.dp)) {
                OutlinedButton({ export.launch(tr(R.string.export_file)) }) { Text(tr(R.string.export_action)) }
                OutlinedButton({ import.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }) { Text(tr(R.string.import_action)) }
            }
            Head(tr(R.string.head_trusted))
            if (trusted.isEmpty()) Text(tr(R.string.trusted_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
            trusted.forEach { (k, e) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(k.substringAfter('|') + "  ·  " + k.substringBefore('|').uppercase())
                        Text(e.fingerprint, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (e.since > 0) Text(tr(R.string.accepted_on, DateFormat.getDateInstance(DateFormat.MEDIUM, Texts.locale).format(Date(e.since))), style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton({ runCatching { app.trust.forget(k) }.onFailure { say(it.message.orEmpty()) }; trusted = app.trust.all() }) { Text(tr(R.string.forget)) }
                }
            }
            Head(tr(R.string.about))
            Text("TávAsztal ${BuildConfig.VERSION_NAME}")
            Text(tr(R.string.about_text), color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton({ nav.go(Route.LICENSES) }) { Text(tr(R.string.libraries_used)) }
        }
    }
    importText?.let { text ->
        AlertDialog(
            onDismissRequest = { importText = null }, title = { Text(tr(R.string.import_title)) },
            text = { Text(tr(R.string.import_text)) },
            confirmButton = { TextButton({ importText = null; runCatching { app.profiles.import(text) }.fold({ say(trn(R.plurals.imported, it)) }, { say(tr(R.string.import_bad)) }) }) { Text(tr(R.string.import_action)) } },
            dismissButton = { TextButton({ importText = null }) { Text(tr(R.string.cancel)) } },
        )
    }
}

@Composable
private fun Head(text: String) {
    HorizontalDivider(Modifier.padding(top = 16.dp, bottom = 12.dp))
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
}

private class Library(val name: String, val license: String, val url: String, /** Fájlnév az assets/licencek mappában. */ val text: String)

// Lekérdezéskor készül, hogy nyelvváltás után az új nyelven jelenjen meg.
private val libraries get() = listOf(
    Library("TávAsztal ${BuildConfig.VERSION_NAME}", tr(R.string.lic_gpl3), tr(R.string.lic_this_app), "GPL-3.0.txt"),
    Library("FreeRDP / WinPR 3.35.0", "Apache-2.0", "github.com/FreeRDP/FreeRDP", "Apache-2.0.txt"),
    Library(tr(R.string.lic_bridge), "MPL-2.0", "github.com/FreeRDP/FreeRDP", "MPL-2.0.txt"),
    Library("LibVNCClient (LibVNCServer)", tr(R.string.lic_gpl2), "github.com/LibVNC/libvncserver", "libvncclient.txt"),
    Library("OpenSSL 3.5.10", "Apache-2.0", "openssl.org", "Apache-2.0.txt"),
    Library(tr(R.string.lic_ffmpeg), tr(R.string.lic_lgpl21), "ffmpeg.org", "LGPL-2.1.txt"),
    Library("JSch (mwiede) 2.28.10", "BSD-3-Clause, ISC", "github.com/mwiede/jsch", "jsch.txt"),
    Library("Bouncy Castle 1.87", tr(R.string.lic_mit_like), "bouncycastle.org", "bouncycastle.txt"),
    Library("libjpeg-turbo 3.1.4.1", "IJG, BSD-3-Clause, zlib", "libjpeg-turbo.org", "libjpeg-turbo.txt"),
    Library("libpng 1.6.58", "libpng-2.0", "libpng.org", "libpng.txt"),
    Library("Opus 1.5.2", "BSD-3-Clause", "opus-codec.org", "opus.txt"),
    Library("cJSON 1.7.19", "MIT", "github.com/DaveGamble/cJSON", "cjson.txt"),
    Library("uriparser 1.0.2", "BSD-3-Clause", "uriparser.github.io", "uriparser.txt"),
    Library("AndroidX, Jetpack Compose, Kotlin", "Apache-2.0", "developer.android.com", "Apache-2.0.txt"),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicensesScreen(nav: Nav) {
    val ctx = LocalContext.current
    var open by remember { mutableStateOf<Library?>(null) }
    val leave = { if (open != null) open = null else nav.back() }
    BackHandler(open != null) { open = null }
    Scaffold(
        topBar = { TopAppBar({ Text(open?.name ?: tr(R.string.libraries)) }, navigationIcon = { IconButton(leave) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr(R.string.back)) } }) },
    ) { pad ->
        val shown = open
        if (shown == null) LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            items(libraries) { l ->
                Column(Modifier.fillMaxWidth().clickable { open = l }.padding(16.dp, 10.dp)) {
                    Text(l.name, style = MaterialTheme.typography.titleSmall)
                    Text("${l.license}\n${l.url}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            // Bekezdésenként, mert a teljes GPL egyetlen szövegdobozként akadozva görögne.
            val parts = remember(shown) { ctx.assets.open("licencek/${shown.text}").bufferedReader().use { it.readText() }.split(Regex("\n\\s*\n")) }
            LazyColumn(Modifier.fillMaxSize().padding(pad).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(parts) { Text(it.trimEnd(), style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}
