package hu.tavasztal.data

import hu.tavasztal.Language
import hu.tavasztal.TestTexts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StoreTest {
    init { TestTexts.use(Language.HUNGARIAN) }

    @get:Rule val tmp = TemporaryFolder()

    @Test fun `mentés, visszaolvasás, törlés`() {
        val f = File(tmp.root, "a/k.json")
        val ssh = Profile(name = "alagút", protocol = Protocol.SSH, host = "s")
        val rdp = Profile(name = "Őszi gép", host = "h", sshTunnelId = ssh.id, display = DisplayOptions(monitors = 2))
        ProfileStore(f).run { save(ssh); save(rdp); save(rdp.copy(user = "anna")) }
        val s = ProfileStore(f)
        assertEquals(2, s.profiles.value.size); assertEquals("anna", s[rdp.id]!!.user); assertEquals(2, s[rdp.id]!!.display.monitors)
        s.delete(ssh.id)
        assertNull("a törölt alagútra nem maradhat hivatkozás", ProfileStore(f)[rdp.id]!!.sshTunnelId)
    }

    @Test fun `sérült fájl félretéve, nem elveszítve`() {
        val f = tmp.newFile("k.json").apply { writeText("{hibás") }
        assertTrue(ProfileStore(f).profiles.value.isEmpty())
        assertEquals("{hibás", File(f.path + ".serult").readText())
    }

    @Test fun `importálás frissít és hozzáad`() {
        val a = Profile(id = "1", name = "régi", host = "x"); val b = Profile(id = "2", host = "y")
        val s = ProfileStore(File(tmp.root, "k.json")).apply { save(a) }
        assertEquals(2, s.import(ProfileStore.encode(listOf(a.copy(name = "új"), b))))
        assertEquals("új", s["1"]!!.name); assertEquals(2, s.profiles.value.size)
    }

    @Test fun `ismeretlen mező és érték nem rontja el a betöltést`() {
        val p = ProfileStore.decode("""{"version":9,"profiles":[{"id":"q","host":"h","jövő":1,"quality":"SZUPER"}]}""").single()
        assertEquals("h", p.host); assertEquals(Quality.BALANCED, p.quality)
    }

    @Test fun `űrlap-ellenőrzés`() {
        assertEquals(setOf("host"), Profile().validate().keys)
        assertTrue(Profile(host = "fe80::1").validate().isEmpty())
        assertEquals("[fe80::1]:3389", Profile(host = "fe80::1").address)
        assertEquals(setOf("host", "port", "mac"), Profile(host = "a b", port = 0, wol = WolOptions(mac = "x")).validate().keys)
    }

    @Test fun `megbízhatóság - ismeretlen, elfogadott, megváltozott`() {
        val f = File(tmp.root, "t.json")
        val t = TrustStore(f)
        assertEquals(TrustStore.Verdict.UNKNOWN, t.check("rdp", "h:3389", "AA"))
        t.trust("rdp", "h:3389", TrustStore.Entry("AA:BB"))
        val u = TrustStore(f)
        assertEquals(TrustStore.Verdict.TRUSTED, u.check("rdp", "h:3389", "aa:bb"))
        assertEquals(TrustStore.Verdict.CHANGED, u.check("rdp", "h:3389", "AA:BC"))
        assertEquals("másik protokollra nem érvényes", TrustStore.Verdict.UNKNOWN, u.check("vnc", "h:3389", "AA:BB"))
        u.forget("rdp|h:3389"); assertEquals(TrustStore.Verdict.UNKNOWN, TrustStore(f).check("rdp", "h:3389", "AA:BB"))
    }

    @Test fun ujjlenyomat() {
        val b = byteArrayOf(0, 0x7F, -1)
        assertEquals("00:7F:FF", b.toFingerprint()); assertTrue(b.contentEquals(fingerprintBytes("00:7F:FF"))); assertNull(fingerprintBytes("zz"))
    }

    @Test fun `kézzel szerkesztett fájl - ismétlődő azonosító és lehetetlen értékek`() {
        val f = File(tmp.root, "k.json")
        val text = """{"profiles":[{"id":"1","host":"a","port":99999,"sshTunnelId":"1"},{"id":"1","host":"b"},{"id":"2","host":"c","protocol":"VNC","port":0,"display":{"width":1,"monitors":9}}]}"""
        f.writeText(text)
        for (s in listOf(ProfileStore(f), ProfileStore(File(tmp.root, "uj.json")).apply { assertEquals(2, import(text)) })) {
            assertEquals("azonos azonosítóval a lista leállna", listOf("1", "2"), s.profiles.value.map { it.id })
            assertEquals(3389, s["1"]!!.port); assertNull("önmagán át nem mehet alagút", s["1"]!!.sshTunnelId)
            assertEquals(5900, s["2"]!!.port); assertEquals(200, s["2"]!!.display.width); assertEquals(4, s["2"]!!.display.monitors)
        }
    }

    @Test fun `megjegyzett belépésnél a név is megmarad`() {
        val f = File(tmp.root, "k.json")
        ProfileStore(f).run { save(Profile(id = "1", host = "h", user = "")); rememberLogin("1", "anna", "CEG"); rememberLogin("nincs", "x") }
        assertEquals("anna", ProfileStore(f)["1"]!!.user); assertEquals("CEG", ProfileStore(f)["1"]!!.rdp.domain)
        ProfileStore(f).rememberLogin("1", "béla")
        assertEquals("a tartomány ettől nem változik", "CEG", ProfileStore(f)["1"]!!.rdp.domain)
    }

    @Test fun `írási hiba nem szakítja meg a kapcsolódást, mentésnél viszont kiderül`() {
        val f = File(tmp.root, "k.json")
        val s = ProfileStore(f).apply { save(Profile(id = "1", host = "h")) }
        val block = File(f.path + ".tmp").apply { mkdirs() } // ide nem lehet írni, mint tele tárhelyen
        s.touch("1"); s.rememberLogin("1", "anna")
        val e = runCatching { s.save(Profile(id = "2", host = "x")) }.exceptionOrNull()
        assertTrue("$e", e is java.io.IOException && !e.message.isNullOrBlank())
        assertEquals("a memóriában sem marad olyan, ami nincs a fájlban", listOf("1"), s.profiles.value.map { it.id })
        block.delete()
        val t = TrustStore(File(tmp.root, "nincs/t.json").apply { parentFile!!.writeText("fájl, nem mappa") })
        t.trust("rdp", "h:3389", TrustStore.Entry("AA"))
        assertEquals(TrustStore.Verdict.TRUSTED, t.check("rdp", "h:3389", "AA"))
    }

    @Test fun `túl nagy rögzített felbontás nem menthető`() {
        val d = DisplayOptions(mode = ResolutionMode.FIXED, width = 8192, height = 8192)
        assertEquals(setOf("height"), Profile(host = "h", display = d).validate().keys)
        assertTrue(Profile(host = "h", display = d.copy(width = 3840, height = 2160, monitors = 3)).validate().isEmpty())
    }
}
