package hu.tavasztal.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.FolderShared
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SyncAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import hu.tavasztal.App
import hu.tavasztal.data.Profile
import hu.tavasztal.data.Protocol
import hu.tavasztal.net.Probe
import hu.tavasztal.net.WakeOnLan
import hu.tavasztal.session.RemoteSession
import hu.tavasztal.session.SessionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionList(nav: Nav, snack: SnackbarHostState, say: (String) -> Unit) {
    val ctx = LocalContext.current
    val app = App.of(ctx)
    val profiles by app.profiles.profiles.collectAsStateWithLifecycle()
    val live by app.sessions.sessions.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var testing by remember { mutableStateOf<Profile?>(null) }
    var deleting by remember { mutableStateOf<Profile?>(null) }

    fun open(p: Profile) {
        app.profiles.touch(p.id)
        if (p.protocol == Protocol.SSH) nav.go(Route.sftp(p.id)) else ctx.startActivity(SessionActivity.intent(ctx, p.id))
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            TopAppBar({ Text("TávAsztal") }, actions = {
                IconButton({ nav.go(Route.SHARED) }) { Icon(Icons.Default.FolderShared, "Megosztott mappa") }
                IconButton({ nav.go(Route.SETTINGS) }) { Icon(Icons.Default.Settings, "Beállítások") }
            })
        },
        floatingActionButton = {
            if (profiles.isNotEmpty()) ExtendedFloatingActionButton(onClick = { nav.go(Route.edit(null)) }, icon = { Icon(Icons.Default.Add, null) }, text = { Text("Új kapcsolat") })
        },
    ) { pad ->
        if (profiles.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(32.dp), Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
                Icon(Icons.Default.DesktopWindows, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                Text("Még nincs mentett kapcsolat", style = MaterialTheme.typography.headlineSmall)
                Text("Windows és xrdp-s Linux géphez válaszd az RDP-t, VNC-kiszolgálóhoz a VNC-t, fájlküldéshez az SSH-t.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button({ nav.go(Route.edit(null)) }) { Text("Kapcsolat felvétele") }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, pad.calculateTopPadding() + 4.dp, 16.dp, pad.calculateBottomPadding() + 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(profiles.sortedWith(compareByDescending<Profile> { it.lastUsed }.thenBy { it.title.lowercase() }), key = { it.id }) { p ->
                    ConnectionRow(p, live[p.id], onOpen = { open(p) }) { close ->
                        DropdownMenuItem({ Text("Szerkesztés") }, { close(); nav.go(Route.edit(p.id)) })
                        DropdownMenuItem({ Text("Kapcsolat tesztelése") }, { close(); testing = p })
                        if (p.wol.mac.isNotBlank()) DropdownMenuItem({ Text("Ébresztés (Wake-on-LAN)") }, {
                            close()
                            scope.launch {
                                val r = withContext(Dispatchers.IO) { runCatching { WakeOnLan.send(p.wol.mac, p.wol.broadcast, p.wol.port) } }
                                say(r.fold({ "Az ébresztőcsomag elment: ${p.title}" }, { "Az ébresztőcsomag nem ment el: ${it.message}" }))
                            }
                        })
                        DropdownMenuItem({ Text("Másolat készítése") }, {
                            close()
                            val copy = p.copy(id = UUID.randomUUID().toString(), name = "${p.title} (másolat)", lastUsed = 0)
                            app.profiles.save(copy)
                            say("A másolat elkészült, a jelszót újra meg kell adni benne.")
                        })
                        if (live[p.id]?.active == true) DropdownMenuItem({ Text("Bontás") }, { close(); live[p.id]?.stop() })
                        DropdownMenuItem({ Text("Törlés", color = MaterialTheme.colorScheme.error) }, { close(); deleting = p })
                    }
                }
            }
        }
    }

    testing?.let { ProbeDialog(it) { testing = null } }
    deleting?.let { p ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Törlöd ezt a kapcsolatot?") },
            text = { Text("${p.title} (${p.address}) és a hozzá mentett jelszó törlődik a telefonról. A távoli gépen semmi nem változik.") },
            confirmButton = { TextButton({ live[p.id]?.stop(); app.secrets.deleteAll(p.id); app.profiles.delete(p.id); deleting = null }) { Text("Törlés", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ deleting = null }) { Text("Mégse") } },
        )
    }
}

@Composable
private fun ConnectionRow(p: Profile, session: RemoteSession?, onOpen: () -> Unit, menu: @Composable (close: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val state = session?.state?.collectAsStateWithLifecycle()?.value
    val status = when (state) {
        is SessionState.Connected -> "Nyitva, koppints a visszatéréshez"
        is SessionState.Connecting -> "Kapcsolódik…"
        is SessionState.Reconnecting -> "Újracsatlakozik…"
        else -> null
    }
    Surface(shape = RoundedCornerShape(16.dp), color = if (status != null) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Icon(when (p.protocol) { Protocol.RDP -> Icons.Default.DesktopWindows; Protocol.VNC -> Icons.Default.ScreenShare; Protocol.SSH -> Icons.Default.SyncAlt }, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(p.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(status ?: listOfNotNull(p.protocol.label, p.user.ifBlank { null }, p.address).joinToString("  ·  "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box {
                IconButton({ open = true }) { Icon(Icons.Default.MoreVert, "Műveletek: ${p.title}") }
                DropdownMenu(open, { open = false }) { menu { open = false } }
            }
        }
    }
}

@Composable
fun ProbeDialog(p: Profile, onClose: () -> Unit) {
    var result by remember(p) { mutableStateOf<Probe.Result?>(null) }
    LaunchedEffect(p) { result = withContext(Dispatchers.IO) { Probe.run(p.protocol, p.host, p.port) } }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Kapcsolat tesztelése") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                val r = result
                if (r == null) Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(24.dp)); Text("Próba: ${p.address}") }
                else {
                    Text(r.summary, color = if (r.ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error)
                    r.details.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    if (r.ok) Text("Válaszidő: ${r.millis} ms. A próba a felhasználónevet és a jelszót nem ellenőrzi.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (p.sshTunnelId != null) Text("A próba közvetlenül kapcsolódik, az SSH-alagutat nem használja.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { TextButton(onClose) { Text("Bezárás") } },
    )
}
