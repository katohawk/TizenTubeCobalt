// Based on the Cobalt Authors' MainActivity.java, Apache-2.0.
package dev.cobalt.app;

import android.content.Context;
import android.util.Log;
import dev.cobalt.coat.ArtworkDownloaderDefault;
import dev.cobalt.coat.StarboardBridge;
import dev.cobalt.libraries.services.clientloginfo.ClientLogInfoModule;
import dev.cobalt.util.Holder;

final class FamilyBridge extends StarboardBridge {
    FamilyBridge(Context context, String[] args, String link) {
        super(context, new Holder<>(), new Holder<>(), new ArtworkDownloaderDefault(), args, link);
        registerCobaltService(new ClientLogInfoModule().provideFactory(context));
    }

    @Override
    protected void showAlertDialog(String title, String message) {
        // This optional extension can be unavailable independently of YouTube playback.
        if (message != null && message.startsWith("JSDelivr is not reachable")) {
            Log.w("FamilyTV", "Optional TizenTube extension unavailable");
            return;
        }
        super.showAlertDialog(title, message);
    }
}
