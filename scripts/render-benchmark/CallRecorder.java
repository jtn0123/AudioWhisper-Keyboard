package com.jtn0123.renderprobe;

import android.os.SystemClock;
import android.text.Spannable;
import android.view.KeyEvent;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;
import android.view.inputmethod.TextAttribute;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * E123: the InputConnection calls that reach the probe's field, in order. Each is kept as its
 * uptime, the method's name and whether the field has a composing span after it; a key event
 * keeps only its action and whether it is a delete. Never text, lengths, offsets or key codes.
 * Off, and no wrapper at all, unless the probe was started with {@code --ez recordCalls true}.
 */
final class CallRecorder {
    private static final int LIMIT = 4000;
    private final ArrayList<Object[]> calls = new ArrayList<>();
    private final Supplier<CharSequence> field;
    private final BooleanSupplier on;
    private int dropped;

    CallRecorder(Supplier<CharSequence> field, BooleanSupplier on) {
        this.field = field;
        this.on = on;
    }

    void clear() {
        calls.clear();
        dropped = 0;
    }

    /** Records one event by name; the host also marks its own steps (a reset, a fixture). */
    void note(String name) {
        if (!on.getAsBoolean()) return;
        if (calls.size() >= LIMIT) {
            dropped++;
            return;
        }
        CharSequence text = field.get();
        boolean composing = text instanceof Spannable
            && BaseInputConnection.getComposingSpanStart((Spannable) text) >= 0;
        calls.add(new Object[]{SystemClock.uptimeMillis(), name, composing});
    }

    /** Writes files/calls.json, tagged with the caller's request id, which the caller checked. */
    void publish(File directory, String request) {
        if (!on.getAsBoolean()) return;
        StringBuilder json = new StringBuilder("{\"request\":\"").append(request)
            .append("\",\"dropped\":").append(dropped).append(",\"calls\":[");
        for (int i = 0; i < calls.size(); i++) {
            Object[] call = calls.get(i);
            json.append(i == 0 ? "" : ",").append('[').append(call[0]).append(",\"").append(call[1])
                .append("\",").append(call[2]).append(']');
        }
        File pending = new File(directory, "calls.json.pending");
        try (FileOutputStream out = new FileOutputStream(pending)) {
            out.write(json.append("]}\n").toString().getBytes(StandardCharsets.UTF_8));
        } catch (java.io.IOException failure) {
            throw new IllegalStateException("Could not write the call trace", failure);
        }
        if (!pending.renameTo(new File(directory, "calls.json"))) {
            throw new IllegalStateException("Could not publish the call trace");
        }
    }

    private boolean done(String name, boolean result) {
        note(result ? name : name + ":false");
        return result;
    }

    private <T> T read(String name, T result) {
        note(result == null ? name + ":null" : name);
        return result;
    }

    InputConnection wrap(InputConnection target) {
        if (!on.getAsBoolean()) return target;
        note("connection");
        return new InputConnectionWrapper(target, false) {
            @Override public boolean setComposingText(CharSequence text, int position) {
                return done("setComposingText", super.setComposingText(text, position));
            }
            @Override public boolean setComposingText(CharSequence text, int position, TextAttribute attribute) {
                return done("setComposingText+", super.setComposingText(text, position, attribute));
            }
            @Override public boolean commitText(CharSequence text, int position) {
                return done("commitText", super.commitText(text, position));
            }
            @Override public boolean commitText(CharSequence text, int position, TextAttribute attribute) {
                return done("commitText+", super.commitText(text, position, attribute));
            }
            @Override public boolean finishComposingText() {
                return done("finishComposingText", super.finishComposingText());
            }
            @Override public boolean setComposingRegion(int start, int end) {
                return done("setComposingRegion", super.setComposingRegion(start, end));
            }
            @Override public boolean setComposingRegion(int start, int end, TextAttribute attribute) {
                return done("setComposingRegion+", super.setComposingRegion(start, end, attribute));
            }
            @Override public boolean replaceText(int start, int end, CharSequence text, int position,
                    TextAttribute attribute) {
                return done("replaceText", super.replaceText(start, end, text, position, attribute));
            }
            @Override public boolean deleteSurroundingText(int before, int after) {
                return done("deleteSurroundingText", super.deleteSurroundingText(before, after));
            }
            @Override public boolean deleteSurroundingTextInCodePoints(int before, int after) {
                return done("deleteSurroundingTextInCodePoints", super.deleteSurroundingTextInCodePoints(before, after));
            }
            @Override public boolean setSelection(int start, int end) {
                return done("setSelection", super.setSelection(start, end));
            }
            @Override public boolean sendKeyEvent(KeyEvent event) {
                String action = event.getAction() == KeyEvent.ACTION_DOWN ? "down" : "up";
                String kind = event.getKeyCode() == KeyEvent.KEYCODE_DEL ? ":delete" : "";
                return done("sendKeyEvent:" + action + kind, super.sendKeyEvent(event));
            }
            @Override public boolean beginBatchEdit() {
                return done("beginBatchEdit", super.beginBatchEdit());
            }
            @Override public boolean endBatchEdit() {
                return done("endBatchEdit", super.endBatchEdit());
            }
            @Override public boolean performEditorAction(int action) {
                return done("performEditorAction", super.performEditorAction(action));
            }
            @Override public int getCursorCapsMode(int modes) {
                int result = super.getCursorCapsMode(modes);
                note(result == 0 ? "getCursorCapsMode:none" : "getCursorCapsMode:caps");
                return result;
            }
            @Override public CharSequence getTextBeforeCursor(int length, int flags) {
                return read("getTextBeforeCursor", super.getTextBeforeCursor(length, flags));
            }
            @Override public CharSequence getTextAfterCursor(int length, int flags) {
                return read("getTextAfterCursor", super.getTextAfterCursor(length, flags));
            }
            @Override public CharSequence getSelectedText(int flags) {
                return read("getSelectedText", super.getSelectedText(flags));
            }
            @Override public ExtractedText getExtractedText(ExtractedTextRequest request, int flags) {
                String monitor = (flags & InputConnection.GET_EXTRACTED_TEXT_MONITOR) != 0 ? ":monitor" : "";
                return read("getExtractedText" + monitor, super.getExtractedText(request, flags));
            }
            @Override public android.view.inputmethod.SurroundingText getSurroundingText(int before, int after,
                    int flags) {
                return read("getSurroundingText", super.getSurroundingText(before, after, flags));
            }
            @Override public boolean requestCursorUpdates(int mode) {
                return done("requestCursorUpdates", super.requestCursorUpdates(mode));
            }
            @Override public boolean requestCursorUpdates(int mode, int filter) {
                return done("requestCursorUpdates+", super.requestCursorUpdates(mode, filter));
            }
            @Override public void closeConnection() {
                note("closeConnection");
                super.closeConnection();
            }
        };
    }
}
