package dev.cobalt.coat;
import dev.cobalt.util.Holder;
public class StarboardBridge {
    public StarboardBridge(android.content.Context context, Holder<android.app.Activity> activity,
            Holder<android.app.Service> service, ArtworkDownloader artwork, String[] args, String link) {}
    protected native void showAlertDialog(String title, String message);
    public native void registerCobaltService(CobaltService.Factory factory);
}
