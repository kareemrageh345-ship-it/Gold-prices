// اللغات: عربي RTL افتراضيًا وإنجليزي LTR، والاختيار محفوظ محليًا
ND.i18n = {
  dict: {
    ar: { appName: "نبض الدهب", tagline: "سعر الذهب لحظة بلحظة", ounce: "الأونصة عالميًا",
          coinsBars: "العملات والسبائك", settings: "الإعدادات", language: "اللغة" },
    en: { appName: "Nabd Al-Dahab", tagline: "Gold price, moment by moment", ounce: "Global ounce",
          coinsBars: "Coins & bars", settings: "Settings", language: "Language" }
  },
  apply(lang) {
    const d = this.dict[lang] || this.dict.ar;
    document.documentElement.lang = lang;
    document.documentElement.dir = lang === "ar" ? "rtl" : "ltr";
    ND.$$("[data-i18n]").forEach(el => {
      const k = el.getAttribute("data-i18n");
      if (d[k]) el.textContent = d[k];
    });
    ND.store.set("lang", lang);
  }
};
ND.privacyHTML = {
  ar: "<p>نبض الدهب لا يطلب حسابًا ولا يجمع بيانات شخصية، ولا يعرض إعلانات ولا يتتبعك. " +
      "خزنتك وتنبيهاتك وإعداداتك محفوظة محليًا على جهازك فقط. " +
      "الاتصال الخارجي الوحيد هو جلب أسعار الذهب والصرف من مصادرها العامة.</p>",
  en: "<p>Nabd Al-Dahab needs no account, collects no personal data, shows no ads and does not track you. " +
      "Your vault, alerts and settings stay locally on your device. " +
      "The only external calls fetch gold and exchange prices from their public sources.</p>"
};
