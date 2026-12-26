package hu.tavasztal.files

import hu.tavasztal.Language
import hu.tavasztal.TestTexts
import hu.tavasztal.ssh.SftpClient
import hu.tavasztal.ui.SftpModel
import hu.tavasztal.vnc.InputQueue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class NamesTest {
    init { TestTexts.use(Language.HUNGARIAN) }

    @get:Rule val tmp = TemporaryFolder()

    @Test fun `idegen név nem vezethet ki a mappából`() {
        assertEquals("passwd", SharedFolder.safeName("../../etc/passwd"))
        assertEquals("x.txt", SharedFolder.safeName("C:\\a\\x.txt"))
        assertEquals("a_b_.txt", SharedFolder.safeName("a:b?.txt"))
        for (s in listOf("", "..", ".", "a/..", "   ")) assertEquals(s, "fájl", SharedFolder.safeName(s))
    }

    @Test fun `hosszú név a fájlrendszer 255 bájtos határán belül marad, kiterjesztéssel`() {
        for (c in listOf("a", "á", "漢", "😀")) {
            val n = SharedFolder.safeName(c.repeat(300) + ".docx")
            assertTrue(n, n.endsWith(".docx")); assertTrue(n.toByteArray().size <= 200)
            assertTrue("egész jelek maradnak", n.removeSuffix(".docx").replace(c, "").isEmpty())
            assertTrue(SharedFolder.freeName(tmp.root, n).apply { writeText("x") }.exists())
            val part = SftpClient.partName("/mappa/" + c.repeat(255 / c.toByteArray().size))
            assertTrue(part.startsWith("/mappa/") && part.substringAfterLast('/').toByteArray().size <= 255)
        }
        assertEquals("/a/b.txt.tavasztal-resz", SftpClient.partName("/a/b.txt"))
    }

    @Test fun `foglalt névhez sorszám`() {
        tmp.newFile("kép.png"); tmp.newFile("kép (2).png"); tmp.newFile("LICENSE")
        assertEquals("kép (3).png", SharedFolder.freeName(tmp.root, "kép.png").name)
        assertEquals("LICENSE (2)", SharedFolder.freeName(tmp.root, "LICENSE").name)
        assertEquals("új", SharedFolder.freeName(tmp.root, "új").name)
        assertEquals("a (2).b", SftpModel.freeName("a.b", setOf("a.b")))
    }

    @Test fun `SFTP útvonalak`() {
        assertEquals("/a/b", SftpClient.join("/a", "b")); assertEquals("/b", SftpClient.join("/", "b"))
        assertEquals("/", SftpClient.parent("/a")); assertEquals("/a", SftpClient.parent("/a/b/")); assertEquals("/", SftpClient.parent("/"))
        assertEquals("a\\*b\\?\\\\", SftpClient.quote("a*b?\\"))
    }

    @Test fun `a VNC-sor csak a felesleges mozgást vonja össze`() {
        val got = Collections.synchronizedList(mutableListOf<InputQueue.Event>())
        val gate = CountDownLatch(1); val done = CountDownLatch(1)
        val q = InputQueue { gate.await(); got += it; if (it is InputQueue.Event.Key && !it.down) done.countDown(); true }
        q.start()
        fun p(x: Int, b: Int) = q.add(InputQueue.Event.Pointer(x, 0, b))
        p(1, 0); (2..50).forEach { p(it, 0) }; p(50, 1); (51..90).forEach { p(it, 1) }; p(90, 0)
        q.add(InputQueue.Event.Key(65, true)); q.add(InputQueue.Event.Key(65, false))
        gate.countDown(); assertTrue(done.await(3, TimeUnit.SECONDS)); q.close()
        val pts = got.filterIsInstance<InputQueue.Event.Pointer>()
        assertTrue("${pts.size}", pts.size < 10)
        assertEquals("a lenyomás helye", 50, pts.first { it.buttons == 1 }.x)
        assertEquals("a húzás vége", 90, pts.last { it.buttons == 1 }.x)
        assertEquals(0, pts.last().buttons); assertEquals(2, got.filterIsInstance<InputQueue.Event.Key>().size)
    }
}
