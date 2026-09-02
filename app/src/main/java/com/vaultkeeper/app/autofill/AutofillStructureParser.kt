package com.vaultkeeper.app.autofill

import android.app.assist.AssistStructure
import android.text.InputType
import android.view.View
import android.view.autofill.AutofillId
import com.vaultkeeper.app.domain.autofill.AutofillFieldClassifier
import com.vaultkeeper.app.domain.autofill.AutofillFieldKind
import com.vaultkeeper.app.domain.autofill.AutofillTarget
import com.vaultkeeper.app.domain.autofill.FieldSignals

// LEARN: The translation layer between Android's view of a form and this app's. It walks the
// AssistStructure -- a tree of every node in the requesting app's window -- and reduces it to two
// field ids and an AutofillTarget. Every judgement it makes is delegated to
// AutofillFieldClassifier in domain; what lives here is only the tree walk and the business of
// lifting four values off a ViewNode, because those are the parts that need Android to exist.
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

        var webDomain: String? = null
        var usernameId: AutofillId? = null
        var passwordId: AutofillId? = null

        fun visit(node: AssistStructure.ViewNode) {
            // The domain is carried by whichever node the browser chose to put it on, which is not
            // reliably the root or the input, so it is taken from the first node that has one.
            if (webDomain.isNullOrBlank()) {
                webDomain = node.webDomain?.takeIf { it.isNotBlank() }
            }

            val id = node.autofillId
            if (id != null) {
                when (AutofillFieldClassifier.classify(node.toSignals())) {
                    // First of each wins. A form with two password boxes is a sign-up flow
                    // confirming a new one, and offering to fill the confirmation box from the
                    // vault is not useful; a form with two username-ish boxes is usually a label
                    // and an input, of which only one accepts text and reaches this branch.
                    AutofillFieldKind.USERNAME -> if (usernameId == null) usernameId = id
                    AutofillFieldKind.PASSWORD -> if (passwordId == null) passwordId = id
                    AutofillFieldKind.IGNORED -> Unit
                }
            }

            for (i in 0 until node.childCount) visit(node.getChildAt(i))
        }

        for (i in 0 until structure.windowNodeCount) {
            visit(structure.getWindowNodeAt(i).rootViewNode)
        }

        val packageName = structure.activityComponent?.packageName.orEmpty()
        if (packageName.isBlank()) return null
        if (usernameId == null && passwordId == null) return null

        return ParsedForm(
            target = AutofillTarget(packageName = packageName, webDomain = webDomain),
            usernameId = usernameId,
            passwordId = passwordId,
        )
    }
}

/** Everything the fill path needs: who is asking, and which two boxes to put values in. */
data class ParsedForm(
    val target: AutofillTarget,
    val usernameId: AutofillId?,
    val passwordId: AutofillId?,
) {
    /** The ids the response is built for, in a fresh array because the framework keeps a reference. */
    fun autofillIds(): Array<AutofillId> = listOfNotNull(usernameId, passwordId).toTypedArray()
}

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
