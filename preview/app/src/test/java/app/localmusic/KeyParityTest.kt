package com.temzit.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** The English (default) and Arabic string tables must carry exactly the same keys. */
class KeyParityTest {
    private val res = File("../../app/src/main/res")

    private fun strings(file: File): Map<String, org.w3c.dom.Element> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val out = LinkedHashMap<String, org.w3c.dom.Element>()
        val kids = doc.documentElement.childNodes
        for (i in 0 until kids.length) {
            val n = kids.item(i)
            if (n is org.w3c.dom.Element && (n.tagName == "string" || n.tagName == "plurals"))
                out[n.getAttribute("name")] = n
        }
        return out
    }

    @Test fun sameKeysInBothLocales() {
        val en = strings(File(res, "values/strings.xml"))
        val ar = strings(File(res, "values-ar/strings.xml"))
        assertTrue("keys missing in Arabic: " + (en.keys - ar.keys), (en.keys - ar.keys).isEmpty())
        assertTrue("keys missing in English: " + (ar.keys - en.keys), (ar.keys - en.keys).isEmpty())
    }

    @Test fun pluralQuantitiesMatch() {
        val en = strings(File(res, "values/strings.xml"))
        val ar = strings(File(res, "values-ar/strings.xml"))
        for ((name, el) in en) {
            if (el.tagName != "plurals") continue
            val other = ar[name] ?: error("plurals '$name' missing in Arabic")
            fun quantities(e: org.w3c.dom.Element) = e.getElementsByTagName("item").let { l ->
                (0 until l.length).map { (l.item(it) as org.w3c.dom.Element).getAttribute("quantity") }.toSet() }
            assertTrue("plurals '$name' lacks the required 'other' quantity (en=${quantities(el)}, ar=${quantities(other)})",
                "other" in quantities(el) && "other" in quantities(other))
            assertTrue("plurals '$name': Arabic quantities ${quantities(other)} miss English ${quantities(el) - quantities(other)}",
                quantities(other).containsAll(quantities(el)))
        }
    }

    @Test fun placeholdersMatch() {
        val en = strings(File(res, "values/strings.xml"))
        val ar = strings(File(res, "values-ar/strings.xml"))
        val ph = Regex("%[0-9]*\\$?[sd]")
        for ((name, el) in en) {
            if (el.tagName != "string") continue
            val a = ph.findAll(el.textContent).count()
            val b = ph.findAll((ar[name] ?: error("'$name' missing in Arabic")).textContent).count()
            assertEquals("placeholder count differs for '$name'", a, b)
        }
    }

    @Test fun appNames() {
        val en = strings(File(res, "values-en/strings.xml"))
        val ar = strings(File(res, "values-ar/strings.xml"))
        val def = strings(File(res, "values/strings.xml"))
        // launcher label: Arabic by default (also for any other system language), English only for English
        assertEquals("موسيقى", def["app_name"]!!.textContent.trim('"'))
        assertEquals("موسيقى", ar["app_name"]!!.textContent.trim('"'))
        assertEquals("Music", en["app_name"]!!.textContent.trim('"'))
    }
}
