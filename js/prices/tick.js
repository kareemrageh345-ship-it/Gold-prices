// التحديث اللحظي: فحص مستمر طول ما الصفحة مفتوحة والنت شغال
// ملحوظة صريحة: الفحص كل ثانية، لكن رقم المصدر نفسه ممكن يثبت عشرات الثواني
// لو السوق هادي — الحركة المعروضة حركة سوق حقيقية بس، من غير حركة مصطنعة.
ND.tick = {
  timer: null, busy: false, lastFxAt: 0,
  async once() {
    if (this.busy || !navigator.onLine) return;
    this.busy = true;
    try {
      // الصرف بيتراجع كل دقيقة بس، والذهب كل ثانية
      const needFx = Date.now() - this.lastFxAt > 60000;
      const [gold, fx] = await Promise.allSettled([
        ND.api.metal("XAU"), needFx ? ND.api.fx() : Promise.resolve(null)]);
      if (needFx) this.lastFxAt = Date.now();
      if (gold.status === "fulfilled" && gold.value) {
        ND.state.prevOunce = ND.state.ounce;
        ND.state.ounce = gold.value.price;
        ND.state.sourceUpdatedAt = gold.value.updatedAt || new Date();
        ND.state.ticks.push({ at: Date.now(), price: gold.value.price });
        if (ND.state.ticks.length > 180) ND.state.ticks.shift();
      }
      if (fx.status === "fulfilled" && fx.value) ND.state.fx = fx.value.rates;
      ND.render.home();
      ND.chart.live();
      ND.alerts.check();
      if (ND.vault) ND.vault.render();
      if (ND.calc) ND.calc.render();
      if (ND.fair) ND.fair.render();
      if (ND.spread) ND.spread.render();
      if (ND.goal) ND.goal.render();
    } finally { this.busy = false; }
  },
  // بيانات أبطأ: معادن أخرى وتاريخ وسعر صاغة — كل كام دقيقة
  async slow() {
    if (!navigator.onLine) return;
    const [ag, pt, pd, hist, quote] = await Promise.allSettled([
      ND.api.metal("XAG"), ND.api.metal("XPT"), ND.api.metal("XPD"),
      ND.api.history(), ND.api.egyptQuote()
    ]);
    if (ag.status === "fulfilled" && ag.value) ND.state.metals.XAG = ag.value;
    if (pt.status === "fulfilled" && pt.value) ND.state.metals.XPT = pt.value;
    if (pd.status === "fulfilled" && pd.value) ND.state.metals.XPD = pd.value;
    if (hist.status === "fulfilled" && hist.value) ND.state.history = hist.value;
    ND.state.egyptQuote =
      (quote.status === "fulfilled" && quote.value) ? quote.value : ND.state.egyptQuote;
    ND.render.home(); ND.render.egyptQuote();
    ND.chart.history(); ND.heat.render(); ND.heat.highLow();
    ND.banks.render();
    if (ND.spread) ND.spread.render();
  },
  start() {
    this.once(); this.slow();
    this.timer = setInterval(() => this.once(), 1000);
    setInterval(() => this.slow(), 5 * 60 * 1000);
    // ساعة وعدّاد عمر آخر تحديث من المصدر — بيوروا إن الفحص شغال
    setInterval(() => {
      ND.$("#clock").textContent =
        new Date().toLocaleTimeString("ar-EG", { hour12: false });
      const at = ND.state.sourceUpdatedAt;
      if (at) {
        const sec = Math.max(0, Math.round((Date.now() - new Date(at)) / 1000));
        ND.$("#sourceAge").textContent = "آخر تحديث من المصدر من " + sec + " ثانية";
      }
    }, 1000);
  }
};
