package dev.cobalt.app;

import android.app.Dialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.view.ViewGroup;

import dev.cobalt.coat.StarboardBridge;
import org.chromium.content_public.browser.WebContents;
import org.chromium.url.GURL;

/** Both tabs live in the same Activity. The original Cobalt surface owns playback and account UI. */
public final class FamilyActivity extends MainActivity implements LessonPanel.Listener {
    private static final String TAG = "FamilyTV";
    // TizenTube's in-page command dispatcher. No external intent text is evaluated here.
    private static final String DISPATCH =
            "cmd=>{if(location.origin!=='https://www.youtube.com'||location.pathname!='/tv')return false;"
            + "for(const k in window._yttv){const app=window._yttv[k]?.instance;"
            + "if(typeof app?.resolveCommand==='function'){app.resolveCommand(cmd);return true}}return false}";
    private static final long OPEN_LIMIT_MS = 16000;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private LessonPanel panel;
    private Dialog gridWindow;
    private final Runnable setupPage = this::configure;
    private final Runnable retryOpen = this::tryOpen;
    private final Runnable expireOpen = this::timeout;
    private boolean resumed;
    private boolean familyPlayback;
    private boolean configured;
    private int configAttempts;
    private String pending;
    private String playlist;
    private long deadline;
    private int generation;

    @Override
    protected StarboardBridge createStarboardBridge(String[] args, String link) {
        return new FamilyBridge(getApplicationContext(), args, link);
    }

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        panel = new LessonPanel(this, this);
        // Cobalt's video surface is composited above ordinary activity views.
        gridWindow = new Dialog(this, android.R.style.Theme_Material_NoActionBar_Fullscreen);
        gridWindow.setContentView(panel);
        gridWindow.setCancelable(false);
        gridWindow.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        gridWindow.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        gridWindow.setOnKeyListener((dialog, key, event) -> handleGridKey(key, event));
        if (getIntent().getData() == null) gridWindow.show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        updateDefaults();
    }

    @Override
    protected void onPause() {
        resumed = false;
        handler.removeCallbacksAndMessages(null);
        cancelPending();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (gridWindow != null) gridWindow.dismiss();
        if (panel != null) panel.dispose();
        super.onDestroy();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        if (Intent.ACTION_MAIN.equals(intent.getAction())) {
            showLessons();
            return;
        }
        cancelPending();
        familyPlayback = false;
        gridWindow.dismiss();
        super.onNewIntent(intent);
    }

    private WebContents tvPage() {
        if (getShellManager() == null) return null;
        WebContents contents = getActiveWebContents();
        if (contents == null || contents.isDestroyed()) return null;
        GURL location = contents.getLastCommittedUrl();
        if (location == null) return null;
        Uri uri = Uri.parse(location.getSpec());
        if (!"https".equals(uri.getScheme()) || !"www.youtube.com".equals(uri.getHost())
                || !"/tv".equals(uri.getPath())) return null;
        return contents;
    }

    @Override
    public void updateDefaults() {
        configured = false;
        configAttempts = 0;
        handler.removeCallbacks(setupPage);
        handler.post(setupPage);
    }

    private void configure() {
        if (!resumed || configured || configAttempts++ >= 40) return;
        handler.removeCallbacks(setupPage);
        WebContents web = tvPage();
        if (web == null) {
            handler.postDelayed(setupPage, 250);
            return;
        }
        String defaults = panel.defaults();
        if (defaults == null) return;
        web.evaluateJavaScript(defaults, result -> {
            configured = "true".equals(result);
            if (!configured && resumed) handler.postDelayed(setupPage, 800);
        });
    }

    @Override
    public void play(String id, String list) {
        if (pending != null) return;
        generation++;
        pending = id;
        playlist = list;
        deadline = SystemClock.elapsedRealtime() + OPEN_LIMIT_MS;
        panel.status("loading");
        handler.postDelayed(expireOpen, OPEN_LIMIT_MS);
        tryOpen();
    }

    private void tryOpen() {
        if (!resumed || pending == null) return;
        if (SystemClock.elapsedRealtime() >= deadline) {
            timeout();
            return;
        }
        WebContents web = tvPage();
        if (web == null) {
            handler.postDelayed(retryOpen, 200);
            return;
        }
        final int request = generation;
        // The same in-page watch command used by TizenTube. Inputs come only from the bundled catalog.
        String script = "document.querySelector('video')!==null && (" + DISPATCH
                + ")({watchEndpoint:{videoId:'" + pending + "',playlistId:'" + playlist + "'}})";
        web.evaluateJavaScript(script, result -> {
            if (!resumed || generation != request || pending == null) return;
            if (!"true".equals(result)) {
                handler.postDelayed(retryOpen, 260);
                return;
            }
            Log.i(TAG, "Playlist selection delivered");
            panel.remember(pending);
            cancelPending();
            gridWindow.dismiss();
            familyPlayback = true;
            // The TV document can be replaced during startup. Initialize the final page too.
            updateDefaults();
        });
    }

    private void timeout() {
        if (pending == null) return;
        cancelPending();
        panel.status("unavailable");
    }

    private void cancelPending() {
        generation++;
        pending = null;
        handler.removeCallbacks(retryOpen);
        handler.removeCallbacks(expireOpen);
        if (panel != null) panel.status(null);
    }

    @Override
    public void openHome() {
        cancelPending();
        familyPlayback = false;
        gridWindow.dismiss();
        WebContents web = tvPage();
        if (web != null && web.getLastCommittedUrl().getSpec().contains("#/watch")) {
            web.evaluateJavaScript("(" + DISPATCH + ")({browseEndpoint:{browseId:'FEtopics'}})", null);
        }
    }

    @Override
    public void leave() {
        moveTaskToBack(true);
    }

    private void showLessons() {
        cancelPending();
        WebContents page = tvPage();
        if (page != null) {
            page.evaluateJavaScript("if(location.origin==='https://www.youtube.com'&&location.pathname==='/tv')"
                    + "{document.querySelector('video')?.pause()}", null);
        }
        familyPlayback = false;
        gridWindow.show();
        panel.showLessons();
    }

    private boolean handleGridKey(int key, KeyEvent event) {
        boolean arrow = key >= KeyEvent.KEYCODE_DPAD_UP && key <= KeyEvent.KEYCODE_DPAD_RIGHT;
        boolean back = key == KeyEvent.KEYCODE_BACK;
        if (!arrow && !back && key != KeyEvent.KEYCODE_MENU && !LessonPanel.confirm(key)) return false;
        if (event.getAction() == KeyEvent.ACTION_DOWN && (arrow || event.getRepeatCount() == 0)) {
            if (pending == null) panel.press(key);
            else if (back) cancelPending();
        }
        return true;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (panel == null) return super.dispatchKeyEvent(event);
        int key = event.getKeyCode();
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        boolean back = key == KeyEvent.KEYCODE_BACK;
        if (key == KeyEvent.KEYCODE_MENU) {
            if (down && event.getRepeatCount() == 0) showLessons();
            return true;
        } else if (familyPlayback && back && !down) {
            int request = generation;
            handler.postDelayed(() -> {
                if (request != generation || !resumed || !familyPlayback) return;
                WebContents web = tvPage();
                if (web != null && !web.getLastCommittedUrl().getSpec().contains("#/watch")) {
                    showLessons();
                }
            }, 580);
        }
        return super.dispatchKeyEvent(event);
    }
}
