package hu.tavasztal.session

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import hu.tavasztal.data.Profile
import hu.tavasztal.input.KeySink
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

sealed interface SessionState {
    data object Idle : SessionState
    data class Connecting(val step: String) : SessionState
    data object Connected : SessionState
    data class Reconnecting(val attempt: Int) : SessionState
    /** @param message null, ha a felhasználó maga bontotta */
    data class Ended(val message: String?) : SessionState
}

sealed interface SessionEvent {
    data class ClipboardText(val text: String) : SessionEvent
    class ClipboardImage(val png: ByteArray) : SessionEvent
    data class PrintJob(val pdf: File) : SessionEvent
    data class Message(val text: String) : SessionEvent
    data object Bell : SessionEvent
}

/** Az egérmutató képe; [bitmap] null: a kiszolgáló elrejtette. */
class CursorShape(val bitmap: Bitmap?, val hotX: Int, val hotY: Int)

/** Egy távoli asztal, protokolltól függetlenül. A képernyő (nézet) csak ezen keresztül éri el. */
abstract class RemoteSession(val profile: Profile, protected val services: SessionServices) : KeySink {
    protected val stateFlow = MutableStateFlow<SessionState>(SessionState.Idle)
    val state: StateFlow<SessionState> = stateFlow
    protected val frameFlow = MutableStateFlow<Bitmap?>(null)
    /** Az aktuális kép; átméretezéskor új bitkép jön. */
    val frame: StateFlow<Bitmap?> = frameFlow
    protected val cursorFlow = MutableStateFlow<CursorShape?>(null)
    /** null: a kiszolgáló nem küldött mutatót, a program sajátot rajzol. */
    val cursor: StateFlow<CursorShape?> = cursorFlow
    protected val monitorFlow = MutableStateFlow<List<Rect>>(emptyList())
    val monitors: StateFlow<List<Rect>> = monitorFlow
    protected val infoFlow = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    val info: StateFlow<List<Pair<String, String>>> = infoFlow
    protected val eventFlow = MutableSharedFlow<SessionEvent>(extraBufferCapacity = 32)
    val events: SharedFlow<SessionEvent> = eventFlow

    val prompter = Prompter(services.trust)

    /** Új képtartalom; hálózati szálról érkezik. */
    @Volatile var onFrame: (() -> Unit)? = null

    /** Nyitva van-e a munkamenet képernyője (a nyomtatás párbeszédablaka csak onnan indítható). */
    @Volatile var attached = false

    abstract fun start(size: DisplaySize)
    abstract fun stop()

    /** A felhasználó már bontott; a háttérszálak innentől nem írhatják át az állapotot. */
    @Volatile protected var stopping = false

    /** A kapcsolódás lépése. Újracsatlakozás közben a kijelzett próbálkozásszám marad. */
    protected fun progress(step: String) {
        if (!stopping && state.value !is SessionState.Reconnecting) stateFlow.value = SessionState.Connecting(step)
    }

    protected fun ended(message: String?) { stateFlow.value = SessionState.Ended(if (stopping) null else message) }

    /** A Mégse azonnal hat, akkor is, ha a hálózati szál még egy lejáró várakozásban áll. */
    protected fun endEarly() { if (state.value is SessionState.Connecting || state.value is SessionState.Reconnecting) ended(null) }

    /** A gombok állapota bitmaszkként: 1 bal, 2 jobb, 4 középső. */
    abstract fun pointer(x: Int, y: Int, buttons: Int)
    /** @param dy pozitív: fel; egység: 120 = egy kattanás */
    abstract fun wheel(x: Int, y: Int, dx: Int, dy: Int)
    abstract fun clipboardText(text: String)
    open fun clipboardImage(png: ByteArray) = Unit
    abstract fun resize(size: DisplaySize)

    val active: Boolean get() = state.value.let { it is SessionState.Connecting || it is SessionState.Connected || it is SessionState.Reconnecting }
}

/** Amit a munkamenetek az alkalmazásból használnak. */
interface SessionServices {
    val context: Context
    val trust: hu.tavasztal.data.TrustStore
    val secrets: hu.tavasztal.data.SecretStore
    val profiles: hu.tavasztal.data.ProfileStore
    val ssh: hu.tavasztal.ssh.SshConnector
}
