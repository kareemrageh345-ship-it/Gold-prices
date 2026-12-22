// مصادر البيانات الحقيقية: كل مصدر باسمه، والأسعار بتتجاب وقت التشغيل
ND.sources = {
  // أسعار المعادن لحظيًا: ذهب وفضة وبلاتين وبلاديوم
  metal: symbol => "https://api.gold-api.com/price/" + symbol,
  metalName: "gold-api.com",
  // أسعار صرف العملات مقابل الدولار
  fx: "https://open.er-api.com/v6/latest/USD",
  fxName: "open.er-api.com",
  // إغلاقات يومية تاريخية للأونصة
  history: "https://stooq.com/q/d/l/?s=xauusd&i=d",
  historyName: "stooq.com",
  // سعر صاغة مصر المنشور وأسعار البنوك: مصادر مصرية منشورة
  egypt: "https://egy.gold/",
  egyptName: "egy.gold"
};
