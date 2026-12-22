// تقويم حرارة الأسعار: أيام الشهر ملونة حسب إغلاق كل يوم عن اللي قبله
ND.heat = {
  render() {
    const box = ND.$("#heatCalendar");
    const rows = ND.state.history.slice(-31);
    if (!rows.length) { box.innerHTML = "<p class='hint'>بيانات التاريخ غير متاحة حاليًا.</p>"; return; }
    box.innerHTML = rows.map((r, i) => {
      const prev = i ? rows[i - 1].close : r.close;
      const cls = r.close > prev ? "up-day" : r.close < prev ? "down-day" : "";
      const day = r.date.slice(8, 10);
      return `<div class="${cls}" title="${r.date}: $${ND.fmt(r.close)}" data-date="${r.date}" data-close="${r.close}">${day}</div>`;
    }).join("");
    // الضغط على يوم بيوري سعره
    ND.$$(".heat div").forEach(el => el.addEventListener("click", () =>
      ND.toast(el.dataset.date + " — إغلاق الأونصة $" + ND.fmt(Number(el.dataset.close)))));
  },
  // أعلى وأدنى: اليوم والأسبوع والشهر والسنة من الإغلاقات الحقيقية
  highLow() {
    const rows = ND.state.history;
    if (!rows.length) return;
    const span = n => {
      const part = rows.slice(-n);
      return { hi: Math.max(...part.map(r => r.high || r.close)),
               lo: Math.min(...part.map(r => r.low || r.close)) };
    };
    const item = (label, n) => {
      const s = span(n);
      return `<div class="row"><span>${label}</span><b>$${ND.fmt(s.lo)} – $${ND.fmt(s.hi)}</b></div>`;
    };
    ND.$("#highLow").innerHTML =
      item("اليوم", 1) + item("الأسبوع", 7) + item("الشهر", 30) + item("السنة", 365);
  }
};
