package com.github.testharness;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Throwaway target for verifying VaultKeeper's autofill service.
 *
 * The package name is the whole trick: com.github.testharness reverses to github.com under
 * VaultKeeper's PackageIdentity heuristic, so a credential stored with the URL https://github.com
 * should be offered here, and one stored for mail.google.com should not.
 *
 * Built entirely in code so there are no layout or theme resources to get wrong. Nothing here is
 * submitted anywhere; the two fields exist only to be filled.
 */
public class LoginActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(64, 320, 64, 64);
        root.setGravity(Gravity.TOP);

        TextView title = new TextView(this);
        title.setText("Autofill test harness");
        title.setTextSize(22);
        title.setPadding(0, 0, 0, 48);
        root.addView(title);

        EditText username = new EditText(this);
        username.setId(1001);
        username.setHint("Username");
        username.setInputType(InputType.TYPE_CLASS_TEXT);
        username.setAutofillHints(View.AUTOFILL_HINT_USERNAME);
        username.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_YES);
        root.addView(username);

        EditText password = new EditText(this);
        password.setId(1002);
        password.setHint("Password");
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setAutofillHints(View.AUTOFILL_HINT_PASSWORD);
        password.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_YES);
        root.addView(password);

        setContentView(root);
    }
}
