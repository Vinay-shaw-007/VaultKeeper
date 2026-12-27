package com.vaultkeeper.app.domain.csv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** JVM unit test: splitting CSV without ever changing or cutting a value. */
class CsvTest {

    @Test
    fun `plain rows`() {
        assertEquals(listOf(listOf("a", "b"), listOf("1", "2")), Csv.parse("a,b\n1,2\n"))
    }

    @Test
    fun `every kind of line ending, and none at the end`() {
        val expected = listOf(listOf("a", "b"), listOf("1", "2"))
        assertEquals(expected, Csv.parse("a,b\r\n1,2\r\n"))
        assertEquals(expected, Csv.parse("a,b\r1,2"))
        assertEquals(expected, Csv.parse("a,b\n\n1,2\n\n"))
    }

    @Test
    fun `commas, quotes and line breaks inside a value`() {
        assertEquals(
            listOf(listOf("p,w", "say \"hi\"", "one\ntwo")),
            Csv.parse("\"p,w\",\"say \"\"hi\"\"\",\"one\ntwo\""),
        )
    }

    @Test
    fun `characters that only look special`() {
        // A backslash escapes nothing, and a quote in the middle of a value opens nothing.
        assertEquals(listOf(listOf("""back\""", "in\"side", " space ")), Csv.parse("\"back\\\",in\"side, space "))
    }

    @Test
    fun `empty values are kept, wherever they are`() {
        assertEquals(listOf(listOf("", "a", "", "")), Csv.parse(",a,\"\","))
    }

    @Test
    fun `the invisible mark some programs start a file with`() {
        assertEquals(listOf(listOf("name")), Csv.parse("\uFEFFname"))
        assertEquals(listOf(listOf("name", "url")), Csv.parse("\uFEFF\"name\",url"))
    }

    @Test
    fun `semicolons and tabs`() {
        assertEquals(listOf(listOf("a", "b"), listOf("1,5", "2")), Csv.parse("a;b\n1,5;2"))
        assertEquals(listOf(listOf("a", "b"), listOf("1", "2")), Csv.parse("a\tb\n1\t2"))
    }

    @Test
    fun `a quote that is never closed is a damaged file`() {
        // Half a download. Reading on would make one enormous password out of the rest of it.
        assertNull(Csv.parse("a,b\n1,\"2\n3,4\n"))
    }

    @Test
    fun `nothing at all`() {
        assertEquals(emptyList<List<String>>(), Csv.parse(""))
        assertEquals(emptyList<List<String>>(), Csv.parse("\n\n"))
    }
}
