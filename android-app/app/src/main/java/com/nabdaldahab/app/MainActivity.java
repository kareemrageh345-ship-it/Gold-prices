package com.nabdaldahab.app;

// «نبض الدهب» — غلاف أندرويد خفيف حول نفس نسخة الويب في assets/web.
// الصفحات بتتقدم من أصل https داخلي (appassets) عشان التخزين المحلي
// (الخزنة والتنبيهات والإعدادات) وجلب الأسعار اللحظية يشتغلوا طبيعي،
// والروابط الخارجية (الأخبار والمصادر) بتفتح في متصفح الجهاز.

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.CancellationSignal;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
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

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.HashMap;
import java.util.Map;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

public class MainActivity extends Activity {

    private static final String ASSET_HOST = "appassets.androidplatform.net";
    // نسخة العميل المصدّرة من المساحة نفسها حرفيًا، مدمجة جوّه التطبيق:
    // بتتفتح مباشرة من الأصل الداخلي من غير أي رابط مشاركة أو تسجيل،
    // والأسعار مربوطة بسيرفرات خارجية مباشرة من طبقة بياناتها.
    private static final String START_URL =
            "https://" + ASSET_HOST + "/assets/web/index.html";

    private WebView webView;
    private ValueCallback<Uri[]> fileCallback;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        webView = new WebView(this);
        webView.setBackgroundColor(0xFFF7F3EA);
        setContentView(webView);
        // أندرويد 15 (target 35): المحتوى بيمتد تحت الشريطين،
        // فنحجز حشو أشرطة النظام عشان الشريط السفلي ما يختفيش تحتها.
        webView.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int top = 0, bottom = 0;
                if (Build.VERSION.SDK_INT >= 30) {
                    android.graphics.Insets bars = insets.getInsets(
                            WindowInsets.Type.systemBars());
                    top = bars.top; bottom = bars.bottom;
                } else {
                    top = insets.getSystemWindowInsetTop();
                    bottom = insets.getSystemWindowInsetBottom();
                }
                v.setPadding(0, top, 0, bottom);
                return insets;
            }
        });
        NotifyHelper.createChannels(this);
        PriceCheckJobService.reschedule(this);

        WebSettings s = webView.getSettings();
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
        s.setCacheMode(WebSettings.LOAD_DEFAULT);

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

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState);
        } else {
            webView.loadUrl(START_URL);
        }
    }

    // إشعارات الجهاز: WebView ما بيدعمش Notification API،
    // فالجسر ده بيستقبل تنبيهات الواجهة ويطلعها إشعار نظام حقيقي
    // في شريط الإشعارات حتى وهو بيتصفح تطبيق تاني، وبيزامن
    // التنبيهات والإعدادات للفحص الخلفي والتطبيق مقفول.
    private class NotifyBridge {
        @JavascriptInterface
        public String permission() {
            if (Build.VERSION.SDK_INT < 33) return "granted";
            if (NotifyHelper.permitted(MainActivity.this)) return "granted";
            SharedPreferences sp = getSharedPreferences(
                    "nabd_notify", Context.MODE_PRIVATE);
            return sp.getBoolean("asked", false) ? "denied" : "default";
        }

        @JavascriptInterface
        public void requestPermission() {
            if (Build.VERSION.SDK_INT >= 33
                    && !NotifyHelper.permitted(MainActivity.this)) {
                getSharedPreferences("nabd_notify", Context.MODE_PRIVATE)
                        .edit().putBoolean("asked", true).apply();
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        requestPermissions(new String[]{
                                "android.permission.POST_NOTIFICATIONS"}, 1002);
                    }
                });
            }
        }

        @JavascriptInterface
        public void show(String title, String body) {
            showChannel(title, body, "price");
        }

        @JavascriptInterface
        public void showChannel(String title, String body, String channel) {
            String ch = NotifyHelper.channelFor(channel);
            int id = NotifyHelper.CH_MOVE.equals(ch) ? 2001
                    : NotifyHelper.CH_NEWS.equals(ch) ? 3001
                    : 1001 + (int) (System.currentTimeMillis() % 900);
            NotifyHelper.show(MainActivity.this, ch, id, title, body,
                    true, true);
        }

        // مزامنة التنبيهات والإعدادات من الواجهة (localStorage) للغلاف:
        // دي اللي بتخلي الفحص الخلفي يشتغل تلقائي أول ما يفعّل حاجة.
        @JavascriptInterface
        public void syncConfig(String json) {
            try {
                if (json == null || json.length() > 256 * 1024) return;
                org.json.JSONObject cfg = new org.json.JSONObject(json);
                if (!cfg.has("alerts") && !cfg.has("settings")) return;
                SharedPreferences sp = getSharedPreferences(
                        "nabd_notify", Context.MODE_PRIVATE);
                if (!json.equals(sp.getString("config", null))) {
                    sp.edit().putString("config", json).apply();
                    PriceCheckJobService.reschedule(MainActivity.this);
                }
            } catch (Exception ignored) { }
        }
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
                    || assetPath.contains("\\")) return new WebResourceResponse(
                    "text/plain", "UTF-8", 403, "Forbidden", null, null);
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
        public void onPageFinished(WebView view, String url) {
            super.onPageFinished(view, url);
            if (url != null && url.startsWith("https://" + ASSET_HOST)) {
                view.evaluateJavascript(SECURE_SCRIPT, null);
            }
        }

        @Override
        public boolean onRenderProcessGone(WebView view,
                android.webkit.RenderProcessGoneDetail detail) {
            // محرك العرض وقع: أعد تحميل الصفحة بدل ما التطبيق يقع كله
            try { view.loadUrl(START_URL); } catch (Exception ignored) { }
            return true;
        }

        @Override
        public boolean shouldOverrideUrlLoading(
                WebView view, WebResourceRequest request) {
            Uri uri = request.getUrl();
            if (ASSET_HOST.equals(uri.getHost())) return false;
            String scheme = uri.getScheme();
            if ("mailto".equals(scheme) || "tel".equals(scheme)) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, uri));
                } catch (Exception ignored) { }
                return true;
            }
            if (!"https".equals(scheme) && !"http".equals(scheme)) return true;
            // خبر أو مصدر خارجي: يفتح في متصفح الجهاز، والتطبيق يفضل مكانه
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, uri));
            } catch (Exception ignored) { }
            return true;
        }
    }

    private String mimeOf(String path) {
        String ext = MimeTypeMap.getFileExtensionFromUrl(path);
        String mime = ext == null ? null
                : MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        if (mime != null) return mime;
        if (path.endsWith(".js")) return "text/javascript";
        if (path.endsWith(".css")) return "text/css";
        if (path.endsWith(".svg")) return "image/svg+xml";
        return "application/octet-stream";
    }

    // منتقي ملفات النظام: صورة إيصال الخزنة واستيراد النسخة الاحتياطية
    private class Chrome extends WebChromeClient {
        @Override
        public boolean onShowFileChooser(WebView view,
                ValueCallback<Uri[]> callback,
                FileChooserParams params) {
            if (fileCallback != null) fileCallback.onReceiveValue(null);
            fileCallback = callback;
            try {
                startActivityForResult(params.createIntent(), 1001);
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
        if (requestCode != 1001 || fileCallback == null) return;
        Uri[] result = null;
        if (resultCode == RESULT_OK && data != null && data.getData() != null) {
            result = new Uri[]{data.getData()};
        }
        fileCallback.onReceiveValue(result);
        fileCallback = null;
    }

    // تنزيلات التطبيق (نسخة الخزنة الاحتياطية وصور المشاركة والـQR):
    // بتتولد كـblob جوّه الصفحة، فنحوّلها ونحفظها في مجلد التنزيلات.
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

    private String fileNameFrom(String disposition, String mime) {
        if (disposition != null) {
            int i = disposition.indexOf("filename=");
            if (i >= 0) {
                String name = disposition.substring(i + 9)
                        .replace("\"", "").replace(";", "").trim();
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
            try {
                if (base64 == null || base64.length() > 40 * 1024 * 1024) {
                    toast("الملف كبير زيادة"); return;
                }
                name = safeName(name);
                mime = safeMime(mime);
                byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
                if (bytes.length > 30 * 1024 * 1024) {
                    toast("الملف كبير زيادة"); return;
                }
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues values = new ContentValues();
                    values.put(MediaStore.Downloads.DISPLAY_NAME, name);
                    values.put(MediaStore.Downloads.MIME_TYPE, mime);
                    Uri uri = getContentResolver().insert(
                            MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                    if (uri == null) throw new IOException("no uri");
                    try (OutputStream out =
                                 getContentResolver().openOutputStream(uri)) {
                        out.write(bytes);
                    }
                } else {
                    File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                    try (FileOutputStream out =
                                 new FileOutputStream(new File(dir, name))) {
                        out.write(bytes);
                    }
                }
                toast("اتحفظ في التنزيلات: " + name);
            } catch (Exception e) {
                toast("ما عرفتش أحفظ الملف");
            }
        }
    }

    private String safeName(String name) {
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

    private String safeMime(String mime) {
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
    // وبصمة الفون لفتح قفل الخزنة. الرمز نفسه ما بيتحفظش صريح أبدًا:
    // بيتحفظ مشفرًا بمفتاح Android Keystore ما يشتغلش غير بعد بصمة ناجحة،
    // والرمز اليدوي يفضل بديلًا دائمًا في الواجهة.
    private static final String KEY_ALIAS = "nabd_vault_pin";
    private static final String PREFS = "nabd_secure";

    private class SecureBridge {
        @JavascriptInterface
        public void setSecure(final boolean on) {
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
            if (Build.VERSION.SDK_INT < 29) return false; // BiometricManager من API 29
            SharedPreferences sp =
                    getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            if (!sp.contains("pin_cipher")) return false;
            BiometricManager bm = (BiometricManager)
                    getSystemService(Context.BIOMETRIC_SERVICE);
            return bm != null && bm.canAuthenticate()
                    == BiometricManager.BIOMETRIC_SUCCESS;
        }

        // حفظ الرمز مشفرًا بعد فتح ناجح بالرمز في شاشة قفل الخزنة.
        // المفتاح بيشترط مصادقة لكل استخدام، فالتشفير نفسه لازم يعدي
        // على BiometricPrompt بـCryptoObject — التشفير المباشر كان
        // بيرمي UserNotAuthenticatedException والرمز عمره ما اتحفظ.
        @JavascriptInterface
        public void enroll(final String pin) {
            if (Build.VERSION.SDK_INT < 29 || pin == null
                    || pin.length() < 8) return;
            runOnUiThread(new Runnable() {
                @Override public void run() { promptEnroll(pin); }
            });
        }

        @JavascriptInterface
        public void clearBiometric() {
            try {
                getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                        .edit().clear().apply();
                KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
                ks.load(null);
                if (ks.containsAlias(KEY_ALIAS)) ks.deleteEntry(KEY_ALIAS);
            } catch (Exception ignored) { }
        }

        @JavascriptInterface
        public void biometricUnlock() {
            if (Build.VERSION.SDK_INT < 29) return;
            runOnUiThread(new Runnable() {
                @Override public void run() { promptBiometric(); }
            });
        }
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
                // مفتاح باطل (بصمة جديدة على الجهاز): ولّد غيره
                cipher.init(Cipher.ENCRYPT_MODE, vaultKey(true));
            }
            final byte[] iv = cipher.getIV();
            BiometricPrompt prompt = new BiometricPrompt.Builder(this)
                    .setTitle("نبض الدهب")
                    .setSubtitle("فعّل فتح الخزنة ببصمتك")
                    .setNegativeButton("مش دلوقتي", getMainExecutor(),
                            new android.content.DialogInterface
                                    .OnClickListener() {
                                @Override public void onClick(
                                        android.content.DialogInterface d,
                                        int which) { }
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
                                Cipher c = result.getCryptoObject()
                                        .getCipher();
                                byte[] ct = c.doFinal(pin.getBytes(
                                        StandardCharsets.UTF_8));
                                getSharedPreferences(PREFS,
                                        Context.MODE_PRIVATE).edit()
                                        .putString("pin_iv", Base64
                                                .encodeToString(iv,
                                                        Base64.NO_WRAP))
                                        .putString("pin_cipher", Base64
                                                .encodeToString(ct,
                                                        Base64.NO_WRAP))
                                        .apply();
                            } catch (Exception ignored) { }
                        }
                    });
        } catch (Exception ignored) { }
    }

    private void promptBiometric() {
        try {
            SharedPreferences sp =
                    getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String ivB64 = sp.getString("pin_iv", null);
            String ctB64 = sp.getString("pin_cipher", null);
            if (ivB64 == null || ctB64 == null) return;
            final byte[] ct = Base64.decode(ctB64, Base64.NO_WRAP);
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            SecretKey key = (SecretKey) ks.getKey(KEY_ALIAS, null);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(
                    128, Base64.decode(ivB64, Base64.NO_WRAP)));
            BiometricPrompt prompt = new BiometricPrompt.Builder(this)
                    .setTitle("نبض الدهب")
                    .setSubtitle("افتح خزنتك ببصمتك")
                    .setNegativeButton("استخدم الرمز",
                            getMainExecutor(),
                            new android.content.DialogInterface
                                    .OnClickListener() {
                                @Override public void onClick(
                                        android.content.DialogInterface d,
                                        int which) { }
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
                                Cipher c = result.getCryptoObject()
                                        .getCipher();
                                String pin = new String(c.doFinal(ct),
                                        StandardCharsets.UTF_8);
                                String js = "window.__nabdFillPin && "
                                        + "window.__nabdFillPin("
                                        + org.json.JSONObject.quote(pin)
                                        + ");";
                                webView.evaluateJavascript(js, null);
                            } catch (Exception ignored) { }
                        }
                    });
        } catch (Exception ignored) {
            // بصمة جديدة أو مفتاح باطل: الرمز اليدوي يفضل شغال
            getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().clear().apply();
        }
    }

    // سكربت صغير يربط الواجهة بجسر الأمان من غير ما يغير شكلها:
    // الخزنة ظاهرة أو مقفولة = FLAG_SECURE، شاشة القفل = عرض البصمة،
    // وفتح/تفعيل ناجح بالرمز = حفظه مشفرًا للبصمة بعد كده.
    private static final String SECURE_SCRIPT =
            "(function(){if(window.__nabdSecure)return;"
            + "try{if(!('Notification' in window)&&window.NabdNotify){"
            + "window.Notification=function(t,o){"
            + "var b=(o&&o.body)||'';var txt=(t+' '+b).toLowerCase();"
            + "var ch='price';"
            + "if(/خبر|أخبار|news|headline/.test(txt))ch='news';"
            + "else if(/حركة كبيرة|big move|اتحركت|moved/.test(txt))ch='move';"
            + "NabdNotify.showChannel(t,b,ch)};"
            + "Object.defineProperty(window.Notification,'permission',"
            + "{get:function(){return NabdNotify.permission()}});"
            + "window.Notification.requestPermission=function(){"
            + "NabdNotify.requestPermission();"
            + "return new Promise(function(r){setTimeout(function(){"
            + "r(NabdNotify.permission())},1200)})}}catch(e){}"
            + "window.__nabdSecure=1;"
            // تصنيف الإشعار لقناته + مزامنة التنبيهات والإعدادات للغلاف
            // كل ٥ ثواني لو اتغيرت، وطلب إذن الإشعارات مرة واحدة أول
            // ما يفعّل تنبيه سعر (التفعيل الأول)، مش عند فتح التطبيق.
            + "var lastSync='';function nabdSync(){try{"
            + "var a=localStorage.getItem('nabd-dahab:v1:alerts')||'[]';"
            + "var st=localStorage.getItem('nabd-dahab:v1:settings')||'{}';"
            + "var payload=JSON.stringify({alerts:JSON.parse(a),"
            + "settings:JSON.parse(st)});"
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
            + "var lastSecure=null,asked=false,"
            + "pending=null;"
            + "function sec(a,b){var els=document.querySelectorAll("
            + "'section[aria-label=\\\"' + a + '\\\"],"
            + "section[aria-label=\\\"' + b + '\\\"]');"
            + "for(var i=0;i<els.length;i++)"
            + "if(els[i].getClientRects().length)return true;"
            + "return false}"
            + "function locked(){return sec('الخزنة مقفولة','Vault locked')}"
            + "function inVault(){return locked()||sec('خزنتي','My Vault')}"
            + "window.__nabdFillPin=function(pin){"
            + "var inp=document.querySelector('input[type=password]');"
            + "if(!inp)return;"
            + "var setter=Object.getOwnPropertyDescriptor("
            + "window.HTMLInputElement.prototype,'value').set;"
            + "setter.call(inp,pin);"
            + "inp.dispatchEvent(new Event('input',{bubbles:true}));"
            + "inp.dispatchEvent(new Event('change',{bubbles:true}));"
            + "var btns=document.querySelectorAll('button');"
            + "for(var i=0;i<btns.length;i++){var b=btns[i].innerText||'';"
            + "if(b.indexOf('افتح')>=0||b.indexOf('Unlock')>=0){"
            + "btns[i].click();break}}};"
            + "document.addEventListener('click',function(){"
            + "var secEl=document.querySelector("
            + "'section[aria-label=\\\"الخزنة مقفولة\\\"],"
            + "section[aria-label=\\\"Vault locked\\\"]');"
            + "var inp=secEl?secEl.querySelector("
            + "'input[type=password]'):null;"
            + "if(inp&&inp.value&&inp.value.length>=8){pending=inp.value;"
            + "setTimeout(function(){"
            + "var t=document.body?document.body.textContent:'';"
            + "if(pending&&(!locked()"
            + "||t.indexOf('اتفعّل قفل الخزنة')>=0)){"
            + "try{NabdSecure.enroll(pending)}catch(e){}"
            + "pending=null}},1600)}},true);"
            + "setInterval(function(){var v=inVault();"
            + "if(v!==lastSecure){lastSecure=v;"
            + "try{NabdSecure.setSecure(v)}catch(e){}}"
            + "if(locked()){if(!asked){asked=true;"
            + "try{if(NabdSecure.hasBiometric())"
            + "NabdSecure.biometricUnlock()}catch(e){}}}"
            + "else asked=false},500);})();";


    @Override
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
        if (webView != null) { webView.onPause(); webView.pauseTimers(); }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (webView != null) { webView.destroy(); webView = null; }
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) { webView.onResume(); webView.resumeTimers(); }
    }
}
