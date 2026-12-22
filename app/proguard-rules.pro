# The WebView bridge is called from JavaScript by name.
-keepclassmembers class app.folio.viewer.ui.viewer.WebBridge {
    @android.webkit.JavascriptInterface <methods>;
}
-keepattributes JavascriptInterface
