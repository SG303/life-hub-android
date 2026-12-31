package io.github.sg303.lifehub

import io.github.sg303.lifehub.core.Texts
import org.w3c.dom.Element
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/** The app's real string files, read without a device. [folder] is `values` or `values-de`. */
class ResourceTexts(folder: String) : Texts {
    /** Translatable entries by name; a string has the single quantity `""`. */
    val entries: Map<String, Map<String, String>> = read(File("src/main/res/$folder/strings.xml"))

    override fun text(id: Int, vararg args: Any): String = format(entries.getValue(name(R.string::class.java, id)).getValue(""), args)

    override fun quantity(id: Int, count: Int): String {
        val forms = entries.getValue(name(R.plurals::class.java, id))
        return format(forms.getValue(if (count == 1) "one" else "other"), arrayOf(count))
    }

    private fun format(value: String, args: Array<out Any>) =
        if (args.isEmpty()) value else String.format(Locale.ROOT, value, *args)

    private fun name(type: Class<*>, id: Int): String = type.fields.first { it.getInt(null) == id }.name

    private fun read(file: File): Map<String, Map<String, String>> {
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
        return root.childElements()
            .filter { it.getAttribute("translatable") != "false" }
            .associate { entry ->
                entry.getAttribute("name") to if (entry.tagName == "plurals") {
                    entry.childElements().associate { it.getAttribute("quantity") to unescape(it.textContent) }
                } else {
                    mapOf("" to unescape(entry.textContent))
                }
            }
    }

    private fun Element.childElements(): List<Element> =
        (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }

    private fun unescape(value: String) = value.replace(Regex("""\\(.)"""), "$1")
}
