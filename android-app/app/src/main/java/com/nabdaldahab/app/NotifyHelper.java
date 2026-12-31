package com.nabdaldahab.app;

// إشعارات «نبض الدهب» برّه التطبيق: قناتان فقط (سعر / حركة كبيرة)
// مع احترام خيارات المستخدم للصوت والاهتزاز على أندرويد 8+ (Android 8–15)
// عبر قنوات هادئة تُنشأ فقط عند الحاجة، وحساب معرّفات غير متصادمة.

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;

public final class NotifyHelper {

    public static final String CH_PRICE = "nabd_price";
    public static final String CH_MOVE = "nabd_big_move";
    public static final int ID_MOVE = 2001;
    private static final int ALERT_ID_BASE = 10000;
    private static final int ALERT_ID_SPAN = 80000;
    private static final int GOLD = 0xFFC9A227;

    private static volatile Bitmap cachedLargeIcon;

    private NotifyHelper() { }

    public static String channelFor(String key) {
        if ("move".equals(key) || CH_MOVE.equals(key)) return CH_MOVE;
        return CH_PRICE;
    }

    /** معرّف إشعار ثابت وغير سالب لا يتصادم أبدًا مع ID_MOVE. */
    public static int alertNotifId(String key) {
        if (key == null || key.isEmpty()) return ALERT_ID_BASE;
        int hash = key.hashCode() & 0x7FFFFFFF;
        return ALERT_ID_BASE + (hash % ALERT_ID_SPAN);
    }

    public static int alertNotifId(long id) {
        long mod = Math.abs(id % ALERT_ID_SPAN);
        return ALERT_ID_BASE + (int) mod;
    }

    public static void createChannels(Context ctx) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager)
                ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        ensureChannel(nm, CH_PRICE, true, true);
        ensureChannel(nm, CH_MOVE, true, true);
        // قناة الأخبار والقناة القديمة الموحدة اتشالوا: قناتان فقط
        // (السعر والحركة الكبيرة)، فامسح أي بقايا من إصدارات سابقة.
        String[] removed = {"nabd_news", "nabd_news_silent",
                "nabd_news_vibe", "nabd_news_novibe", "nabd_alerts"};
        for (String id : removed) {
            try { nm.deleteNotificationChannel(id); }
            catch (Exception ignored) { }
        }
    }

    private static String effectiveChannelId(String base, boolean sound, boolean vibration) {
        if (sound && vibration) return base;
        if (!sound && !vibration) return base + "_silent";
        if (!sound) return base + "_vibe";
        return base + "_novibe";
    }

    private static void ensureChannel(NotificationManager nm, String base,
            boolean sound, boolean vibration) {
        if (Build.VERSION.SDK_INT < 26) return;
        String id = effectiveChannelId(base, sound, vibration);
        if (nm.getNotificationChannel(id) != null) return;

        String name;
        String desc;
        int importance;
        long[] pattern;
        if (CH_MOVE.equals(base)) {
            name = "الحركة الكبيرة";
            desc = "صعود أو نزول كبير في سعر الذهب";
            importance = (sound || vibration)
                    ? NotificationManager.IMPORTANCE_HIGH
                    : NotificationManager.IMPORTANCE_LOW;
            pattern = new long[]{0, 260, 110, 260, 110, 260};
        } else {
            name = "تنبيهات السعر";
            desc = "وصول الذهب للحد اللي حددته";
            importance = (sound || vibration)
                    ? NotificationManager.IMPORTANCE_HIGH
                    : NotificationManager.IMPORTANCE_LOW;
            pattern = new long[]{0, 180, 90, 180};
        }

        if (!sound && !vibration) name += " (صامت)";
        else if (!sound) name += " (اهتزاز فقط)";
        else if (!vibration) name += " (بدون اهتزاز)";

        NotificationChannel ch = new NotificationChannel(id, name, importance);
        ch.setDescription(desc);
        if (sound) {
            Uri soundUri = RingtoneManager.getDefaultUri(
                    RingtoneManager.TYPE_NOTIFICATION);
            AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build();
            ch.setSound(soundUri, attrs);
        } else {
            ch.setSound(null, null);
        }
        ch.enableVibration(vibration);
        if (vibration) {
            ch.setVibrationPattern(pattern);
        }
        ch.enableLights(true);
        ch.setLightColor(GOLD);
        ch.setShowBadge(true);
        ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(ch);
    }

    public static boolean permitted(Context ctx) {
        if (Build.VERSION.SDK_INT < 33) return true;
        return ctx.checkSelfPermission(
                "android.permission.POST_NOTIFICATIONS")
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    /** يطلع إشعار نظام حقيقي في شريط الإشعارات مع احترام إعدادات الصوت والاهتزاز. */
    public static void show(Context ctx, String channelKey, int id,
            String title, String body, boolean sound, boolean vibration) {
        try {
            if (!permitted(ctx)) return;
            NotificationManager nm = (NotificationManager)
                    ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            String baseCh = channelFor(channelKey);
            String channelId = effectiveChannelId(baseCh, sound, vibration);
            if (Build.VERSION.SDK_INT >= 26) {
                ensureChannel(nm, baseCh, sound, vibration);
            }
            Intent open = new Intent(ctx, MainActivity.class);
            open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            open.putExtra("nabd_open", baseCh);
            PendingIntent pi = PendingIntent.getActivity(ctx, id, open,
                    PendingIntent.FLAG_UPDATE_CURRENT
                            | PendingIntent.FLAG_IMMUTABLE);
            String t = (title == null || title.trim().isEmpty())
                    ? "نبض الدهب" : title.trim();
            String b = body == null ? "" : body.trim();
            Notification.Builder nb = buildBuilder(ctx, channelId, baseCh, sound, vibration);
            nb.setSmallIcon(R.drawable.ic_stat_gold)
                    .setColor(GOLD)
                    .setContentTitle(t)
                    .setContentText(b)
                    .setStyle(new Notification.BigTextStyle()
                            .bigText(b).setBigContentTitle(t)
                            .setSummaryText("نبض الدهب"))
                    .setSubText("نبض الدهب")
                    .setWhen(System.currentTimeMillis())
                    .setShowWhen(true)
                    .setCategory(Notification.CATEGORY_STATUS)
                    .setVisibility(Notification.VISIBILITY_PUBLIC)
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    .setOnlyAlertOnce(false);
            Bitmap large = largeIcon(ctx);
            if (large != null) nb.setLargeIcon(large);
            nm.notify(id, nb.build());
        } catch (Exception ignored) { }
    }

    @SuppressWarnings("deprecation")
    private static Notification.Builder buildBuilder(Context ctx, String channelId,
            String baseCh, boolean sound, boolean vibration) {
        if (Build.VERSION.SDK_INT >= 26) {
            return new Notification.Builder(ctx, channelId);
        }
        Notification.Builder nb = new Notification.Builder(ctx);
        int defaults = 0;
        if (sound) defaults |= Notification.DEFAULT_SOUND;
        if (vibration) defaults |= Notification.DEFAULT_VIBRATE;
        nb.setDefaults(defaults);
        nb.setPriority(Notification.PRIORITY_HIGH);
        return nb;
    }

    private static Bitmap largeIcon(Context ctx) {
        Bitmap cached = cachedLargeIcon;
        if (cached != null && !cached.isRecycled()) return cached;
        try {
            Drawable d = ctx.getResources().getDrawable(
                    R.mipmap.ic_launcher, null);
            if (d == null) return null;
            int size = 192;
            Bitmap bmp = Bitmap.createBitmap(size, size,
                    Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bmp);
            d.setBounds(0, 0, size, size);
            d.draw(canvas);
            cachedLargeIcon = bmp;
            return bmp;
        } catch (Exception e) {
            return null;
        }
    }
}
