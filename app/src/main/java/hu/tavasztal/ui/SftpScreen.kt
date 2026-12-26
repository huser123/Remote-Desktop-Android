package hu.tavasztal.ui

import android.net.Uri
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import hu.tavasztal.App
import hu.tavasztal.R
import hu.tavasztal.files.SaveTarget
import hu.tavasztal.files.SharedFolder
import hu.tavasztal.ssh.RemoteFile
import hu.tavasztal.ssh.SftpClient
import hu.tavasztal.tr
import hu.tavasztal.trn

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SftpScreen(id: String, incoming: List<Uri>, onIncomingDone: () -> Unit, nav: Nav, snack: SnackbarHostState, say: (String) -> Unit) {
    val ctx = LocalContext.current
    val m = viewModel<SftpModel>()
    val profile = App.of(ctx).profiles[id]
    var naming by remember { mutableStateOf<RemoteFile?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<RemoteFile?>(null) }
    var fromShared by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { m.upload(m.fromUris(it), say) }
    LaunchedEffect(id) { m.open(id) }
    LaunchedEffect(m.cancelled) { if (m.cancelled && m.files == null) nav.back() }

    fun leave() { m.disconnect(); nav.back() }
    BackHandler { if (m.files != null && m.path != "/" && m.path.isNotEmpty() && !m.busy) m.go(SftpClient.parent(m.path)) else leave() }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            TopAppBar({ Text(profile?.title ?: "SFTP", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton({ leave() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr(R.string.back)) } },
                actions = {
                    if (m.files != null) {
                        IconButton({ m.refresh() }) { Icon(Icons.Default.Refresh, tr(R.string.refresh)) }
                        IconButton({ creating = true }) { Icon(Icons.Default.CreateNewFolder, tr(R.string.new_folder)) }
                        Box {
                            var open by remember { mutableStateOf(false) }
                            IconButton({ open = true }) { Icon(Icons.Default.UploadFile, tr(R.string.upload)) }
                            DropdownMenu(open, { open = false }) {
                                DropdownMenuItem({ Text(tr(R.string.files_from_phone)) }, { open = false; pick.launch(arrayOf("*/*")) })
                                DropdownMenuItem({ Text(tr(R.string.from_shared)) }, { open = false; fromShared = true })
                            }
                        }
                    }
                })
        },
        bottomBar = {
            m.transfer?.let { t ->
                Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp, 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                            Text((if (t.upload) tr(R.string.upload) else tr(R.string.download)) + (if (t.count > 1) " (${t.index}/${t.count})" else "") + ": ${t.name}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (t.total > 0) LinearProgressIndicator({ (t.done / t.total.toFloat()).coerceIn(0f, 1f) }, Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text(Formatter.formatShortFileSize(ctx, t.done) + if (t.total > 0) " / " + Formatter.formatShortFileSize(ctx, t.total) else "", style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton({ m.stopTransfer() }) { Text(tr(R.string.stop)) }
                    }
                }
            } ?: if (incoming.isNotEmpty() && m.files != null) Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp, 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Text(trn(R.plurals.files_waiting, incoming.size), Modifier.weight(1f))
                    Button({ if (m.upload(m.fromUris(incoming), say)) onIncomingDone() }) { Text(tr(R.string.upload_here)) }
                }
            } else Unit
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            val files = m.files
            if (m.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            m.error?.let { e ->
                Surface(color = MaterialTheme.colorScheme.errorContainer) {
                    Row(Modifier.fillMaxWidth().padding(16.dp, 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                        Text(e, Modifier.weight(1f), color = MaterialTheme.colorScheme.onErrorContainer)
                        TextButton({ m.connect() }) { Text(tr(R.string.reconnect)) }
                    }
                }
            }
            if (files == null) {
                if (m.busy) Column(Modifier.fillMaxSize(), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) { CircularProgressIndicator(); Text(tr(R.string.connecting_to, profile?.address.orEmpty())) }
            } else {
                Text(m.path, Modifier.fillMaxWidth().horizontalScroll(rememberScrollState(), reverseScrolling = true).padding(16.dp, 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                LazyColumn(Modifier.fillMaxSize()) {
                    if (m.path != "/") item(key = "..") { ListItem({ Text(tr(R.string.one_level_up)) }, Modifier.clickable { m.go(SftpClient.parent(m.path)) }, leadingContent = { Icon(Icons.Default.ArrowUpward, null) }) }
                    if (files.isEmpty()) item { Text(tr(R.string.folder_empty), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    // A sorszám is kell a kulcsba: a nem UTF-8 nevek dekódolva egyformák lehetnek.
                    itemsIndexed(files, key = { i, f -> "$i/${f.name}" }) { _, f ->
                        var open by remember { mutableStateOf(false) }
                        ListItem(
                            { Text(f.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis) },
                            Modifier.clickable { if (f.isDir) m.go(f.path) else open = true },
                            supportingContent = { Text((if (f.isDir) tr(R.string.folder) else Formatter.formatShortFileSize(ctx, f.size)) + "  ·  " + DateUtils.formatDateTime(ctx, f.modified, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL or DateUtils.FORMAT_SHOW_YEAR) + if (f.isLink) "  ·  " + tr(R.string.link) else "") },
                            leadingContent = { Icon(if (f.isDir) Icons.Default.Folder else Icons.AutoMirrored.Filled.InsertDriveFile, null, tint = if (f.isDir) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) },
                            trailingContent = {
                                IconButton({ open = true }) { Icon(Icons.Default.MoreVert, tr(R.string.actions_for_profile, f.name)) }
                                DropdownMenu(open, { open = false }) {
                                    DropdownMenuItem({ Text(tr(R.string.download_to_downloads)) }, { open = false; m.download(f, SaveTarget.Downloads, say) })
                                    DropdownMenuItem({ Text(tr(R.string.download_to_shared)) }, { open = false; m.download(f, SaveTarget.Shared, say) })
                                    DropdownMenuItem({ Text(tr(R.string.rename)) }, { open = false; naming = f })
                                    DropdownMenuItem({ Text(tr(R.string.delete), color = MaterialTheme.colorScheme.error) }, { open = false; deleting = f })
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    PromptDialog(m.prompter)
    if (creating) NameDialog(tr(R.string.new_folder), "", { creating = false }) { m.mkdir(it) }
    naming?.let { f -> NameDialog(tr(R.string.rename), f.name, { naming = null }) { m.rename(f, it) } }
    deleting?.let { f ->
        AlertDialog(
            onDismissRequest = { deleting = null }, title = { Text(tr(R.string.delete_remote_title)) },
            text = { Text(if (f.isDir && !f.isLink) tr(R.string.delete_remote_folder, f.name) else tr(R.string.delete_remote_file, f.name)) },
            confirmButton = { TextButton({ deleting = null; m.delete(f, say) }) { Text(tr(R.string.delete), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ deleting = null }) { Text(tr(R.string.cancel)) } },
        )
    }
    m.conflict?.let { (_, names) ->
        AlertDialog(
            onDismissRequest = { m.resolve(null, say) }, title = { Text(tr(R.string.conflict_title)) },
            text = { Text(names.take(5).joinToString("\n") + if (names.size > 5) "\n" + trn(R.plurals.and_more, names.size - 5) else "") },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    TextButton({ m.resolve(OnConflict.RENAME, say) }) { Text(tr(R.string.conflict_rename)) }
                    TextButton({ m.resolve(OnConflict.OVERWRITE, say) }) { Text(tr(R.string.conflict_overwrite), color = MaterialTheme.colorScheme.error) }
                    TextButton({ m.resolve(OnConflict.SKIP, say) }) { Text(tr(R.string.conflict_skip)) }
                    TextButton({ m.resolve(null, say) }) { Text(tr(R.string.cancel)) }
                }
            },
        )
    }
    if (fromShared) {
        val list = remember { SharedFolder.dir(ctx).listFiles().orEmpty().filter { it.isFile }.sortedBy { it.name.lowercase() } }
        AlertDialog(
            onDismissRequest = { fromShared = false }, title = { Text(tr(R.string.upload_from_shared)) },
            text = {
                if (list.isEmpty()) Text(tr(R.string.shared_no_files))
                else LazyColumn { items(list) { f -> ListItem({ Text(f.name) }, Modifier.clickable { fromShared = false; m.upload(listOf(UploadItem(f.name, f.length()) { f.inputStream() }), say) }, supportingContent = { Text(Formatter.formatShortFileSize(ctx, f.length())) }) } }
            },
            confirmButton = { TextButton({ fromShared = false }) { Text(tr(R.string.close)) } },
        )
    }
}

@Composable
fun NameDialog(title: String, initial: String, onClose: () -> Unit, onOk: (String) -> Unit) {
    // A név törzse kijelölve, a kiterjesztés nem: így átnevezéskor egyből lehet gépelni.
    var field by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.lastIndexOf('.').takeIf { it > 0 } ?: initial.length))) }
    val name = field.text
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val ok = name.isNotBlank() && '/' !in name && name != "." && name != ".."
    AlertDialog(
        onDismissRequest = onClose, title = { Text(title) },
        text = {
            val bad = name.isNotEmpty() && !ok
            OutlinedTextField(
                field, { field = it }, Modifier.fillMaxWidth().focusRequester(focus), label = { Text(tr(R.string.name)) }, singleLine = true, isError = bad,
                supportingText = if (bad) ({ Text(tr(R.string.bad_name)) }) else null,
            )
        },
        confirmButton = { TextButton({ onClose(); onOk(name.trim()) }, enabled = ok) { Text(tr(R.string.ok)) } },
        dismissButton = { TextButton(onClose) { Text(tr(R.string.cancel)) } },
    )
}
