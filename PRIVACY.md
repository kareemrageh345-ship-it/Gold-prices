# سياسة خصوصية «نبض الدهب»

آخر تحديث: ديسمبر 2026 (إصدار 1.8.4)

- التطبيق لا يطلب حسابًا ولا اسمًا ولا بريدًا ولا رقم هاتف.
- لا إعلانات ولا تتبع ولا تحليلات استخدام.
- «خزنتي» وتنبيهاتك وإعداداتك وصور إيصالاتك محفوظة محليًا على جهازك فقط،
  ولا تُرسل إلى أي خادم.
- النسخة الاحتياطية من خزنتك مشفرة بكلمة مرورك (AES-256-GCM مع PBKDF2 SHA-256 بـ 600,000 دورة)،
  وكلمة المرور لا تُخزن ولا نعرفها.
- الاتصال الخارجي الوحيد هو جلب أسعار الذهب والمعادن والصرف والتاريخ والتقويم الاقتصادي والأخبار
  من مصادرها العامة المسموح بها في سياسة أمان المحتوى (`connect-src`):
  - **الذهب والمعادن والأصول والتاريخ**: `api.gold-api.com`, `api.exchange.coinbase.com`, `api.kraken.com`, `data-api.binance.vision`, `api.bitget.com`, `api.gateio.ws`, `www.okx.com`, `quotes-gw.webullfintech.com`, `ts-api.cnbc.com`
  - **الصرف وأسعار البنوك والصاغة**: `getdaleelak.com`, `www.getdaleelak.com`, `isagha.com`, `open.er-api.com`, `api.exchangerate-api.com`, `api.frankfurter.dev`, `cdn.jsdelivr.net`, `latest.currency-api.pages.dev`, `pipatlas.com`
  - **التقويم الاقتصادي**: `economic-calendar.tradingview.com`, `fxtrusts.com`, `pipatlas.com`
  - **الأخبار**: `api.rss2json.com` (لـ Google News RSS), `www.bing.com`, `www.cnbc.com`, `www.skynewsarabia.com`
- قفل الخزنة برمزك وتشفيرها على جهازك؛ وفي تطبيق الأندرويد بصمتك
  تفتح القفل من غير ما الرمز يتحفظ صريحًا (`Android Keystore`)، وتُمسح بيانات البصمة
  تلقائيًا عند إزالة القفل أو مسح بيانات التطبيق، ولقطة الشاشة ممنوعة جوّه الخزنة.
- حذف بيانات التطبيق من جهازك يمسح كل ما هو محفوظ محليًا نهائيًا.

---

# Nabd Al-Dahab Privacy Policy

Last updated: December 2026 (v1.8.4)

- No account, name, email or phone number is requested.
- No ads, no tracking, no usage analytics.
- Your vault, alerts, settings and receipt photos are stored locally on
  your device only and are never sent to any server.
- Vault backups are encrypted with your password (AES-256-GCM with PBKDF2 SHA-256, 600,000 iterations);
  the password is never stored or known to us.
- The only external calls fetch gold, metals, exchange rates, historical charts, economic calendar and news
  from the public sources allowlisted in the Content Security Policy (`connect-src`):
  - **Gold, metals, assets & charts**: `api.gold-api.com`, `api.exchange.coinbase.com`, `api.kraken.com`, `data-api.binance.vision`, `api.bitget.com`, `api.gateio.ws`, `www.okx.com`, `quotes-gw.webullfintech.com`, `ts-api.cnbc.com`
  - **FX, bank & Egyptian market prices**: `getdaleelak.com`, `www.getdaleelak.com`, `isagha.com`, `open.er-api.com`, `api.exchangerate-api.com`, `api.frankfurter.dev`, `cdn.jsdelivr.net`, `latest.currency-api.pages.dev`, `pipatlas.com`
  - **Economic calendar**: `economic-calendar.tradingview.com`, `fxtrusts.com`, `pipatlas.com`
  - **News**: `api.rss2json.com` (for Google News RSS), `www.bing.com`, `www.cnbc.com`, `www.skynewsarabia.com`
- The vault is PIN-locked and encrypted on your device; in the Android
  app your fingerprint can unlock it without the PIN ever being stored
  in plain text (`Android Keystore`), biometric data is cleared when you remove the lock
  or wipe app data, and screenshots are blocked inside the vault.
- Clearing the app's data on your device permanently deletes everything
  stored locally.
