package org.chromium.content_public.browser;

public interface WebContents {
    boolean isDestroyed();
    org.chromium.url.GURL getLastCommittedUrl();
    void evaluateJavaScript(String script, JavaScriptCallback callback);
}
