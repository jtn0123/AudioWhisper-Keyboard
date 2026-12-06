package com.jtn0123.renderprobe;

import android.app.Activity;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

/**
 * A long synthetic list for read-aloud's follow-along (E49): a field to bring the keyboard up, and
 * a ListView of {@link #ROWS} one-sentence rows that holds only the rows in sight, as most apps'
 * lists do. Opened by renderprobe://list?start=N, it shows row N at the top.
 *
 * files/list.json holds each row's UTF-16 length and SHA-256, never its text, and the rows the list
 * has shown: the first and last in sight now, the lowest first and highest last since it opened,
 * and how many times what's in sight changed.
 */
public final class ProbeListActivity extends Activity {
    static final int ROWS = 30;
    private final String[] rows = new String[ROWS];
    private int first = -1;
    private int last = -1;
    private int lowest = Integer.MAX_VALUE;
    private int highest = -1;
    private int moves;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        for (int i = 0; i < ROWS; i++) {
            rows[i] = String.format(Locale.ROOT, "Row %d of %d in the synthetic reading list.", i + 1, ROWS);
        }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, 110, 0, 0);
        EditText field = new EditText(this);
        field.setContentDescription("List field");
        field.setTextSize(18);
        root.addView(field, new LinearLayout.LayoutParams(-1, -2));
        ListView list = new ListView(this);
        list.setAdapter(new Rows());
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView view, int scrollState) { }
            @Override public void onScroll(AbsListView view, int firstVisible, int count, int total) {
                if (count > 0) shown(firstVisible, firstVisible + count - 1);
            }
        });
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
        list.setSelection(start());
        field.requestFocus();
        field.postDelayed(() -> ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
            .showSoftInput(field, InputMethodManager.SHOW_IMPLICIT), 400);
    }

    /** The row to show at the top: the start query parameter, else the first. */
    private int start() {
        Uri data = getIntent().getData();
        String start = data == null ? null : data.getQueryParameter("start");
        if (start == null) return 0;
        return Math.max(0, Math.min(ROWS - 1, Integer.parseInt(start)));
    }

    private void shown(int firstVisible, int lastVisible) {
        if (firstVisible == first && lastVisible == last) return;
        if (first >= 0) moves++;
        first = firstVisible;
        last = lastVisible;
        lowest = Math.min(lowest, first);
        highest = Math.max(highest, last);
        save();
    }

    private void save() {
        StringBuilder units = new StringBuilder();
        StringBuilder hashes = new StringBuilder();
        for (int i = 0; i < ROWS; i++) {
            String comma = i == 0 ? "" : ",";
            units.append(comma).append(rows[i].length());
            hashes.append(comma).append('"').append(sha256(rows[i])).append('"');
        }
        String json = "{\"rows\":" + ROWS + ",\"units\":[" + units + "],\"sha256\":[" + hashes + "],\"first\":" + first
            + ",\"last\":" + last + ",\"lowest\":" + lowest + ",\"highest\":" + highest + ",\"moves\":" + moves + "}";
        File pending = new File(getFilesDir(), "list.json.tmp");
        try (FileOutputStream out = new FileOutputStream(pending)) {
            out.write(json.getBytes(StandardCharsets.UTF_8));
        } catch (java.io.IOException failure) {
            throw new IllegalStateException("Could not save the list state", failure);
        }
        if (!pending.renameTo(new File(getFilesDir(), "list.json"))) throw new IllegalStateException("List state publish failed");
    }

    private static String sha256(String text) {
        try {
            StringBuilder hex = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8))) {
                hex.append(String.format(Locale.ROOT, "%02x", b));
            }
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException failure) {
            throw new IllegalStateException("No SHA-256", failure);
        }
    }

    /** One TextView a row, made again as the list recycles them. */
    private final class Rows extends BaseAdapter {
        @Override public int getCount() { return ROWS; }
        @Override public Object getItem(int position) { return rows[position]; }
        @Override public long getItemId(int position) { return position; }
        @Override public View getView(int position, View recycled, ViewGroup parent) {
            TextView row = recycled instanceof TextView ? (TextView) recycled : new TextView(ProbeListActivity.this);
            row.setText(rows[position]);
            row.setTextSize(18);
            row.setPadding(32, 36, 32, 36);
            return row;
        }
    }
}
