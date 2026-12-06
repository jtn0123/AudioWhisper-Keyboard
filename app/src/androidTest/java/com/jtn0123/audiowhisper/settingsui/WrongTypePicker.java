package com.jtn0123.audiowhisper.settingsui;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

/**
 * A file picker that ignores the types it is asked for, as some apps' pickers do: whatever it is asked, it hands back
 * the settings test's text file, shared through the app's own file provider. The system picker lists it among other
 * apps that open files, and the extension editor's Add must refuse what it returns (E113).
 *
 * Framework classes only: it runs in the test package's own process, which holds neither the app's classes nor
 * Kotlin's.
 */
public final class WrongTypePicker extends Activity {
    /** The file's name under the provider's `backup` path, the app's cache/backup-and-restore. */
    static final String NAME = "settings-add-wrong.txt";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        String app = getPackageName().replaceFirst("\\.test$", "");
        Uri file = Uri.parse("content://" + app + ".provider.file/backup/" + NAME);
        setResult(RESULT_OK, new Intent().setData(file));
        finish();
    }
}
