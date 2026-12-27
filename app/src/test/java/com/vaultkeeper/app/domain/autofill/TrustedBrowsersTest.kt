package com.vaultkeeper.app.domain.autofill

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** JVM unit test: the browser list, and its copy in the manifest that makes it work. */
class TrustedBrowsersTest {

    @Test
    fun `every browser on the list can be seen by the app`() {
        // Android answers "not signed with that" for an app this one may not see. A browser left out
        // of <queries> would therefore just never match, with nothing anywhere saying why.
        val manifest = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/AndroidManifest.xml"))
        val queries = manifest.getElementsByTagName("queries").item(0).childNodes
        val visible = (0 until queries.length).map(queries::item)
            .filter { it.nodeName == "package" }
            .map { it.attributes.getNamedItem("android:name").nodeValue }

        assertEquals(TrustedBrowsers.packageNames.sorted(), visible.sorted())
    }

    @Test
    fun `every certificate is a SHA-256`() {
        TrustedBrowsers.packageNames.forEach { name ->
            val certificates = TrustedBrowsers.certificatesOf(name)

            assertTrue(name, certificates.isNotEmpty())
            assertTrue(name, certificates.all { it.matches(Regex("[0-9a-f]{64}")) })
        }
    }

    @Test
    fun `an app that is not a browser has no certificate to match`() {
        assertTrue(TrustedBrowsers.certificatesOf("com.free.wallpapers").isEmpty())
    }
}
