package hu.tavasztal.session

import hu.tavasztal.Language
import hu.tavasztal.TestTexts
import hu.tavasztal.data.TrustStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

class PrompterTest {
    init { TestTexts.use(Language.HUNGARIAN) }

    @get:Rule val tmp = TemporaryFolder()
    private val trust by lazy { TrustStore(File(tmp.root, "t.json")) }
    private val p by lazy { Prompter(trust) }

    private fun <T> async(f: () -> T) = CompletableFuture.supplyAsync(f)
    private fun next(): Prompt { val end = System.nanoTime() + 3_000_000_000; while (System.nanoTime() < end) { p.current.value?.let { return it }; Thread.sleep(2) }; error("nincs kérdés") }
    private fun verify(fp: String) = async { p.verify("rdp", "tanúsítvány", "h:1", TrustStore.Entry(fp), emptyList()) }

    @Test fun `elfogadás megjegyezve, változás külön figyelmeztetéssel`() {
        val a = verify("AA"); (next() as Prompt.Certificate).also { assertNull(it.previous) }.answer.complete(TrustAnswer.ALWAYS)
        assertTrue(a.get(3, TimeUnit.SECONDS))
        assertTrue("ismert ujjlenyomatnál nincs kérdés", verify("AA").get(3, TimeUnit.SECONDS))
        val c = verify("BB"); (next() as Prompt.Certificate).also { assertEquals("AA", it.previous) }.answer.complete(TrustAnswer.REJECT)
        assertFalse(c.get(3, TimeUnit.SECONDS)); assertEquals("AA", trust.get("rdp", "h:1")!!.fingerprint)
    }

    @Test fun `egyszeri elfogadás nem kerül a tárba`() {
        val a = verify("AA"); (next() as Prompt.Certificate).answer.complete(TrustAnswer.ONCE)
        assertTrue(a.get(3, TimeUnit.SECONDS)); assertNull(trust.get("rdp", "h:1"))
        assertTrue("ugyanebben a munkamenetben nem kérdez újra", verify("AA").get(3, TimeUnit.SECONDS))
    }

    @Test fun `bontáskor a várakozó szál felszabadul`() {
        val a = async { p.credentials("x", true, "") }; next(); p.close()
        assertNull(a.get(3, TimeUnit.SECONDS)); assertNull(p.credentials("x", true, "")); assertFalse(p.confirm("a", "b", "c"))
        p.reopen(); val b = async { p.confirm("a", "b", "c") }; (next() as Prompt.Confirm).answer.complete(true)
        assertTrue(b.get(3, TimeUnit.SECONDS)); assertNotNull(b)
    }

    @Test fun `a jelszó nem kerül szövegbe`() = assertFalse("titok" in Login("u", "titok").toString())
}
