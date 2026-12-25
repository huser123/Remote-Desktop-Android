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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import hu.tavasztal.App
import hu.tavasztal.BuildConfig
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
            .fold({ say("A kapcsolatok mentve, jelszavak nélkül.") }, { say("A mentés nem sikerült: ${it.message}") })
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching { activity.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }
            .fold({ importText = it }, { say("A fájl nem olvasható: ${it.message}") })
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        topBar = { TopAppBar({ Text("Beállítások") }, navigationIcon = { IconButton({ nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Vissza") } }) },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(4.dp)) {
            Head("Biztonság")
            SwitchRow("Alkalmazászár", lock, { want ->
                if (want && !canAuthenticate(activity)) say("Előbb állíts be képernyőzárat a telefonon.")
                else authenticate(activity) { s.appLock = want; lock = want; app.unlocked = true }
            }, "Megnyitáskor ujjlenyomatot vagy képernyőzárat kér")
            SwitchRow("Képernyőkép tiltása", secure, {
                secure = it; s.secureScreen = it
                activity.window.run { if (it) addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE) else clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE) }
            }, "Az alkalmazásváltóban sem látszik a tartalom")
            Head("Munkamenet")
            SwitchRow("Fekvő tájolás", landscape, { landscape = it; s.landscape = it })
            SwitchRow("Fordított görgetés", invert, { invert = it; s.invertScroll = it }, "Kikapcsolva a tartalom az ujjadat követi")
            SwitchRow("Rezgés hosszan nyomáskor", haptics, { haptics = it; s.haptics = it })
            Text("Trackpad érzékenysége: ${sensitivity.toInt()}%", Modifier.padding(top = 8.dp))
            Slider(sensitivity, { sensitivity = (it / 10).toInt() * 10f }, valueRange = 50f..250f, steps = 19, onValueChangeFinished = { s.sensitivity = sensitivity.toInt() })
            Head("Kapcsolatok átvitele")
            Text("A mentett fájl a jelszavakat és a kulcsokat nem tartalmazza.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(12.dp)) {
                OutlinedButton({ export.launch("tavasztal-kapcsolatok.json") }) { Text("Exportálás") }
                OutlinedButton({ import.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }) { Text("Importálás") }
            }
            Head("Megbízhatónak jelölt gépek")
            if (trusted.isEmpty()) Text("Még nincs elfogadott tanúsítvány vagy gépkulcs.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            trusted.forEach { (k, e) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(k.substringAfter('|') + "  ·  " + k.substringBefore('|').uppercase())
                        Text(e.fingerprint, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (e.since > 0) Text("Elfogadva: ${DateFormat.getDateInstance().format(Date(e.since))}", style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton({ app.trust.forget(k); trusted = app.trust.all() }) { Text("Elfelejtés") }
                }
            }
            Head("Névjegy")
            Text("TávAsztal ${BuildConfig.VERSION_NAME}")
            Text("Nyílt forrású program (GPL-3.0 vagy újabb). Nem gyűjt adatot, és csak azokkal a gépekkel kommunikál, amelyeket te adsz meg.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton({ nav.go(Route.LICENSES) }) { Text("Felhasznált programkönyvtárak") }
        }
    }
    importText?.let { text ->
        AlertDialog(
            onDismissRequest = { importText = null }, title = { Text("Importálod a kapcsolatokat?") },
            text = { Text("Az azonos azonosítójú meglévő kapcsolatokat felülírja, a többit megtartja.") },
            confirmButton = { TextButton({ importText = null; runCatching { app.profiles.import(text) }.fold({ say("$it kapcsolat importálva. A jelszavakat kapcsolódáskor kérdezi meg.") }, { say("Ez nem TávAsztal-mentés.") }) }) { Text("Importálás") } },
            dismissButton = { TextButton({ importText = null }) { Text("Mégse") } },
        )
    }
}

@Composable
private fun Head(text: String) {
    HorizontalDivider(Modifier.padding(top = 16.dp, bottom = 12.dp))
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
}

private class Library(val name: String, val license: String, val url: String, /** Fájlnév az assets/licencek mappában. */ val text: String)

private val libraries = listOf(
    Library("TávAsztal ${BuildConfig.VERSION_NAME}", "GPL-3.0 vagy újabb", "ez az alkalmazás", "GPL-3.0.txt"),
    Library("FreeRDP / WinPR 3.35.0", "Apache-2.0", "github.com/FreeRDP/FreeRDP", "Apache-2.0.txt"),
    Library("LibFreeRDP Java-híd (FreeRDP)", "MPL-2.0", "github.com/FreeRDP/FreeRDP", "MPL-2.0.txt"),
    Library("LibVNCClient (LibVNCServer)", "GPL-2.0 vagy újabb", "github.com/LibVNC/libvncserver", "libvncclient.txt"),
    Library("OpenSSL 3.5.10", "Apache-2.0", "openssl.org", "Apache-2.0.txt"),
    Library("FFmpeg n8.1 (csak dekóderek)", "LGPL-2.1 vagy újabb", "ffmpeg.org", "LGPL-2.1.txt"),
    Library("JSch (mwiede) 2.28.10", "BSD-3-Clause, ISC", "github.com/mwiede/jsch", "jsch.txt"),
    Library("Bouncy Castle 1.87", "MIT jellegű", "bouncycastle.org", "bouncycastle.txt"),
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
        topBar = { TopAppBar({ Text(open?.name ?: "Programkönyvtárak") }, navigationIcon = { IconButton(leave) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Vissza") } }) },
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
