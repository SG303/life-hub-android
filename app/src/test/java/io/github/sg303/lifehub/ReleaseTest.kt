package io.github.sg303.lifehub

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** gradle.properties and CHANGELOG.md must agree about the released version. */
class ReleaseTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "gradle.properties").isFile && File(it, "CHANGELOG.md").isFile }

    @Test
    fun `version matches the latest changelog section`() {
        val version = File(root, "gradle.properties").readLines()
            .first { it.startsWith("lifehub.version=") }
            .substringAfter('=')
        val latest = Regex("""^## \[(\d+\.\d+\.\d+)]""", RegexOption.MULTILINE)
            .find(File(root, "CHANGELOG.md").readText())
            ?.groupValues?.get(1)
        assertEquals(if (version == "0.0.0") null else version, latest)
    }
}
