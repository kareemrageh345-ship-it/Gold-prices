// تنبيهات الأسعار والحركة الكبيرة: صوت واهتزاز طول ما الصفحة مفتوحة
ND.alerts = {
  items: ND.store.get("alerts", []),
  bigMovePct: ND.store.get("bigMovePct", 0),
  lastBigMoveAt: 0,
  save() { ND.store.set("alerts", this.items); },
  // صوت تنبيه خفيف متولد داخل التطبيق، من غير ملفات خارجية
  ping() {
    if (!ND.store.get("sound", true)) return;
    try {
      const ctx = new (window.AudioContext || window.webkitAudioContext)();
      const osc = ctx.createOscillator(), gain = ctx.createGain();
      osc.frequency.value = 880; gain.gain.value = 0.08;
      osc.connect(gain); gain.connect(ctx.destination);
      osc.start(); osc.stop(ctx.currentTime + 0.25);
    } catch (e) { /* المتصفح منع الصوت */ }
    if (ND.store.get("vibrate", true) && navigator.vibrate) navigator.vibrate([120, 60, 120]);
  },
  priceOf(alert) {
    return alert.karat === "ounce"
      ? (alert.currency === "USD" ? ND.state.ounce
         : ND.state.ounce && ND.state.fx.EGP ? ND.state.ounce * ND.state.fx.EGP : null)
      : ND.gramIn(Number(alert.karat), alert.currency);
  },
  check() {
    this.items.forEach(alert => {
      const price = this.priceOf(alert);
      if (!price) return;
      const hit = (alert.min && price <= alert.min) || (alert.max && price >= alert.max);
      if (hit && !alert.fired) {
        alert.fired = true; this.save(); this.renderList();
        this.ping();
        ND.toast("🔔 تنبيه سعر: وصل " + ND.fmt(price) +
          (alert.currency === "EGP" ? " جنيه" : " دولار"));
      }
      if (!hit) alert.fired = false;
    });
    this.checkBigMove();
  },
  // حركة آخر ساعة من حركات الجلسة المسجلة
  hourMovePct() {
    const ticks = ND.state.ticks;
    if (ticks.length < 2) return null;
    const hourAgo = Date.now() - 3600 * 1000;
    const first = ticks.find(t => t.at >= hourAgo) || ticks[0];
    const last = ticks[ticks.length - 1];
    return (last.price - first.price) / first.price * 100;
  },
  checkBigMove() {
    const pct = this.hourMovePct();
    ND.$("#hourMove").textContent = "حركة آخر ساعة: " +
      (pct == null ? "—" : ND.fmt(pct) + "%");
    if (this.bigMovePct && pct != null && Math.abs(pct) >= this.bigMovePct &&
        Date.now() - this.lastBigMoveAt > 3600 * 1000) {
      this.lastBigMoveAt = Date.now();
      this.ping();
      ND.toast("⚡ حركة كبيرة: الذهب اتحرك " + ND.fmt(pct) + "% في ساعة");
    }
  },
  renderList() {
    ND.$("#alertsList").innerHTML = this.items.map((a, i) => `
      <div class="card"><div class="row">
        <span>${a.karat === "ounce" ? "الأونصة" : "عيار " + a.karat}
          ${a.min ? "· تحت " + ND.fmt(a.min) : ""} ${a.max ? "· فوق " + ND.fmt(a.max) : ""}
          (${a.currency === "EGP" ? "جنيه" : "دولار"}) ${a.fired ? "· اتفعّل 🔔" : ""}</span>
        <button class="btn danger" data-del-alert="${i}">حذف</button>
      </div></div>`).join("") || "<p class='hint'>مفيش تنبيهات لسه.</p>";
    ND.$$("[data-del-alert]").forEach(el => el.addEventListener("click", () => {
      this.items.splice(Number(el.dataset.delAlert), 1); this.save(); this.renderList();
    }));
  },
  init() {
    ND.$("#addAlertBtn").addEventListener("click", () => {
      const min = Number(ND.$("#aMin").value) || null;
      const max = Number(ND.$("#aMax").value) || null;
      if (!min && !max) { ND.toast("اكتب حد أدنى أو أقصى"); return; }
      this.items.push({ karat: ND.$("#aKarat").value, currency: ND.$("#aCurrency").value,
        min, max, fired: false });
      this.save(); this.renderList(); ND.toast("التنبيه اتضاف ✅");
    });
    ND.$$(".bigmove-chip").forEach(chip => {
      chip.classList.toggle("active", Number(chip.dataset.pct) === this.bigMovePct);
      chip.addEventListener("click", () => {
        this.bigMovePct = Number(chip.dataset.pct);
        ND.store.set("bigMovePct", this.bigMovePct);
        ND.$$(".bigmove-chip").forEach(c => c.classList.toggle("active", c === chip));
      });
    });
    this.renderList();
  }
};
