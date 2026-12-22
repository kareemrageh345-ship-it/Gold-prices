// التخزين المحلي: كل بيانات المستخدم على جهازه بس، من غير حسابات
ND.store = {
  get(key, fallback) {
    try {
      const raw = localStorage.getItem("nabd_" + key);
      return raw ? JSON.parse(raw) : fallback;
    } catch (e) { return fallback; }
  },
  set(key, value) {
    try { localStorage.setItem("nabd_" + key, JSON.stringify(value)); } catch (e) { /* مساحة ممتلئة */ }
  }
};
