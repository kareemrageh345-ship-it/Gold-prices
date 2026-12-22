// الإعدادات: اللغة وصوت التنبيه والاهتزاز ونص الخصوصية
ND.settings = {
  init() {
    const lang = ND.store.get("lang", "ar");
    ND.$("#langSelect").value = lang;
    ND.i18n.apply(lang);
    ND.$("#privacyText").innerHTML = ND.privacyHTML[lang] || ND.privacyHTML.ar;
    ND.$("#langSelect").addEventListener("change", e => {
      ND.i18n.apply(e.target.value);
      ND.$("#privacyText").innerHTML = ND.privacyHTML[e.target.value];
    });
    const sound = ND.$("#soundToggle"), vibrate = ND.$("#vibrateToggle");
    sound.checked = ND.store.get("sound", true);
    vibrate.checked = ND.store.get("vibrate", true);
    sound.addEventListener("change", () => ND.store.set("sound", sound.checked));
    vibrate.addEventListener("change", () => ND.store.set("vibrate", vibrate.checked));
  }
};
