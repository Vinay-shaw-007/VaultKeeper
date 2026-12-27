package com.vaultkeeper.app.domain.autofill

// LEARN: The apps that are believed when they say which website they are showing.
//
// The website in a fill request is not something Android worked out. It is a value the asking app
// writes into its own form, and any app can write "github.com" there. Believed from anybody, it is
// a way for any app at all to be offered the GitHub login by name, under a heading that says it
// matches. A browser has to be believed, because the page is the only thing that identifies it, so
// the question becomes which apps are browsers.
//
// A package name alone is not proof of that either. A name belongs to whoever installed it first on
// this particular phone, so on one without Firefox, any downloaded app can be org.mozilla.firefox.
// The signing certificate is proof: only Mozilla can sign with Mozilla's key. Each entry is a
// package name and the SHA-256 of every certificate its real releases are signed with, copied from
// the list Google publishes for the same purpose, where browsers are trusted to name the site for
// passkeys: https://www.gstatic.com/gpm-passkeys-privileged-apps/apps.json (read on 2026-12-27).
//
// A browser missing from here still works. Nothing is suggested in it, the user is told why, and
// they can search for the login and pick it. Each package also has to be in <queries> in the
// manifest, because Android hides other apps from this one otherwise. TrustedBrowsersTest checks
// that the two lists agree.
object TrustedBrowsers {

    /** The certificates [packageName] may be signed with, or none if it is not a known browser. */
    fun certificatesOf(packageName: String): List<String> = CERTIFICATES[packageName].orEmpty()

    val packageNames: Set<String> get() = CERTIFICATES.keys

    private val CERTIFICATES: Map<String, List<String>> = mapOf(
        "com.android.chrome" to listOf(
            "f0fd6c5b410f25cb25c3b53346c8972fae30f8ee7411df910480ad6b2d60db83",
        ),
        "com.chrome.beta" to listOf(
            "da633d34b69e63ae2103b49d53ce052fc5f7f3c53aab94fdc2a208bdfd14249c",
            "3d7a1223019aa39d9ea0e3436ab7c0896bfb4fb679f4de5fe7c23f326c8f994a",
        ),
        "com.chrome.dev" to listOf(
            "9044ee5fee4bbc5e21dd44665431c4eb1f1f71a32716a0bc927bcbb39233cabf",
            "3d7a1223019aa39d9ea0e3436ab7c0896bfb4fb679f4de5fe7c23f326c8f994a",
        ),
        "com.chrome.canary" to listOf(
            "2019dfa1fb23efbf70c5bcd1443c5beab04f3f2ff4366e9ac1e3457639a24cfc",
        ),
        "org.chromium.chrome" to listOf(
            "c6adb8b83c6d4c17d292afde56fd488a51d316ff8f2c11c5410223bff8a7dbb3",
        ),
        "app.vanadium.browser" to listOf(
            "c6adb8b83c6d4c17d292afde56fd488a51d316ff8f2c11c5410223bff8a7dbb3",
        ),
        "org.mozilla.firefox" to listOf(
            "a78b62a5165b4494b2fead9e76a280d22d937fee6251aece599446b2ea319b04",
        ),
        "org.mozilla.firefox_beta" to listOf(
            "a78b62a5165b4494b2fead9e76a280d22d937fee6251aece599446b2ea319b04",
        ),
        "org.mozilla.fenix" to listOf(
            "5004779088e7f988d5bc5cc5f8798febf4f8cd084a1b2a46efd4c8ee4aeaf211",
        ),
        "org.mozilla.focus" to listOf(
            "6203a473be36d64ee37f87fa500edbc79eab930610ab9b9fa4ca7d5c1f1b4ffc",
        ),
        "org.mozilla.klar" to listOf(
            "6203a473be36d64ee37f87fa500edbc79eab930610ab9b9fa4ca7d5c1f1b4ffc",
        ),
        "com.sec.android.app.sbrowser" to listOf(
            "34df0e7a9f1cf1892e45c056b4973cd81ccf148a4050d11aea4ac5a65f900a42",
        ),
        "com.sec.android.app.sbrowser.beta" to listOf(
            "34df0e7a9f1cf1892e45c056b4973cd81ccf148a4050d11aea4ac5a65f900a42",
        ),
        "com.microsoft.emmx" to listOf(
            "01e1999710a82c2749b4d50c445dc85d670b6136089d0a766a73827c82a1eac9",
        ),
        "com.microsoft.emmx.beta" to listOf(
            "01e1999710a82c2749b4d50c445dc85d670b6136089d0a766a73827c82a1eac9",
        ),
        "com.microsoft.emmx.dev" to listOf(
            "01e1999710a82c2749b4d50c445dc85d670b6136089d0a766a73827c82a1eac9",
        ),
        "com.microsoft.emmx.canary" to listOf(
            "01e1999710a82c2749b4d50c445dc85d670b6136089d0a766a73827c82a1eac9",
        ),
        "com.brave.browser" to listOf(
            "9c2db70513515fdbfbbc585b3edf3d7123d4dc67c94ffd306361c1d79bbf18ac",
        ),
        "com.brave.browser_beta" to listOf(
            "9c2db70513515fdbfbbc585b3edf3d7123d4dc67c94ffd306361c1d79bbf18ac",
        ),
        "com.brave.browser_nightly" to listOf(
            "9c2db70513515fdbfbbc585b3edf3d7123d4dc67c94ffd306361c1d79bbf18ac",
        ),
        "com.opera.browser" to listOf(
            "5d6afbf87f652af04647ada0df634cf22370900b164b09d50bd23aa2cb5285b8",
        ),
        "com.opera.browser.beta" to listOf(
            "5d6afbf87f652af04647ada0df634cf22370900b164b09d50bd23aa2cb5285b8",
        ),
        "com.opera.mini.native" to listOf(
            "57acbc525f1b2ebd19196cd6f014397cc910fd18841e0ae850febc3e1e593ff2",
        ),
        "com.opera.mini.native.beta" to listOf(
            "57acbc525f1b2ebd19196cd6f014397cc910fd18841e0ae850febc3e1e593ff2",
        ),
        "com.vivaldi.browser" to listOf(
            "e8a78544655ba8c09817f732768f5689b1662ec4b2bc5a0bc0ec138d33ca3d1e",
        ),
        "com.vivaldi.browser.snapshot" to listOf(
            "e8a78544655ba8c09817f732768f5689b1662ec4b2bc5a0bc0ec138d33ca3d1e",
        ),
        "com.duckduckgo.mobile.android" to listOf(
            "bb7bb31c573c46a1da7fc5c528a6acf432108456feec50810c7f33694eb3d2d4",
        ),
        "com.heytap.browser" to listOf(
            "b29aa0bbdc9fd9def55dc56ea7d74576d5846cbcf5e5abd305e2d9319e4f42ae",
            "aff8a749cf0e7d754465d0fbfa7b8d0c645e225c10c6e232ada0d9748836b8e5",
            "a8fea4cafb9332da26b8e6810817c1da90a5030e35a60a79e06c9097aac6a442",
        ),
        "com.yandex.browser" to listOf(
            "aca405ded8b25cb2e8c6da69425d2b4307d087c1276fc06ad5942731ccc51dba",
        ),
        "com.yandex.browser.beta" to listOf(
            "aca405ded8b25cb2e8c6da69425d2b4307d087c1276fc06ad5942731ccc51dba",
        ),
        "com.naver.whale" to listOf(
            "0b8b8523bb4aeffa346e4bdd4fbf7d193450569aa14aaad4adfd94a3f7b227bb",
        ),
        "com.aloha.browser" to listOf(
            "123688a47f71839165ff6044cd3be2168d1fa4cd283c8037612c0b0a20467701",
        ),
        "com.alohamobile.browser" to listOf(
            "123688a47f71839165ff6044cd3be2168d1fa4cd283c8037612c0b0a20467701",
        ),
        "net.waterfox.android.release" to listOf(
            "2939997a2d8f07303ceb37ad6810afef0bda710be2116476e3525a7379ec2e1a",
        ),
        "ai.perplexity.comet" to listOf(
            "8958a405401f69f5b0fb544424746c40dec30c091f401f951f613c4835c3e5ec",
        ),
        "cz.seznam.sbrowser" to listOf(
            "db9540661078836e4eb166f69ef407309e8dae3334685ec8f6fa2f1381b9acf6",
        ),
        "net.quetta.browser" to listOf(
            "befee731126aa56e7efdaeaf5ef3faea441c19cce0caec426b65bbf82c594680",
        ),
        "com.cloudmosa.puffinSecureBrowser" to listOf(
            "aafe32672a42c065160640a090de41a5988eccdd0dbeb25c6dd0d301a6fd27f0",
        ),
        "com.amazon.cloud9" to listOf(
            "2f19adeb284eb36f7f07786152b9a1d14b21653203ad0b04ebbf9c73ab6d7625",
            "70d568ec6ae6f338bc1a6399a6537ee06908ca1d72fb8ff04874ab95433b250e",
        ),
    )
}
