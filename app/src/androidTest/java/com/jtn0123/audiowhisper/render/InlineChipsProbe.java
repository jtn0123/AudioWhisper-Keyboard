package com.jtn0123.audiowhisper.render;

import android.content.Context;
import android.graphics.Rect;
import android.inputmethodservice.InputMethodService;
import android.view.View;
import android.view.ViewGroup;
import android.widget.inline.InlineContentView;
import java.io.File;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * E52: the inline autofill chips in the keyboard's window, by count and geometry only, written to
 * files/inline-chips.json. A chip is Android's {@link InlineContentView}, a surface of the autofill
 * service's: its content is not in the keyboard's accessibility tree, so the check reads the views
 * themselves, on whichever root shows them. Nothing a chip says is read.
 */
final class InlineChipsProbe {
    private InlineChipsProbe() { }

    /** Main thread only, as the fixture's receiver runs. */
    static void write(Context context) {
        try {
            View root = service().getWindow().getWindow().getDecorView();
            List<InlineContentView> chips = new ArrayList<>();
            collect(root, chips);
            JSONArray rows = new JSONArray();
            for (InlineContentView chip : chips) rows.put(row(chip));
            JSONObject report = new JSONObject().put("rust_root", has(root, ".ImeRootView")).put("chips", rows);
            File pending = new File(context.getFilesDir(), "inline-chips.json.tmp");
            Files.write(pending.toPath(), report.toString().getBytes(StandardCharsets.UTF_8));
            if (!pending.renameTo(new File(context.getFilesDir(), "inline-chips.json"))) {
                throw new IllegalStateException("Inline chips publish failed");
            }
        } catch (Exception failure) {
            throw new IllegalStateException("Inline chips probe failed", failure);
        }
    }

    /** The live keyboard service, found as the fixture's batch check finds it. */
    private static InputMethodService service() throws ReflectiveOperationException {
        for (Field field : Class.forName("dev.patrickgold.florisboard.FlorisImeServiceKt").getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers()) || !WeakReference.class.isAssignableFrom(field.getType())) continue;
            field.setAccessible(true);
            Object service = ((WeakReference<?>) field.get(null)).get();
            if (service instanceof InputMethodService) return (InputMethodService) service;
        }
        throw new IllegalStateException("No live keyboard service");
    }

    private static void collect(View view, List<InlineContentView> chips) {
        if (view instanceof InlineContentView) {
            chips.add((InlineContentView) view);
            return;
        }
        if (!(view instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), chips);
    }

    private static boolean has(View view, String suffix) {
        if (view.getClass().getName().endsWith(suffix)) return true;
        if (!(view instanceof ViewGroup)) return false;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) if (has(group.getChildAt(i), suffix)) return true;
        return false;
    }

    /**
     * A chip's place on screen and the part of it in sight: what its row's scroll and the
     * keyboard's clip leave, in screen pixels. The Rust root clips a chip with its clip bounds.
     */
    private static JSONObject row(InlineContentView chip) throws org.json.JSONException {
        int[] screen = new int[2];
        int[] window = new int[2];
        chip.getLocationOnScreen(screen);
        chip.getLocationInWindow(window);
        Rect seen = new Rect();
        boolean shown = chip.isShown() && chip.getGlobalVisibleRect(seen);
        Rect clip = chip.getClipBounds();
        if (shown && clip != null) {
            Rect clipped = new Rect(clip);
            clipped.offset(window[0], window[1]);
            shown = seen.intersect(clipped);
        }
        seen.offset(screen[0] - window[0], screen[1] - window[1]);
        return new JSONObject().put("left", screen[0]).put("top", screen[1])
            .put("width", chip.getWidth()).put("height", chip.getHeight()).put("shown", shown)
            .put("seen_left", shown ? seen.left : 0).put("seen_top", shown ? seen.top : 0)
            .put("seen_right", shown ? seen.right : 0).put("seen_bottom", shown ? seen.bottom : 0);
    }
}
