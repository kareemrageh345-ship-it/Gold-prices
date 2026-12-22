// الإعدادات: اللغة والمظهر (ليلي/نهاري/حسب الجهاز) وحجم الخط والصوت والاهتزاز
ND.settings = {
  // تطبيق المظهر فورًا بتغيير متغيرات الألوان بس، من غير إعادة بناء أو لاج
  applyTheme(choice) {
    const dark = choice === "dark" ||
      (choice === "auto" && window.matchMedia("(prefers-color-scheme: dark)").matches);
    document.documentElement.dataset.theme = dark ? "dark" : "light";
    const meta = document.querySelector("meta[name='theme-color']");
    if (meta) meta.content = dark ? "#06231c" : "#f7f1de";
  },
  // حجم الخط: بيكبر خط الصفحة كله بنسب ثابتة
  applyFontSize(choice) {
    const sizes = { normal: "16px", large: "18px", xlarge: "20px" };
    document.documentElement.style.fontSize = sizes[choice] || sizes.normal;
  },
  init() {
    const lang = ND.store.get("lang", "ar");
    ND.$("#langSelect").value = lang;
    ND.i18n.apply(lang);
    ND.$("#privacyText").innerHTML = ND.privacyHTML[lang] || ND.privacyHTML.ar;
    ND.$("#langSelect").addEventListener("change", e => {
      ND.i18n.apply(e.target.value);
      ND.$("#privacyText").innerHTML = ND.privacyHTML[e.target.value];
    });

    // المظهر وحجم الخط محفوظين محليًا وبيتطبقوا من أول فتح (سكربت صغير في head)
    const theme = ND.$("#themeSelect"), font = ND.$("#fontSelect");
    theme.value = ND.store.get("theme", "auto");
    font.value = ND.store.get("fontSize", "normal");
    this.applyTheme(theme.value);
    this.applyFontSize(font.value);
    theme.addEventListener("change", () => {
      ND.store.set("theme", theme.value);
      this.applyTheme(theme.value);
    });
    font.addEventListener("change", () => {
      ND.store.set("fontSize", font.value);
      this.applyFontSize(font.value);
    });
    // لو الاختيار «حسب الجهاز» والجهاز بدّل مظهره، نبدّل معاه فورًا
    window.matchMedia("(prefers-color-scheme: dark)")
      .addEventListener("change", () => {
        if (theme.value === "auto") this.applyTheme("auto");
      });

    const sound = ND.$("#soundToggle"), vibrate = ND.$("#vibrateToggle");
    sound.checked = ND.store.get("sound", true);
    vibrate.checked = ND.store.get("vibrate", true);
    sound.addEventListener("change", () => ND.store.set("sound", sound.checked));
    vibrate.addEventListener("change", () => ND.store.set("vibrate", vibrate.checked));
  }
};
