package hu.tavasztal

import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** A valódi strings.xml-ből szolgálja ki a [tr] hívásokat, Android nélkül. */
object TestTexts {
    /** @return név → szöveg; a darabszámos alakok kulcsa "név/one", "név/other" */
    fun load(dir: String): Map<String, String> = buildMap {
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/$dir/strings.xml")).documentElement
        for (i in 0 until root.childNodes.length) {
            val e = root.childNodes.item(i) as? Element ?: continue
            if (e.tagName == "string") { if (e.getAttribute("translatable") != "false") put(e.getAttribute("name"), clean(e.textContent)) }
            else e.getElementsByTagName("item").let { l -> for (k in 0 until l.length) (l.item(k) as Element).let { put(e.getAttribute("name") + "/" + it.getAttribute("quantity"), clean(it.textContent)) } }
        }
    }

    private fun clean(s: String) = s.replace("\\'", "'").replace("\\\"", "\"").replace("\\u0020", " ")

    fun use(language: Language) {
        val map = load(if (language == Language.HUNGARIAN) "values-hu" else "values")
        val names = (R.string::class.java.fields + R.plurals::class.java.fields).associate { it.getInt(null) to it.name }
        Texts.source = object : Texts.Source {
            override fun string(id: Int, args: Array<out Any?>) = map.getValue(names.getValue(id)).let { if (args.isEmpty()) it else it.format(*args) }
            override fun plural(id: Int, count: Int, args: Array<out Any?>) = map.getValue(names.getValue(id) + if (count == 1) "/one" else "/other").format(*args)
        }
    }
}
