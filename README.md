# نبض الدهب — سعر الذهب لحظة بلحظة

تطبيق ويب لمتابعة سعر الذهب: الأونصة عالميًا لحظيًا، وجرام 21 في مصر
(سعر الصاغة المنشور بمصدره ووقته، مفرّق بوضوح عن المحسوب لحظيًا من الأونصة)،
وأسعار الخليج، وحاسبة مصنعية ودمغة، وفحص سعر عادل، و«خزنتي» مع زكاة الذهب،
وتنبيهات أسعار، وأسعار دولار البنوك المصرية.

الهوية: زمردي غامق ودهبي، شعار قلب دهبي فيه خط نبض، نقطة LIVE حمرا نابضة
وOFFLINE لما النت يقطع. عربي RTL وإنجليزي. من غير حسابات ولا إعلانات ولا تتبع،
وبيانات المستخدم محلية على جهازه.

## التشغيل

المشروع HTML/CSS/JavaScript خالص من غير أي اعتماديات أو خطوة بناء:

- افتح `index.html` في المتصفح مباشرة، أو
- شغّل خادمًا محليًا بسيطًا: `python3 -m http.server 8000` ثم افتح `http://localhost:8000`

الأسعار بتتجاب وقت التشغيل من مصادرها، فمحتاج اتصال بالإنترنت للأرقام الحية.

## خريطة الملفات — كل ملف له اختصاص واحد

```
index.html                  هيكل الصفحات كلها (الرئيسية، الحاسبة، خزنتي، التنبيهات، البنوك، الإعدادات)
css/
  base.css                  الألوان والخطوط وإعادة الضبط
  layout.css                الهيدر والصفحات والتنقل السفلي
  components.css            البطاقات والأزرار والشرائح والصفوف
  animations.css            النبض واللمعان وشريط الأسعار وشاشة البداية
  responsive.css            مقاسات الفون والشاشات الأكبر
js/
  app.js                    بداية التطبيق: التنقل والشرائح وحالة الاتصال
  core/state.js             الحالة العامة وتنبيهات الواجهة الصغيرة
  core/storage.js           التخزين المحلي على الجهاز
  core/format.js            تنسيق الأرقام وحسابات الجرام
  i18n/i18n.js              العربي والإنجليزي ونص الخصوصية
  prices/sources.js         عناوين مصادر البيانات وأسماؤها
  prices/api.js             جلب البيانات من كل مصدر
  prices/tick.js            التحديث اللحظي والفحص المستمر
  prices/render.js          عرض الأسعار والعملات والسبائك والمعادن والملخص
  prices/chart.js           الرسم الحي والرسم التاريخي
  heat-calendar/heat.js     تقويم حرارة الأسعار وأعلى/أدنى
  gulf/gulf.js              أسعار جرام 21 و24 في دول الخليج الست
  calculator/making.js      حاسبة المصنعية والدمغة والضريبة
  fair-check/fair.js        فحص السعر العادل ومقارنة العروض
  vault/vault.js            خزنتي: الممتلكات والقيمة والزكاة
  vault/backup.js           النسخة الاحتياطية المشفرة بكلمة مرور
  alerts/alerts.js          تنبيهات الأسعار والحركة الكبيرة
  banks/banks.js            أسعار دولار البنوك المصرية
  share/share.js            مشاركة السعر كصورة أو نسخ الملخص
  settings/settings.js      اللغة والصوت والاهتزاز
icons/
  icon-512.png / icon-192.png   أيقونة التطبيق (قلب دهبي وخط نبض)
  icon.svg                      نسخة SVG نصية من الأيقونة
  icon-192-data-uri.txt         الأيقونة كـdata URI نصي (لرفعها كنص)
assets/                         الأيقونة الأصلية المولّدة
```

## مصادر البيانات

| البيانات | المصدر |
|---|---|
| الذهب والفضة والبلاتين والبلاديوم لحظيًا | gold-api.com |
| سعر صاغة مصر المنشور وأسعار البنوك | مصادر مصرية منشورة (egy.gold) بمصدرها ووقتها |
| أسعار صرف الخليج والجنيه | open.er-api.com |
| إغلاقات الأونصة التاريخية | stooq.com |

كل رقم معروض بمصدره، والمحسوب لحظيًا مفرّق بوضوح عن المنشور.

## حدود صريحة

- الفحص مستمر كل ثانية طول ما الصفحة مفتوحة والنت شغال، لكن رقم المصدر نفسه
  ممكن يثبت عشرات الثواني لو السوق هادي. الحركة المعروضة حركة سوق حقيقية بس،
  من غير أي حركة مصطنعة.
- سعر الصاغة المنشور بيتراجع من مصدره كل كام دقيقة، مش تداول لحظي.
  لو المتصفح منع جلبه (CORS) الواجهة بتقول إنه غير متاح بدل عرض رقم مخترع.
- أسعار كل بنك على حدة منشورة على مصدرها؛ لو تعذّر جلبها مباشرة بيظهر
  سعر السوق العام وبيتقال ده صراحة.
- التنبيهات بتشتغل بصوت واهتزاز طول ما الصفحة مفتوحة، مش إشعارات والتطبيق مقفول.
- الأسعار للاسترشاد، وسعر المحل النهائي بيختلف حسب المصنعية والدمغة وسياسة كل محل.
- زكاة الذهب محسوبة على نصاب 85 جرام عيار 24 بنسبة 2.5%، والحساب تقريبي.

## الخصوصية والحقوق

- [PRIVACY.md](PRIVACY.md) — سياسة الخصوصية عربي/إنجليزي.
- [LICENSE](LICENSE) — حقوق الكود والتصميم © 2026 Karim Rageh.

---

# Nabd Al-Dahab — Gold price, moment by moment

A web app tracking the global gold ounce live, Egypt's published 21-karat
gram price (with source and time, clearly separated from the live computed
gram), Gulf gram prices, a making-charge calculator, a fair-price checker,
a personal gold vault with zakat, price alerts, and Egyptian bank USD rates.
Dark emerald and gold identity, Arabic RTL and English, no accounts, no ads,
no tracking; user data stays on the device.

Run it by opening `index.html` or serving the folder statically
(`python3 -m http.server 8000`). Prices are fetched at runtime from
gold-api.com, open.er-api.com, stooq.com and published Egyptian sources.
See the Arabic section above for the file map and honest limits.
