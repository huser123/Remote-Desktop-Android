package hu.tavasztal.ui

import android.content.Context
import androidx.activity.ComponentActivity
import hu.tavasztal.Texts
import java.util.Locale

/** A beállított nyelven jelenik meg, és nyelvváltás után (a háttérből visszatérve is) újraépül. */
abstract class LocalizedActivity : ComponentActivity() {
    private lateinit var shown: Locale

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        shown = Texts.locale
        applyOverrideConfiguration(Texts.override())
    }

    override fun onStart() {
        super.onStart()
        if (shown != Texts.locale) recreate()
    }
}
