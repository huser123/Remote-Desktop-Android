package hu.tavasztal

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import java.util.Locale

/** A felület nyelve. A [tag] kerül a beállítások közé, ezért nem változhat. */
enum class Language(val tag: String) {
    SYSTEM(""), HUNGARIAN("hu"), ENGLISH("en");

    companion object {
        fun of(tag: String?) = entries.firstOrNull { it.tag == tag } ?: SYSTEM

        /** A kézi választás az erősebb; enélkül magyar rendszeren magyar, minden máson angol. */
        fun resolve(choice: Language, system: Locale): Language = when {
            choice != SYSTEM -> choice
            system.language == HUNGARIAN.tag -> HUNGARIAN
            else -> ENGLISH
        }

        /** A dátumok és számok helyi alakja: ha a rendszer nyelve ugyanaz, annak az országváltozata (pl. en-GB) marad. */
        fun locale(language: Language, system: Locale): Locale =
            if (system.language == language.tag) system else if (language == HUNGARIAN) Locale.forLanguageTag("hu-HU") else Locale.ENGLISH
    }
}

/**
 * A kiírt szövegek egyetlen forrása a felületnek, a hálózati szálaknak és az értesítéseknek.
 * A nyelv eltérhet a rendszerétől, ezért nem a hívó [Context] erőforrásait használjuk.
 */
object Texts {
    interface Source {
        fun string(@StringRes id: Int, args: Array<out Any?>): String
        fun plural(@PluralsRes id: Int, count: Int, args: Array<out Any?>): String
    }

    /** A JVM-tesztek saját forrást adnak meg. */
    @Volatile var source: Source = object : Source {
        override fun string(id: Int, args: Array<out Any?>) = "?$id"
        override fun plural(id: Int, count: Int, args: Array<out Any?>) = "?$id"
    }

    @Volatile var locale: Locale = Locale.ENGLISH
        private set

    /** Az élő nyelv (soha nem [Language.SYSTEM]). */
    @Volatile var language: Language = Language.ENGLISH
        private set

    /** Beállítja a nyelvet; igaz, ha tényleg változott. */
    fun apply(app: Context, choice: Language): Boolean {
        val system = Resources.getSystem().configuration.locales[0] ?: Locale.ENGLISH
        val lang = Language.resolve(choice, system)
        val loc = Language.locale(lang, system)
        val changed = lang != language || loc != locale
        language = lang
        locale = loc
        // A rendszer dátumformázói ezt veszik alapul; e nélkül angol felületen is a rendszer nyelvén írnák a hónapot.
        Locale.setDefault(loc)
        val res = app.createConfigurationContext(override()).resources
        source = object : Source {
            override fun string(id: Int, args: Array<out Any?>) = if (args.isEmpty()) res.getString(id) else res.getString(id, *args)
            override fun plural(id: Int, count: Int, args: Array<out Any?>) = res.getQuantityString(id, count, *args)
        }
        return changed
    }

    /** Csak a nyelvet írja felül, minden más (tájolás, betűméret, sötét mód) a rendszeré marad. */
    fun override(): Configuration {
        // Nem apply-blokk: abban a `locale` a Configuration saját, üres mezőjét jelentené.
        val list = LocaleList(locale)
        return Configuration().also { it.setLocales(list) }
    }
}

fun tr(@StringRes id: Int, vararg args: Any?): String = Texts.source.string(id, args)

/** Darabszámos szöveg; az első helyőrző maga a darabszám. */
fun trn(@PluralsRes id: Int, count: Int, vararg args: Any?): String = Texts.source.plural(id, count, arrayOf(count, *args))
