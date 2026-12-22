// جلب البيانات من المصادر: كل دالة مسؤولة عن مصدر واحد وبترجع null عند الفشل
ND.api = {
  async json(url) {
    const r = await fetch(url, { cache: "no-store" });
    if (!r.ok) throw new Error(r.status);
    return r.json();
  },
  // سعر معدن واحد لحظيًا (XAU ذهب، XAG فضة، XPT بلاتين، XPD بلاديوم)
  async metal(symbol) {
    const d = await this.json(ND.sources.metal(symbol));
    const price = d.price != null ? d.price : d.Price;
    if (!price) return null;
    return { price: Number(price), updatedAt: d.updatedAt || d.timestamp || null };
  },
  // أسعار الصرف مقابل الدولار
  async fx() {
    const d = await this.json(ND.sources.fx);
    return d && d.rates ? { rates: d.rates, updatedAt: d.time_last_update_utc || null } : null;
  },
  // إغلاقات يومية للأونصة من ملف CSV منشور
  async history() {
    const r = await fetch(ND.sources.history, { cache: "no-store" });
    if (!r.ok) return null;
    const lines = (await r.text()).trim().split("\n").slice(1);
    const rows = lines.map(l => {
      const p = l.split(",");
      return { date: p[0], close: Number(p[4]), high: Number(p[2]), low: Number(p[3]) };
    }).filter(x => x.date && x.close > 0);
    return rows.length ? rows : null;
  },
  // سعر صاغة مصر المنشور لجرام 21 من صفحة مصدر مصري منشور
  // ملحوظة صريحة: لو المتصفح منع الجلب (CORS) أو تغيّر شكل الصفحة، بنرجع null
  // والواجهة بتقول إن السعر المنشور غير متاح حاليًا بدل اختراع رقم.
  async egyptQuote() {
    const r = await fetch(ND.sources.egypt, { cache: "no-store" });
    if (!r.ok) return null;
    const text = (await r.text()).replace(/<[^>]+>/g, " ");
    // بندور على رقم معقول لجرام 21 جنب كلمة عيار 21
    const m = text.match(/عيار\s*21[^0-9]{0,60}([0-9][0-9,\.]{3,})/);
    if (!m) return null;
    const price = Number(m[1].replace(/,/g, ""));
    return (price > 1000 && price < 30000)
      ? { price, source: ND.sources.egyptName, at: new Date() } : null;
  }
};
