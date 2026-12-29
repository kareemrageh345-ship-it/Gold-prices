package com.nabdaldahab.app;

// فحص الأسعار والتطبيق مقفول: JobScheduler دوري كل ١٥ دقيقة على الأقل
// (ده أقل فترة أندرويد بيسمح بيها للشغل الخلفي الدوري، وDoze وتوفير
// البطارية ممكن يأخروه أكتر — مفيش وعد بلحظي والتطبيق مقفول).
// بيجيب الأونصة وسعر الدولار من نفس مصادر الواجهة، يحسب جرام
// 18/21/24، ويقارنه بتنبيهات كريم المتزامنة من الواجهة وبنسبة
// الحركة الكبيرة اللي اختارها. أرقام حقيقية بس: أي مصدر يفشل
// أو يرجع قيمة برّه النطاق المعقول = مفيش إشعار في الدورة دي.

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.util.Locale;

public class PriceCheckJobService extends JobService {

    static final int JOB_ID = 7101;
    private static final String PREFS = "nabd_notify";
    private volatile boolean stopped;

    /** جدولة/إلغاء حسب وجود حاجة مفعّلة فعلًا (تنبيه أو حركة كبيرة). */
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
                    .setPersisted(true);
            if (Build.VERSION.SDK_INT >= 24) {
                b.setBackoffCriteria(5 * 60 * 1000L,
                        JobInfo.BACKOFF_POLICY_EXPONENTIAL);
            }
            js.schedule(b.build());
        } catch (Exception ignored) { }
    }

    static boolean hasActiveConfig(Context ctx) {
        try {
            String raw = ctx.getSharedPreferences(PREFS, MODE_PRIVATE)
                    .getString("config", null);
            if (raw == null) return false;
            JSONObject cfg = new JSONObject(raw);
            JSONObject settings = cfg.optJSONObject("settings");
            if (settings != null && settings.optBoolean("moveSound", true)
                    && settings.optDouble("bigMovePct", 1) > 0) return true;
            JSONArray alerts = cfg.optJSONArray("alerts");
            if (alerts != null) {
                for (int i = 0; i < alerts.length(); i++) {
                    JSONObject a = alerts.optJSONObject(i);
                    if (a != null && a.optBoolean("enabled", false)) {
                        return true;
                    }
                }
            }
        } catch (Exception ignored) { }
        return false;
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
        return true; // إعادة محاولة لما الشروط ترجع
    }

    private void check() throws Exception {
        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        String raw = sp.getString("config", null);
        if (raw == null) return;
        JSONObject cfg = new JSONObject(raw);
        JSONObject settings = cfg.optJSONObject("settings");
        boolean sound = settings == null
                || settings.optBoolean("sound", true);
        boolean moveSound = settings == null
                || settings.optBoolean("moveSound", true);
        boolean vibration = settings == null
                || settings.optBoolean("vibration", true);
        double bigMovePct = settings == null ? 1
                : settings.optDouble("bigMovePct", 1);
        boolean arabic = settings == null
                || !"en".equals(settings.optString("lang", "ar"));

        double ounce = fetchOunce();
        if (!(ounce > 500 && ounce < 20000)) return;
        double usdEgp = fetchUsdEgp();
        long now = System.currentTimeMillis();

        // ١) تنبيهات الحد الأدنى/الأقصى
        JSONArray alerts = cfg.optJSONArray("alerts");
        if (alerts != null) {
            for (int i = 0; i < alerts.length() && !stopped; i++) {
                JSONObject a = alerts.optJSONObject(i);
                if (a == null || !a.optBoolean("enabled", false)) continue;
                int karat = a.optInt("karat", 21);
                if (karat != 18 && karat != 21 && karat != 24) continue;
                boolean egp = !"USD".equals(a.optString("currency", "EGP"));
                if (egp && !(usdEgp > 10 && usdEgp < 200)) continue;
                double gram = ounce / 31.1034768 * (karat / 24.0)
                        * (egp ? usdEgp : 1.0);
                double min = a.optDouble("minPrice", Double.NaN);
                double max = a.optDouble("maxPrice", Double.NaN);
                String side = null;
                if (!Double.isNaN(max) && gram >= max) side = "max";
                else if (!Double.isNaN(min) && gram <= min) side = "min";
                if (side == null) continue;
                long id = a.optLong("id", i + 1);
                String key = "fired_" + id + "_" + side;
                long last = sp.getLong(key, 0);
                boolean repeat = a.optBoolean("repeat", false);
                // مرة واحدة افتراضيًا؛ والتكرار بحد أقصى كل ٦ ساعات
                if (last > 0 && (!repeat || now - last < 6 * 3600_000L)) {
                    continue;
                }
                sp.edit().putLong(key, now).apply();
                String price = fmt(gram, egp);
                String title = arabic
                        ? ("max".equals(side)
                            ? "الدهب وصل لهدفك 📈" : "الدهب نزل لهدفك 📉")
                        : ("max".equals(side)
                            ? "Gold reached your target 📈"
                            : "Gold dropped to your target 📉");
                String body = arabic
                        ? "عيار " + karat + " دلوقتي " + price
                            + (egp ? " جنيه للجرام" : " دولار للجرام")
                            + " — الأونصة $" + fmt(ounce, false) + "."
                        : karat + "k is now " + price
                            + (egp ? " EGP/g" : " USD/g")
                            + " — ounce $" + fmt(ounce, false) + ".";
                NotifyHelper.show(this, NotifyHelper.CH_PRICE,
                        1000 + (int) (id % 100000), title, body,
                        sound, vibration);
            }
        }

        // ٢) الحركة الكبيرة مقارنة بآخر نقطة مرجعية
        if (moveSound && bigMovePct > 0) {
            double base = Double.longBitsToDouble(
                    sp.getLong("move_base", 0));
            long baseAt = sp.getLong("move_base_at", 0);
            if (!(base > 500 && base < 20000) || now - baseAt > 24 * 3600_000L) {
                sp.edit()
                        .putLong("move_base", Double.doubleToLongBits(ounce))
                        .putLong("move_base_at", now).apply();
            } else {
                double pct = (ounce - base) / base * 100.0;
                if (Math.abs(pct) >= bigMovePct) {
                    boolean up = pct > 0;
                    String title = arabic
                            ? (up ? "حركة كبيرة: الدهب طالع 📈"
                                  : "حركة كبيرة: الدهب نازل 📉")
                            : (up ? "Big move: gold is up 📈"
                                  : "Big move: gold is down 📉");
                    String body = arabic
                            ? "الأونصة اتحركت " + fmt(Math.abs(pct), false)
                                + "% وبقت $" + fmt(ounce, false)
                                + (usdEgp > 10 && usdEgp < 200
                                    ? " — عيار 21 حوالي "
                                        + fmt(ounce / 31.1034768 * 0.875
                                                * usdEgp, true)
                                        + " جنيه للجرام." : ".")
                            : "The ounce moved " + fmt(Math.abs(pct), false)
                                + "% to $" + fmt(ounce, false) + ".";
                    NotifyHelper.show(this, NotifyHelper.CH_MOVE, 2001,
                            title, body, true, vibration);
                    sp.edit()
                            .putLong("move_base",
                                    Double.doubleToLongBits(ounce))
                            .putLong("move_base_at", now).apply();
                }
            }
        }
        sp.edit().putLong("last_check", now).apply();
    }

    private String fmt(double v, boolean integer) {
        NumberFormat nf = NumberFormat.getInstance(
                new Locale("ar", "EG"));
        nf.setMaximumFractionDigits(integer ? 0 : 2);
        nf.setMinimumFractionDigits(integer ? 0 : 2);
        return nf.format(v);
    }

    private double fetchOunce() {
        try {
            JSONObject j = new JSONObject(get(
                    "https://api.gold-api.com/price/XAU"));
            double p = j.optDouble("price", Double.NaN);
            if (p > 500 && p < 20000) return p;
        } catch (Exception ignored) { }
        try {
            JSONObject j = new JSONObject(get(
                    "https://api.exchange.coinbase.com/products/"
                            + "PAXG-USD/ticker"));
            double p = Double.parseDouble(j.optString("price", "NaN"));
            if (p > 500 && p < 20000) return p;
        } catch (Exception ignored) { }
        return Double.NaN;
    }

    private double fetchUsdEgp() {
        try {
            JSONObject j = new JSONObject(get(
                    "https://open.er-api.com/v6/latest/USD"));
            JSONObject rates = j.optJSONObject("rates");
            double r = rates == null ? Double.NaN
                    : rates.optDouble("EGP", Double.NaN);
            if (r > 10 && r < 200) return r;
        } catch (Exception ignored) { }
        try {
            JSONObject j = new JSONObject(get(
                    "https://api.exchangerate-api.com/v4/latest/USD"));
            JSONObject rates = j.optJSONObject("rates");
            double r = rates == null ? Double.NaN
                    : rates.optDouble("EGP", Double.NaN);
            if (r > 10 && r < 200) return r;
        } catch (Exception ignored) { }
        return Double.NaN;
    }

    private String get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection)
                new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("User-Agent", "NabdAlDahab/1.7 (Android)");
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
            while ((n = r.read(buf)) > 0) {
                sb.append(buf, 0, n);
                if (sb.length() > 512 * 1024) break;
            }
            r.close();
            return sb.toString();
        } finally {
            c.disconnect();
        }
    }
}
