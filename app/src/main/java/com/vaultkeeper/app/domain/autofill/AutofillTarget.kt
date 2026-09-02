package com.vaultkeeper.app.domain.autofill

// LEARN: What the system is asking us to fill, reduced to the two things that identify it and
// nothing else. The Android side hands over an AssistStructure -- a tree of view nodes carrying
// sizes, ids, text and autofill hints -- and none of that belongs in domain, which stays free of
// Android so the matching rules below it can be tested on the JVM.
//
// So the parser's job is to boil that tree down to this, and this is deliberately not a "request"
// type: it carries no field ids, because *which* boxes get filled is a question for the Android
// layer, while *whose password may go in them* is a security question that belongs here.
data class AutofillTarget(
    /** The app asking. Always present -- the framework will not raise a request without one. */
    val packageName: String,

    /**
     * The site, when the asking app is a browser and reported one.
     *
     * Null for an ordinary app. Present and authoritative for a browser: Chrome filling a login
     * form on github.com reports "github.com" here while its package name stays
     * "com.android.chrome", and it is the domain that says whose password is wanted.
     */
    val webDomain: String?,
)
