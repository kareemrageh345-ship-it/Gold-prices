package com.nabdaldahab.app;

// «نبض الدهب» — غلاف أندرويد خفيف حول نفس نسخة الويب في assets/web.
// الصفحات بتتقدم من أصل https داخلي (appassets) عشان التخزين المحلي
// (الخزنة والتنبيهات والإعدادات) وجلب الأسعار اللحظية يشتغلوا طبيعي،
// والروابط الخارجية (الأخبار والمصادر) بتفتح في متصفح الجهاز.

import android.app.Activity;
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
import java.util.HashMap;
import java.util.Map;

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
        webView.setBackgroundColor(0xFF06231C);
        setContentView(webView);

        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);           // الخزنة والتنبيهات والإعدادات
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false); // صوت التنبيه
        s.setAllowFileAccess(false);            // الأصول عبر الأصل الداخلي بس
        s.setAllowContentAccess(true);          // صورة الإيصال من منتقي النظام
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setSupportZoom(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);

        webView.setWebViewClient(new Client());
        webView.setWebChromeClient(new Chrome());
        webView.addJavascriptInterface(new DownloadBridge(), "NabdDownload");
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
        public boolean shouldOverrideUrlLoading(
                WebView view, WebResourceRequest request) {
            Uri uri = request.getUrl();
            if (ASSET_HOST.equals(uri.getHost())) return false;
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
            String js = "fetch('" + url + "').then(r=>r.blob()).then(b=>{"
                    + "var fr=new FileReader();"
                    + "fr.onload=function(){NabdDownload.save("
                    + "fr.result.split(',')[1],'" + name + "','" + mime + "');};"
                    + "fr.readAsDataURL(b);});";
            webView.evaluateJavascript(js, null);
        } else if (url != null) {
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
                byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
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

    private void toast(final String text) {
        runOnUiThread(new Runnable() {
            @Override public void run() {
                Toast.makeText(MainActivity.this, text, Toast.LENGTH_LONG).show();
            }
        });
    }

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
        if (webView != null) webView.onPause();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) webView.onResume();
    }
}
