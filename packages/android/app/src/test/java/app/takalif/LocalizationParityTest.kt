package app.takalif

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * Guards the English/Arabic string catalog: every English key must have an
 * Arabic translation, and format placeholders must match so a translated
 * string can never crash `getString` or drop a number.
 */
class LocalizationParityTest {

    private fun findResource(relative: String): File {
        var dir: File? = File(System.getProperty("user.dir")!!).absoluteFile
        val candidates = listOf(
            relative,
            "packages/android/app/src/main/res/$relative",
            "app/src/main/res/$relative",
        )
        while (dir != null) {
            for (candidate in candidates) {
                val file = File(dir, candidate)
                if (file.exists()) return file
            }
            dir = dir.parentFile
        }
        error("Could not locate $relative from ${System.getProperty("user.dir")}")
    }

    private fun strings(relative: String): Map<String, String> {
        val document = DocumentBuilderFactory.newInstance()
            .newDocumentBuilder()
            .parse(findResource(relative))
        val nodes = document.getElementsByTagName("string")
        val out = LinkedHashMap<String, String>()
        for (i in 0 until nodes.length) {
            val element = nodes.item(i) as Element
            out[element.getAttribute("name")] = element.textContent
        }
        return out
    }

    private fun placeholders(value: String): Set<String> =
        Regex("""%(\d+)\$[sd]""").findAll(value).map { it.value }.toSet()

    @Test
    fun everyEnglishStringHasAnArabicTranslationWithMatchingPlaceholders() {
        val english = strings("values/strings.xml")
        val arabic = strings("values-ar/strings.xml")
        assertTrue("English catalog is unexpectedly small", english.size > 100)
        val missing = english.keys - arabic.keys
        assertTrue("Missing Arabic strings: ${missing.sorted()}", missing.isEmpty())
        val extra = arabic.keys - english.keys
        assertTrue("Arabic strings without an English source: ${extra.sorted()}", extra.isEmpty())
        for ((key, en) in english) {
            val ar = arabic.getValue(key)
            assertEquals(
                "Placeholder mismatch for '$key': EN='$en' AR='$ar'",
                placeholders(en),
                placeholders(ar),
            )
            assertTrue("Empty Arabic translation for '$key'", ar.isNotBlank())
        }
    }
}
