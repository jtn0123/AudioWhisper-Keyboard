package com.jtn0123.audiowhisper.settingsui;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

/**
 * A file picker that answers with the settings test's font or image, by the types it is asked for: an image when one
 * of them is an image type, the font otherwise. Each is shared through the app's own file provider. The system picker
 * lists it among other apps that open files, and the extension editor's folders take what it returns (E32).
 *
 * Framework classes only: it runs in the test package's own process, which holds neither the app's classes nor
 * Kotlin's.
 */
public final class FixturePicker extends Activity {
    /** The files' names under the provider's `backup` path, the app's cache/backup-and-restore. */
    static final String FONT = "settings-choice-font.ttf";
    static final String IMAGE = "settings-choice-image.png";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        String app = getPackageName().replaceFirst("\\.test$", "");
        String name = asksForImages(getIntent()) ? IMAGE : FONT;
        Uri file = Uri.parse("content://" + app + ".provider.file/backup/" + name);
        setResult(RESULT_OK, new Intent().setData(file));
        finish();
    }

    /** Whether [intent]'s type, or one of the types it lists beside it, is an image type. */
    private static boolean asksForImages(Intent intent) {
        if (isImage(intent.getType())) return true;
        String[] types = intent.getStringArrayExtra(Intent.EXTRA_MIME_TYPES);
        if (types == null) return false;
        for (String type : types) {
            if (isImage(type)) return true;
        }
        return false;
    }

    private static boolean isImage(String type) {
        return type != null && type.startsWith("image/");
    }
}
