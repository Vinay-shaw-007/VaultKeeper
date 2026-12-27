package com.github.testharness;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Throwaway target for verifying VaultKeeper's autofill service.
 *
 * The package name is the whole trick: com.github.testharness reverses to github.com under
 * VaultKeeper's PackageIdentity heuristic, so a credential stored with the URL https://github.com
 * should be offered here, and one stored for mail.google.com should not. Built under another name
 * (see build.gradle.kts) it is an app that matches nothing.
 *
 * Built entirely in code so there are no layout or theme resources to get wrong. Nothing here is
 * submitted anywhere; the fields exist only to be filled, and to be saved from.
 *
 * Which form it shows is the "form" extra:
 *   (none)  username and password; the button finishes the activity, as many login screens do
 *   swap    the same, but the button replaces the form inside the activity, as Compose apps do
 *   steps   the username on one page and the password on the next, inside one activity
 *   change  current password, new password, new password again, and no username anywhere
 */
public class LoginActivity extends Activity {

    private static final int USERNAME = InputType.TYPE_CLASS_TEXT;
    private static final int PASSWORD =
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        String form = getIntent().getStringExtra("form");
        if ("steps".equals(form)) {
            LinearLayout first = page("Step 1 of 2");
            first.addView(box("Username", USERNAME, View.AUTOFILL_HINT_USERNAME));
            first.addView(button("Next", view -> {
                LinearLayout second = page("Step 2 of 2");
                second.addView(box("Password", PASSWORD, View.AUTOFILL_HINT_PASSWORD));
                second.addView(button("Sign in", ignored -> setContentView(page("Signed in"))));
                setContentView(second);
            }));
            setContentView(first);
        } else if ("change".equals(form)) {
            LinearLayout root = page("Change password");
            // No hints, because apps rarely tell one of these boxes from another.
            root.addView(box("Current password", PASSWORD, null));
            root.addView(box("New password", PASSWORD, null));
            root.addView(box("Repeat password", PASSWORD, null));
            root.addView(button("Change", view -> finish()));
            setContentView(root);
        } else {
            LinearLayout root = page("Autofill test harness");
            root.addView(box("Username", USERNAME, View.AUTOFILL_HINT_USERNAME));
            root.addView(box("Password", PASSWORD, View.AUTOFILL_HINT_PASSWORD));
            root.addView(button("Sign in", view -> {
                if ("swap".equals(form)) setContentView(page("Signed in"));
                else finish();
            }));
            setContentView(root);
        }
    }

    private LinearLayout page(String text) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(64, 320, 64, 64);
        root.setGravity(Gravity.TOP);

        TextView title = new TextView(this);
        title.setText(text);
        title.setTextSize(22);
        title.setPadding(0, 0, 0, 48);
        root.addView(title);
        return root;
    }

    private EditText box(String hint, int inputType, String autofillHint) {
        EditText box = new EditText(this);
        box.setId(View.generateViewId());
        box.setHint(hint);
        box.setInputType(inputType);
        if (autofillHint != null) box.setAutofillHints(autofillHint);
        box.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_YES);
        return box;
    }

    private Button button(String text, View.OnClickListener onClick) {
        Button button = new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setOnClickListener(onClick);
        return button;
    }
}
