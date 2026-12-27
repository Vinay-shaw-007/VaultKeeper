package com.vaultkeeper.app.presentation.settings

import androidx.annotation.RawRes
import com.vaultkeeper.app.R

/** One thing in this app that somebody else wrote. */
data class OpenSourceNotice(
    val name: String,
    val owner: String,
    val licence: String,
    /** The Maven groups it covers, by prefix. What the test checks against the build. */
    val groups: List<String> = emptyList(),
)

/** A text that has to be passed on word for word. */
data class LicenceText(val title: String, @param:RawRes val resource: Int)

// LEARN: What is owed to the people whose code ships in this app. SQLCipher's licence asks for its
// copyright notice, conditions and disclaimer to be reproduced "in the documentation and/or other
// materials provided with the distribution", and Apache 2.0 asks for a copy of itself and of any
// NOTICE file. A screen in the app is where that ends up on a phone. The texts in res/raw are the
// published ones, word for word. SQLCipher's has two copyright lines because the Android library and
// the core inside it each come with this same licence and differ only in that line.
//
// Written by hand rather than generated. The generators bring a Gradle plugin and a screen of their
// own, one of them on top of AppCompat and Google Play services, to list what fits on one page. What
// a list by hand gets wrong is being forgotten, so OpenSourceNoticesTest fails when a library is
// added to the build and not here.
//
// LibTomCrypt and SQLite are inside SQLCipher's native library, where no dependency list shows them.
// They are in the public domain and ask for nothing. They are named because they do the work.
object OpenSourceNotices {

    private const val APACHE_2 = "Apache License 2.0"
    private const val PUBLIC_DOMAIN = "Public domain"
    private const val MIT = "MIT licence"

    val all: List<OpenSourceNotice> = listOf(
        OpenSourceNotice(
            name = "SQLCipher for Android",
            owner = "Zetetic LLC",
            licence = "SQLCipher licence (BSD style)",
            groups = listOf("net.zetetic"),
        ),
        OpenSourceNotice("SQLite", "D. Richard Hipp and contributors", PUBLIC_DOMAIN),
        OpenSourceNotice("LibTomCrypt", "Tom St Denis and contributors", PUBLIC_DOMAIN),
        OpenSourceNotice(
            name = "AndroidX, Jetpack Compose and Room",
            owner = "The Android Open Source Project",
            licence = APACHE_2,
            groups = listOf("androidx"),
        ),
        OpenSourceNotice("Material icons", "Google", APACHE_2),
        OpenSourceNotice(
            name = "Dagger and Hilt",
            owner = "The Dagger Authors",
            licence = APACHE_2,
            groups = listOf("com.google.dagger"),
        ),
        OpenSourceNotice(
            name = "Kotlin, with its coroutines and serialization libraries",
            owner = "JetBrains and the Kotlin contributors",
            licence = APACHE_2,
            groups = listOf("org.jetbrains"),
        ),
        OpenSourceNotice(
            name = "Guava ListenableFuture",
            owner = "The Guava Authors",
            licence = APACHE_2,
            groups = listOf("com.google.guava"),
        ),
        OpenSourceNotice(
            name = "Dependency injection annotations",
            owner = "Eclipse Jakarta Dependency Injection and the JSR-330 expert group",
            licence = APACHE_2,
            groups = listOf("jakarta.inject", "javax.inject"),
        ),
        OpenSourceNotice(
            name = "JSpecify and JSR-305 annotations",
            owner = "The JSpecify Authors and the FindBugs project",
            licence = APACHE_2,
            groups = listOf("org.jspecify", "com.google.code.findbugs"),
        ),
        OpenSourceNotice(
            name = "zxcvbn4j and zxcvbn",
            owner = "Nulab Inc, Dan Wheeler and Dropbox, Inc.",
            licence = MIT,
            groups = listOf("com.nulab-inc"),
        ),
        // The one thing here that is not open source. Listed anyway: the point is to say what is
        // in the app.
        OpenSourceNotice(
            name = "Google Play in-app updates",
            owner = "Google",
            licence = "Google's Play Core and Android SDK terms (not open source)",
            groups = listOf("com.google.android.play", "com.google.android.gms"),
        ),
    )

    val texts: List<LicenceText> = listOf(
        LicenceText("SQLCipher licence", R.raw.licence_sqlcipher),
        LicenceText("Jakarta Dependency Injection notice", R.raw.notice_jakarta_inject),
        LicenceText("zxcvbn licences", R.raw.licence_zxcvbn),
        LicenceText(APACHE_2, R.raw.licence_apache_2),
    )
}

/**
 * Splits a licence into paragraphs that can wrap to the width of a phone.
 *
 * The files are broken into lines for an 80-column terminal, which on a phone comes out as one long
 * line and one short one, over and over. Only line breaks and indentation change; every word stays.
 */
internal fun licenceParagraphs(text: String): List<String> {
    val paragraphs = mutableListOf<StringBuilder>()
    var continues = false
    text.lineSequence().map(String::trim).forEach { line ->
        val startsAnItem = line.startsWith("* ") || line.startsWith("#")
        when {
            line.isEmpty() -> continues = false
            continues && !startsAnItem -> paragraphs.last().append(' ').append(line)
            else -> {
                paragraphs += StringBuilder(line)
                // A Markdown heading ends with its line.
                continues = !line.startsWith("#")
            }
        }
    }
    return paragraphs.map(StringBuilder::toString)
}
