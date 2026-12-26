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
import hu.tavasztal.R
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
import hu.tavasztal.tr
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
        if (!ok) say(tr(R.string.mic_denied))
    }
    val pickKey = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) runCatching {
            ctx.contentResolver.openInputStream(uri)!!.use { s -> s.readNBytesCompat(64 * 1024) }.also { require("PRIVATE KEY" in it) { tr(R.string.key_not_private) } }
        }.onSuccess { key = it; p = p.copy(ssh = p.ssh.copy(useKey = true)) }.onFailure { say(it.message ?: tr(R.string.key_unreadable)) }
    }

    fun leave() { if (changed) discard = true else nav.back() }
    fun save() {
        tried = true
        val clean = p.copy(name = p.name.trim(), host = p.host.trim(), user = p.user.trim(), rdp = p.rdp.copy(gatewayHost = p.rdp.gatewayHost.trim()))
        p = clean
        clean.validate().values.firstOrNull()?.let { return say(tr(R.string.fix_needed, it)) }
        if (!clean.savePassword) app.secrets.put(clean.id, Kind.PASSWORD, null) else if (password.isNotEmpty()) app.secrets.put(clean.id, Kind.PASSWORD, password)
        if (gatewayPassword.isNotEmpty()) app.secrets.put(clean.id, Kind.GATEWAY_PASSWORD, gatewayPassword)
        key?.let { app.secrets.put(clean.id, Kind.SSH_KEY, it); app.secrets.put(clean.id, Kind.SSH_PASSPHRASE, passphrase) }
        if (key == null && passphrase.isNotEmpty()) app.secrets.put(clean.id, Kind.SSH_PASSPHRASE, passphrase)
        if (!clean.ssh.useKey) { app.secrets.put(clean.id, Kind.SSH_KEY, null); app.secrets.put(clean.id, Kind.SSH_PASSPHRASE, null) }
        runCatching { app.profiles.save(clean) }.onFailure { return say(it.message.orEmpty()) }
        nav.back()
        if (app.sessions[clean.id]?.active == true) say(tr(R.string.saved_applies_later))
    }
    BackHandler { leave() }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            TopAppBar({ Text(if (id == null) tr(R.string.new_connection) else tr(R.string.edit)) },
                navigationIcon = { IconButton({ leave() }) { Icon(Icons.Default.Close, tr(R.string.close)) } },
                actions = { TextButton({ save() }) { Text(tr(R.string.save)) } })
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
                    Protocol.RDP -> tr(R.string.about_rdp)
                    Protocol.VNC -> tr(R.string.about_vnc)
                    Protocol.SSH -> tr(R.string.about_ssh)
                },
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            PlainField(p.name, { p = p.copy(name = it) }, tr(R.string.name_optional))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PlainField(p.host, { p = p.copy(host = it) }, tr(R.string.host_or_ip), Modifier.weight(1f), errors["host"], uri = true)
                PlainField(portText, { portText = it.filter(Char::isDigit).take(5); p = p.copy(port = portText.toIntOrNull() ?: 0) }, "Port", Modifier.weight(0.42f), errors["port"], number = true)
            }
            PlainField(p.user, { p = p.copy(user = it) }, tr(R.string.user_name), hint = if (p.protocol == Protocol.VNC) tr(R.string.only_if_server_asks) else null)
            if (p.protocol == Protocol.RDP) PlainField(p.rdp.domain, { p = p.copy(rdp = p.rdp.copy(domain = it)) }, tr(R.string.domain_optional))
            SwitchRow(tr(R.string.password_save), p.savePassword, { p = p.copy(savePassword = it) }, tr(R.string.password_save_note))
            if (p.savePassword) PasswordField(password, { password = it }, tr(R.string.password), hint = if (hasPassword) tr(R.string.password_saved_hint) else tr(R.string.password_ask_hint))
            OutlinedButton({ tried = true; if (p.validate().keys.none { it == "host" || it == "port" }) testing = true }) { Text(tr(R.string.test_connection)) }

            if (p.protocol == Protocol.SSH) Section(tr(R.string.sec_ssh_key), open = true) {
                SwitchRow(tr(R.string.use_key), p.ssh.useKey, { p = p.copy(ssh = p.ssh.copy(useKey = it)) }, if (key != null) tr(R.string.key_chosen) else if (hasKey) tr(R.string.key_saved) else tr(R.string.key_none))
                if (p.ssh.useKey) {
                    OutlinedButton({ pickKey.launch(arrayOf("*/*")) }) { Text(if (hasKey || key != null) tr(R.string.key_other) else tr(R.string.key_choose)) }
                    PasswordField(passphrase, { passphrase = it }, tr(R.string.key_passphrase), hint = tr(R.string.key_passphrase_hint))
                }
                PlainField(p.ssh.startPath, { p = p.copy(ssh = p.ssh.copy(startPath = it)) }, tr(R.string.start_folder), hint = tr(R.string.start_folder_hint))
            } else {
                Section(tr(R.string.sec_display)) {
                    val d = p.display
                    Choice(tr(R.string.resolution), ResolutionMode.entries, d.mode, { it.label }) { p = p.copy(display = d.copy(mode = it)) }
                    if (d.mode == ResolutionMode.FIXED) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlainField(if (d.width == 0) "" else d.width.toString(), { p = p.copy(display = d.copy(width = it.filter(Char::isDigit).take(4).toIntOrNull() ?: 0)) }, tr(R.string.width), Modifier.weight(1f), errors["width"], number = true)
                        PlainField(if (d.height == 0) "" else d.height.toString(), { p = p.copy(display = d.copy(height = it.filter(Char::isDigit).take(4).toIntOrNull() ?: 0)) }, tr(R.string.height), Modifier.weight(1f), errors["height"], number = true)
                    } else {
                        Text(tr(R.string.scale, d.scalePercent))
                        Slider(d.scalePercent.toFloat(), { p = p.copy(display = d.copy(scalePercent = (it / 25).toInt() * 25)) }, valueRange = 100f..300f, steps = 7)
                        if (p.protocol == Protocol.RDP) SwitchRow(tr(R.string.server_scaling), d.serverScaling, { p = p.copy(display = d.copy(serverScaling = it)) }, tr(R.string.server_scaling_note))
                        if (p.protocol == Protocol.VNC) SwitchRow(tr(R.string.remote_resize), p.vnc.remoteResize, { p = p.copy(vnc = p.vnc.copy(remoteResize = it)) }, tr(R.string.remote_resize_note))
                    }
                    Choice(tr(R.string.color_depth), listOf(32, 24, 16, 15), d.colorDepth, { "$it bit" }) { p = p.copy(display = d.copy(colorDepth = it)) }
                    if (p.protocol == Protocol.RDP) Choice(tr(R.string.virtual_monitors), listOf(1, 2, 3, 4), d.monitors, { if (it == 1) tr(R.string.monitor_one) else tr(R.string.monitors_side, it) }) { p = p.copy(display = d.copy(monitors = it)) }
                    Choice(tr(R.string.quality), Quality.entries, p.quality, { it.label }) { p = p.copy(quality = it) }
                }
                Section(tr(R.string.sec_control)) {
                    Choice(tr(R.string.touch), TouchMode.entries, p.touchMode, { it.label }) { p = p.copy(touchMode = it) }
                    SwitchRow(tr(R.string.shared_clipboard), p.clipboard, { p = p.copy(clipboard = it) }, if (p.protocol == Protocol.RDP) tr(R.string.clip_text_image) else tr(R.string.clip_text))
                    SwitchRow(tr(R.string.auto_reconnect), p.autoReconnect, { p = p.copy(autoReconnect = it) })
                    if (p.protocol == Protocol.VNC) {
                        SwitchRow(tr(R.string.view_only), p.vnc.viewOnly, { p = p.copy(vnc = p.vnc.copy(viewOnly = it)) })
                        SwitchRow(tr(R.string.allow_unencrypted), p.vnc.allowUnencrypted, { p = p.copy(vnc = p.vnc.copy(allowUnencrypted = it)) }, tr(R.string.allow_unencrypted_note))
                    }
                }
                if (p.protocol == Protocol.RDP) {
                    Section(tr(R.string.sec_devices)) {
                        Choice(tr(R.string.sound), SoundMode.entries, p.rdp.sound, { it.label }) { p = p.copy(rdp = p.rdp.copy(sound = it)) }
                        SwitchRow(tr(R.string.microphone), p.rdp.microphone, {
                            if (it && ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) askMic.launch(Manifest.permission.RECORD_AUDIO)
                            else p = p.copy(rdp = p.rdp.copy(microphone = it))
                        })
                        // Android 10-en a teljes tárhely a mai engedélyekkel nem érhető el.
                        Choice(tr(R.string.drive), DriveMode.entries.filter { it != DriveMode.ALL_STORAGE || Build.VERSION.SDK_INT >= 30 }, p.rdp.drive, { it.label }) {
                            p = p.copy(rdp = p.rdp.copy(drive = it))
                            if (it == DriveMode.ALL_STORAGE && Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager())
                                runCatching { ctx.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, "package:${ctx.packageName}".toUri())) }.onFailure { say(tr(R.string.all_files_hint)) }
                        }
                        SwitchRow(tr(R.string.printer), p.rdp.printer, { p = p.copy(rdp = p.rdp.copy(printer = it)) }, tr(R.string.printer_note))
                    }
                    Section(tr(R.string.sec_security)) {
                        Choice(tr(R.string.encryption), SecurityMode.entries, p.rdp.security, { it.label }) { p = p.copy(rdp = p.rdp.copy(security = it)) }
                        SwitchRow(tr(R.string.gfx), p.rdp.gfx, { p = p.copy(rdp = p.rdp.copy(gfx = it)) }, tr(R.string.gfx_note))
                        SwitchRow("H.264", p.rdp.h264, { p = p.copy(rdp = p.rdp.copy(h264 = it)) }, enabled = p.rdp.gfx)
                        SwitchRow(tr(R.string.hw_h264), p.rdp.hardwareDecode, { p = p.copy(rdp = p.rdp.copy(hardwareDecode = it)) }, tr(R.string.hw_h264_note), enabled = p.rdp.gfx && p.rdp.h264)
                        SwitchRow(tr(R.string.admin_session), p.rdp.adminSession, { p = p.copy(rdp = p.rdp.copy(adminSession = it)) }, tr(R.string.admin_session_note))
                        PlainField(p.rdp.remoteProgram, { p = p.copy(rdp = p.rdp.copy(remoteProgram = it)) }, tr(R.string.remote_program), hint = tr(R.string.remote_program_hint))
                        PlainField(p.rdp.loadBalanceInfo, { p = p.copy(rdp = p.rdp.copy(loadBalanceInfo = it)) }, tr(R.string.load_balance), hint = tr(R.string.load_balance_hint))
                    }
                    Section(tr(R.string.sec_gateway)) {
                        PlainField(p.rdp.gatewayHost, { p = p.copy(rdp = p.rdp.copy(gatewayHost = it)) }, tr(R.string.gateway_host), hint = tr(R.string.gateway_host_hint), uri = true)
                        if (p.rdp.gatewayHost.isNotBlank()) {
                            PlainField(if (p.rdp.gatewayPort == 0) "" else p.rdp.gatewayPort.toString(), { p = p.copy(rdp = p.rdp.copy(gatewayPort = it.filter(Char::isDigit).take(5).toIntOrNull() ?: 0)) }, tr(R.string.gateway_port), error = errors["gatewayPort"], number = true)
                            PlainField(p.rdp.gatewayUser, { p = p.copy(rdp = p.rdp.copy(gatewayUser = it)) }, tr(R.string.gateway_user), hint = tr(R.string.gateway_user_hint))
                            PlainField(p.rdp.gatewayDomain, { p = p.copy(rdp = p.rdp.copy(gatewayDomain = it)) }, tr(R.string.gateway_domain))
                            PasswordField(gatewayPassword, { gatewayPassword = it }, tr(R.string.gateway_password))
                        }
                    }
                }
                val tunnels = profiles.filter { it.protocol == Protocol.SSH && it.id != p.id }
                Section(tr(R.string.sec_tunnel)) {
                    Choice(tr(R.string.connect_via), listOf<Profile?>(null) + tunnels, tunnels.firstOrNull { it.id == p.sshTunnelId }, { it?.title ?: tr(R.string.directly) }) { p = p.copy(sshTunnelId = it?.id) }
                    Text(if (tunnels.isEmpty()) tr(R.string.tunnel_none) else tr(R.string.tunnel_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Section(tr(R.string.wake)) {
                PlainField(p.wol.mac, { p = p.copy(wol = p.wol.copy(mac = it.trim())) }, tr(R.string.mac_address), error = errors["mac"], hint = tr(R.string.mac_hint))
                PlainField(p.wol.broadcast, { p = p.copy(wol = p.wol.copy(broadcast = it.trim())) }, tr(R.string.broadcast), hint = tr(R.string.broadcast_hint))
                PlainField(if (p.wol.port == 0) "" else p.wol.port.toString(), { p = p.copy(wol = p.wol.copy(port = it.filter(Char::isDigit).take(5).toIntOrNull() ?: 0)) }, tr(R.string.udp_port), error = errors["wolPort"], number = true)
                SwitchRow(tr(R.string.wake_before), p.wol.beforeConnect, { p = p.copy(wol = p.wol.copy(beforeConnect = it)) })
            }
        }
    }
    if (testing) ProbeDialog(p.copy(host = p.host.trim())) { testing = false }
    if (discard) AlertDialog(
        onDismissRequest = { discard = false },
        title = { Text(tr(R.string.discard_title)) },
        confirmButton = { TextButton({ discard = false; nav.back() }) { Text(tr(R.string.discard)) } },
        dismissButton = { TextButton({ discard = false }) { Text(tr(R.string.keep_editing)) } },
    )
}

/** Legfeljebb [max] bájt szövegként; nagyobb fájl biztosan nem kulcs. */
private fun java.io.InputStream.readNBytesCompat(max: Int): String {
    val buf = ByteArray(max + 1)
    var n = 0
    while (n < buf.size) { val r = read(buf, n, buf.size - n); if (r < 0) break; n += r }
    require(n <= max) { tr(R.string.key_too_large) }
    return String(buf, 0, n)
}

@Composable
private fun Section(title: String, open: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    var shown by rememberSaveable(title) { mutableStateOf(open) }
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().clickable(onClickLabel = if (shown) tr(R.string.collapse) else tr(R.string.expand)) { shown = !shown }.padding(16.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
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
