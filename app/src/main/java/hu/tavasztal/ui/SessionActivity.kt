package hu.tavasztal.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import hu.tavasztal.App
import hu.tavasztal.data.Protocol
import hu.tavasztal.input.KeyboardController
import hu.tavasztal.session.ClipboardBridge
import hu.tavasztal.session.RemoteSession
import hu.tavasztal.session.SessionEvent
import hu.tavasztal.session.SessionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Egy távoli asztal teljes képernyőn. */
class SessionActivity : LocalizedActivity() {
    private var session by mutableStateOf<RemoteSession?>(null)
    private lateinit var desktop: RemoteDesktopView
    private val app get() = App.of(this)
    private var jobs: Job? = null
    private var lastClip = 0L
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { if (hasWindowFocus()) syncClipboard() }
    private val askNotification = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestedOrientation = if (app.settings.landscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        hideBars()
        desktop = RemoteDesktopView(this).apply {
            haptics = app.settings.haptics
            invertScroll = app.settings.invertScroll
            sensitivity = app.settings.sensitivity / 100f
        }
        getSystemService(ClipboardManager::class.java).addPrimaryClipChangedListener(clipListener)
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) askNotification.launch(Manifest.permission.POST_NOTIFICATIONS)
        // Ha a rendszer háttérben leállította az appot, az utoljára nyitott kapcsolat jön vissza, nem az elsőként indított.
        attach(savedInstanceState?.getString(EXTRA_ID)?.let { intent(this, it) } ?: intent)
        setContent { AppTheme(darkMode = true) { LockGate { LaunchedEffect(Unit) { if (hasWindowFocus()) syncClipboard() }; session?.let { SessionScreen(it, desktop, this) } } } }
    }

    override fun onResume() {
        super.onResume()
        // Itt, hogy a közben átállított tiltás a már nyitott munkamenetre is hasson.
        if (app.settings.secureScreen) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        attach(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        session?.let { outState.putString(EXTRA_ID, it.profile.id) }
    }

    private fun attach(intent: Intent) {
        val p = app.profiles[intent.getStringExtra(EXTRA_ID)]
        if (p == null || p.protocol == Protocol.SSH) return finish()
        val s = app.sessions.open(p)
        if (s === session) return
        val old = session
        detach()
        // Egy másik kapcsolat veszi át a képernyőt: a már lezárt előzőt innentől senki nem nézi, a képe felszabadulhat.
        if (old != null && !old.attached && old.state.value is SessionState.Ended && app.sessions[old.profile.id] === old) app.sessions.forget(old.profile.id)
        session = s
        s.attached = true
        desktop.session = s
        desktop.keyboard = KeyboardController(s)
        desktop.touchMode = p.touchMode
        s.onFrame = redraw
        jobs = lifecycleScope.launch {
            launch { s.frame.collect { desktop.frameChanged() } }
            launch { s.cursor.collect { desktop.setCursor(it) } }
            launch {
                s.state.collect {
                    desktop.keepScreenOn = s.active
                    if (it is SessionState.Connected) { desktop.keyboard?.resync(); lastClip = 0; if (hasWindowFocus()) syncClipboard() }
                    if (it is SessionState.Ended && it.message == null) { app.sessions.forget(p.id); finish() }
                }
            }
            launch {
                s.events.collect {
                    when (it) {
                        is SessionEvent.Message -> Toast.makeText(this@SessionActivity, it.text, Toast.LENGTH_LONG).show()
                        is SessionEvent.PrintJob -> PdfPrint.show(this@SessionActivity, it.pdf, p.title)
                        SessionEvent.Bell -> desktop.haptic()
                        else -> Unit
                    }
                }
            }
        }
    }

    private fun detach() {
        jobs?.cancel()
        // Az újraépült képernyő már bejelentkezhetett ugyanehhez a munkamenethez: csak a sajátunkat vesszük vissza.
        session?.takeIf { it.onFrame === redraw }?.let {
            it.onFrame = null; it.attached = false
            if (isFinishing && it.state.value is SessionState.Ended && app.sessions[it.profile.id] === it) app.sessions.forget(it.profile.id)
        }
    }

    private val redraw: () -> Unit = { desktop.postInvalidateOnAnimation() }

    /** Zárolva sem billentyű, sem vágólap nem mehet a távoli gépre. */
    private val locked get() = app.settings.appLock && !app.unlocked

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) { hideBars(); syncClipboard(); if (::desktop.isInitialized) desktop.keyboard?.resync() } else if (::desktop.isInitialized) desktop.release()
    }

    private fun hideBars() = WindowCompat.getInsetsController(window, window.decorView).run {
        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun syncClipboard() {
        val s = session ?: return
        if (locked || !s.profile.clipboard || s.state.value != SessionState.Connected) return
        val stamp = ClipboardBridge.stamp(this, s.profile.id) ?: return
        if (stamp == lastClip) return
        lastClip = stamp
        lifecycleScope.launch { withContext(Dispatchers.IO) { runCatching { ClipboardBridge.send(this@SessionActivity, s) } } }
    }

    /** A hardveres billentyűzet mindig a távoli gépé, akkor is, ha épp az eszköztáron van a fókusz. */
    @SuppressLint("RestrictedApi") // az ősosztály megjegyzése belső hívásra szól, a felüldefiniálás nyilvános API
    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        (!locked && session?.state?.value == SessionState.Connected && desktop.handleKey(event)) || super.dispatchKeyEvent(event)

    override fun onDestroy() {
        detach()
        getSystemService(ClipboardManager::class.java).removePrimaryClipChangedListener(clipListener)
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_ID = "kapcsolat"
        fun intent(c: Context, profileId: String): Intent = Intent(c, SessionActivity::class.java).putExtra(EXTRA_ID, profileId)
    }
}
