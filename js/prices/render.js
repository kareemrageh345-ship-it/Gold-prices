// عرض الأسعار في الرئيسية: أونصة وجرام وعملات وسبائك ومعادن وشريط متحرك
ND.render = {
  // رقم كبير بينزلق للسعر الجديد وبيومض أخضر أو أحمر حسب الحركة
  animated(el, value, prefix, suffix) {
    if (!el || value == null) return;
    const from = Number(el.dataset.value || value);
    el.dataset.value = value;
    const start = performance.now(), dur = 450;
    const step = now => {
      const t = Math.min(1, (now - start) / dur);
      const v = from + (value - from) * t;
      el.textContent = (prefix || "") + ND.fmt(v) + (suffix || "");
      if (t < 1) requestAnimationFrame(step);
    };
    requestAnimationFrame(step);
    if (value > from) { el.classList.remove("flash-down"); el.classList.add("flash-up"); }
    if (value < from) { el.classList.remove("flash-up"); el.classList.add("flash-down"); }
  },
  home() {
    const s = ND.state;
    if (s.ounce) {
      this.animated(ND.$("#ouncePrice"), s.ounce, "$");
      // حركة اليوم من آخر إغلاق تاريخي
      const last = s.history[s.history.length - 1];
      if (last) {
        const diff = s.ounce - last.close, pct = diff / last.close * 100;
        const el = ND.$("#dayChange");
        el.textContent = (diff >= 0 ? "▲ " : "▼ ") + ND.fmt(Math.abs(diff)) +
          " (" + ND.fmt(Math.abs(pct)) + "%) اليوم";
        el.className = diff >= 0 ? "up" : "down";
        ND.$("#dayRange").textContent =
          "الأدنى $" + ND.fmt(last.low || last.close) + " · الأعلى $" + ND.fmt(last.high || last.close);
      }
      if (s.prevOunce && s.prevOunce !== s.ounce) {
        const d = s.ounce - s.prevOunce;
        const badge = ND.$("#lastMove");
        badge.textContent = "آخر حركة " + (d > 0 ? "▲" : "▼") + " $" + ND.fmt(Math.abs(d));
        badge.className = "badge " + (d > 0 ? "up" : "down");
      }
    }
    // الجرام بالعيار والعملة المختارين — التبديل فوري من غير أي جلب
    const gram = ND.gramIn(s.karat, s.currency);
    ND.$("#gramLabel").textContent =
      "جرام " + s.karat + " — محسوب لحظيًا من الأونصة";
    this.animated(ND.$("#gramPrice"), gram, s.currency === "USD" ? "$" : "",
      s.currency === "EGP" ? " جنيه" : "");
    if (s.fx.EGP) ND.$("#fxNote").textContent =
      "سعر الدولار: " + ND.fmt(s.fx.EGP) + " جنيه — المصدر: " + ND.sources.fxName;
    this.coinsBars(); this.metals(); this.ticker(); this.summary();
    ND.gulf.render();
  },
  coinsBars() {
    const g21 = ND.gramEGP(21), g24 = ND.gramEGP(24);
    if (!g21) return;
    const tile = (icon, name, value) =>
      `<div class="tile"><div class="icon">${icon}</div>${name}<b>${ND.fmt(value, 0)} جنيه</b></div>`;
    ND.$("#coinsBars").innerHTML =
      tile("🪙", "جنيه دهب (8 جم 21)", g21 * 8) +
      tile("🪙", "نص جنيه", g21 * 4) +
      tile("🪙", "ربع جنيه", g21 * 2) +
      tile("▬", "سبيكة 1 جم 24", g24) +
      tile("▬", "سبيكة 5 جم", g24 * 5) +
      tile("▬", "سبيكة 10 جم", g24 * 10) +
      tile("▬", "سبيكة 20 جم", g24 * 20) +
      tile("▬", "سبيكة 50 جم", g24 * 50);
  },
  metals() {
    const m = ND.state.metals;
    const row = (name, v) => v
      ? `<div class="row"><span>${name}</span><b>$${ND.fmt(v.price)}</b></div>` : "";
    let html = row("الفضة (أونصة)", m.XAG) + row("البلاتين (أونصة)", m.XPT) +
               row("البلاديوم (أونصة)", m.XPD);
    if (ND.state.ounce && m.XAG)
      html += `<div class="row"><span>نسبة الذهب للفضة</span><b>${ND.fmt(ND.state.ounce / m.XAG.price, 1)}</b></div>`;
    ND.$("#metals").innerHTML = html || "<p class='hint'>جاري الجلب…</p>";
  },
  ticker() {
    const s = ND.state, parts = [];
    if (s.ounce) parts.push("الأونصة $" + ND.fmt(s.ounce));
    [24, 21, 18].forEach(k => {
      const v = ND.gramEGP(k);
      if (v) parts.push("عيار " + k + " " + ND.fmt(v, 0) + " جنيه");
    });
    if (s.fx.EGP) parts.push("الدولار " + ND.fmt(s.fx.EGP) + " جنيه");
    if (s.metals.XAG) parts.push("الفضة $" + ND.fmt(s.metals.XAG.price));
    const line = parts.join(" ✦ ");
    ND.$("#ticker").innerHTML = "<span>" + ND.esc(line) + "</span><span>" + ND.esc(line) + "</span>";
  },
  // ملخص «الذهب النهاردة» بجملة واحدة من أرقام حقيقية
  summaryText() {
    const s = ND.state, g21 = ND.gramEGP(21);
    if (!s.ounce || !g21) return "";
    const last = s.history[s.history.length - 1];
    let move = "";
    if (last) {
      const pct = (s.ounce - last.close) / last.close * 100;
      move = pct >= 0 ? "مرتفعة " + ND.fmt(pct) + "%" : "منخفضة " + ND.fmt(Math.abs(pct)) + "%";
    }
    return "نبض الدهب | الذهب النهاردة: الأونصة $" + ND.fmt(s.ounce) +
      (move ? " (" + move + " اليوم)" : "") +
      "، وجرام 21 محسوب لحظيًا " + ND.fmt(g21, 0) + " جنيه" +
      (s.egyptQuote ? "، وسعر الصاغة المنشور " + ND.fmt(s.egyptQuote.price, 0) + " جنيه" : "") + ".";
  },
  summary() {
    const t = this.summaryText();
    if (t) ND.$("#dailySummary").textContent = t;
  },
  egyptQuote() {
    const q = ND.state.egyptQuote;
    if (q) {
      ND.$("#egyptQuote").textContent = ND.fmt(q.price, 0) + " جنيه";
      ND.$("#egyptQuoteSource").textContent =
        "المصدر: " + q.source + " — اتجاب " + ND.fmtTime(q.at) +
        ". سعر منشور، مختلف عن المحسوب لحظيًا وعن سعر المحل النهائي.";
    } else {
      ND.$("#egyptQuote").textContent = "غير متاح حاليًا";
      ND.$("#egyptQuoteSource").textContent =
        "تعذّر جلب سعر الصاغة المنشور من مصدره دلوقتي، والمحسوب لحظيًا فوق شغال. مش بنعرض رقم مخترع.";
    }
  }
};
