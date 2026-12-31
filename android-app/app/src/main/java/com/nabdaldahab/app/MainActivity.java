package com.nabdaldahab.app;

// «نبض الدهب» — غلاف أندرويد خفيف حول نفس نسخة الويب في assets/web.
// الصفحات بتتقدم من أصل https داخلي (appassets) عشان التخزين المحلي
// (الخزنة والتنبيهات والإعدادات) وجلب الأسعار اللحظية يشتغلوا طبيعي،
// والروابط الخارجية (الأخبار والمصادر) بتفتح في متصفح الجهاز.

import android.app.Activity;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Environment;
import android.os.Message;
import android.provider.MediaStore;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.util.Base64InputStream;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.MimeTypeMap;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

public class MainActivity extends Activity {

    private static final String ASSET_HOST = "appassets.androidplatform.net";
    private static final String ASSET_ORIGIN = "https://" + ASSET_HOST + "/";
    private static final String START_URL = ASSET_ORIGIN + "assets/web/index.html";
    private static final int REQ_FILE = 1001;
    private static final int REQ_NOTIF = 1002;
    private static final int MAX_DOWNLOAD_BYTES = 30 * 1024 * 1024;
    private static final int MAX_BASE64_CHARS = 42 * 1024 * 1024;

    private static final String KEY_ALIAS = "nabd_vault_pin";
    private static final String PREFS_SECURE = "nabd_secure";
    private static final String PREFS_NOTIFY = "nabd_notify";

    private WebView webView;
    private ValueCallback<Uri[]> fileCallback;
    private volatile String currentUrl = START_URL;
    private OnBackInvokedCallback backCallback;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        webView = new WebView(this);
        webView.setBackgroundColor(0xFFF7F3EA);
        setContentView(webView);
        // أندرويد 15 (target 35): المحتوى بيمتد تحت الشريطين،
        // فنحجز حشو أشرطة النظام عشان الشريط السفلي ما يختفيش تحتها.
        webView.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int[] bars = systemBarInsets(insets);
                v.setPadding(0, bars[0], 0, bars[1]);
                return insets;
            }
        });
        NotifyHelper.createChannels(this);
        PriceCheckJobService.reschedule(this);

        configureWebSettings(webView.getSettings());

        webView.setWebViewClient(new Client());
        webView.setWebChromeClient(new Chrome());
        webView.addJavascriptInterface(new DownloadBridge(), "NabdDownload");
        webView.addJavascriptInterface(new SecureBridge(), "NabdSecure");
        webView.addJavascriptInterface(new NotifyBridge(), "NabdNotify");
        webView.setDownloadListener(new android.webkit.DownloadListener() {
            @Override
            public void onDownloadStart(String url, String userAgent,
                    String disposition, String mime, long length) {
                handleDownload(url, disposition, mime);
            }
        });

        registerBackHandler();

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState);
        } else {
            webView.loadUrl(START_URL);
        }
    }

    @SuppressWarnings("deprecation")
    private static int[] systemBarInsets(WindowInsets insets) {
        if (Build.VERSION.SDK_INT >= 30) {
            android.graphics.Insets bars = insets.getInsets(
                    WindowInsets.Type.systemBars());
            return new int[]{bars.top, bars.bottom};
        }
        return new int[]{insets.getSystemWindowInsetTop(),
                insets.getSystemWindowInsetBottom()};
    }

    @SuppressWarnings("deprecation")
    private static void configureWebSettings(WebSettings s) {
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);           // الخزنة والتنبيهات والإعدادات
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false); // صوت التنبيه
        s.setAllowFileAccess(false);            // الأصول عبر الأصل الداخلي بس
        s.setAllowFileAccessFromFileURLs(false);
        s.setAllowUniversalAccessFromFileURLs(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        if (Build.VERSION.SDK_INT >= 26) s.setSafeBrowsingEnabled(true);
        s.setAllowContentAccess(true);          // صورة الإيصال من منتقي النظام
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setSupportZoom(false);
        s.setSupportMultipleWindows(true); // روابط _blank (الدعم/الأخبار) تطلع بره بدل ما تتبلع
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
    }

    private void registerBackHandler() {
        if (Build.VERSION.SDK_INT >= 33) {
            backCallback = new OnBackInvokedCallback() {
                @Override
                public void onBackInvoked() {
                    if (webView != null && webView.canGoBack()) {
                        webView.goBack();
                    } else {
                        finish();
                    }
                }
            };
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, backCallback);
        }
    }

    private boolean isTrustedOrigin() {
        String u = currentUrl;
        return u != null && u.startsWith(ASSET_ORIGIN);
    }

    // إشعارات الجهاز: WebView ما بيدعمش Notification API،
    // فالجسر ده بيستقبل تنبيهات الواجهة ويطلعها إشعار نظام حقيقي
    // في شريط الإشعارات، وبيزامن التنبيهات والإعدادات للفحص الخلفي.
    private class NotifyBridge {
        @JavascriptInterface
        public String permission() {
            if (!isTrustedOrigin()) return "denied";
            if (Build.VERSION.SDK_INT < 33) return "granted";
            if (NotifyHelper.permitted(MainActivity.this)) return "granted";
            SharedPreferences sp = getSharedPreferences(
                    PREFS_NOTIFY, Context.MODE_PRIVATE);
            return sp.getBoolean("denied", false) ? "denied" : "default";
        }

        @JavascriptInterface
        public void requestPermission() {
            if (!isTrustedOrigin()) return;
            if (Build.VERSION.SDK_INT >= 33
                    && !NotifyHelper.permitted(MainActivity.this)) {
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        requestPermissions(new String[]{
                                "android.permission.POST_NOTIFICATIONS"}, REQ_NOTIF);
                    }
                });
            } else {
                notifyJsPermission("granted");
            }
        }

        @JavascriptInterface
        public void show(String title, String body) {
            showChannel(title, body, "price");
        }

        @JavascriptInterface
        public void showChannel(String title, String body, String channel) {
            if (!isTrustedOrigin()) return;
            String ch = NotifyHelper.channelFor(channel);
            int id = NotifyHelper.CH_MOVE.equals(ch) ? NotifyHelper.ID_MOVE
                    : NotifyHelper.alertNotifId(title);
            boolean[] prefs = readSoundVibPrefs();
            NotifyHelper.show(MainActivity.this, ch, id, title, body,
                    prefs[0], prefs[1]);
        }

        // مزامنة التنبيهات والإعدادات من الواجهة (localStorage) للغلاف
        @JavascriptInterface
        public void syncConfig(String json) {
            if (!isTrustedOrigin()) return;
            try {
                if (json == null || json.length() > 256 * 1024) return;
                org.json.JSONObject cfg = new org.json.JSONObject(json);
                if (!cfg.has("alerts") && !cfg.has("settings")) return;
                SharedPreferences sp = getSharedPreferences(
                        PREFS_NOTIFY, Context.MODE_PRIVATE);
                if (!json.equals(sp.getString("config", null))) {
                    sp.edit().putString("config", json).apply();
                    PriceCheckJobService.reschedule(MainActivity.this);
                }
            } catch (Exception ignored) { }
        }

        @JavascriptInterface
        public void clearData() {
            if (!isTrustedOrigin()) return;
            PriceCheckJobService.clearState(MainActivity.this);
        }
    }

    private boolean[] readSoundVibPrefs() {
        boolean sound = true;
        boolean vibration = true;
        try {
            String raw = getSharedPreferences(PREFS_NOTIFY, Context.MODE_PRIVATE)
                    .getString("config", null);
            if (raw != null) {
                org.json.JSONObject cfg = new org.json.JSONObject(raw);
                org.json.JSONObject settings = cfg.optJSONObject("settings");
                if (settings != null) {
                    sound = settings.optBoolean("sound", true);
                    vibration = settings.optBoolean("vibration", true);
                }
            }
        } catch (Exception ignored) { }
        return new boolean[]{sound, vibration};
    }

    private void notifyJsPermission(final String status) {
        runOnUiThread(new Runnable() {
            @Override public void run() {
                if (webView == null) return;
                String js = "window.__nabdOnNotifPermission && "
                        + "window.__nabdOnNotifPermission("
                        + org.json.JSONObject.quote(status) + ");";
                webView.evaluateJavascript(js, null);
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(int requestCode,
            String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_NOTIF) return;
        boolean granted = grantResults != null && grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        SharedPreferences sp = getSharedPreferences(
                PREFS_NOTIFY, Context.MODE_PRIVATE);
        sp.edit().putBoolean("denied", !granted).apply();
        notifyJsPermission(granted ? "granted" : "denied");
    }

    // تقديم ملفات التطبيق المحلية من assets تحت الأصل الداخلي
    private class Client extends WebViewClient {
        @Override
        public WebResourceResponse shouldInterceptRequest(
                WebView view, WebResourceRequest request) {
            Uri uri = request.getUrl();
            if (!ASSET_HOST.equals(uri.getHost())) return null;
            String path = uri.getPath();
            if (path == null || !path.startsWith("/assets/")) return null;
            String assetPath = path.substring("/assets/".length());
            if (assetPath.contains("..") || assetPath.startsWith("/")
                    || assetPath.contains("\\")) {
                return new WebResourceResponse(
                        "text/plain", "UTF-8", 403, "Forbidden", null, null);
            }
            try {
                InputStream in = getAssets().open(assetPath);
                Map<String, String> headers = new HashMap<>();
                headers.put("Cache-Control", "no-store");
                return new WebResourceResponse(
                        mimeOf(assetPath), "UTF-8", 200, "OK", headers, in);
            } catch (IOException e) {
                return new WebResourceResponse(
                        "text/plain", "UTF-8", 404, "Not Found", null, null);
            }
        }

        @Override
        public void onPageStarted(WebView view, String url, Bitmap favicon) {
            super.onPageStarted(view, url, favicon);
            if (url != null) currentUrl = url;
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            super.onPageFinished(view, url);
            if (url != null) currentUrl = url;
            if (url != null && url.startsWith(ASSET_ORIGIN)) {
                view.evaluateJavascript(SECURE_SCRIPT, null);
            }
        }

        @Override
        public boolean onRenderProcessGone(WebView view,
                android.webkit.RenderProcessGoneDetail detail) {
            try { view.loadUrl(START_URL); } catch (Exception ignored) { }
            return true;
        }

        @Override
        public boolean shouldOverrideUrlLoading(
                WebView view, WebResourceRequest request) {
            Uri uri = request.getUrl();
            if (ASSET_HOST.equals(uri.getHost())) return false;
            openExternal(uri);
            return true;
        }
    }

    // الروابط الخارجية تفتح في تطبيق الجهاز: الدعم mailto يفتح تطبيق
    // الإيميل على طول برسالة جاهزة (موضوع/نص من الرابط نفسه)،
    // والأخبار https في المتصفح. WebView ما بيبلعش أي رابط خارجي.
    void openExternal(Uri uri) {
        if (uri == null) return;
        String scheme = uri.getScheme();
        if ("mailto".equals(scheme)) {
            String addr = uri.getSchemeSpecificPart();
            int q = addr == null ? -1 : addr.indexOf('?');
            if (q >= 0) addr = addr.substring(0, q);
            Intent mail = new Intent(Intent.ACTION_SENDTO,
                    Uri.parse("mailto:" + (addr == null ? "" : addr)));
            String subject = uri.getQueryParameter("subject");
            String body = uri.getQueryParameter("body");
            if (subject != null) mail.putExtra(Intent.EXTRA_SUBJECT, subject);
            if (body != null) mail.putExtra(Intent.EXTRA_TEXT, body);
            try {
                startActivity(mail);
                return;
            } catch (Exception ignored) { }
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, uri));
                return;
            } catch (Exception ignored) { }
            Toast.makeText(this,
                    "ابعت لنا على servicecustomers142@gmail.com",
                    Toast.LENGTH_LONG).show();
            return;
        }
        if ("tel".equals(scheme) || "https".equals(scheme)
                || "http".equals(scheme)) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, uri));
            } catch (Exception ignored) { }
        }
    }

    static String mimeOf(String path) {
        if (path == null) return "application/octet-stream";
        String lower = path.toLowerCase(Locale.US);
        if (lower.endsWith(".html") || lower.endsWith(".htm")) return "text/html";
        if (lower.endsWith(".js") || lower.endsWith(".mjs")) return "text/javascript";
        if (lower.endsWith(".css")) return "text/css";
        if (lower.endsWith(".json")) return "application/json";
        if (lower.endsWith(".svg")) return "image/svg+xml";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".woff2")) return "font/woff2";
        if (lower.endsWith(".woff")) return "font/woff";
        if (lower.endsWith(".ttf")) return "font/ttf";
        String ext = MimeTypeMap.getFileExtensionFromUrl(path);
        String mime = ext == null ? null
                : MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        return mime != null ? mime : "application/octet-stream";
    }

    // منتقي ملفات النظام: صورة إيصال الخزنة واستيراد النسخة الاحتياطية
    private class Chrome extends WebChromeClient {
        // target=_blank: نافذة مؤقتة تلتقط الرابط وتطلّعه لتطبيق خارجي
        // (إيميل/متصفح) بدل ما الضغطة تروح في الهوا.
        @Override
        public boolean onCreateWindow(WebView view, boolean isDialog,
                boolean isUserGesture, Message resultMsg) {
            if (!isUserGesture || resultMsg == null
                    || !(resultMsg.obj instanceof WebView.WebViewTransport)) {
                return false;
            }
            final WebView temp = new WebView(view.getContext());
            temp.setWebViewClient(new WebViewClient() {
                @Override
                public boolean shouldOverrideUrlLoading(
                        WebView v, WebResourceRequest request) {
                    openExternal(request.getUrl());
                    v.post(new Runnable() {
                        @Override public void run() { temp.destroy(); }
                    });
                    return true;
                }
            });
            WebView.WebViewTransport transport =
                    (WebView.WebViewTransport) resultMsg.obj;
            transport.setWebView(temp);
            resultMsg.sendToTarget();
            return true;
        }

        @Override
        public boolean onShowFileChooser(WebView view,
                ValueCallback<Uri[]> callback,
                FileChooserParams params) {
            if (fileCallback != null) fileCallback.onReceiveValue(null);
            fileCallback = callback;
            try {
                startActivityForResult(params.createIntent(), REQ_FILE);
            } catch (Exception e) {
                fileCallback = null;
                return false;
            }
            return true;
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_FILE || fileCallback == null) return;
        Uri[] result = null;
        if (resultCode == RESULT_OK && data != null && data.getData() != null) {
            result = new Uri[]{data.getData()};
        }
        fileCallback.onReceiveValue(result);
        fileCallback = null;
    }

    // تنزيلات التطبيق (نسخة الخزنة الاحتياطية وصور المشاركة والـQR)
    private void handleDownload(String url, String disposition, String mime) {
        String name = fileNameFrom(disposition, mime);
        if (url != null && url.startsWith("blob:")) {
            String js = "fetch(" + org.json.JSONObject.quote(url)
                    + ").then(r=>r.blob()).then(b=>{"
                    + "var fr=new FileReader();"
                    + "fr.onload=function(){NabdDownload.save("
                    + "fr.result.split(',')[1],"
                    + org.json.JSONObject.quote(name) + ","
                    + org.json.JSONObject.quote(mime == null ? "" : mime)
                    + ");};"
                    + "fr.readAsDataURL(b);});";
            webView.evaluateJavascript(js, null);
        } else if (url != null && (url.startsWith("https://")
                || url.startsWith("http://"))) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
            } catch (Exception ignored) { }
        }
    }

    static String fileNameFrom(String disposition, String mime) {
        if (disposition != null) {
            // 1) RFC 5987 filename*=UTF-8''encoded-name
            int star = disposition.toLowerCase(Locale.US).indexOf("filename*=");
            if (star >= 0) {
                String part = disposition.substring(star + 10);
                int semi = part.indexOf(';');
                if (semi >= 0) part = part.substring(0, semi);
                part = part.trim().replace("\"", "");
                int q = part.indexOf("''");
                if (q >= 0) part = part.substring(q + 2);
                try {
                    String decoded = URLDecoder.decode(part, "UTF-8").trim();
                    if (!decoded.isEmpty()) return decoded;
                } catch (Exception ignored) { }
            }
            // 2) Standard filename="name.ext" or filename=name.ext (stop at ';')
            int i = disposition.toLowerCase(Locale.US).indexOf("filename=");
            if (i >= 0) {
                String part = disposition.substring(i + 9).trim();
                String name;
                if (part.startsWith("\"")) {
                    int end = part.indexOf('"', 1);
                    name = end >= 0 ? part.substring(1, end) : part.substring(1);
                } else {
                    int semi = part.indexOf(';');
                    name = semi >= 0 ? part.substring(0, semi) : part;
                }
                name = name.trim();
                if (!name.isEmpty()) return name;
            }
        }
        if ("application/json".equals(mime)) return "nabd-vault-backup.json";
        if ("image/png".equals(mime)) return "nabd-al-dahab.png";
        return "nabd-al-dahab-download";
    }

    private class DownloadBridge {
        @JavascriptInterface
        public void save(String base64, String name, String mime) {
            if (!isTrustedOrigin()) return;
            Uri createdUri = null;
            try {
                if (base64 == null || base64.length() > MAX_BASE64_CHARS) {
                    toast("الملف كبير زيادة");
                    return;
                }
                name = safeName(name);
                mime = safeMime(mime);
                byte[] rawB64 = base64.getBytes(StandardCharsets.US_ASCII);
                OutputStream out;
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues values = new ContentValues();
                    values.put(MediaStore.Downloads.DISPLAY_NAME, name);
                    values.put(MediaStore.Downloads.MIME_TYPE, mime);
                    createdUri = getContentResolver().insert(
                            MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                    if (createdUri == null) throw new IOException("no uri");
                    out = getContentResolver().openOutputStream(createdUri);
                    if (out == null) throw new IOException("no output stream");
                } else {
                    File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                    out = new FileOutputStream(new File(dir, name));
                }
                long total = 0;
                try (InputStream in = new Base64InputStream(
                        new ByteArrayInputStream(rawB64), Base64.DEFAULT);
                     OutputStream target = out) {
                    byte[] buf = new byte[16 * 1024];
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        total += n;
                        if (total > MAX_DOWNLOAD_BYTES) {
                            throw new IOException("download too large");
                        }
                        target.write(buf, 0, n);
                    }
                }
                toast("اتحفظ في التنزيلات: " + name);
            } catch (Exception e) {
                if (createdUri != null && Build.VERSION.SDK_INT >= 29) {
                    try { getContentResolver().delete(createdUri, null, null); }
                    catch (Exception ignored) { }
                }
                toast("ما عرفتش أحفظ الملف");
            }
        }
    }

    static String safeName(String name) {
        if (name == null) name = "nabd-al-dahab-download";
        name = name.replace("\\", "/");
        int slash = name.lastIndexOf('/');
        if (slash >= 0) name = name.substring(slash + 1);
        name = name.replaceAll("[^\\p{L}\\p{N}._ -]", "_").trim();
        if (name.isEmpty() || name.equals(".") || name.equals("..")) {
            name = "nabd-al-dahab-download";
        }
        if (name.length() > 120) name = name.substring(0, 120);
        return name;
    }

    static String safeMime(String mime) {
        if ("application/json".equals(mime) || "image/png".equals(mime)
                || "image/jpeg".equals(mime) || "text/plain".equals(mime)) {
            return mime;
        }
        return "application/octet-stream";
    }

    private void toast(final String text) {
        runOnUiThread(new Runnable() {
            @Override public void run() {
                Toast.makeText(MainActivity.this, text, Toast.LENGTH_LONG).show();
            }
        });
    }

    // جسر الأمان: منع لقطة الشاشة/التسجيل داخل الخزنة (FLAG_SECURE)
    // وبصمة الفون لفتح قفل الخزنة عبر Android Keystore.
    private class SecureBridge {
        @JavascriptInterface
        public void setSecure(final boolean on) {
            if (!isTrustedOrigin()) return;
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    if (on) {
                        getWindow().addFlags(
                                WindowManager.LayoutParams.FLAG_SECURE);
                    } else {
                        getWindow().clearFlags(
                                WindowManager.LayoutParams.FLAG_SECURE);
                    }
                }
            });
        }

        @JavascriptInterface
        public boolean hasBiometric() {
            if (!isTrustedOrigin() || Build.VERSION.SDK_INT < 29) return false;
            SharedPreferences sp =
                    getSharedPreferences(PREFS_SECURE, Context.MODE_PRIVATE);
            if (!sp.contains("pin_cipher")) return false;
            return canStrongBiometric();
        }

        @JavascriptInterface
        public void enroll(final String pin) {
            if (!isTrustedOrigin() || Build.VERSION.SDK_INT < 29
                    || pin == null || pin.length() < 4) return;
            if (!canStrongBiometric()) return;
            runOnUiThread(new Runnable() {
                @Override public void run() { promptEnroll(pin); }
            });
        }

        @JavascriptInterface
        public void clearBiometric() {
            if (!isTrustedOrigin()) return;
            wipeBiometricStore();
        }

        @JavascriptInterface
        public void biometricUnlock() {
            if (!isTrustedOrigin() || Build.VERSION.SDK_INT < 29) return;
            runOnUiThread(new Runnable() {
                @Override public void run() { promptBiometric(); }
            });
        }
    }

    private void wipeBiometricStore() {
        try {
            getSharedPreferences(PREFS_SECURE, Context.MODE_PRIVATE)
                    .edit().clear().apply();
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            if (ks.containsAlias(KEY_ALIAS)) ks.deleteEntry(KEY_ALIAS);
        } catch (Exception ignored) { }
    }

    @SuppressWarnings("deprecation")
    private boolean canStrongBiometric() {
        if (Build.VERSION.SDK_INT < 29) return false;
        BiometricManager bm = (BiometricManager)
                getSystemService(Context.BIOMETRIC_SERVICE);
        if (bm == null) return false;
        if (Build.VERSION.SDK_INT >= 30) {
            return bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                    == BiometricManager.BIOMETRIC_SUCCESS;
        }
        return bm.canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS;
    }

    private SecretKey vaultKey(boolean regenerate) throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (regenerate && ks.containsAlias(KEY_ALIAS)) {
            ks.deleteEntry(KEY_ALIAS);
        }
        if (!ks.containsAlias(KEY_ALIAS)) {
            KeyGenerator kg = KeyGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
            kg.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT
                            | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(
                            KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setUserAuthenticationRequired(true)
                    .setInvalidatedByBiometricEnrollment(true)
                    .build());
            kg.generateKey();
        }
        return (SecretKey) ks.getKey(KEY_ALIAS, null);
    }

    private void promptEnroll(final String pin) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            try {
                cipher.init(Cipher.ENCRYPT_MODE, vaultKey(false));
            } catch (Exception invalid) {
                cipher.init(Cipher.ENCRYPT_MODE, vaultKey(true));
            }
            final byte[] iv = cipher.getIV();
            BiometricPrompt prompt = new BiometricPrompt.Builder(this)
                    .setTitle("نبض الدهب")
                    .setSubtitle("فعّل فتح الخزنة ببصمتك")
                    .setNegativeButton("مش دلوقتي", getMainExecutor(),
                            new android.content.DialogInterface.OnClickListener() {
                                @Override public void onClick(
                                        android.content.DialogInterface d, int which) { }
                            })
                    .build();
            prompt.authenticate(
                    new BiometricPrompt.CryptoObject(cipher),
                    new CancellationSignal(), getMainExecutor(),
                    new BiometricPrompt.AuthenticationCallback() {
                        @Override
                        public void onAuthenticationSucceeded(
                                BiometricPrompt.AuthenticationResult result) {
                            try {
                                Cipher c = result.getCryptoObject().getCipher();
                                byte[] ct = c.doFinal(pin.getBytes(
                                        StandardCharsets.UTF_8));
                                getSharedPreferences(PREFS_SECURE,
                                        Context.MODE_PRIVATE).edit()
                                        .putString("pin_iv", Base64.encodeToString(
                                                iv, Base64.NO_WRAP))
                                        .putString("pin_cipher", Base64.encodeToString(
                                                ct, Base64.NO_WRAP))
                                        .apply();
                            } catch (Exception ignored) { }
                        }

                        @Override
                        public void onAuthenticationError(int errorCode,
                                CharSequence errString) {
                            if (errorCode != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED
                                    && errorCode != BiometricPrompt.BIOMETRIC_ERROR_CANCELED) {
                                toast("تعذّر تفعيل البصمة: " + errString);
                            }
                        }
                    });
        } catch (Exception ignored) { }
    }

    private void promptBiometric() {
        try {
            SharedPreferences sp =
                    getSharedPreferences(PREFS_SECURE, Context.MODE_PRIVATE);
            String ivB64 = sp.getString("pin_iv", null);
            String ctB64 = sp.getString("pin_cipher", null);
            if (ivB64 == null || ctB64 == null) return;
            final byte[] ct = Base64.decode(ctB64, Base64.NO_WRAP);
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            SecretKey key = (SecretKey) ks.getKey(KEY_ALIAS, null);
            if (key == null) {
                wipeBiometricStore();
                return;
            }
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(
                    128, Base64.decode(ivB64, Base64.NO_WRAP)));
            BiometricPrompt prompt = new BiometricPrompt.Builder(this)
                    .setTitle("نبض الدهب")
                    .setSubtitle("افتح خزنتك ببصمتك")
                    .setNegativeButton("استخدم الرمز", getMainExecutor(),
                            new android.content.DialogInterface.OnClickListener() {
                                @Override public void onClick(
                                        android.content.DialogInterface d, int which) { }
                            })
                    .build();
            prompt.authenticate(
                    new BiometricPrompt.CryptoObject(cipher),
                    new CancellationSignal(), getMainExecutor(),
                    new BiometricPrompt.AuthenticationCallback() {
                        @Override
                        public void onAuthenticationSucceeded(
                                BiometricPrompt.AuthenticationResult result) {
                            try {
                                Cipher c = result.getCryptoObject().getCipher();
                                String pin = new String(c.doFinal(ct),
                                        StandardCharsets.UTF_8);
                                String js = "window.__nabdFillPin && "
                                        + "window.__nabdFillPin("
                                        + org.json.JSONObject.quote(pin) + ");";
                                webView.evaluateJavascript(js, null);
                            } catch (Exception ignored) { }
                        }

                        @Override
                        public void onAuthenticationError(int errorCode,
                                CharSequence errString) {
                            if (errorCode != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED
                                    && errorCode != BiometricPrompt.BIOMETRIC_ERROR_CANCELED) {
                                toast("تعذّر التحقق بالبصمة — استخدم الرمز");
                            }
                        }
                    });
        } catch (Exception ignored) {
            wipeBiometricStore();
        }
    }

    // سكربت ربط الواجهة بجسر الأمان والإشعارات:
    // - Notification API عبر callbacks حقيقية بدون مهلة 1200ms مضلّلة
    // - تسجيل البصمة فقط عند الضغط على زر الفتح والتأكد من دخول «خزنتي» الفعلية
    // - حصر تعبئة الرمز داخل قسم «الخزنة مقفولة» فقط
    // - مسح البصمة وإعدادات الفحص الخلفي عند إزالة القفل أو مسح بيانات التطبيق
    private static final String SECURE_SCRIPT =
            "(function(){if(window.__nabdSecure)return;"
            + "var permWaiters=[];"
            + "window.__nabdOnNotifPermission=function(st){"
            + "var list=permWaiters.slice();permWaiters=[];"
            + "for(var i=0;i<list.length;i++){try{list[i](st)}catch(e){}}};"
            + "try{if(!('Notification' in window)&&window.NabdNotify){"
            + "window.Notification=function(t,o){"
            + "var b=(o&&o.body)||'';var txt=(t+' '+b).toLowerCase();"
            + "var ch='price';"
            + "if(/حركة كبيرة|big move|اتحركت|moved/.test(txt))ch='move';"
            + "NabdNotify.showChannel(t,b,ch)};"
            + "Object.defineProperty(window.Notification,'permission',"
            + "{get:function(){return NabdNotify.permission()}});"
            + "window.Notification.requestPermission=function(){"
            + "return new Promise(function(r){"
            + "var done=false;var finish=function(st){if(done)return;done=true;r(st)};"
            + "permWaiters.push(finish);"
            + "NabdNotify.requestPermission();"
            + "setTimeout(function(){finish(NabdNotify.permission())},60000);"
            + "})}}}catch(e){}"
            + "window.__nabdSecure=1;"
            + "function hasPinHash(raw){try{var o=JSON.parse(raw||'null');"
            + "return !!(o&&o.pinHash)}catch(e){return false}}"
            + "var lastSync='',hadSecurity=hasPinHash(localStorage.getItem('nabd-security:v1'));"
            + "var hadAlerts=!!localStorage.getItem('nabd-dahab:v1:alerts');"
            + "var hadSettings=!!localStorage.getItem('nabd-dahab:v1:settings');"
            + "function nabdSync(){try{"
            + "var rawSec=localStorage.getItem('nabd-security:v1');"
            + "var rawA=localStorage.getItem('nabd-dahab:v1:alerts');"
            + "var rawSt=localStorage.getItem('nabd-dahab:v1:settings');"
            + "var hasPin=hasPinHash(rawSec);"
            + "if(hadSecurity&&!hasPin){try{NabdSecure.clearBiometric()}catch(e){}}"
            + "hadSecurity=hasPin;"
            + "if((hadAlerts||hadSettings)&&!rawA&&!rawSt){"
            + "lastSync='';hadAlerts=false;hadSettings=false;"
            + "try{NabdNotify.clearData()}catch(e){}"
            + "return}"
            + "hadAlerts=!!rawA;hadSettings=!!rawSt;"
            + "var bodyTxt=document.body?document.body.textContent:'';"
            + "if(bodyTxt.indexOf('اتشال القفل')>=0||bodyTxt.indexOf('Lock removed')>=0){"
            + "try{NabdSecure.clearBiometric()}catch(e){}}"
            + "var a=rawA||'[]';var st=rawSt||'{}';"
            + "var payload=JSON.stringify({alerts:JSON.parse(a),settings:JSON.parse(st)});"
            + "if(payload!==lastSync){lastSync=payload;"
            + "NabdNotify.syncConfig(payload);"
            + "var list=JSON.parse(a);var any=false;"
            + "for(var i=0;i<list.length;i++)"
            + "if(list[i]&&list[i].enabled)any=true;"
            + "if(any&&NabdNotify.permission()==='default'"
            + "&&!localStorage.getItem('nabd-notif-asked')){"
            + "localStorage.setItem('nabd-notif-asked','1');"
            + "NabdNotify.requestPermission()}}"
            + "}catch(e){}}"
            + "nabdSync();setInterval(nabdSync,5000);"
            + "document.addEventListener('visibilitychange',nabdSync);"
            + "var lastSecure=null,asked=false,pending=null;"
            + "function getSec(a,b){var els=document.querySelectorAll("
            + "'section[aria-label=\\\"'+a+'\\\"],section[aria-label=\\\"'+b+'\\\"]');"
            + "for(var i=0;i<els.length;i++)if(els[i].getClientRects().length)return els[i];"
            + "return null}"
            + "function lockedEl(){return getSec('الخزنة مقفولة','Vault locked')}"
            + "function vaultOpenEl(){return getSec('خزنتي','My Vault')}"
            + "function locked(){return !!lockedEl()}"
            + "function inVault(){return locked()||!!vaultOpenEl()}"
            + "window.__nabdFillPin=function(pin){"
            + "var secEl=lockedEl();if(!secEl)return;"
            + "var inp=secEl.querySelector('input[type=password]');if(!inp)return;"
            + "var setter=Object.getOwnPropertyDescriptor("
            + "window.HTMLInputElement.prototype,'value').set;"
            + "setter.call(inp,pin);"
            + "inp.dispatchEvent(new Event('input',{bubbles:true}));"
            + "inp.dispatchEvent(new Event('change',{bubbles:true}));"
            + "var btns=secEl.querySelectorAll('button');"
            + "for(var i=0;i<btns.length;i++){var b=btns[i].innerText||'';"
            + "if(b.indexOf('افتح')>=0||b.indexOf('Unlock')>=0){btns[i].click();break}}};"
            + "document.addEventListener('click',function(ev){"
            + "var btn=ev.target&&ev.target.closest?ev.target.closest('button'):null;"
            + "if(!btn)return;"
            + "var btxt=(btn.innerText||'').trim();"
            + "var secEl=lockedEl();"
            + "if(!secEl||!secEl.contains(btn))return;"
            + "if(btxt.indexOf('افتح')<0&&btxt.indexOf('Unlock')<0)return;"
            + "var inp=secEl.querySelector('input[type=password]');"
            + "if(inp&&inp.value&&inp.value.length>=4){"
            + "var cand=inp.value;pending=cand;"
            + "setTimeout(function(){"
            + "if(pending!==cand)return;"
            + "var t=document.body?document.body.textContent:'';"
            + "var unlocked=!!vaultOpenEl()&&!locked();"
            + "var enabled=t.indexOf('اتفعّل قفل الخزنة')>=0"
            + "||t.indexOf('Vault lock and encryption enabled')>=0;"
            + "if(unlocked||enabled){try{NabdSecure.enroll(cand)}catch(e){}}"
            + "pending=null},1600)}},true);"
            + "function checkSecure(){var v=inVault();"
            + "if(v!==lastSecure){lastSecure=v;"
            + "try{NabdSecure.setSecure(v)}catch(e){}}"
            + "if(locked()){if(!asked){asked=true;"
            + "try{if(NabdSecure.hasBiometric())NabdSecure.biometricUnlock()}catch(e){}}}"
            + "else asked=false}"
            + "var secureTimer=null;"
            + "function scheduleSecure(){if(secureTimer)return;"
            + "secureTimer=setTimeout(function(){secureTimer=null;checkSecure()},30)}"
            + "try{new MutationObserver(scheduleSecure).observe("
            + "document.documentElement,{childList:true,subtree:true,"
            + "attributes:true,attributeFilter:['aria-label','hidden','style','class']})"
            + "}catch(e){}"
            + "checkSecure();setInterval(checkSecure,500);})();";

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (webView != null) webView.saveState(outState);
    }

    @Override
    protected void onPause() {
        if (webView != null) webView.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (Build.VERSION.SDK_INT >= 33 && backCallback != null) {
            try {
                getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(backCallback);
            } catch (Exception ignored) { }
            backCallback = null;
        }
        if (webView != null) {
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) webView.onResume();
    }
}
