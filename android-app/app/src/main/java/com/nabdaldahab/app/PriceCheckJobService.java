package com.nabdaldahab.app;

// فحص الأسعار والتطبيق مقفول: JobScheduler دوري كل ١٥ دقيقة على الأقل
// (ده أقل فترة أندرويد بيسمح بيها للشغل الخلفي الدوري، وDoze وتوفير
// البطارية ممكن يأخروه أكتر — مفيش وعد بلحظي والتطبيق مقفول).
// يجلب سعر صاغة مصر الفعلي من دليلك (نفس مصدر الواجهة) للذهب المحلي،
// ويرجع للحساب التقريبي من الأونصة والدولار فقط عند تعذّر دليلك.
// يتجاهل التنبيهات الخاصة بغير الذهب (مثل الفضة والكريبتو) حتى لا تصدر إشعارات خاطئة.

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

public class PriceCheckJobService extends JobService {

    static final int JOB_ID = 7101;
    private static final String PREFS = "nabd_notify";
    private static final String USER_AGENT = "NabdAlDahab/1.8.6 (Android)";
    private static final long DALEELAK_MAX_AGE_MS = 345_600_000L; // 4 days (matches web app)
    private static final long DALEELAK_MAX_FUTURE_MS = 3_600_000L; // 1 hour

    private volatile boolean stopped;
    private volatile HttpURLConnection activeConn;

    /** جدولة/إلغاء حسب وجود حاجة مفعّلة فعلًا (تنبيه ذهب أو حركة كبيرة محددة صراحةً). */
    public static void reschedule(Context ctx) {
        try {
            JobScheduler js = (JobScheduler)
                    ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js == null) return;
            if (!hasActiveConfig(ctx)) {
                js.cancel(JOB_ID);
                return;
            }
            JobInfo.Builder b = new JobInfo.Builder(JOB_ID,
                    new ComponentName(ctx, PriceCheckJobService.class))
                    .setPeriodic(15 * 60 * 1000L)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .setBackoffCriteria(5 * 60 * 1000L,
                            JobInfo.BACKOFF_POLICY_EXPONENTIAL);
            js.schedule(b.build());
        } catch (Exception ignored) { }
    }

    public static void clearState(Context ctx) {
        try {
            JobScheduler js = (JobScheduler)
                    ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js != null) js.cancel(JOB_ID);
            ctx.getSharedPreferences(PREFS, MODE_PRIVATE)
                    .edit().clear().apply();
        } catch (Exception ignored) { }
    }

    /** يعيد true فقط عند وجود تنبيه ذهب مفعّل أو قيمة bigMovePct > 0 محفوظة صراحةً.
     *  لا يربط الفحص الخلفي بـ moveSound (لأن moveSound هو صوت التكتكة داخل التطبيق فقط). */
    static boolean hasActiveConfig(Context ctx) {
        try {
            String raw = ctx.getSharedPreferences(PREFS, MODE_PRIVATE)
                    .getString("config", null);
            return hasActiveConfigJson(raw);
        } catch (Exception ignored) { }
        return false;
    }

    static boolean hasActiveConfigJson(String raw) {
        if (raw == null || raw.isEmpty()) return false;
        try {
            JSONObject cfg = new JSONObject(raw);
            JSONObject settings = cfg.optJSONObject("settings");
            if (settings != null && settings.has("bigMovePct")
                    && !settings.isNull("bigMovePct")) {
                double pct = settings.optDouble("bigMovePct", 0);
                if (Double.isFinite(pct) && pct > 0) return true;
            }
            JSONArray alerts = cfg.optJSONArray("alerts");
            if (alerts != null) {
                for (int i = 0; i < alerts.length(); i++) {
                    JSONObject a = alerts.optJSONObject(i);
                    if (isSupportedGoldAlert(a) && a.optBoolean("enabled", false)) {
                        return true;
                    }
                }
            }
        } catch (Exception ignored) { }
        return false;
    }

    static boolean isSupportedGoldAlert(JSONObject a) {
        if (a == null) return false;
        String symbol = a.optString("symbol", "").trim();
        if (!symbol.isEmpty() && !"null".equalsIgnoreCase(symbol)
                && !"XAU".equalsIgnoreCase(symbol)) {
            return false;
        }
        int karat = a.optInt("karat", 21);
        return karat == 18 || karat == 21 || karat == 24;
    }

    @Override
    public boolean onStartJob(final JobParameters params) {
        stopped = false;
        new Thread(new Runnable() {
            @Override public void run() {
                boolean retry = false;
                try { check(); }
                catch (Exception e) { retry = true; }
                jobFinished(params, retry && !stopped);
            }
        }, "nabd-price-check").start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        stopped = true;
        final HttpURLConnection c = activeConn;
        if (c != null) {
            new Thread(new Runnable() {
                @Override public void run() {
                    try { c.disconnect(); } catch (Exception ignored) { }
                }
            }, "nabd-stop-conn").start();
        }
        return true;
    }

    private static final class SaghaPrices {
        final double k18;
        final double k21;
        final double k24;
        SaghaPrices(double k18, double k21, double k24) {
            this.k18 = k18;
            this.k21 = k21;
            this.k24 = k24;
        }
        double forKarat(int karat) {
            if (karat == 18) return k18;
            if (karat == 24) return k24;
            return k21;
        }
    }

    private void check() throws Exception {
        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        String raw = sp.getString("config", null);
        if (!hasActiveConfigJson(raw)) return;
        JSONObject cfg = new JSONObject(raw);
        JSONObject settings = cfg.optJSONObject("settings");
        boolean sound = settings == null
                || settings.optBoolean("sound", true);
        boolean vibration = settings == null
                || settings.optBoolean("vibration", true);
        double bigMovePct = (settings != null && settings.has("bigMovePct")
                && !settings.isNull("bigMovePct"))
                ? settings.optDouble("bigMovePct", 0) : 0;
        if (!Double.isFinite(bigMovePct) || bigMovePct < 0) bigMovePct = 0;
        boolean arabic = settings == null
                || !"en".equals(settings.optString("lang", "ar"));

        double ounce = fetchOunce();
        if (stopped) return;
        boolean hasOunce = Double.isFinite(ounce) && ounce > 500 && ounce < 20000;

        JSONArray alerts = cfg.optJSONArray("alerts");
        boolean needEgp = false;
        if (alerts != null) {
            for (int i = 0; i < alerts.length(); i++) {
                JSONObject a = alerts.optJSONObject(i);
                if (isSupportedGoldAlert(a) && a.optBoolean("enabled", false)
                        && !"USD".equals(a.optString("currency", "EGP"))) {
                    needEgp = true;
                    break;
                }
            }
        }

        SaghaPrices sagha = null;
        double usdEgp = Double.NaN;
        if (needEgp || (bigMovePct > 0 && hasOunce)) {
            sagha = fetchDaleelakSagha();
            if (stopped) return;
            if (sagha == null) {
                usdEgp = fetchUsdEgp();
                if (stopped) return;
            }
        }

        long now = System.currentTimeMillis();
        boolean hasValidUsdEgp = Double.isFinite(usdEgp) && usdEgp > 10 && usdEgp < 200;

        // ١) تنبيهات الحد الأدنى/الأقصى للذهب فقط (XAU / عيارات 18-21-24)
        if (alerts != null) {
            for (int i = 0; i < alerts.length() && !stopped; i++) {
                JSONObject a = alerts.optJSONObject(i);
                if (!isSupportedGoldAlert(a) || !a.optBoolean("enabled", false)) {
                    continue;
                }
                int karat = a.optInt("karat", 21);
                boolean egp = !"USD".equals(a.optString("currency", "EGP"));

                double min = positiveOpt(a, "minPrice");
                double max = positiveOpt(a, "maxPrice");
                if (Double.isNaN(min) && Double.isNaN(max)) continue;
                if (!Double.isNaN(min) && !Double.isNaN(max) && min >= max) continue;

                double gram;
                boolean approx = false;
                if (egp) {
                    if (sagha != null) {
                        gram = sagha.forKarat(karat);
                    } else if (hasOunce && hasValidUsdEgp) {
                        gram = ounce / 31.1034768 * (karat / 24.0) * usdEgp;
                        approx = true;
                    } else {
                        continue;
                    }
                } else {
                    if (!hasOunce) continue;
                    gram = ounce / 31.1034768 * (karat / 24.0);
                }

                String side = null;
                if (!Double.isNaN(max) && gram >= max) side = "max";
                else if (!Double.isNaN(min) && gram <= min) side = "min";
                if (side == null) continue;

                String alertKey = buildAlertKey(a, karat, egp, min, max);
                String firedKey = "fired_" + alertKey + "_" + side;
                long last = sp.getLong(firedKey, 0);
                boolean repeat = a.optBoolean("repeat", false);
                // مرة واحدة افتراضيًا؛ والتكرار بحد أقصى كل ٦ ساعات
                if (last > 0 && (!repeat || now - last < 6 * 3600_000L)) {
                    continue;
                }
                sp.edit().putLong(firedKey, now).apply();
                String price = fmt(gram, egp, arabic);
                String title = arabic
                        ? ("max".equals(side)
                            ? "الدهب وصل لهدفك 📈" : "الدهب نزل لهدفك 📉")
                        : ("max".equals(side)
                            ? "Gold reached your target 📈"
                            : "Gold dropped to your target 📉");
                String ouncePart = hasOunce
                        ? (arabic ? " — الأونصة $" + fmt(ounce, false, true)
                                  : " — ounce $" + fmt(ounce, false, false))
                        : "";
                String approxPart = approx
                        ? (arabic ? " (تقريبي من الأونصة)" : " (approx. from spot)")
                        : "";
                String body = arabic
                        ? "عيار " + karat + " دلوقتي " + price
                            + (egp ? " جنيه للجرام" : " دولار للجرام")
                            + approxPart + ouncePart + "."
                        : karat + "k is now " + price
                            + (egp ? " EGP/g" : " USD/g")
                            + approxPart + ouncePart + ".";
                NotifyHelper.show(this, NotifyHelper.CH_PRICE,
                        NotifyHelper.alertNotifId(alertKey), title, body,
                        sound, vibration);
            }
        }

        // ٢) الحركة الكبيرة مقارنة بآخر نقطة مرجعية (مستقلة عن moveSound)
        if (bigMovePct > 0 && hasOunce && !stopped) {
            double base = Double.longBitsToDouble(
                    sp.getLong("move_base", 0));
            long baseAt = sp.getLong("move_base_at", 0);
            double savedPct = Double.longBitsToDouble(
                    sp.getLong("move_base_pct", 0));
            boolean pctChanged = !Double.isFinite(savedPct)
                    || Math.abs(savedPct - bigMovePct) > 1e-6;
            if (!(Double.isFinite(base) && base > 500 && base < 20000)
                    || now - baseAt > 24 * 3600_000L
                    || pctChanged) {
                sp.edit()
                        .putLong("move_base", Double.doubleToLongBits(ounce))
                        .putLong("move_base_at", now)
                        .putLong("move_base_pct", Double.doubleToLongBits(bigMovePct))
                        .apply();
            } else {
                double pct = (ounce - base) / base * 100.0;
                if (Double.isFinite(pct) && Math.abs(pct) >= bigMovePct) {
                    boolean up = pct > 0;
                    double k21 = sagha != null ? sagha.k21
                            : (hasValidUsdEgp ? ounce / 31.1034768 * 0.875 * usdEgp : Double.NaN);
                    String title = arabic
                            ? (up ? "حركة كبيرة: الدهب طالع 📈"
                                  : "حركة كبيرة: الدهب نازل 📉")
                            : (up ? "Big move: gold is up 📈"
                                  : "Big move: gold is down 📉");
                    String body = arabic
                            ? "الأونصة اتحركت " + fmt(Math.abs(pct), false, true)
                                + "% وبقت $" + fmt(ounce, false, true)
                                + (Double.isFinite(k21)
                                    ? " — عيار 21 حوالي " + fmt(k21, true, true)
                                        + " جنيه للجرام." : ".")
                            : "The ounce moved " + fmt(Math.abs(pct), false, false)
                                + "% to $" + fmt(ounce, false, false)
                                + (Double.isFinite(k21)
                                    ? " — 21k approx. " + fmt(k21, true, false)
                                        + " EGP/g." : ".");
                    NotifyHelper.show(this, NotifyHelper.CH_MOVE,
                            NotifyHelper.ID_MOVE, title, body,
                            sound, vibration);
                    sp.edit()
                            .putLong("move_base", Double.doubleToLongBits(ounce))
                            .putLong("move_base_at", now)
                            .putLong("move_base_pct", Double.doubleToLongBits(bigMovePct))
                            .apply();
                }
            }
        }
        sp.edit().putLong("last_check", now).apply();
    }

    static double positiveOpt(JSONObject o, String key) {
        if (o == null || !o.has(key) || o.isNull(key)) return Double.NaN;
        double v = o.optDouble(key, Double.NaN);
        return (Double.isFinite(v) && v > 0 && v <= 1e7) ? v : Double.NaN;
    }

    static String buildAlertKey(JSONObject a, int karat, boolean egp,
            double min, double max) {
        String id = a.optString("id", "").trim();
        if ("null".equalsIgnoreCase(id)) id = "";
        String target = (Double.isNaN(min) ? "" : String.valueOf(min))
                + "_" + (Double.isNaN(max) ? "" : String.valueOf(max));
        String base = id.isEmpty() ? ("sig_" + karat + "_" + (egp ? "EGP" : "USD")) : ("id_" + id);
        return base + "_" + (target.hashCode() & 0x7FFFFFFF);
    }

    static String fmt(double v, boolean integer, boolean arabic) {
        NumberFormat nf = NumberFormat.getInstance(
                arabic ? Locale.forLanguageTag("ar-EG") : Locale.US);
        nf.setMaximumFractionDigits(integer ? 0 : 2);
        nf.setMinimumFractionDigits(integer ? 0 : 2);
        return nf.format(v);
    }

    private SaghaPrices fetchDaleelakSagha() {
        String[] hosts = {"getdaleelak.com", "www.getdaleelak.com"};
        for (String host : hosts) {
            if (stopped) return null;
            try {
                String body = get("https://" + host + "/api/v1/feed.json", 1536 * 1024);
                SaghaPrices parsed = parseDaleelakSagha(body, System.currentTimeMillis());
                if (parsed != null) return parsed;
            } catch (Exception ignored) { }
        }
        return null;
    }

    static SaghaPrices parseDaleelakSagha(String json, long nowMs) {
        try {
            JSONObject root = new JSONObject(json);
            String generatedAt = root.optString("generatedAt", "");
            if (!isFreshIso(generatedAt, nowMs)) return null;
            JSONArray assets = root.optJSONArray("assets");
            if (assets == null) return null;
            double k21 = Double.NaN;
            double k24 = Double.NaN;
            double k18 = Double.NaN;
            for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.optJSONObject(i);
                if (asset == null) continue;
                String id = asset.optString("id", "");
                if (!"GOLD21K-EGP".equals(id) && !"GOLD24K-EGP".equals(id)
                        && !"GOLD18K-EGP".equals(id)) continue;
                String observedAt = asset.optString("observedAt", generatedAt);
                if (!observedAt.isEmpty() && !isFreshIso(observedAt, nowMs)) {
                    if ("GOLD21K-EGP".equals(id)) return null;
                    continue;
                }
                double minP = "GOLD18K-EGP".equals(id) ? 500 : 1000;
                double maxP = "GOLD24K-EGP".equals(id) ? 60000 : 50000;
                double median = medianSellerSell(asset.optJSONArray("sellers"), minP, maxP);
                if (!Double.isFinite(median)) continue;
                if ("GOLD21K-EGP".equals(id)) k21 = median;
                else if ("GOLD24K-EGP".equals(id)) k24 = median;
                else if ("GOLD18K-EGP".equals(id)) k18 = median;
            }
            if (!Double.isFinite(k21)) return null;
            if (!Double.isFinite(k24)) k24 = k21 * (24.0 / 21.0);
            if (!Double.isFinite(k18)) k18 = k21 * (18.0 / 21.0);
            return new SaghaPrices(k18, k21, k24);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static double medianSellerSell(JSONArray sellers, double minP, double maxP) {
        if (sellers == null) return Double.NaN;
        List<Double> vals = new ArrayList<>();
        int limit = Math.min(sellers.length(), 100);
        for (int i = 0; i < limit; i++) {
            JSONObject s = sellers.optJSONObject(i);
            if (s == null) continue;
            double sell = s.optDouble("sell", Double.NaN);
            double buy = s.optDouble("buy", Double.NaN);
            if (!Double.isFinite(sell) || sell < minP || sell > maxP) continue;
            if (Double.isFinite(buy) && buy > sell) continue;
            vals.add(sell);
        }
        if (vals.isEmpty()) return Double.NaN;
        Collections.sort(vals);
        int mid = vals.size() / 2;
        return (vals.size() % 2 == 1) ? vals.get(mid)
                : (vals.get(mid - 1) + vals.get(mid)) / 2.0;
    }

    static boolean isFreshIso(String iso, long nowMs) {
        if (iso == null || iso.trim().isEmpty()) return false;
        long ts = parseIsoUtc(iso.trim());
        if (ts <= 0) return false;
        return (nowMs - ts) <= DALEELAK_MAX_AGE_MS
                && (ts - nowMs) <= DALEELAK_MAX_FUTURE_MS;
    }

    private static long parseIsoUtc(String iso) {
        // Normalize fractional seconds / trailing Z / timezone offset cleanly for API 24+
        String normalized = iso.replaceAll("\\.\\d+", "");
        if (normalized.endsWith("Z")) {
            normalized = normalized.substring(0, normalized.length() - 1) + "+0000";
        } else if (normalized.matches(".*[+-]\\d{2}:\\d{2}$")) {
            normalized = normalized.substring(0, normalized.length() - 3)
                    + normalized.substring(normalized.length() - 2);
        }
        String[] patterns = {"yyyy-MM-dd'T'HH:mm:ssZ", "yyyy-MM-dd'T'HH:mm:ss"};
        for (String p : patterns) {
            try {
                SimpleDateFormat sdf = new SimpleDateFormat(p, Locale.US);
                sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
                java.util.Date d = sdf.parse(normalized);
                if (d != null) return d.getTime();
            } catch (ParseException ignored) { }
        }
        return -1;
    }

    private double fetchOunce() {
        try {
            JSONObject j = new JSONObject(get(
                    "https://api.gold-api.com/price/XAU", 512 * 1024));
            double p = j.optDouble("price", Double.NaN);
            if (Double.isFinite(p) && p > 500 && p < 20000) return p;
        } catch (Exception ignored) { }
        if (stopped) return Double.NaN;
        try {
            JSONObject j = new JSONObject(get(
                    "https://api.exchange.coinbase.com/products/"
                            + "PAXG-USD/ticker", 512 * 1024));
            double p = Double.parseDouble(j.optString("price", "NaN"));
            if (Double.isFinite(p) && p > 500 && p < 20000) return p;
        } catch (Exception ignored) { }
        return Double.NaN;
    }

    private double fetchUsdEgp() {
        try {
            JSONObject j = new JSONObject(get(
                    "https://open.er-api.com/v6/latest/USD", 512 * 1024));
            JSONObject rates = j.optJSONObject("rates");
            double r = rates == null ? Double.NaN
                    : rates.optDouble("EGP", Double.NaN);
            if (Double.isFinite(r) && r > 10 && r < 200) return r;
        } catch (Exception ignored) { }
        if (stopped) return Double.NaN;
        try {
            JSONObject j = new JSONObject(get(
                    "https://api.exchangerate-api.com/v4/latest/USD", 512 * 1024));
            JSONObject rates = j.optJSONObject("rates");
            double r = rates == null ? Double.NaN
                    : rates.optDouble("EGP", Double.NaN);
            if (Double.isFinite(r) && r > 10 && r < 200) return r;
        } catch (Exception ignored) { }
        return Double.NaN;
    }

    private String get(String url, int maxChars) throws Exception {
        HttpURLConnection c = (HttpURLConnection)
                new URL(url).openConnection();
        activeConn = c;
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("User-Agent", USER_AGENT);
        try {
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new IllegalStateException("HTTP " + code);
            }
            InputStream in = c.getInputStream();
            BufferedReader r = new BufferedReader(
                    new InputStreamReader(in, StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            char[] buf = new char[4096];
            int n;
            while ((n = r.read(buf)) > 0 && !stopped) {
                sb.append(buf, 0, n);
                if (sb.length() > maxChars) break;
            }
            r.close();
            return sb.toString();
        } finally {
            if (activeConn == c) activeConn = null;
            c.disconnect();
        }
    }
}
