package hu.tavasztal.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.core.content.IntentCompat
import androidx.core.os.BundleCompat
import hu.tavasztal.App
import kotlinx.coroutines.launch

/** Képernyő-azonosítók: egyszerű szöveg, hogy a rendszer által megölt folyamat után is visszaálljon. */
object Route {
    const val LIST = "lista"
    const val SETTINGS = "beallitasok"
    const val SHARED = "megosztott"
    const val SHARE = "kuldes"
    const val LICENSES = "licencek"
    fun edit(id: String?) = "szerkeszto/${id.orEmpty()}"
    fun sftp(id: String) = "sftp/$id"
}

class Nav(val stack: SnapshotStateList<String>) {
    val current get() = stack.last()
    fun go(r: String) { if (current != r) stack.add(r) }
    fun back() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    fun root(r: String) { stack.clear(); stack.add(Route.LIST); if (r != Route.LIST) stack.add(r) }

    companion object {
        val saver = listSaver<Nav, String>({ it.stack.toList() }, { Nav(mutableStateListOf(*it.toTypedArray())) })
    }
}

class MainActivity : LocalizedActivity() {
    /** Más alkalmazásból küldésre kapott fájlok. */
    private var shared by mutableStateOf<List<Uri>>(emptyList())
    private var pendingRoute by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        else shared = BundleCompat.getParcelableArrayList(savedInstanceState, SHARED_KEY, Uri::class.java).orEmpty()
        setContent { AppTheme { LockGate { Main() } } }
    }

    override fun onResume() {
        super.onResume()
        if (App.of(this).settings.secureScreen) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putParcelableArrayList(SHARED_KEY, ArrayList(shared))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent) {
        when (i.action) {
            Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE -> {
                val uris = if (i.action == Intent.ACTION_SEND) listOfNotNull(IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java))
                else IntentCompat.getParcelableArrayListExtra(i, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
                // Idegen szándékból nem olvasunk file:// utat és saját szolgáltatót: azzal a belső fájljaink kerülhetnének ki.
                shared = uris.filter { it.scheme == "content" && it.authority?.substringAfterLast('@')?.startsWith(packageName) == false }
                pendingRoute = if (shared.isEmpty()) null else Route.SHARE
            }
            // Ezeket csak a program saját képernyői küldik; mást nem érnek el, mint a kézi navigáció.
            ACTION_SHARED -> pendingRoute = Route.SHARED
            ACTION_SFTP -> i.getStringExtra(EXTRA_ID)?.takeIf { App.of(this).profiles[it] != null }?.let { pendingRoute = Route.sftp(it) }
        }
    }

    @Composable
    private fun Main() {
        val nav = rememberSaveable(saver = Nav.saver) { Nav(mutableStateListOf(Route.LIST)) }
        pendingRoute?.let { nav.root(it); pendingRoute = null }
        val snack = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()
        val say: (String) -> Unit = { m -> scope.launch { snack.currentSnackbarData?.dismiss(); snack.showSnackbar(m) } }
        BackHandler(nav.stack.size > 1) { nav.back() }
        val r = nav.current
        when {
            r == Route.LIST -> ConnectionList(nav, snack, say)
            r == Route.SETTINGS -> SettingsScreen(nav, snack, say)
            r == Route.SHARED -> SharedFilesScreen(nav, snack, say)
            r == Route.SHARE -> ShareScreen(shared, nav, snack, say, onDone = { shared = emptyList() })
            r == Route.LICENSES -> LicensesScreen(nav)
            r.startsWith("szerkeszto/") -> EditorScreen(r.substringAfter('/').ifEmpty { null }, nav, snack, say)
            r.startsWith("sftp/") -> SftpScreen(r.substringAfter('/'), shared, { shared = emptyList() }, nav, snack, say)
        }
    }

    companion object {
        private const val ACTION_SHARED = "hu.tavasztal.MEGOSZTOTT"
        private const val ACTION_SFTP = "hu.tavasztal.SFTP"
        private const val EXTRA_ID = "kapcsolat"
        private const val SHARED_KEY = "kuldendo"
        fun sharedFolder(c: Context): Intent = Intent(c, MainActivity::class.java).setAction(ACTION_SHARED)
        fun sftp(c: Context, id: String): Intent = Intent(c, MainActivity::class.java).setAction(ACTION_SFTP).putExtra(EXTRA_ID, id)
    }
}
