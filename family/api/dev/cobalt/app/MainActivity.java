package dev.cobalt.app;

// Compile-only signatures from the Cobalt 2.0.3 runtime. Never included in the APK.
public class MainActivity extends android.app.Activity {
    protected native dev.cobalt.coat.StarboardBridge createStarboardBridge(String[] args, String link);
    public native dev.cobalt.shell.ShellManager getShellManager();
    public native org.chromium.content_public.browser.WebContents getActiveWebContents();
}
