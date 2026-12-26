package hu.tavasztal.input

import hu.tavasztal.input.RemoteKey.ALT
import hu.tavasztal.input.RemoteKey.ALT_GR
import hu.tavasztal.input.RemoteKey.CTRL
import hu.tavasztal.input.RemoteKey.NEUTRAL
import hu.tavasztal.input.RemoteKey.SHIFT
import hu.tavasztal.input.RemoteKey.WIN

/**
 * Hogyan oldhatók fel a távoli gépen beragadt módosítók (Shift, Ctrl, Alt, Win, AltGr) mellékhatás nélkül.
 *
 * A KWin (KRdp) és a TigerVNC a lenyomás nélküli felengedést nem veszi figyelembe, ott teljes leütés kell. A magában leütött
 * Alt viszont a menüsorra ugrana, a Win pedig megnyitná a Start menüt, ezért közben a Ctrl is leütődik: így egyik sem számít
 * magányosnak (az AutoHotkey ugyanezt a „maszkoló” billentyűt használja), és a Ctrl is feloldódik. A Shift külön megy, mert
 * Alttal vagy Ctrllal együtt sok gépen kiosztást váltana.
 */
enum class Unstick(vararg steps: Pair<RemoteKey, Boolean>) {
    /**
     * Ahol a puszta felengedés is elég (Windows, xrdp). A Ctrl leütése itt is maszkol: enélkül a beragadt Alt felengedése a
     * menüsorra ugrana, a Win-é a Start menüt nyitná.
     */
    RELEASE(SHIFT to false, CTRL to true, CTRL to false, ALT to false, WIN to false, ALT_GR to false),

    /** Maszkolt teljes leütések (VNC). */
    TAP(*TAPS, ALT_GR to true, CTRL to true, CTRL to false, ALT_GR to false),

    /**
     * Maszkolt leütések KRdp-hez. Ott az AltGr a jobb Alt gomb, ami „compose” billentyű is lehet: az a következő betűt
     * elnyelné, ezért egy jel nélküli gomb zárja le a megkezdett sorozatot.
     */
    TAP_COMPOSE(*TAPS, ALT_GR to true, CTRL to true, CTRL to false, NEUTRAL to true, NEUTRAL to false, ALT_GR to false);

    val steps: List<Pair<RemoteKey, Boolean>> = steps.toList()
}

private val TAPS = arrayOf(
    SHIFT to true, SHIFT to false,
    ALT to true, CTRL to true, CTRL to false, ALT to false,
    WIN to true, CTRL to true, CTRL to false, WIN to false,
)
