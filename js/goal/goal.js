// هدف ادخار بالجرام: هدف وخطة شهرية وشريط تقدم، محفوظ محليًا على الجهاز
ND.goal = {
  data: ND.store.get("goal", { target: 50, karat: 21, saved: 0, months: 12 }),
  save() { ND.store.set("goal", this.data); },
  // حسابات الخطة: المتبقي والشهري بالجرام والجنيه وتاريخ الوصول
  calc(gramPrice) {
    const d = this.data;
    const remaining = Math.max(0, d.target - d.saved);
    const monthlyGrams = d.months > 0 ? remaining / d.months : remaining;
    const done = new Date();
    done.setMonth(done.getMonth() + (remaining > 0 ? d.months : 0));
    return {
      remaining,
      monthlyGrams,
      monthlyCost: gramPrice ? monthlyGrams * gramPrice : null,
      totalCost: gramPrice ? remaining * gramPrice : null,
      percent: d.target > 0 ? Math.min(100, d.saved / d.target * 100) : 0,
      doneAt: done
    };
  },
  render() {
    const box = ND.$("#goalResult");
    if (!box) return;
    const d = this.data;
    const gram = ND.gramEGP(d.karat);
    const c = this.calc(gram);
    ND.$("#goalBar").style.width = c.percent + "%";
    box.innerHTML =
      "<div class='row'><span>تقدمك</span><b>" + ND.fmt(d.saved, 1) + " / " +
        ND.fmt(d.target, 1) + " جرام (" + ND.fmt(c.percent, 0) + "%)</b></div>" +
      "<div class='row'><span>المتبقي</span><b>" + ND.fmt(c.remaining, 2) + " جرام</b></div>" +
      "<div class='row'><span>كل شهر</span><b>" + ND.fmt(c.monthlyGrams, 2) + " جرام" +
        (c.monthlyCost != null ? " ≈ " + ND.fmt(c.monthlyCost, 0) + " جنيه" : "") + "</b></div>" +
      "<div class='row'><span>تكلفة المتبقي بسعر النهاردة</span><b>" +
        (c.totalCost != null ? ND.fmt(c.totalCost, 0) + " جنيه" : "استنى السعر اللحظي") + "</b></div>" +
      "<div class='row'><span>توصل لهدفك</span><b>" +
        (c.remaining === 0 ? "وصلت 🎉" :
          c.doneAt.toLocaleDateString("ar-EG", { month: "long", year: "numeric" })) +
        "</b></div>";
  },
  init() {
    const fields = { goalTarget: "target", goalSaved: "saved", goalMonths: "months" };
    Object.keys(fields).forEach(id => {
      const el = ND.$("#" + id);
      el.value = this.data[fields[id]];
      el.addEventListener("input", () => {
        this.data[fields[id]] = Math.max(0, Number(el.value) || 0);
        this.save(); this.render();
      });
    });
    const karat = ND.$("#goalKarat");
    karat.value = String(this.data.karat);
    karat.addEventListener("change", () => {
      this.data.karat = Number(karat.value);
      this.save(); this.render();
    });
    // زر يجيب اللي معاك من خزنتك (ذهب خالص مكافئ) كنقطة بداية
    ND.$("#goalFromVaultBtn").addEventListener("click", () => {
      if (!ND.vault) return;
      const pure = ND.vault.items.filter(i => !i.sold)
        .reduce((s, i) => s + i.weight * ND.vault.karatOf(i) / 24, 0);
      this.data.saved = Math.round(pure * 24 / this.data.karat * 100) / 100;
      ND.$("#goalSaved").value = this.data.saved;
      this.save(); this.render();
      ND.toast("اتحسب اللي في خزنتك ✅");
    });
    this.render();
  }
};
