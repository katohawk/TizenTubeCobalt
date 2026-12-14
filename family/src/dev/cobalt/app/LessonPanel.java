package dev.cobalt.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.Log;
import android.util.LruCache;
import android.view.KeyEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Native, offline first tab. All cards retain their original YouTube playlist number. */
final class LessonPanel extends View {
    interface Listener {
        void openHome();
        void play(String video, String playlist);
        void leave();
        void updateDefaults();
    }

    private static final int COLS = 4;
    private static final int GOLD = 0xffffd44c;
    private static final int GREY = 0xffadb0b9;
    private static final String AUTO_CAPTIONS = "auto_captions";
    private static final int LESSONS = 0;
    private static final int HOME = 1;
    private static final int CAPTIONS = 2;
    private static final String RECENTS = "recent_ids";

    private static final class Card {
        final int number;
        final String id;
        final String title;
        final String topic;

        Card(JSONObject item, int number) throws JSONException {
            this.number = number;
            id = item.getString("videoId");
            title = item.getString("zh");
            topic = item.getString("topic");
            if (!id.matches("[a-zA-Z0-9_-]{11}")) throw new JSONException("Invalid ID");
        }
    }

    private final Listener listener;
    private final SharedPreferences prefs;
    private final Map<String, Card> original = new LinkedHashMap<>();
    private final List<Card> grid = new ArrayList<>();
    private final List<String> recent = new ArrayList<>();
    private final LruCache<String, Bitmap> cache = new LruCache<>(16);
    private final Set<String> scheduled = new HashSet<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF rect = new RectF();
    private final android.graphics.Path shape = new android.graphics.Path();
    private JSONObject labels;
    private String playlist;
    private Bitmap mark;
    private String defaults;
    private int selected;
    private int firstRow;
    private float rowOffset;
    private ValueAnimator animation;
    private int tab = -1;
    private String message;
    private boolean disposed;

    LessonPanel(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        prefs = context.getSharedPreferences("family_grid", Context.MODE_PRIVATE);
        setBackgroundColor(Color.BLACK);
        setFocusable(true);
        setFocusableInTouchMode(true);
        try {
            labels = new JSONObject(readAsset("ui.json"));
            defaults = readAsset("defaults.js");
            JSONObject catalog = new JSONObject(readAsset("rachel.json"));
            playlist = catalog.getString("playlistId");
            if (!playlist.matches("[a-zA-Z0-9_-]+")) throw new JSONException("Invalid playlist");
            JSONArray items = catalog.getJSONArray("episodes");
            for (int i = 0; i < items.length(); i++) {
                Card card = new Card(items.getJSONObject(i), i + 1);
                original.put(card.id, card);
            }
            String initial = catalog.optString("initialRecent", "");
            for (String id : prefs.getString(RECENTS, initial).split(",")) {
                if (original.containsKey(id) && !recent.contains(id) && recent.size() < COLS) recent.add(id);
            }
            mark = bitmap("abc_mark.png");
        } catch (IOException | JSONException e) {
            Log.e("FamilyTV", "Bad bundled catalog", e);
            original.clear();
        }
        showLessons();
    }

    private boolean autoCaptions() {
        return prefs.getBoolean(AUTO_CAPTIONS, true);
    }

    String defaults() {
        return defaults == null ? null : defaults.replace("/*AUTO_CC*/true", Boolean.toString(autoCaptions()));
    }

    private String readAsset(String name) throws IOException {
        StringBuilder result = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                getContext().getAssets().open("abc/" + name), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) result.append(line).append('\n');
        }
        return result.toString();
    }

    private Bitmap bitmap(String name) throws IOException {
        try (InputStream stream = getContext().getAssets().open("abc/" + name)) {
            return BitmapFactory.decodeStream(stream);
        }
    }

    String label(String key) {
        return labels == null ? "" : labels.optString(key);
    }

    void showLessons() {
        grid.clear();
        for (String id : recent) grid.add(original.get(id));
        for (Card card : original.values()) if (!recent.contains(card.id)) grid.add(card);
        selected = 0;
        tab = -1;
        message = null;
        if (animation != null) animation.cancel();
        rowOffset = firstRow = 0;
        setVisibility(VISIBLE);
        requestFocus();
        loadCovers();
        invalidate();
    }

    void remember(String id) {
        if (!original.containsKey(id)) return;
        recent.remove(id);
        recent.add(0, id);
        if (recent.size() > COLS) recent.remove(COLS);
        prefs.edit().putString(RECENTS, TextUtils.join(",", recent)).apply();
    }

    void status(String key) {
        message = key == null ? null : label(key);
        invalidate();
    }

    private void loadCovers() {
        for (int i = firstRow * COLS; i < Math.min(grid.size(), (firstRow + 3) * COLS); i++) {
            String id = grid.get(i).id;
            if (cache.get(id) != null || !scheduled.add(id)) continue;
            worker.execute(() -> {
                try {
                    Bitmap b = bitmap("covers/ep_" + id + ".webp");
                    if (b != null) cache.put(id, b);
                } catch (IOException e) {
                    Log.w("FamilyTV", "Missing cover", e);
                } finally {
                    post(() -> {
                        scheduled.remove(id);
                        if (!disposed) invalidate();
                    });
                }
            });
        }
    }

    void dispose() {
        disposed = true;
        worker.shutdownNow();
        if (animation != null) animation.cancel();
    }

    void press(int key) {
        if (key == KeyEvent.KEYCODE_BACK) {
            if (tab >= 0) tab = -1;
            else listener.leave();
            invalidate();
            return;
        }
        if (key == KeyEvent.KEYCODE_MENU) {
            listener.openHome();
            return;
        }
        if (grid.isEmpty()) {
            if (confirm(key)) listener.openHome();
            return;
        }
        message = null;
        if (tab >= 0) {
            if (key == KeyEvent.KEYCODE_DPAD_LEFT) tab = Math.max(LESSONS, tab - 1);
            if (key == KeyEvent.KEYCODE_DPAD_RIGHT) tab = Math.min(CAPTIONS, tab + 1);
            if (confirm(key) && tab == CAPTIONS) {
                prefs.edit().putBoolean(AUTO_CAPTIONS, !autoCaptions()).apply();
                listener.updateDefaults();
            } else if (confirm(key) && tab == HOME) {
                listener.openHome();
            } else if (confirm(key) || key == KeyEvent.KEYCODE_DPAD_DOWN) {
                tab = -1;
            }
        } else if (confirm(key)) {
            listener.play(grid.get(selected).id, playlist);
        } else {
            if (key == KeyEvent.KEYCODE_DPAD_LEFT && selected % COLS != 0) selected--;
            if (key == KeyEvent.KEYCODE_DPAD_RIGHT && selected % COLS < COLS - 1 && selected + 1 < grid.size()) selected++;
            if (key == KeyEvent.KEYCODE_DPAD_UP) {
                if (selected < COLS) tab = LESSONS;
                else selected -= COLS;
            }
            if (key == KeyEvent.KEYCODE_DPAD_DOWN && selected + COLS < grid.size()) selected += COLS;
            int row = selected / COLS;
            int top = Math.max(row - 1, Math.min(row, firstRow));
            if (top != firstRow) scrollToRow(top);
        }
        invalidate();
    }

    static boolean confirm(int key) {
        return key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER
                || key == KeyEvent.KEYCODE_NUMPAD_ENTER;
    }

    private void scrollToRow(int top) {
        firstRow = top;
        loadCovers();
        if (animation != null) animation.cancel();
        animation = ValueAnimator.ofFloat(rowOffset, top);
        animation.setDuration(165);
        animation.setInterpolator(new DecelerateInterpolator());
        animation.addUpdateListener(anim -> {
            rowOffset = (float) anim.getAnimatedValue();
            invalidate();
        });
        animation.start();
    }

    private void text(Canvas c, String value, float x, float y, float size, int color, boolean bold) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        paint.setTextSize(size);
        paint.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        c.drawText(value, x, y, paint);
    }

    private void box(Canvas c, float x, float y, float w, float h, float radius, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        c.drawRoundRect(x, y, x + w, y + h, radius, radius, paint);
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        c.save();
        float factor = Math.min(getWidth() / 960f, getHeight() / 540f);
        c.translate((getWidth() - 960 * factor) / 2, (getHeight() - 540 * factor) / 2);
        c.scale(factor, factor);
        if (mark != null) {
            rect.set(40, 20, 119, 55);
            c.drawBitmap(mark, null, rect, paint);
        }
        if (tab == LESSONS) box(c, 125, 14, 114, 46, 23, GOLD);
        if (tab == HOME) box(c, 252, 14, 157, 46, 23, GOLD);
        box(c, 647, 17, 149, 39, 20, tab == CAPTIONS ? GOLD : 0xff25262a);
        text(c, label("autoCaptions"), 663, 43, 16, tab == CAPTIONS ? Color.BLACK : Color.WHITE, true);
        boolean enabled = autoCaptions();
        float trackX = 739;
        box(c, trackX, 26, 41, 21, 11, enabled ? (tab == CAPTIONS ? 0xff16243e : GOLD) : 0xff646570);
        box(c, trackX + (enabled ? 23 : 3), 29, 15, 15, 8,
                enabled && tab != CAPTIONS ? Color.BLACK : Color.WHITE);
        text(c, label("english"), 138, 45, 22, tab == LESSONS ? Color.BLACK : Color.WHITE, true);
        text(c, label("home"), 266, 44, 19, tab == HOME ? Color.BLACK : GREY, true);
        if (tab < 0) box(c, 142, 58, 78, 3, 2, GOLD);
        if (grid.isEmpty()) {
            text(c, label("noCatalog"), 275, 270, 19, GREY, false);
            c.restore();
            return;
        }
        if (tab == HOME) text(c, label("returnHint"), 427, 44, 14, GREY, false);
        else text(c, label("series"), 447, 44, 18, GREY, false);
        text(c, String.valueOf(grid.get(selected).number), 844, 44, 21, GOLD, true);
        text(c, "/  " + grid.size(), 880, 44, 16, GREY, false);
        c.save();
        c.clipRect(20, 74, 937, 520);
        int start = (int)rowOffset * COLS;
        for (int i = start; i < Math.min(start + COLS * 3, grid.size()); i++) {
            float x = 44 + (i % COLS) * 223;
            float y = 87 + (i / COLS - rowOffset) * 223;
            drawCard(c, grid.get(i), x, y, i == selected && tab < 0, i < recent.size());
        }
        c.restore();
        box(c, 941, 89, 3, 396, 2, 0xff2b2c30);
        float step = 396f / Math.max(2, (grid.size() + COLS - 1) / COLS);
        box(c, 941, 89 + step * rowOffset, 3, step * 2, 2, GREY);
        if (!TextUtils.isEmpty(message)) {
            paint.setTextSize(15);
            paint.setTypeface(Typeface.DEFAULT);
            float w = paint.measureText(message);
            box(c, 460 - w / 2, 491, w + 40, 36, 18, 0xff262734);
            text(c, message, 480 - w / 2, 515, 15, Color.WHITE, false);
        }
        c.restore();
    }

    private void drawCard(Canvas c, Card card, float x, float y, boolean active, boolean pinned) {
        float pad = active ? 4 : 0;
        rect.set(x - pad, y - pad, x + 203 + pad, y + 114 + pad);
        box(c, rect.left, rect.top, rect.width(), rect.height(), 9, 0xff21232b);
        Bitmap b = cache.get(card.id);
        if (b != null) {
            shape.rewind();
            shape.addRoundRect(rect, 9, 9, android.graphics.Path.Direction.CW);
            c.save();
            c.clipPath(shape);
            paint.setAlpha(255);
            c.drawBitmap(b, null, rect, paint);
            c.restore();
        }
        if (active) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3);
            paint.setColor(GOLD);
            c.drawRoundRect(rect, 9, 9, paint);
        }
        if (pinned) {
            box(c, x + 6, y + 88, 60, 21, 5, GOLD);
            text(c, label("recent"), x + 12, y + 103, 12, Color.BLACK, true);
        }
        String num = card.number < 10 ? "0" + card.number : String.valueOf(card.number);
        text(c, num + "  " + card.title, x, y + 143, 16, active ? GOLD : Color.WHITE, true);
        text(c, card.topic, x, y + 166, 14, GREY, false);
    }
}
