// فحص السعر العادل: مقارنة لحد 4 عروض محلات والحكم على كل عرض
ND.fair = {
  offers: [{ weight: 6, karat: 21, price: "", making: 250 }],
  renderInputs() {
    ND.$("#fairOffers").innerHTML = this.offers.map((o, i) => `
      <div class="quote-box">
        <p class="label">عرض ${i + 1}</p>
        <label>الوزن بالجرام<input type="number" inputmode="decimal" min="0" step="0.01"
          value="${o.weight}" data-offer="${i}" data-field="weight"></label>
        <label>العيار<select data-offer="${i}" data-field="karat">
          ${[18, 21, 24].map(k => `<option ${k === o.karat ? "selected" : ""}>${k}</option>`).join("")}
        </select></label>
        <label>سعر المحل الكلي (جنيه)<input type="number" inputmode="decimal" min="0" step="1"
          value="${o.price}" data-offer="${i}" data-field="price" placeholder="اكتب العرض"></label>
        <label>المصنعية المعلنة للجرام<input type="number" inputmode="decimal" min="0" step="1"
          value="${o.making}" data-offer="${i}" data-field="making"></label>
        ${this.offers.length > 1 ? `<button class="btn danger" data-remove="${i}">حذف العرض</button>` : ""}
      </div>`).join("");
    ND.$$("[data-offer]").forEach(el => el.addEventListener("input", () => {
      this.offers[Number(el.dataset.offer)][el.dataset.field] = Number(el.value);
      this.render();
    }));
    ND.$$("[data-remove]").forEach(el => el.addEventListener("click", () => {
      this.offers.splice(Number(el.dataset.remove), 1);
      this.renderInputs(); this.render();
    }));
  },
  render() {
    const box = ND.$("#fairResult");
    const rows = this.offers.map((o, i) => {
      const gram = ND.gramEGP(o.karat);
      if (!gram || !o.weight || !o.price) return "";
      // السعر العادل: ذهب + مصنعية + ضريبة مصنعية + دمغة تقريبية 10 للجرام
      const fair = gram * o.weight + o.making * o.weight * 1.14 + 10 * o.weight;
      const diff = o.price - fair, pct = diff / fair * 100;
      const implied = (o.price - gram * o.weight - 10 * o.weight) / (o.weight * 1.14);
      const verdict = Math.abs(pct) <= 2 ? "سعر عادل ✅"
        : pct > 0 ? "غالي ⚠️" : "أرخص من العادل 👀";
      return `<div class="row"><span>عرض ${i + 1}: ${verdict}<br>
        <small>العادل ${ND.fmt(fair, 0)} · مصنعية ضمنية ${ND.fmt(implied, 0)}/جم</small></span>
        <b class="${diff > 0 ? "down" : "up"}">${diff > 0 ? "+" : ""}${ND.fmt(diff, 0)} (${ND.fmt(pct, 1)}%)</b></div>`;
    }).join("");
    box.innerHTML = rows || "<p class='hint'>اكتب سعر عرض واحد على الأقل.</p>";
  },
  init() {
    this.renderInputs();
    ND.$("#addOfferBtn").addEventListener("click", () => {
      if (this.offers.length >= 4) { ND.toast("أقصى مقارنة 4 عروض"); return; }
      this.offers.push({ weight: 6, karat: 21, price: "", making: 250 });
      this.renderInputs(); this.render();
    });
  }
};
