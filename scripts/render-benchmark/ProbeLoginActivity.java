package com.jtn0123.renderprobe;

import android.app.Activity;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * A login form for inline autofill (E52): a username and a password field with autofill hints.
 * Stores only each field's length in files/login.json, never what a field holds.
 */
public final class ProbeLoginActivity extends Activity {
    private EditText user;
    private EditText password;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(32, 110, 32, 32);
        TextView title = new TextView(this);
        title.setText("Sign in");
        title.setTextSize(22);
        root.addView(title);
        user = field("Login username", View.AUTOFILL_HINT_USERNAME, InputType.TYPE_CLASS_TEXT
            | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        password = field("Login password", View.AUTOFILL_HINT_PASSWORD, InputType.TYPE_CLASS_TEXT
            | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        root.addView(user, new LinearLayout.LayoutParams(-1, -2));
        root.addView(password, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
        save();
        user.requestFocus();
        user.postDelayed(() -> ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
            .showSoftInput(user, InputMethodManager.SHOW_IMPLICIT), 400);
    }

    private EditText field(String description, String hint, int inputType) {
        EditText field = new EditText(this);
        field.setContentDescription(description);
        field.setHint(description);
        field.setAutofillHints(hint);
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_YES);
        field.setInputType(inputType);
        field.setTextSize(18);
        field.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            public void onTextChanged(CharSequence s, int start, int before, int count) { }
            public void afterTextChanged(Editable text) { field.post(ProbeLoginActivity.this::save); }
        });
        return field;
    }

    private void save() {
        if (user == null || password == null) return;
        String json = "{\"username_units\":" + user.length() + ",\"password_units\":" + password.length() + "}";
        File pending = new File(getFilesDir(), "login.json.tmp");
        try (FileOutputStream out = new FileOutputStream(pending)) {
            out.write(json.getBytes(StandardCharsets.UTF_8));
        } catch (java.io.IOException failure) {
            throw new IllegalStateException("Could not save the login counts", failure);
        }
        if (!pending.renameTo(new File(getFilesDir(), "login.json"))) throw new IllegalStateException("Login counts publish failed");
    }
}
