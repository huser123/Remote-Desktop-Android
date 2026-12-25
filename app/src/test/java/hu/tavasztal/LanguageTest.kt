package hu.tavasztal

import hu.tavasztal.Language.ENGLISH
import hu.tavasztal.Language.HUNGARIAN
import hu.tavasztal.Language.SYSTEM
import hu.tavasztal.data.Protocol
import hu.tavasztal.data.TouchMode
import hu.tavasztal.net.Probe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class LanguageTest {
    private fun loc(tag: String) = Locale.forLanguageTag(tag)

    @Test fun `magyar rendszeren magyar, minden máson angol`() {
        for (t in listOf("hu", "hu-HU", "hu-RO")) assertEquals(t, HUNGARIAN, Language.resolve(SYSTEM, loc(t)))
        for (t in listOf("en-US", "de-DE", "ro-HU", "zh-Hans-CN", "und")) assertEquals(t, ENGLISH, Language.resolve(SYSTEM, loc(t)))
    }

    @Test fun `a kézi választás erősebb a rendszernél`() {
        assertEquals(ENGLISH, Language.resolve(ENGLISH, loc("hu-HU")))
        assertEquals(HUNGARIAN, Language.resolve(HUNGARIAN, loc("de-DE")))
    }

    @Test fun `a mentett jelölés oda-vissza alakítható, ismeretlen érték a rendszeré`() {
        for (l in Language.entries) assertEquals(l, Language.of(l.tag))
        assertEquals(SYSTEM, Language.of(null)); assertEquals(SYSTEM, Language.of("xx"))
    }

    @Test fun `dátumformátum nyelve`() {
        assertEquals("en-GB", Language.locale(ENGLISH, loc("en-GB")).toLanguageTag())
        assertEquals("en", Language.locale(ENGLISH, loc("de-DE")).toLanguageTag())
        assertEquals("hu-HU", Language.locale(HUNGARIAN, loc("en-US")).toLanguageTag())
    }

    @Test fun `a két nyelv kulcsai és helyőrzői azonosak`() {
        val en = TestTexts.load("values"); val hu = TestTexts.load("values-hu")
        assertEquals(en.keys, hu.keys)
        assertTrue(en.size > 400)
        val holder = Regex("""%(\d+\$)?[ds%]""")
        for ((k, v) in en) {
            assertTrue("$k üres", v.isNotBlank() && hu.getValue(k).isNotBlank())
            // Egyes számban a darabszám kiírása elhagyható.
            if (k.endsWith("/one")) continue
            assertEquals(k, holder.findAll(v).map { it.value }.toSortedSet(), holder.findAll(hu.getValue(k)).map { it.value }.toSortedSet())
        }
    }

    @Test fun `angol felületen nem marad magyar szöveg`() {
        // Magyarul más jelentésű vagy tulajdonnév; ezek angolul is így helyesek.
        val same = setOf("app_name", "about_text")
        for ((k, v) in TestTexts.load("values")) if (k !in same) assertTrue("$k: $v", v.replace("TávAsztal", "").none { it in "áéíóöőúüűÁÉÍÓÖŐÚÜŰ" })
    }

    @Test fun `a hálózati réteg és a felsorolások is a választott nyelven szólnak`() {
        TestTexts.use(ENGLISH)
        assertEquals("Direct touch", TouchMode.DIRECT.label)
        assertTrue(Probe.run(Protocol.RDP, "127.0.0.1", java.net.ServerSocket(0).use { it.localPort }, 1000).summary.contains("refused"))
        assertEquals("1 file uploaded.", trn(R.plurals.uploaded, 1)); assertEquals("3 files uploaded.", trn(R.plurals.uploaded, 3))
        TestTexts.use(HUNGARIAN)
        assertEquals("Közvetlen érintés", TouchMode.DIRECT.label)
        assertEquals("3 fájl feltöltve.", trn(R.plurals.uploaded, 3))
    }
}
