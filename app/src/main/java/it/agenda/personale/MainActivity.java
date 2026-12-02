package it.agenda.personale;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.print.PrintManager;
import android.provider.MediaStore;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.core.content.FileProvider;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.webkit.WebViewAssetLoader;

import java.io.File;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private static final String HOST = "appassets.androidplatform.net";
    private static final String START = "https://" + HOST + "/assets/index.html";
    private static final int REQ_FILE = 1, REQ_SAVE = 2;

    private WebView web;
    private WebViewAssetLoader loader;
    private ValueCallback<Uri[]> fileCb;
    private Uri camUri;
    private String saveText;
    private boolean full = false; // la barra del telefono resta visibile

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(Color.parseColor("#05263A"));
        getWindow().setNavigationBarColor(Color.parseColor("#05263A"));

        WindowCompat.setDecorFitsSystemWindows(getWindow(), false); // margini gestiti qui sotto, uguali su tutti gli Android
        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor("#0F5E78"));
        // L'app sta sotto la barra del telefono (e sopra la tastiera), anche su Android 15 dove le app vanno a bordo schermo
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.parseColor("#05263A"));
        root.addView(web, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, ins) -> {
            Insets sb = ins.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            Insets k = ins.getInsets(WindowInsetsCompat.Type.ime());
            v.setPadding(sb.left, sb.top, sb.right, Math.max(sb.bottom, k.bottom));
            return WindowInsetsCompat.CONSUMED;
        });
        applyFullscreen();

        loader = new WebViewAssetLoader.Builder()
                .setDomain(HOST)
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);           // i dati dell'Agenda (localStorage)
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false); // suono della sveglia
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setTextZoom(100);

        web.addJavascriptInterface(new Bridge(), "AndroidApp");
        web.setWebViewClient(new Client());
        web.setWebChromeClient(new Chrome());

        if (b != null) web.restoreState(b);
        else web.loadUrl(START);
    }

    @Override protected void onSaveInstanceState(Bundle o) { super.onSaveInstanceState(o); web.saveState(o); }
    @Override protected void onPause() { super.onPause(); web.onPause(); }
    @Override protected void onResume() { super.onResume(); web.onResume(); applyFullscreen(); }

    @Override
    public void onWindowFocusChanged(boolean f) {
        super.onWindowFocusChanged(f);
        if (f) applyFullscreen();
    }

    private void applyFullscreen() {
        WindowInsetsControllerCompat c = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        c.setAppearanceLightStatusBars(false);
        c.setAppearanceLightNavigationBars(false);
        c.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        if (full) c.hide(WindowInsetsCompat.Type.systemBars());
        else c.show(WindowInsetsCompat.Type.systemBars());
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        web.evaluateJavascript("window.appBack?window.appBack():'exit'", v -> {
            if (v != null && v.contains("exit")) {
                if (web.canGoBack()) web.goBack(); else moveTaskToBack(true);
            }
        });
    }

    /* ===== funzioni chiamate dall'Agenda ===== */
    private class Bridge {
        @JavascriptInterface
        public void saveFile(String name, String mime, String text) {
            runOnUiThread(() -> {
                saveText = text;
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType(mime == null || mime.isEmpty() ? "application/octet-stream" : mime);
                i.putExtra(Intent.EXTRA_TITLE, name);
                try { startActivityForResult(i, REQ_SAVE); }
                catch (ActivityNotFoundException e) { toast("Non riesco ad aprire la scelta della cartella"); }
            });
        }

        @JavascriptInterface
        public void print() {
            runOnUiThread(() -> {
                PrintManager pm = (PrintManager) getSystemService(PRINT_SERVICE);
                if (pm != null) pm.print("Foglio turni", web.createPrintDocumentAdapter("Foglio turni"), null);
            });
        }

        @JavascriptInterface
        public void setFullscreen(boolean on) {
            runOnUiThread(() -> { if (full != on) { full = on; applyFullscreen(); ViewCompat.requestApplyInsets(getWindow().getDecorView()); } });
        }
    }

    private class Client extends WebViewClient {
        @Override
        public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
            return loader.shouldInterceptRequest(r.getUrl());
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
            Uri u = r.getUrl();
            String sc = u.getScheme() == null ? "" : u.getScheme();
            if (HOST.equals(u.getHost())) return false;
            try {
                if (sc.equals("intent")) {           // es. «Sveglia nel telefono»
                    Intent i = Intent.parseUri(u.toString(), Intent.URI_INTENT_SCHEME);
                    i.addCategory(Intent.CATEGORY_BROWSABLE);
                    i.setComponent(null);
                    i.setSelector(null);
                    startActivity(i);
                } else {
                    startActivity(new Intent(Intent.ACTION_VIEW, u));
                }
            } catch (Exception e) {
                toast("Nessuna app può aprire questo link");
            }
            return true;
        }
    }

    private class Chrome extends WebChromeClient {
        @Override
        public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
            if (fileCb != null) fileCb.onReceiveValue(null);
            fileCb = cb;
            camUri = null;

            List<String> types = new ArrayList<>();
            for (String a : p.getAcceptTypes()) {
                if (a == null) continue;
                for (String t : a.split(",")) { t = t.trim(); if (t.contains("/")) types.add(t); }
            }
            boolean onlyImg = !types.isEmpty();
            for (String t : types) if (!t.startsWith("image/")) onlyImg = false;

            try {
                if (onlyImg && p.isCaptureEnabled()) {   // «📷 Scatta foto»
                    File dir = new File(getCacheDir(), "foto");
                    dir.mkdirs();
                    File f = new File(dir, "scatto_" + System.currentTimeMillis() + ".jpg");
                    camUri = FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".files", f);
                    Intent cam = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                    cam.putExtra(MediaStore.EXTRA_OUTPUT, camUri);
                    cam.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivityForResult(cam, REQ_FILE);
                    return true;
                }
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                if (onlyImg) i.setType("image/*");
                else if (types.size() == 1) i.setType(types.get(0));
                else {
                    i.setType("*/*");
                    if (types.size() > 1) i.putExtra(Intent.EXTRA_MIME_TYPES, types.toArray(new String[0]));
                }
                startActivityForResult(Intent.createChooser(i, "Scegli il file"), REQ_FILE);
                return true;
            } catch (Exception e) {
                fileCb = null;
                toast("Non riesco ad aprire i file");
                return false;
            }
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_FILE) {
            if (fileCb == null) return;
            Uri[] out = null;
            if (res == RESULT_OK) {
                if (camUri != null) out = new Uri[]{camUri};
                else out = WebChromeClient.FileChooserParams.parseResult(res, data);
            }
            fileCb.onReceiveValue(out);
            fileCb = null;
            camUri = null;
        } else if (req == REQ_SAVE) {
            String t = saveText;
            saveText = null;
            if (res != RESULT_OK || data == null || data.getData() == null || t == null) { toast("Salvataggio annullato"); return; }
            try (OutputStream os = getContentResolver().openOutputStream(data.getData(), "wt")) {
                if (os == null) throw new Exception();
                os.write(t.getBytes(StandardCharsets.UTF_8));
                toast("✅ File salvato");
            } catch (Exception e) {
                toast("❌ Non riesco a salvare il file");
            }
        }
    }

    private void toast(String m) { Toast.makeText(this, m, Toast.LENGTH_LONG).show(); }
}
