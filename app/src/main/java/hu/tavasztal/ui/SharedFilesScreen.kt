package hu.tavasztal.ui

import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderShared
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SyncAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import hu.tavasztal.App
import hu.tavasztal.R
import hu.tavasztal.data.Protocol
import hu.tavasztal.files.SharedFolder
import hu.tavasztal.files.SharedFolderProvider
import hu.tavasztal.tr
import hu.tavasztal.trn
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private suspend fun importAll(c: android.content.Context, uris: List<Uri>): String = withContext(Dispatchers.IO) {
    val r = uris.map { u -> runCatching { SharedFolder.import(c, u) } }
    val bad = r.count { it.isFailure }
    if (bad == 0) trn(R.plurals.shared_added, r.size) else trn(R.plurals.shared_added_partly, r.size - bad, bad, r.first { it.isFailure }.exceptionOrNull()?.message)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharedFilesScreen(nav: Nav, snack: SnackbarHostState, say: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    val files = remember(version) { SharedFolder.dir(ctx).listFiles().orEmpty().sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() })) }
    var deleting by remember { mutableStateOf<File?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch { say(importAll(ctx.applicationContext, uris)); version++ }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { version++ } // a távoli gép közben írhatott bele

    fun intent(f: File, action: String): Intent {
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fajlok", f)
        val i = Intent(action).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        i.clipData = android.content.ClipData.newRawUri(null, uri)
        if (action == Intent.ACTION_SEND) i.setType(SharedFolderProvider.mime(f)).putExtra(Intent.EXTRA_STREAM, uri) else i.setDataAndType(uri, SharedFolderProvider.mime(f))
        return Intent.createChooser(i, f.name)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        topBar = { TopAppBar({ Text(tr(R.string.shared_folder)) }, navigationIcon = { IconButton({ nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr(R.string.back)) } }) },
        floatingActionButton = { ExtendedFloatingActionButton(onClick = { pick.launch(arrayOf("*/*")) }, icon = { Icon(Icons.Default.Add, null) }, text = { Text(tr(R.string.add_file)) }) },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            item { Text(tr(R.string.shared_note), Modifier.padding(16.dp, 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (files.isEmpty()) item { Text(tr(R.string.shared_empty), Modifier.padding(16.dp)) }
            items(files, key = { it.name }) { f ->
                var open by remember { mutableStateOf(false) }
                ListItem(
                    { Text(f.name) }, Modifier.clickable { open = true },
                    supportingContent = { Text(if (f.isDirectory) tr(R.string.folder) else Formatter.formatShortFileSize(ctx, f.length())) },
                    leadingContent = { Icon(if (f.isDirectory) Icons.Default.Folder else Icons.AutoMirrored.Filled.InsertDriveFile, null) },
                    trailingContent = {
                        IconButton({ open = true }) { Icon(Icons.Default.MoreVert, tr(R.string.actions_for_profile, f.name)) }
                        DropdownMenu(open, { open = false }) {
                            if (f.isFile) {
                                DropdownMenuItem({ Text(tr(R.string.open)) }, { open = false; runCatching { ctx.startActivity(intent(f, Intent.ACTION_VIEW)) }.onFailure { say(tr(R.string.no_app)) } })
                                DropdownMenuItem({ Text(tr(R.string.send)) }, { open = false; ctx.startActivity(intent(f, Intent.ACTION_SEND)) })
                            }
                            DropdownMenuItem({ Text(tr(R.string.delete), color = MaterialTheme.colorScheme.error) }, { open = false; deleting = f })
                        }
                    },
                )
            }
        }
    }
    deleting?.let { f ->
        AlertDialog(
            onDismissRequest = { deleting = null }, title = { Text(tr(R.string.delete_phone_title)) }, text = { Text(tr(if (f.isDirectory) R.string.delete_phone_folder else R.string.delete_phone_file, f.name)) },
            confirmButton = { TextButton({ f.deleteRecursively(); deleting = null; version++ }) { Text(tr(R.string.delete), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ deleting = null }) { Text(tr(R.string.cancel)) } },
        )
    }
}

/** Más alkalmazás „Megosztás” menüjéből érkezett fájlok célja. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareScreen(uris: List<Uri>, nav: Nav, snack: SnackbarHostState, say: (String) -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val profiles by App.of(ctx).profiles.profiles.collectAsStateWithLifecycle()
    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        topBar = { TopAppBar({ Text(trn(R.plurals.share_where, uris.size)) }, navigationIcon = { IconButton({ onDone(); nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr(R.string.cancel)) } }) },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad), Arrangement.Top) {
            ListItem({ Text(tr(R.string.shared_folder)) }, Modifier.fillMaxWidth().clickable(uris.isNotEmpty()) {
                scope.launch { say(importAll(ctx.applicationContext, uris)); onDone(); nav.root(Route.SHARED) }
            }, supportingContent = { Text(tr(R.string.share_shared_note)) }, leadingContent = { Icon(Icons.Default.FolderShared, null) })
            val ssh = profiles.filter { it.protocol == Protocol.SSH }
            ssh.forEach { p -> ListItem({ Text(p.title) }, Modifier.clickable { nav.go(Route.sftp(p.id)) }, supportingContent = { Text(tr(R.string.share_sftp_note, p.address)) }, leadingContent = { Icon(Icons.Default.SyncAlt, null) }) }
            if (ssh.isEmpty()) Text(tr(R.string.share_ssh_none), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
