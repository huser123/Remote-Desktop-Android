package hu.tavasztal.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import hu.tavasztal.App
import hu.tavasztal.data.DriveMode
import hu.tavasztal.data.Profile
import hu.tavasztal.data.ProfileStore
import hu.tavasztal.data.Protocol
import hu.tavasztal.data.Quality
import hu.tavasztal.data.ResolutionMode
import hu.tavasztal.data.SecretStore.Kind
import hu.tavasztal.data.SecurityMode
import hu.tavasztal.data.SoundMode
import hu.tavasztal.data.TouchMode
import java.util.UUID

private val profileSaver = Saver<Profile, String>({ ProfileStore.encode(listOf(it)) }, { ProfileStore.decode(it).first() })

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(id: String?, nav: Nav, snack: SnackbarHostState, say: (String) -> Unit) {
    val ctx = LocalContext.current
    val app = App.of(ctx)
    val profiles by app.profiles.profiles.collectAsStateWithLifecycle()
    val newId = rememberSaveable { UUID.randomUUID().toString() }
    val original = remember(id) { app.profiles[id] ?: Profile(id = newId) }
    var p by rememberSaveable(id, stateSaver = profileSaver) { mutableStateOf(original) }
    // A titkok szándékosan nem kerülnek a mentett képernyőállapotba.
    var password by remember { mutableStateOf("") }
    var gatewayPassword by remember { mutableStateOf("") }
    var key by remember { mutableStateOf<String?>(null) }
    var passphrase by remember { mutableStateOf("") }
    var portText by rememberSaveable(id) { mutableStateOf(original.port.toString()) }
    var tried by rememberSaveable { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    val errors = if (tried) p.validate() else emptyMap()
    val changed = p != original || password.isNotEmpty() || gatewayPassword.isNotEmpty() || key != null || passphrase.isNotEmpty()
    val hasPassword = remember { app.secrets.has(original.id, Kind.PASSWORD) }
    val hasKey = remember { app.secrets.has(original.id, Kind.SSH_KEY) }

    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        p = p.copy(rdp = p.rdp.copy(microphone = ok))
        if (!ok) say("Mikrofon-engedély nélkül a hang nem küldhető át.")
    }
    val pickKey = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) runCatching {
            ctx.contentResolver.openInputStream(uri)!!.use { s -> s.readNBytesCompat(64 * 1024) }.also { require("PRIVATE KEY" in it) { "Ez nem privát kulcs. OpenSSH- vagy PEM-formátumú fájl kell." } }
        }.onSuccess { key = it; p = p.copy(ssh = p.ssh.copy(useKey = true)) }.onFailure { say(it.message ?: "A kulcs nem olvasható.") }
    }

    fun leave() { if (changed) discard = true else nav.back() }
    fun save() {
        tried = true
        val clean = p.copy(name = p.name.trim(), host = p.host.trim(), user = p.user.trim(), rdp = p.rdp.copy(gatewayHost = p.rdp.gatewayHost.trim()))
        p = clean
        clean.validate().values.firstOrNull()?.let { return say("Javítandó: $it") }
        if (!clean.savePassword) app.secrets.put(clean.id, Kind.PASSWORD, null) else if (password.isNotEmpty()) app.secrets.put(clean.id, Kind.PASSWORD, password)
        if (gatewayPassword.isNotEmpty()) app.secrets.put(clean.id, Kind.GATEWAY_PASSWORD, gatewayPassword)
        key?.let { app.secrets.put(clean.id, Kind.SSH_KEY, it); app.secrets.put(clean.id, Kind.SSH_PASSPHRASE, passphrase) }
        if (key == null && passphrase.isNotEmpty()) app.secrets.put(clean.id, Kind.SSH_PASSPHRASE, passphrase)
        if (!clean.ssh.useKey) { app.secrets.put(clean.id, Kind.SSH_KEY, null); app.secrets.put(clean.id, Kind.SSH_PASSPHRASE, null) }
        app.profiles.save(clean)
        nav.back()
        if (app.sessions[clean.id]?.active == true) say("Mentve. A módosítás a következő kapcsolódáskor lép életbe.")
    }
    BackHandler { leave() }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            TopAppBar({ Text(if (id == null) "Új kapcsolat" else "Szerkesztés") },
                navigationIcon = { IconButton({ leave() }) { Icon(Icons.Default.Close, "Bezárás") } },
                actions = { TextButton({ save() }) { Text("Mentés") } })
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(12.dp)) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                Protocol.entries.forEachIndexed { i, proto ->
                    SegmentedButton(p.protocol == proto, {
                        if (p.port == p.protocol.defaultPort) portText = proto.defaultPort.toString()
                        p = p.copy(protocol = proto, port = portText.toIntOrNull() ?: proto.defaultPort)
                    }, SegmentedButtonDefaults.itemShape(i, Protocol.entries.size)) { Text(if (proto == Protocol.SSH) "SSH/SFTP" else proto.label) }
                }
            }
            Text(
                when (p.protocol) {
                    Protocol.RDP -> "Windows távoli asztal, valamint xrdp, GNOME és KDE távoli asztal Linuxon."
                    Protocol.VNC -> "Bármilyen gép VNC-kiszolgálója (TigerVNC, x11vnc, wayvnc, TightVNC…)."
                    Protocol.SSH -> "Fájlküldés és -fogadás SFTP-vel; alagútként a többi kapcsolat is használhatja."
                },
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            PlainField(p.name, { p = p.copy(name = it) }, "Név (nem kötelező)")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PlainField(p.host, { p = p.copy(host = it) }, "Gépnév vagy IP-cím", Modifier.weight(1f), errors["host"], uri = true)
                PlainField(portText, { portText = it.filter(Char::isDigit).take(5); p = p.copy(port = portText.toIntOrNull() ?: 0) }, "Port", Modifier.weight(0.42f), errors["port"], number = true)
            }
            PlainField(p.user, { p = p.copy(user = it) }, "Felhasználónév", hint = if (p.protocol == Protocol.VNC) "Csak ha a kiszolgáló kéri" else null)
            if (p.protocol == Protocol.RDP) PlainField(p.rdp.domain, { p = p.copy(rdp = p.rdp.copy(domain = it)) }, "Tartomány (nem kötelező)")
            SwitchRow("Jelszó mentése", p.savePassword, { p = p.copy(savePassword = it) }, "Titkosítva, a telefon biztonsági chipjéhez kötött kulccsal")
            if (p.savePassword) PasswordField(password, { password = it }, "Jelszó", hint = if (hasPassword) "Mentve. Hagyd üresen, ha nem változik." else "Üresen hagyva kapcsolódáskor kérdezi meg.")
            OutlinedButton({ tried = true; if (p.validate().keys.none { it == "host" || it == "port" }) testing = true }) { Text("Kapcsolat tesztelése") }

            if (p.protocol == Protocol.SSH) Section("SSH-kulcs és kezdőmappa", open = true) {
                SwitchRow("Belépés privát kulccsal", p.ssh.useKey, { p = p.copy(ssh = p.ssh.copy(useKey = it)) }, if (key != null) "Kulcs kiválasztva" else if (hasKey) "Kulcs mentve" else "Még nincs kulcs")
                if (p.ssh.useKey) {
                    OutlinedButton({ pickKey.launch(arrayOf("*/*")) }) { Text(if (hasKey || key != null) "Másik kulcsfájl" else "Kulcsfájl kiválasztása") }
                    PasswordField(passphrase, { passphrase = it }, "Kulcs jelmondata", hint = "Csak ha a kulcs jelmondattal védett")
                }
                PlainField(p.ssh.startPath, { p = p.copy(ssh = p.ssh.copy(startPath = it)) }, "Kezdőmappa", hint = "Üresen: a saját mappa")
            } else {
                Section("Kijelző") {
                    val d = p.display
                    Choice("Felbontás", ResolutionMode.entries, d.mode, { it.label }) { p = p.copy(display = d.copy(mode = it)) }
                    if (d.mode == ResolutionMode.FIXED) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlainField(if (d.width == 0) "" else d.width.toString(), { p = p.copy(display = d.copy(width = it.filter(Char::isDigit).take(4).toIntOrNull() ?: 0)) }, "Szélesség", Modifier.weight(1f), errors["width"], number = true)
                        PlainField(if (d.height == 0) "" else d.height.toString(), { p = p.copy(display = d.copy(height = it.filter(Char::isDigit).take(4).toIntOrNull() ?: 0)) }, "Magasság", Modifier.weight(1f), errors["height"], number = true)
                    } else {
                        Text("Méretarány: ${d.scalePercent}%")
                        Slider(d.scalePercent.toFloat(), { p = p.copy(display = d.copy(scalePercent = (it / 25).toInt() * 25)) }, valueRange = 100f..300f, steps = 7)
                        if (p.protocol == Protocol.RDP) SwitchRow("A távoli gép nagyítson", d.serverScaling, { p = p.copy(display = d.copy(serverScaling = it)) }, "Élesebb kép Windows 10/11 esetén, de több adat. Kikapcsolva kisebb felbontást kér.")
                        if (p.protocol == Protocol.VNC) SwitchRow("Távoli kép átméretezése", p.vnc.remoteResize, { p = p.copy(vnc = p.vnc.copy(remoteResize = it)) }, "Ha a kiszolgáló engedi (például TigerVNC)")
                    }
                    Choice("Színmélység", listOf(32, 24, 16, 15), d.colorDepth, { "$it bit" }) { p = p.copy(display = d.copy(colorDepth = it)) }
                    if (p.protocol == Protocol.RDP) Choice("Virtuális monitorok", listOf(1, 2, 3, 4), d.monitors, { if (it == 1) "Egy" else "$it egymás mellett" }) { p = p.copy(display = d.copy(monitors = it)) }
                    Choice("Minőség", Quality.entries, p.quality, { it.label }) { p = p.copy(quality = it) }
                }
                Section("Vezérlés és kapcsolat") {
                    Choice("Érintés", TouchMode.entries, p.touchMode, { it.label }) { p = p.copy(touchMode = it) }
                    SwitchRow("Közös vágólap", p.clipboard, { p = p.copy(clipboard = it) }, if (p.protocol == Protocol.RDP) "Szöveg és kép" else "Szöveg")
                    SwitchRow("Automatikus újracsatlakozás", p.autoReconnect, { p = p.copy(autoReconnect = it) })
                    if (p.protocol == Protocol.VNC) {
                        SwitchRow("Csak megfigyelés", p.vnc.viewOnly, { p = p.copy(vnc = p.vnc.copy(viewOnly = it)) })
                        SwitchRow("Titkosítatlan kapcsolat engedélyezése", p.vnc.allowUnencrypted, { p = p.copy(vnc = p.vnc.copy(allowUnencrypted = it)) }, "Kikapcsolva a program rákérdez. Idegen hálózaton használj SSH-alagutat.")
                    }
                }
                if (p.protocol == Protocol.RDP) {
                    Section("Hang, fájlok, nyomtató") {
                        Choice("Hang", SoundMode.entries, p.rdp.sound, { it.label }) { p = p.copy(rdp = p.rdp.copy(sound = it)) }
                        SwitchRow("Mikrofon átadása", p.rdp.microphone, {
                            if (it && ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) askMic.launch(Manifest.permission.RECORD_AUDIO)
                            else p = p.copy(rdp = p.rdp.copy(microphone = it))
                        })
                        Choice("Meghajtó a távoli gépen", DriveMode.entries, p.rdp.drive, { it.label }) {
                            p = p.copy(rdp = p.rdp.copy(drive = it))
                            if (it == DriveMode.ALL_STORAGE && Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager())
                                runCatching { ctx.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, "package:${ctx.packageName}".toUri())) }.onFailure { say("Add meg a „Minden fájl kezelése” engedélyt a rendszerbeállításokban.") }
                        }
                        SwitchRow("Nyomtató átadása", p.rdp.printer, { p = p.copy(rdp = p.rdp.copy(printer = it)) }, "A nyomat PDF-ként érkezik, és a telefon nyomtatóján vagy fájlba menthető")
                    }
                    Section("Biztonság és teljesítmény") {
                        Choice("Titkosítás", SecurityMode.entries, p.rdp.security, { it.label }) { p = p.copy(rdp = p.rdp.copy(security = it)) }
                        SwitchRow("Grafikus folyamat (GFX)", p.rdp.gfx, { p = p.copy(rdp = p.rdp.copy(gfx = it)) }, "Gyorsabb képátvitel Windows 8 és újabb xrdp esetén")
                        SwitchRow("H.264", p.rdp.h264, { p = p.copy(rdp = p.rdp.copy(h264 = it)) }, enabled = p.rdp.gfx)
                        SwitchRow("Hardveres H.264-dekódolás", p.rdp.hardwareDecode, { p = p.copy(rdp = p.rdp.copy(hardwareDecode = it)) }, "Kísérleti. Kapcsold ki, ha hibás a kép.", enabled = p.rdp.gfx && p.rdp.h264)
                        SwitchRow("Felügyeleti munkamenet", p.rdp.adminSession, { p = p.copy(rdp = p.rdp.copy(adminSession = it)) }, "Windows Server /admin mód")
                        PlainField(p.rdp.remoteProgram, { p = p.copy(rdp = p.rdp.copy(remoteProgram = it)) }, "Indítandó program", hint = "Üresen: teljes asztal")
                        PlainField(p.rdp.loadBalanceInfo, { p = p.copy(rdp = p.rdp.copy(loadBalanceInfo = it)) }, "Terheléselosztási adat", hint = "Csak kiszolgálófarmhoz")
                    }
                    Section("Távoli asztali átjáró") {
                        PlainField(p.rdp.gatewayHost, { p = p.copy(rdp = p.rdp.copy(gatewayHost = it)) }, "Átjáró címe", hint = "Üresen: nincs átjáró", uri = true)
                        if (p.rdp.gatewayHost.isNotBlank()) {
                            PlainField(if (p.rdp.gatewayPort == 0) "" else p.rdp.gatewayPort.toString(), { p = p.copy(rdp = p.rdp.copy(gatewayPort = it.filter(Char::isDigit).take(5).toIntOrNull() ?: 0)) }, "Átjáró portja", error = errors["gatewayPort"], number = true)
                            PlainField(p.rdp.gatewayUser, { p = p.copy(rdp = p.rdp.copy(gatewayUser = it)) }, "Átjáró-felhasználó", hint = "Üresen: ugyanaz, mint a gépen")
                            PlainField(p.rdp.gatewayDomain, { p = p.copy(rdp = p.rdp.copy(gatewayDomain = it)) }, "Átjáró-tartomány")
                            PasswordField(gatewayPassword, { gatewayPassword = it }, "Átjáró-jelszó")
                        }
                    }
                }
                val tunnels = profiles.filter { it.protocol == Protocol.SSH && it.id != p.id }
                Section("SSH-alagút") {
                    Choice("Kapcsolódás ezen át", listOf<Profile?>(null) + tunnels, tunnels.firstOrNull { it.id == p.sshTunnelId }, { it?.title ?: "Közvetlenül" }) { p = p.copy(sshTunnelId = it?.id) }
                    Text(if (tunnels.isEmpty()) "Előbb vegyél fel egy SSH-kapcsolatot; utána itt választható." else "A gépnevet és a portot az SSH-kiszolgáló felől nézve add meg.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Section("Ébresztés (Wake-on-LAN)") {
                PlainField(p.wol.mac, { p = p.copy(wol = p.wol.copy(mac = it.trim())) }, "MAC-cím", error = errors["mac"], hint = "Például 00:11:22:AA:BB:CC")
                PlainField(p.wol.broadcast, { p = p.copy(wol = p.wol.copy(broadcast = it.trim())) }, "Szórási cím", hint = "Azonos hálózaton jó az alapérték")
                PlainField(if (p.wol.port == 0) "" else p.wol.port.toString(), { p = p.copy(wol = p.wol.copy(port = it.filter(Char::isDigit).take(5).toIntOrNull() ?: 0)) }, "UDP-port", error = errors["wolPort"], number = true)
                SwitchRow("Ébresztés minden kapcsolódás előtt", p.wol.beforeConnect, { p = p.copy(wol = p.wol.copy(beforeConnect = it)) })
            }
        }
    }
    if (testing) ProbeDialog(p.copy(host = p.host.trim())) { testing = false }
    if (discard) AlertDialog(
        onDismissRequest = { discard = false },
        title = { Text("Elveted a módosításokat?") },
        confirmButton = { TextButton({ discard = false; nav.back() }) { Text("Elvetés") } },
        dismissButton = { TextButton({ discard = false }) { Text("Szerkesztés folytatása") } },
    )
}

/** Legfeljebb [max] bájt szövegként; nagyobb fájl biztosan nem kulcs. */
private fun java.io.InputStream.readNBytesCompat(max: Int): String {
    val buf = ByteArray(max + 1)
    var n = 0
    while (n < buf.size) { val r = read(buf, n, buf.size - n); if (r < 0) break; n += r }
    require(n <= max) { "A fájl túl nagy ahhoz, hogy kulcs legyen." }
    return String(buf, 0, n)
}

@Composable
private fun Section(title: String, open: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    var shown by rememberSaveable(title) { mutableStateOf(open) }
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().clickable(onClickLabel = if (shown) "Becsukás" else "Kinyitás") { shown = !shown }.padding(16.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Icon(if (shown) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
            }
            AnimatedVisibility(shown) { Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), Arrangement.spacedBy(10.dp), content = content) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> Choice(label: String, options: List<T>, value: T, text: (T) -> String, onChange: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(open, { open = it }) {
        OutlinedTextField(
            text(value), {}, Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
            readOnly = true, singleLine = true, label = { Text(label) }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) },
        )
        ExposedDropdownMenu(open, { open = false }) {
            options.forEach { o -> DropdownMenuItem({ Text(text(o)) }, { open = false; onChange(o) }) }
        }
    }
}
