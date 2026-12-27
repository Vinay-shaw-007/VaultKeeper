package com.vaultkeeper.app.presentation.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** JVM unit test: a list kept by hand, checked against the build it describes. */
class OpenSourceNoticesTest {

    @Test
    fun `every library this app is built with is on the list`() {
        val covered = OpenSourceNotices.all.flatMap { it.groups }

        val missing = shippedGroups().filterNot { group ->
            covered.any { group == it || group.startsWith("$it.") }
        }

        assertEquals("Add these to OpenSourceNotices", emptyList<String>(), missing)
    }

    @Test
    fun `reading the build file finds the libraries`() {
        // Otherwise a change to how the build file is written would leave the test above comparing
        // an empty list, and passing.
        assertTrue(shippedGroups().containsAll(listOf("net.zetetic", "com.google.dagger")))
    }

    @Test
    fun `laying out a licence for a phone changes no words`() {
        val files = File("src/main/res/raw").listFiles().orEmpty()
        assertEquals(OpenSourceNotices.texts.size, files.size)

        files.forEach { file ->
            val original = file.readText()
            assertEquals(words(original), words(licenceParagraphs(original).joinToString("\n")))
        }
    }

    @Test
    fun `lines are joined and conditions stay apart`() {
        val text = "Redistribution is\npermitted provided:\n    * One must\n      do this.\n    * Two.\n\nTHE END"

        assertEquals(
            listOf("Redistribution is permitted provided:", "* One must do this.", "* Two.", "THE END"),
            licenceParagraphs(text),
        )
    }

    private fun words(text: String) = text.split(Regex("\\s+")).filter(String::isNotEmpty)

    /** The Maven group behind each `implementation(libs.x)` in the build file. */
    private fun shippedGroups(): Set<String> {
        val groups = File("../gradle/libs.versions.toml").readLines()
            .mapNotNull { Regex("""^(\S+) = \{ group = "([^"]+)"""").find(it)?.destructured }
            .associate { (alias, group) -> alias.replace('-', '.') to group }
        return Regex("""\bimplementation\((?:platform\()?libs\.([\w.]+)\)""")
            .findAll(File("build.gradle.kts").readText())
            .map { groups.getValue(it.groupValues[1]) }
            .toSet()
    }
}
