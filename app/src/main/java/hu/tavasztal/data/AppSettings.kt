package hu.tavasztal.data

import android.content.Context
import androidx.core.content.edit
import hu.tavasztal.Language

class AppSettings(context: Context) {
    private val p = context.getSharedPreferences("beallitasok", Context.MODE_PRIVATE)

    private fun bool(key: String, default: Boolean) = object : kotlin.properties.ReadWriteProperty<Any?, Boolean> {
        override fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>) = p.getBoolean(key, default)
        override fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: Boolean) = p.edit { putBoolean(key, value) }
    }

    /** Indításkor ujjlenyomat vagy képernyőzár kell. */
    var appLock by bool("appLock", false)

    /** Képernyőkép és alkalmazásváltó-előnézet tiltása. */
    var secureScreen by bool("secureScreen", false)
    var invertScroll by bool("invertScroll", false)
    var haptics by bool("haptics", true)
    var landscape by bool("landscape", true)

    /** A felület nyelve; alapértéke a rendszerét követi. Átállítani az [hu.tavasztal.App.setLanguage] függvénnyel kell. */
    var language: Language
        get() = Language.of(p.getString("language", null))
        set(v) = p.edit { putString("language", v.tag) }

    /** Trackpad-érzékenység százalékban. */
    var sensitivity: Int
        get() = p.getInt("sensitivity", 120)
        set(v) = p.edit { putInt("sensitivity", v) }
}
