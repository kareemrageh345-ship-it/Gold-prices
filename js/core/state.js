// الحالة العامة للتطبيق: مكان واحد للأرقام الحالية واختيارات المستخدم
window.ND = window.ND || {};
ND.state = {
  karat: 21,               // العيار المختار في الرئيسية
  currency: "EGP",         // عملة العرض: جنيه أو دولار
  range: 30,               // مدى الرسم البياني بالأيام
  ounce: null,             // سعر الأونصة بالدولار
  prevOunce: null,         // السعر اللي قبله لوميض الحركة
  metals: {},              // فضة وبلاتين وبلاديوم
  fx: {},                  // أسعار الصرف مقابل الدولار
  egyptQuote: null,        // سعر صاغة مصر المنشور لجرام 21
  history: [],             // إغلاقات يومية حقيقية [{date, close}]
  ticks: [],               // حركات الأونصة أثناء الجلسة للرسم الحي
  sourceUpdatedAt: null,   // وقت آخر تحديث من المصدر
  online: navigator.onLine
};
// اختصارات DOM صغيرة
ND.$ = (s, el) => (el || document).querySelector(s);
ND.$$ = (s, el) => Array.from((el || document).querySelectorAll(s));
// تنبيه صغير أسفل الشاشة
ND.toast = function (msg) {
  const t = ND.$("#toast");
  t.textContent = msg;
  t.classList.add("show");
  clearTimeout(ND._toastTimer);
  ND._toastTimer = setTimeout(() => t.classList.remove("show"), 2600);
};
