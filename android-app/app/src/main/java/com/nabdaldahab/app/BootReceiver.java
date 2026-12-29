package com.nabdaldahab.app;

// بعد إعادة تشغيل الفون أو تحديث التطبيق: إعادة جدولة فحص الأسعار
// الخلفي لو فيه تنبيهات مفعّلة، من غير ما كريم يفتح التطبيق.

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            NotifyHelper.createChannels(ctx);
            PriceCheckJobService.reschedule(ctx);
        }
    }
}
