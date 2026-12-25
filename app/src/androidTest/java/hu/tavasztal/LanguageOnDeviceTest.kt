package hu.tavasztal

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** A nyelvváltás a valódi Android-erőforrásokkal; a JVM-tesztek helyettesítő osztályai ezt nem tudják ellenőrizni. */
@RunWith(AndroidJUnit4::class)
class LanguageOnDeviceTest {
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Context

    @After fun back() { Texts.apply(app, Language.SYSTEM) }

    @Test fun `a_kézi_választás_a_rendszer_nyelvétől_függetlenül_érvényes`() {
        Texts.apply(app, Language.HUNGARIAN)
        assertEquals("Beállítások", tr(R.string.settings))
        assertEquals("hu", Texts.override().locales[0].language)
        assertEquals("hu", Locale.getDefault().language)
        Texts.apply(app, Language.ENGLISH)
        assertEquals("Settings", tr(R.string.settings))
        assertEquals("en", Texts.override().locales[0].language)
        assertEquals("3 active connections", trn(R.plurals.active_connections, 3))
    }

    @Test fun `választás_nélkül_a_rendszer_nyelve_dönt`() {
        Texts.apply(app, Language.SYSTEM)
        val system = android.content.res.Resources.getSystem().configuration.locales[0].language
        assertEquals(if (system == "hu") "Beállítások" else "Settings", tr(R.string.settings))
    }
}
