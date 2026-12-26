package hu.tavasztal

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.os.SystemClock
import android.provider.DocumentsContract
import android.system.Os
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import hu.tavasztal.data.AppSettings
import hu.tavasztal.data.ProfileStore
import hu.tavasztal.data.SecretStore
import hu.tavasztal.data.TrustStore
import hu.tavasztal.files.SharedFolderProvider
import hu.tavasztal.session.SessionManager
import hu.tavasztal.session.SessionServices
import hu.tavasztal.ssh.SshConnector
import java.io.File

class App : Application(), SessionServices {
    override val context: Context get() = this
    override val profiles by lazy { ProfileStore(File(filesDir, "kapcsolatok.json")) }
    override val secrets by lazy { SecretStore(this) }
    override val trust by lazy { TrustStore(File(filesDir, "megbizhato.json")) }
    override val ssh by lazy {
        SshConnector(trust, object : SshConnector.SecretReader {
            override fun get(id: String, kind: SecretStore.Kind) = secrets.get(id, kind)
            override fun put(id: String, kind: SecretStore.Kind, value: String?) { secrets.put(id, kind, value) }
            override fun user(id: String, name: String) = profiles.rememberLogin(id, name)
        })
    }
    val settings by lazy { AppSettings(this) }
    val sessions by lazy { SessionManager(this) }

    /** Az alkalmazászár állapota; egy perc háttérben töltött idő után újra zár. */
    var unlocked by mutableStateOf(false)
    private var visible = 0
    private var hiddenAt = 0L

    /** A tartalomszolgáltató még az onCreate előtt elindul, ezért a szövegeknek már itt élniük kell. */
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        Texts.apply(this, settings.language)
    }

    /** A rendszer nyelve futás közben változott. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        refreshLanguage()
    }

    fun setLanguage(choice: Language) {
        settings.language = choice
        refreshLanguage()
    }

    /** A nyitott képernyőket maguk az activityk hozzák létre újra; itt az értesítés és a Fájlok alkalmazás felirata frissül. */
    private fun refreshLanguage() {
        if (!Texts.apply(this, settings.language)) return
        sessions.refreshNotification()
        contentResolver.notifyChange(DocumentsContract.buildRootsUri(SharedFolderProvider.authority(packageName)), null)
    }

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) File(filesDir, "wlog").takeIf { it.exists() }?.let { Os.setenv("WLOG_LEVEL", it.readText().trim(), true) }
        // A nyomtatási kimenet ideiglenes; az előző futásból maradt fájlok nem kellenek.
        File(cacheDir, "nyomtatas").deleteRecursively()
        File(cacheDir, "vagolap").deleteRecursively()
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(a: Activity) {
                if (visible++ == 0 && SystemClock.elapsedRealtime() - hiddenAt > LOCK_AFTER_MS) unlocked = false
            }
            override fun onActivityStopped(a: Activity) { if (--visible == 0) hiddenAt = SystemClock.elapsedRealtime() }
            override fun onActivityCreated(a: Activity, s: Bundle?) = Unit
            override fun onActivityResumed(a: Activity) = Unit
            override fun onActivityPaused(a: Activity) = Unit
            override fun onActivitySaveInstanceState(a: Activity, s: Bundle) = Unit
            override fun onActivityDestroyed(a: Activity) = Unit
        })
    }

    companion object {
        private const val LOCK_AFTER_MS = 60_000L
        fun of(c: Context) = c.applicationContext as App
    }
}
