package com.vaultkeeper.app.autofill

import android.app.assist.AssistStructure
import android.text.InputType
import android.view.View
import android.view.autofill.AutofillId
import com.vaultkeeper.app.domain.autofill.AutofillFieldClassifier
import com.vaultkeeper.app.domain.autofill.FieldSignals
import com.vaultkeeper.app.domain.autofill.FormField
import com.vaultkeeper.app.domain.autofill.LoginFormFinder

// LEARN: The translation layer between Android's view of a form and this app's. It walks the
// AssistStructure -- a tree of every node in the requesting app's window -- and reduces it to two
// field ids and the name of whoever is asking. Every judgement it makes is delegated to domain:
// AutofillFieldClassifier says what a box is for, and LoginFormFinder which boxes are the form. What
// lives here is only the tree walk and the business of lifting values off a ViewNode, because those
// are the parts that need Android to exist.
//
// The split is what makes the interesting half testable. An AssistStructure cannot be constructed
// outside the framework -- it has no public constructor and its nodes are populated by the system
// -- so anything decided in this file is decided where no JVM test can reach it.
class AutofillStructureParser {

    /**
     * Reduces the most recent structure in [structures] to a fillable form.
     *
     * Only the last is read. The framework accumulates a FillContext per request in a session, so
     * earlier entries describe the form as it looked before the user navigated or expanded it; the
     * newest is the one on screen.
     */
    fun parse(structures: List<AssistStructure>): ParsedForm? {
        val structure = structures.lastOrNull() ?: return null

        val fields = mutableListOf<FormField<AutofillId>>()
        val domains = mutableSetOf<String>()

        // A page puts its site on the node that contains it, so each box belongs to the nearest
        // site above it. That is what keeps a page embedded in another page apart from it.
        fun visit(node: AssistStructure.ViewNode, enclosingDomain: String?) {
            val domain = node.webDomain?.takeIf { it.isNotBlank() }?.also { domains += it }
                ?: enclosingDomain

            node.autofillId?.let { id ->
                val kind = AutofillFieldClassifier.classify(node.toSignals())
                fields += FormField(id, kind, domain)
            }

            for (i in 0 until node.childCount) visit(node.getChildAt(i), domain)
        }

        for (i in 0 until structure.windowNodeCount) {
            visit(structure.getWindowNodeAt(i).rootViewNode, enclosingDomain = null)
        }

        val packageName = structure.activityComponent?.packageName.orEmpty()
        if (packageName.isBlank()) return null
        val login = LoginFormFinder.find(fields, domains) ?: return null

        return ParsedForm(
            packageName = packageName,
            claimedDomain = login.webDomain,
            usernameId = login.usernameId,
            passwordId = login.passwordId,
        )
    }
}

/** Everything the fill path needs: who is asking, and which two boxes to put values in. */
data class ParsedForm(
    val packageName: String,
    /** The site the app says it is showing. Any app can say anything -- see AutofillTarget. */
    val claimedDomain: String?,
    val usernameId: AutofillId?,
    val passwordId: AutofillId?,
)

/**
 * Lifts the four signals the classifier is allowed to see off one node.
 *
 * autofillType rather than className decides whether text is accepted: a developer may put text in
 * anything, but the framework only offers to fill nodes it typed as text, and asking the framework
 * is more reliable than pattern-matching class names across every UI toolkit on Android.
 */
private fun AssistStructure.ViewNode.toSignals(): FieldSignals = FieldSignals(
    autofillHints = autofillHints?.filterNotNull().orEmpty(),
    idEntry = idEntry,
    hintText = hint,
    isPasswordInputType = inputType.isPasswordInputType(),
    acceptsText = autofillType == View.AUTOFILL_TYPE_TEXT,
)

/**
 * Whether an inputType marks a password box.
 *
 * The variation bits are only meaningful within a class, so the class has to be checked too:
 * TYPE_TEXT_VARIATION_PASSWORD is 0x80, and so is TYPE_NUMBER_VARIATION_PASSWORD, and reading the
 * variation alone would call a plain date field a password often enough to matter.
 */
private fun Int.isPasswordInputType(): Boolean {
    val variation = this and InputType.TYPE_MASK_VARIATION
    return when (this and InputType.TYPE_MASK_CLASS) {
        InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD

        InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
        else -> false
    }
}
