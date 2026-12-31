package io.github.sg303.lifehub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** English (`values/`) and German (`values-de/`) say the same things, and code holds no text. */
class TranslationsTest {
    private val english = ResourceTexts("values").entries
    private val german = ResourceTexts("values-de").entries

    private fun placeholders(value: String) =
        Regex("""%(\d+\$)?[sd]""").findAll(value).map { it.value }.sorted().toList()

    @Test
    fun `both languages have the same keys and plural forms`() {
        assertEquals(english.keys, german.keys)
        english.forEach { (name, forms) -> assertEquals(name, forms.keys, german.getValue(name).keys) }
    }

    @Test
    fun `both languages use the same placeholders`() {
        english.forEach { (name, forms) ->
            forms.forEach { (quantity, value) ->
                assertEquals(name, placeholders(value), placeholders(german.getValue(name).getValue(quantity)))
            }
        }
    }

    @Test
    fun `german uses Swiss spelling`() {
        assertTrue(german.values.flatMap { it.values }.none { 'ß' in it })
    }

    @Test
    fun `kotlin code holds no visible text`() {
        // Messages for developers only; nothing of this reaches the screen.
        val internal = setOf("HTTPS only", "Unexpected response", "Sign-in required", "Not decryptable")
        val literal = Regex(""" "((?:[^"\\\n]|\\.)*)" """.trim())
        // Two words in a row or a non-ASCII letter read like text, not like a key or a path.
        val prose = Regex("""\p{L}{2,} \p{L}{2,}|[^\x00-\x7F]""")
        // Where text is shown, even a single word has to come from the resources.
        val shown = Regex(
            """(\bText\(|\bMessage\(|contentDescription = |onClickLabel = |setContentTitle\(|setContentText\(|""" +
                """setName\(|setDescription\(|setShortLabel\(|addAction\(0, |makeText\(this, )\s*"(?!https://)""",
        )
        val found = File("src/main/java").walk().filter { it.extension == "kt" }.flatMap { file ->
            val code = file.readLines()
                .filterNot { line -> line.trimStart().let { it.startsWith("//") || it.startsWith("*") || it.startsWith("/*") } }
                .joinToString("\n")
            val prosaic = literal.findAll(code).map { it.groupValues[1] }.filter { prose.containsMatchIn(it) && it !in internal }
            val sinks = shown.findAll(code).map { it.value }
            (prosaic + sinks).map { "${file.name}: $it" }
        }.toList()
        assertEquals(emptyList<String>(), found)
    }
}
