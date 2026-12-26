package hu.tavasztal.ui

import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardCommandKey
import androidx.compose.material.icons.filled.Monitor
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import hu.tavasztal.App
import hu.tavasztal.R
import hu.tavasztal.data.Protocol
import hu.tavasztal.data.TouchMode
import hu.tavasztal.input.KeyboardController
import hu.tavasztal.input.MouseButton
import hu.tavasztal.input.RemoteKey
import hu.tavasztal.session.ClipboardBridge
import hu.tavasztal.session.DisplaySize
import hu.tavasztal.session.RemoteSession
import hu.tavasztal.session.SessionState
import hu.tavasztal.tr
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SessionScreen(s: RemoteSession, view: RemoteDesktopView, activity: Activity) {
    val app = App.of(activity)
    val state by s.state.collectAsStateWithLifecycle()
    val monitors by s.monitors.collectAsStateWithLifecycle()
    var size by remember { mutableStateOf(IntSize.Zero) }
    var bar by rememberSaveable { mutableStateOf(false) }
    var keys by rememberSaveable { mutableStateOf(false) }
    var leaving by remember(s) { mutableStateOf(false) }
    var showInfo by remember(s) { mutableStateOf(false) }
    var touchMode by remember(s) { mutableStateOf(s.profile.touchMode) }
    val imeOpen = WindowInsets.isImeVisible
    val connected = state == SessionState.Connected
    val displaySize = { DisplaySize.of(s.profile.display, size.width, size.height) }

    fun keyboard(show: Boolean) { if (show) { view.showIme(); keys = true } else { view.hideIme(); keys = false } }
    view.onKeyboardSwipe = { keyboard(it) }

    LaunchedEffect(s, size) {
        if (size == IntSize.Zero) return@LaunchedEffect
        view.fullHeight = size.height
        if (s.state.value == SessionState.Idle) {
            // Fekvő tájolást kértünk: megvárjuk az elforgatást, hogy ne álló méretű asztal nyíljon.
            if (activity.requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE && size.width < size.height) delay(900)
            app.sessions.start(s, displaySize())
        } else {
            delay(500)
            if (s.active) s.resize(displaySize())
        }
    }
    // A jelszókérdésnél megnyílt billentyűzet ne takarja a megérkezett asztalt.
    // Az elrejtést a rendszer csak akkor hajtja végre, amikor a párbeszédablak után már ez az ablak kapta meg a fókuszt.
    LaunchedEffect(connected) {
        if (!connected) return@LaunchedEffect
        repeat(12) {
            delay(200)
            if (keys) return@LaunchedEffect
            if (view.hasWindowFocus()) { view.hideIme(); if (it > 2 && !view.imeVisible) return@LaunchedEffect }
        }
    }
    BackHandler { if (bar) bar = false else leaving = true }

    Box(Modifier.fillMaxSize().background(Color.Black).windowInsetsPadding(WindowInsets.displayCutout).onSizeChanged { size = it }) {
        Column(Modifier.fillMaxSize().imePadding()) {
            AndroidView({ view.also { v -> (v.parent as? android.view.ViewGroup)?.removeView(v) } }, Modifier.weight(1f).fillMaxWidth())
            if (keys && connected) view.keyboard?.let { KeyRow(it, view) }
        }
        if (connected) Toolbar(
            open = bar, onToggle = { bar = !bar }, touchMode = touchMode, monitors = monitors.size,
            onKeyboard = { keyboard(!imeOpen) },
            onKeys = { keys = !keys },
            onTouchMode = {
                touchMode = if (touchMode == TouchMode.TRACKPAD) TouchMode.DIRECT else TouchMode.TRACKPAD
                view.touchMode = touchMode
                app.profiles[s.profile.id]?.let { p -> runCatching { app.profiles.save(p.copy(touchMode = touchMode)) }.onFailure { e -> android.widget.Toast.makeText(activity, e.message, android.widget.Toast.LENGTH_LONG).show() } }
            },
            onFit = {
                val v = view.viewport
                if (v.isZoomed) v.fit() else v.zoomTo(maxOf(v.coverScale, v.fitScale * 2f), view.width / 2f, view.height / 2f)
                view.invalidate()
            },
            onMonitor = { monitors.getOrNull(it)?.let(view::showMonitor) },
            onAll = { view.viewport.fit(); view.invalidate() },
            menu = { close ->
                SessionMenu(close, s, view, activity, onInfo = { showInfo = true }, onShortcut = { view.keyboard?.chord(it) })
            },
            onExit = { leaving = true },
        )
        when (val st = state) {
            SessionState.Idle, SessionState.Connected -> Unit
            is SessionState.Connecting -> Status(s.profile.title, st.step, busy = true) { OutlinedButton({ s.stop() }) { Text(tr(R.string.cancel)) } }
            is SessionState.Reconnecting -> Status(tr(R.string.connection_lost_title), tr(R.string.reconnecting_attempt, st.attempt), busy = true) { OutlinedButton({ s.stop() }) { Text(tr(R.string.disconnect)) } }
            is SessionState.Ended -> if (st.message != null) Status(tr(R.string.connection_ended), st.message, busy = false) {
                OutlinedButton({ app.sessions.forget(s.profile.id); activity.finish() }) { Text(tr(R.string.close)) }
                Button({ app.sessions.start(s, displaySize()) }) { Text(tr(R.string.reconnect)) }
            }
        }
    }

    PromptDialog(s.prompter)
    if (leaving) AlertDialog(
        onDismissRequest = { leaving = false },
        title = { Text(tr(R.string.leave_title, s.profile.title)) },
        text = { Text(tr(R.string.leave_text)) },
        confirmButton = { TextButton({ leaving = false; if (s.active) s.stop() else { app.sessions.forget(s.profile.id); activity.finish() } }) { Text(tr(R.string.disconnect)) } },
        dismissButton = { TextButton({ leaving = false; activity.finish() }) { Text(tr(R.string.leave_background)) } },
    )
    if (showInfo) {
        val info by s.info.collectAsStateWithLifecycle()
        AlertDialog(
            onDismissRequest = { showInfo = false },
            title = { Text(s.profile.title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
                    (listOf(tr(R.string.info_address) to s.profile.address, tr(R.string.info_protocol) to s.profile.protocol.label) + info).forEach { (k, v) ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(k, Modifier.widthIn(min = 110.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(v, Modifier.weight(1f))
                        }
                    }
                }
            },
            confirmButton = { TextButton({ showInfo = false }) { Text(tr(R.string.ok)) } },
        )
    }
}

@Composable
private fun Status(title: String, text: String, busy: Boolean, buttons: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0xB30A1015)).imePadding(), Alignment.Center) {
        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.padding(24.dp).widthIn(max = 480.dp)) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
                Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                if (busy) CircularProgressIndicator(Modifier.size(32.dp))
                Text(text, textAlign = TextAlign.Center)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { buttons() }
            }
        }
    }
}

/** Kis fogantyú felül középen (oldalra húzható, hogy ne takarjon); koppintásra lenyílik a sáv. */
@Composable
private fun BoxScope.Toolbar(
    open: Boolean, onToggle: () -> Unit, touchMode: TouchMode, monitors: Int,
    onKeyboard: () -> Unit, onKeys: () -> Unit, onTouchMode: () -> Unit, onFit: () -> Unit,
    onMonitor: (Int) -> Unit, onAll: () -> Unit,
    menu: @Composable (close: () -> Unit) -> Unit, onExit: () -> Unit,
) {
    var shift by rememberSaveable { mutableFloatStateOf(0f) }
    var limit by remember { mutableIntStateOf(0) }
    val back = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f)
    Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().onSizeChanged { limit = it.width / 2 - 80 }, horizontalAlignment = Alignment.CenterHorizontally) {
        AnimatedVisibility(open) {
            Surface(color = back, contentColor = MaterialTheme.colorScheme.onSurface, shape = RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp)) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Tool(Icons.Default.Keyboard, tr(R.string.tool_keyboard), onKeyboard)
                    Tool(Icons.Default.KeyboardCommandKey, tr(R.string.tool_keys), onKeys)
                    Tool(if (touchMode == TouchMode.TRACKPAD) Icons.Default.Mouse else Icons.Default.TouchApp, if (touchMode == TouchMode.TRACKPAD) tr(R.string.tool_trackpad) else tr(R.string.tool_direct), onTouchMode)
                    Tool(Icons.Default.FitScreen, tr(R.string.tool_fit), onFit)
                    if (monitors > 1) Box {
                        var list by remember { mutableStateOf(false) }
                        Tool(Icons.Default.Monitor, tr(R.string.tool_monitors)) { list = true }
                        DropdownMenu(list, { list = false }) {
                            DropdownMenuItem({ Text(tr(R.string.monitors_all)) }, { list = false; onAll() })
                            repeat(monitors) { i -> DropdownMenuItem({ Text(tr(R.string.monitor_n, i + 1)) }, { list = false; onMonitor(i) }) }
                        }
                    }
                    Box {
                        var list by remember { mutableStateOf(false) }
                        Tool(Icons.Default.MoreVert, tr(R.string.tool_more)) { list = true }
                        DropdownMenu(list, { list = false }) { menu { list = false } }
                    }
                    Tool(Icons.Default.PowerSettingsNew, tr(R.string.leave), onExit)
                }
            }
        }
        Box(
            Modifier.offset { IntOffset(shift.roundToInt(), 0) }
                .pointerInput(limit) { detectHorizontalDragGestures { _, dx -> shift = (shift + dx).coerceIn(-limit.toFloat().coerceAtLeast(0f), limit.toFloat().coerceAtLeast(0f)) } }
                .size(72.dp, 30.dp).clickable(onClick = onToggle)
                .semantics { contentDescription = if (open) tr(R.string.toolbar_close) else tr(R.string.toolbar_open) },
            Alignment.TopCenter,
        ) {
            Surface(color = back.copy(alpha = if (open) 0.94f else 0.6f), contentColor = MaterialTheme.colorScheme.onSurface, shape = RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp)) {
                Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, Modifier.size(56.dp, 20.dp))
            }
        }
    }
}

@Composable
private fun Tool(icon: ImageVector, label: String, onClick: () -> Unit) =
    IconButton(onClick, Modifier.size(52.dp)) { Icon(icon, label) }

private val shortcuts get() = listOf(
    "Ctrl+Alt+Del" to listOf(RemoteKey.CTRL, RemoteKey.ALT, RemoteKey.DELETE),
    tr(R.string.sc_start) to listOf(RemoteKey.WIN),
    tr(R.string.sc_desktop) to listOf(RemoteKey.WIN, RemoteKey.D),
    tr(R.string.sc_files) to listOf(RemoteKey.WIN, RemoteKey.E),
    tr(R.string.sc_run) to listOf(RemoteKey.WIN, RemoteKey.R),
    tr(R.string.sc_lock) to listOf(RemoteKey.WIN, RemoteKey.L),
    tr(R.string.sc_switch) to listOf(RemoteKey.ALT, RemoteKey.TAB),
    tr(R.string.sc_close) to listOf(RemoteKey.ALT, RemoteKey.F4),
    tr(R.string.sc_tasks) to listOf(RemoteKey.CTRL, RemoteKey.SHIFT, RemoteKey.ESC),
    tr(R.string.sc_screenshot) to listOf(RemoteKey.PRINT_SCREEN),
)

@Composable
private fun SessionMenu(close: () -> Unit, s: RemoteSession, view: RemoteDesktopView, activity: Activity, onInfo: () -> Unit, onShortcut: (List<RemoteKey>) -> Unit) {
    val app = App.of(activity)
    shortcuts.forEach { (label, keys) -> DropdownMenuItem({ Text(label) }, { close(); onShortcut(keys) }) }
    HorizontalDivider()
    // Belépőképernyőn, ahol a vágólap még nem él, a tartalom leütésekként is átvihető.
    DropdownMenuItem({ Text(tr(R.string.type_clipboard)) }, { close(); ClipboardBridge.text(activity)?.let { view.keyboard?.type(it) } })
    DropdownMenuItem({ Text(tr(R.string.rotate)) }, {
        close()
        val landscape = activity.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        activity.requestedOrientation = if (landscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    })
    DropdownMenuItem({ Text(tr(R.string.shared_folder)) }, { close(); activity.startActivity(MainActivity.sharedFolder(activity).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) })
    val profiles by app.profiles.profiles.collectAsStateWithLifecycle()
    profiles.firstOrNull { it.protocol == Protocol.SSH && (it.id == s.profile.sshTunnelId || it.host.equals(s.profile.host, true)) }?.let { ssh ->
        DropdownMenuItem({ Text(tr(R.string.sftp_manager, ssh.title)) }, { close(); activity.startActivity(MainActivity.sftp(activity, ssh.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) })
    }
    DropdownMenuItem({ Text(tr(R.string.connection_details)) }, { close(); onInfo() })
}

private val rowKeys = listOf(
    RemoteKey.ESC, RemoteKey.TAB, RemoteKey.LEFT, RemoteKey.UP, RemoteKey.DOWN, RemoteKey.RIGHT, RemoteKey.ENTER, RemoteKey.BACKSPACE,
    RemoteKey.DELETE, RemoteKey.HOME, RemoteKey.END, RemoteKey.PAGE_UP, RemoteKey.PAGE_DOWN, RemoteKey.INSERT,
    RemoteKey.F1, RemoteKey.F2, RemoteKey.F3, RemoteKey.F4, RemoteKey.F5, RemoteKey.F6, RemoteKey.F7, RemoteKey.F8,
    RemoteKey.F9, RemoteKey.F10, RemoteKey.F11, RemoteKey.F12, RemoteKey.PRINT_SCREEN, RemoteKey.PAUSE, RemoteKey.CAPS_LOCK, RemoteKey.MENU, RemoteKey.ALT_GR,
)

@Composable
private fun KeyRow(k: KeyboardController, view: RemoteDesktopView) {
    val mods by k.mods.collectAsStateWithLifecycle()
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        KeyboardController.MODIFIERS.forEach { m ->
            val on = mods.getValue(m)
            Key(
                m.label,
                when (on) { KeyboardController.Mod.OFF -> MaterialTheme.colorScheme.surfaceContainerHighest; KeyboardController.Mod.ONCE -> MaterialTheme.colorScheme.primaryContainer; KeyboardController.Mod.LOCKED -> MaterialTheme.colorScheme.secondary },
                if (on == KeyboardController.Mod.LOCKED) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSurface,
                when (on) { KeyboardController.Mod.OFF -> tr(R.string.mod_off, m.label); KeyboardController.Mod.ONCE -> tr(R.string.mod_once, m.label); KeyboardController.Mod.LOCKED -> tr(R.string.mod_locked, m.label) },
            ) { k.toggle(m) }
        }
        rowKeys.forEach { r -> Key(if (r == RemoteKey.MENU) tr(R.string.key_menu) else r.label) { k.press(r) } }
        listOf(tr(R.string.mouse_left) to MouseButton.LEFT, tr(R.string.mouse_middle) to MouseButton.MIDDLE, tr(R.string.mouse_right) to MouseButton.RIGHT).forEach { (t, b) -> Key(t, description = tr(R.string.mouse_button, t)) { view.click(b) } }
    }
}

@Composable
private fun Key(label: String, color: Color = MaterialTheme.colorScheme.surfaceContainerHighest, text: Color = MaterialTheme.colorScheme.onSurface, description: String? = null, onClick: () -> Unit) {
    Surface(onClick, Modifier.height(44.dp).widthIn(min = 48.dp).semantics { if (description != null) contentDescription = description }, shape = RoundedCornerShape(8.dp), color = color, contentColor = text) {
        Box(Modifier.padding(horizontal = 12.dp), Alignment.Center) { Text(label, style = MaterialTheme.typography.labelLarge) }
    }
}
