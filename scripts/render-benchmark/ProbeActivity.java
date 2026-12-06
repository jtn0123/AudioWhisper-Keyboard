package com.jtn0123.renderprobe;

import android.app.Activity;
import android.content.Context;
import android.content.BroadcastReceiver;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.text.Editable;
import android.text.SpanWatcher;
import android.text.Spannable;
import android.text.Spanned;
import android.text.TextWatcher;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Temporary local measurement editor. It stores only count and SHA-256, never entered text. */
public final class ProbeActivity extends Activity {
    static volatile boolean emptyEditor;
    static volatile boolean nlpCaptureAllowed;
    private EditText editor;
    private TextView result;
    private int batchDepth;
    private int connectionGeneration;
    private int editorActions;
    private int lastEditorAction;
    private int received;
    private int savedComposingStart = -1;
    private int savedComposingEnd = -1;
    private boolean composingSavePending;
    /** When each edit reached the field (E14): uptime ms, UTF-16 units removed and added. Never the text. */
    private final java.util.ArrayList<long[]> edits = new java.util.ArrayList<>();
    /** E123: the InputConnection calls that reach the field, by name only (CallRecorder). */
    private final CallRecorder recorder = new CallRecorder(
        () -> editor == null ? null : editor.getText(), () -> getIntent().getBooleanExtra("recordCalls", false));
    /** Each selection change (E115): uptime ms, start and end offsets. Never the text. */
    private final java.util.ArrayList<long[]> selections = new java.util.ArrayList<>();
    /** RETYPE's field type, while armed, and the selection changes it still waits for (E115). */
    private String retypeField;
    private int retypeAfterSelections;
    /** When RETYPE last changed the field's type, in uptime ms, or -1. */
    private long retypedAt = -1;
    private final BroadcastReceiver commands = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if ("com.jtn0123.renderprobe.EDITS".equals(intent.getAction())) {
                String operation = intent.getStringExtra("operation");
                if ("clear".equals(operation)) {
                    edits.clear();
                    selections.clear();
                    recorder.clear();
                    retypedAt = -1;
                } else if (!"publish".equals(operation)) {
                    throw new IllegalArgumentException("Unknown edit trace operation");
                }
                publishEdits(intent.getStringExtra("request"));
                return;
            }
            if ("com.jtn0123.renderprobe.CLIP_STATE".equals(intent.getAction())) {
                android.content.ClipboardManager clipboard = getSystemService(android.content.ClipboardManager.class);
                File backup = new File(getFilesDir(), "original-clipboard.parcel");
                android.os.Parcel parcel = android.os.Parcel.obtain();
                try {
                    String operation = intent.getStringExtra("operation");
                    if ("snapshot".equals(operation)) {
                        android.content.ClipData clip = clipboard.getPrimaryClip();
                        parcel.writeInt(clip == null ? 0 : 1);
                        if (clip != null) clip.writeToParcel(parcel, 0);
                        java.nio.file.Files.write(backup.toPath(), parcel.marshall());
                    } else if ("restore".equals(operation)) {
                        byte[] bytes = java.nio.file.Files.readAllBytes(backup.toPath());
                        parcel.unmarshall(bytes, 0, bytes.length); parcel.setDataPosition(0);
                        if (parcel.readInt() == 0) clipboard.clearPrimaryClip();
                        else clipboard.setPrimaryClip(android.content.ClipData.CREATOR.createFromParcel(parcel));
                    } else throw new IllegalArgumentException("Unknown clipboard state operation");
                } catch (java.io.IOException failure) { throw new IllegalStateException("Clipboard fixture state failed", failure); }
                finally { parcel.recycle(); }
                return;
            }
            if ("com.jtn0123.renderprobe.CLIP".equals(intent.getAction())) {
                String value = intent.getStringExtra("fixture");
                android.content.ClipboardManager clipboard = getSystemService(android.content.ClipboardManager.class);
                if (value == null) clipboard.clearPrimaryClip();
                else if (value.matches("aw-test-[1-4]")) clipboard.setPrimaryClip(android.content.ClipData.newPlainText("aw-fixture", value));
                else throw new IllegalArgumentException("Only fixed harmless clipboard fixtures are allowed");
                return;
            }
            if ("com.jtn0123.renderprobe.RETYPE".equals(intent.getAction())) {
                // E115: change the field's type and keep its text, so input restarts and the keyboard
                // is replaced under a finger: afterMs from now, or at the afterSelections-th selection
                // change from now, which a space swipe moving the cursor makes.
                retypeField = intent.getStringExtra("field");
                if (retypeField == null) throw new IllegalArgumentException("RETYPE names no field");
                retypeAfterSelections = intent.getIntExtra("afterSelections", 0);
                int afterMs = intent.getIntExtra("afterMs", 0);
                if (retypeAfterSelections == 0) editor.postDelayed(ProbeActivity.this::retype, afterMs);
                return;
            }
            if ("com.jtn0123.renderprobe.EDITOR".equals(intent.getAction())) {
                String fixture = intent.getStringExtra("fixture");
                if ("emoji".equals(fixture)) {
                    editor.setText("alpha 👨‍👩‍👧‍👦 😀 e\u0301 omega");
                    editor.setSelection(editor.length());
                } else if ("external".equals(fixture)) {
                    editor.getText().replace(0, Math.min(2, editor.length()), "XY");
                    editor.setSelection(Math.min(1, editor.length()));
                } else if ("repeat".equals(fixture)) {
                    editor.setText("alpha beta gamma");
                    editor.setSelection(editor.length());
                } else if ("repeat-long".equals(fixture)) {
                    editor.setText("alpha beta gamma ".repeat(64));
                    editor.setSelection(editor.length());
                } else if ("cursor-start".equals(fixture)) {
                    editor.setSelection(0);
                } else if ("clear".equals(fixture)) {
                    editor.setText("");
                } else throw new IllegalArgumentException("Unknown fixed editor fixture");
                recorder.note("fixture");
                saveDigest(editor.getText());
                return;
            }
            recorder.note("reset");
            // The action first: setting the input type restarts input, which reads the action.
            configureAction(intent);
            editor.setInputType(inputType(intent));
            editorActions = 0;
            editor.setText("");
            editor.requestFocus();
            ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE))
                .showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT);
            saveDigest(editor.getText());
        }
    };

    @Override public void onDestroy() {
        unregisterReceiver(commands);
        super.onDestroy();
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(32, 110, 32, 32);
        TextView title = new TextView(this);
        title.setText("Keyboard renderer comparison");
        title.setTextSize(22);
        root.addView(title);
        Button reset = new Button(this);
        reset.setText("Clear editor");
        root.addView(reset);
        editor = new EditText(this) {
            @Override public android.view.inputmethod.InputConnection onCreateInputConnection(android.view.inputmethod.EditorInfo info) {
                android.view.inputmethod.InputConnection connection = connection(info);
                return connection == null ? null : recorder.wrap(connection);
            }
            private android.view.inputmethod.InputConnection connection(android.view.inputmethod.EditorInfo info) {
                android.view.inputmethod.InputConnection connection = super.onCreateInputConnection(info);
                if (connection != null && "images".equals(getIntent().getStringExtra("field"))) return images(info, connection);
                if (connection == null || !"batch".equals(getIntent().getStringExtra("field"))) return connection;
                final int generation = ++connectionGeneration;
                batchDepth = 0;
                return new android.view.inputmethod.InputConnectionWrapper(connection, false) {
                    private int depth;
                    @Override public boolean beginBatchEdit() {
                        boolean result = super.beginBatchEdit();
                        depth++;
                        publish();
                        return result;
                    }
                    @Override public boolean endBatchEdit() {
                        boolean result = super.endBatchEdit();
                        depth--;
                        publish();
                        return result;
                    }
                    private void publish() {
                        if (generation == connectionGeneration) {
                            batchDepth = depth;
                            if (ProbeActivity.this.result != null) saveDigest(getText());
                        }
                    }
                };
            }
            @Override protected void onSelectionChanged(int start, int end) {
                super.onSelectionChanged(start, end);
                recorder.note("selection");
                long at = android.os.SystemClock.uptimeMillis();
                if (selections.size() < 8192) selections.add(new long[]{at, start, end});
                if (retypeField != null && retypeAfterSelections > 0 && --retypeAfterSelections == 0) {
                    post(ProbeActivity.this::retype);
                }
                if (result != null) saveDigest(getText());
            }
        };
        editor.setContentDescription("Benchmark editor");
        editor.setInputType(inputType(getIntent()));
        configureAction(getIntent());
        editor.setOnEditorActionListener((view, action, event) -> {
            editorActions++;
            lastEditorAction = action;
            saveDigest(editor.getText());
            return true;
        });
        editor.setTextSize(18);
        root.addView(editor, new LinearLayout.LayoutParams(-1, 350));
        result = new TextView(this);
        root.addView(result);
        LinearLayout fields = new LinearLayout(this);
        for (String field : new String[]{"text", "number", "phone", "password"}) {
            Button button = new Button(this);
            button.setText(field);
            button.setOnClickListener(view -> {
                Intent options = new Intent().putExtra("field", field).putExtra("noSuggestions", true);
                editor.setInputType(inputType(options));
                editor.setText("");
                editor.requestFocus();
                ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE))
                    .showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT);
            });
            fields.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
        }
        root.addView(fields);
        // Opt-in, as many apps do: a tap outside the editor hides the keyboard. Taps on the
        // editor show it again; reshow.py uses this as its "tap outside" path.
        root.setOnTouchListener((view, event) -> {
            if (!getIntent().getBooleanExtra("outsideHides", false)
                || event.getActionMasked() != android.view.MotionEvent.ACTION_DOWN) return false;
            ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(editor.getWindowToken(), 0);
            return true;
        });
        editor.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (edits.size() < 8192) edits.add(new long[]{android.os.SystemClock.uptimeMillis(), before, count});
            }
            public void afterTextChanged(Editable text) { editor.post(() -> saveDigest(editor.getText())); }
        });
        editor.setEditableFactory(new Editable.Factory() {
            @Override public Editable newEditable(CharSequence source) {
                return watchComposing(super.newEditable(source));
            }
        });
        watchComposing(editor.getText());
        reset.setOnClickListener(view -> {
            editor.setText("");
            editor.requestFocus();
            ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT);
        });
        setContentView(root);
        // Read-aloud screenshots retain the real stop/highlight UI without saving its source.
        // The accessibility text is unchanged; only this disposable app's glyphs are hidden.
        if ("reader".equals(getIntent().getStringExtra("field"))) maskText(root);
        IntentFilter filter = new IntentFilter("com.jtn0123.renderprobe.RESET");
        filter.addAction("com.jtn0123.renderprobe.CLIP");
        filter.addAction("com.jtn0123.renderprobe.EDITOR");
        filter.addAction("com.jtn0123.renderprobe.CLIP_STATE");
        filter.addAction("com.jtn0123.renderprobe.EDITS");
        filter.addAction("com.jtn0123.renderprobe.RETYPE");
        registerReceiver(commands, filter, Context.RECEIVER_EXPORTED);
        saveDigest(editor.getText());
        editor.requestFocus();
        editor.postDelayed(() -> ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE))
            .showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT), 400);
    }

    /**
     * field=images: an editor that takes GIFs, as a messaging app's does. Each one sent is read to
     * its end and counted with its size; its URI and bytes are never kept or shown.
     */
    private android.view.inputmethod.InputConnection images(android.view.inputmethod.EditorInfo info,
            android.view.inputmethod.InputConnection connection) {
        info.contentMimeTypes = new String[]{"image/gif", "image/png", "image/webp"};
        return new android.view.inputmethod.InputConnectionWrapper(connection, false) {
            @Override public boolean commitContent(android.view.inputmethod.InputContentInfo content, int flags,
                    Bundle options) {
                if ((flags & android.view.inputmethod.InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION) != 0) {
                    content.requestPermission();
                }
                long bytes = 0;
                try (java.io.InputStream in = getContentResolver().openInputStream(content.getContentUri())) {
                    byte[] buffer = new byte[8192];
                    for (int read; (read = in.read(buffer)) > 0; ) bytes += read;
                } catch (Exception failure) {
                    bytes = -1;
                } finally {
                    content.releasePermission();
                }
                received++;
                String mime = content.getDescription().getMimeTypeCount() > 0 ? content.getDescription().getMimeType(0) : "";
                String json = "{\"received\":" + received + ",\"bytes\":" + bytes + ",\"gif\":" + "image/gif".equals(mime) + "}";
                try (FileOutputStream out = new FileOutputStream(new File(getFilesDir(), "images.json"))) {
                    out.write(json.getBytes(StandardCharsets.UTF_8));
                } catch (java.io.IOException failure) {
                    throw new IllegalStateException("Could not save the images count", failure);
                }
                runOnUiThread(() -> result.setText("Images received: " + received + "\nLast: " + json));
                return true;
            }
        };
    }

    private void maskText(android.view.View view) {
        if (view instanceof TextView) {
            ((TextView) view).setTextColor(android.graphics.Color.TRANSPARENT);
            ((TextView) view).setHintTextColor(android.graphics.Color.TRANSPARENT);
        }
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) maskText(group.getChildAt(i));
        }
    }

    /** The search field searches; any field may name another action with the "action" extra. */
    private void configureAction(Intent intent) {
        String action = intent.getStringExtra("action");
        int options = android.view.inputmethod.EditorInfo.IME_ACTION_NONE;
        if ("search".equals(intent.getStringExtra("field")) || "search".equals(action)) {
            options = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH;
        } else if ("send".equals(action)) {
            options = android.view.inputmethod.EditorInfo.IME_ACTION_SEND;
        } else if ("go".equals(action)) {
            options = android.view.inputmethod.EditorInfo.IME_ACTION_GO;
        } else if ("done".equals(action)) {
            options = android.view.inputmethod.EditorInfo.IME_ACTION_DONE;
        }
        editor.setImeOptions(options);
    }

    private static int inputType(Intent intent) {
        String field = intent.getStringExtra("field");
        if ("number".equals(field)) return android.text.InputType.TYPE_CLASS_NUMBER;
        if ("decimal".equals(field)) return android.text.InputType.TYPE_CLASS_NUMBER
            | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL | android.text.InputType.TYPE_NUMBER_FLAG_SIGNED;
        if ("phone".equals(field)) return android.text.InputType.TYPE_CLASS_PHONE;
        if ("password".equals(field)) return android.text.InputType.TYPE_CLASS_TEXT
            | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD;
        if ("url".equals(field)) return android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI;
        if ("email".equals(field)) return android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS;
        if ("search".equals(field)) return android.text.InputType.TYPE_CLASS_TEXT;
        // One line, as a number field is, so RETYPE between them leaves the text and selection alone.
        if ("line".equals(field)) return android.text.InputType.TYPE_CLASS_TEXT
            | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        if ("caps".equals(field)) return android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
        return android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
            | (intent.getBooleanExtra("noSuggestions", false) ? android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS : 0);
    }

    /**
     * RETYPE's change: setInputType restarts input. Between one-line types it calls no setText, so the
     * text and selection stay as they are and the field records no edit.
     */
    private void retype() {
        if (retypeField == null) return;
        Intent options = new Intent().putExtra("field", retypeField);
        retypeField = null;
        retypedAt = android.os.SystemClock.uptimeMillis();
        editor.setInputType(inputType(options));
    }

    /** Writes the edit and selection traces to files/edits.json, tagged with the caller's request id. */
    private void publishEdits(String request) {
        if (request == null || !request.matches("[0-9a-f]{32}")) throw new IllegalArgumentException("Edit trace request id");
        StringBuilder json = new StringBuilder("{\"request\":\"" + request + "\",\"edits\":[");
        for (int i = 0; i < edits.size(); i++) {
            long[] edit = edits.get(i);
            json.append(i == 0 ? "" : ",").append('[').append(edit[0]).append(',').append(edit[1]).append(',').append(edit[2]).append(']');
        }
        json.append("],\"selections\":[");
        for (int i = 0; i < selections.size(); i++) {
            long[] at = selections.get(i);
            json.append(i == 0 ? "" : ",").append('[').append(at[0]).append(',').append(at[1]).append(',')
                .append(at[2]).append(']');
        }
        json.append("],\"retyped\":").append(retypedAt).append('}');
        File pending = new File(getFilesDir(), "edits.json.tmp");
        try (FileOutputStream out = new FileOutputStream(pending)) {
            out.write(json.toString().getBytes(StandardCharsets.UTF_8));
        } catch (java.io.IOException failure) {
            throw new IllegalStateException("Could not save the edit trace", failure);
        }
        if (!pending.renameTo(new File(getFilesDir(), "edits.json"))) throw new IllegalStateException("Edit trace publish failed");
        recorder.publish(getFilesDir(), request);
    }

    /**
     * E123: a keyboard can set the composing span after its commit, which changes neither the text
     * nor the selection, so neither listener saves the digest. If the commit's own save ran first,
     * the digest said "not composing" for good, and the suite stopped on a field that was composing.
     * This saves the digest again whenever the span differs from the one it last saved.
     */
    private final SpanWatcher composingWatch = new SpanWatcher() {
        @Override public void onSpanAdded(Spannable text, Object what, int start, int end) {
            composingMoved(text);
        }
        @Override public void onSpanRemoved(Spannable text, Object what, int start, int end) {
            composingMoved(text);
        }
        @Override public void onSpanChanged(Spannable text, Object what, int oldStart, int oldEnd, int start,
                int end) {
            composingMoved(text);
        }
    };

    private Editable watchComposing(Editable text) {
        text.setSpan(composingWatch, 0, text.length(), Spanned.SPAN_INCLUSIVE_INCLUSIVE);
        return text;
    }

    private void composingMoved(Spannable text) {
        if (result == null || composingSavePending) return;
        if (BaseInputConnection.getComposingSpanStart(text) == savedComposingStart
            && BaseInputConnection.getComposingSpanEnd(text) == savedComposingEnd) return;
        composingSavePending = true;
        editor.post(() -> {
            composingSavePending = false;
            saveDigest(editor.getText());
        });
    }

    private void saveDigest(Editable text) {
        savedComposingStart = BaseInputConnection.getComposingSpanStart(text);
        savedComposingEnd = BaseInputConnection.getComposingSpanEnd(text);
        emptyEditor = text.length() == 0;
        nlpCaptureAllowed = "helo".contentEquals(text) || "the ".contentEquals(text);
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(text.toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) hex.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
            String json = "{\"utf16_units\":" + text.length() + ",\"sha256\":\"" + hex + "\",\"selection_start\":" + editor.getSelectionStart() + ",\"selection_end\":" + editor.getSelectionEnd() + ",\"composing_start\":" + android.view.inputmethod.BaseInputConnection.getComposingSpanStart(text) + ",\"composing_end\":" + android.view.inputmethod.BaseInputConnection.getComposingSpanEnd(text) + ",\"batch_depth\":" + batchDepth + ",\"editor_actions\":" + editorActions + ",\"last_editor_action\":" + lastEditorAction + "}";
            File pending = new File(getFilesDir(), "digest.json.tmp");
            try (FileOutputStream out = new FileOutputStream(pending)) {
                out.write(json.getBytes(StandardCharsets.UTF_8));
            }
            if (!pending.renameTo(new File(getFilesDir(), "digest.json"))) throw new IllegalStateException("Digest fixture publish failed");
            result.setText("UTF-16 units: " + text.length() + "\nSHA-256: " + hex);
        } catch (Exception exception) {
            throw new IllegalStateException("Could not save benchmark digest", exception);
        }
    }
}
