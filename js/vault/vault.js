// خزنتي: ممتلكات الذهب محليًا، قيمتها الحالية وربحها وزكاتها
ND.vault = {
  items: ND.store.get("holdings", []),
  save() { ND.store.set("holdings", this.items); },
  karatOf(item) { return item.type === "bar" ? 24 : item.type === "coin" ? 21 : Number(item.type); },
  valueOf(item) {
    const gram = ND.gramEGP(this.karatOf(item));
    return gram ? gram * item.weight : null;
  },
  render() {
    const box = ND.$("#holdings");
    let totalValue = 0, totalPaid = 0, pureGrams = 0;
    box.innerHTML = this.items.map((item, i) => {
      const value = this.valueOf(item);
      if (!item.sold) {
        if (value) totalValue += value;
        totalPaid += Number(item.paid) || 0;
        pureGrams += item.weight * this.karatOf(item) / 24;
      }
      const profit = value != null ? value - (Number(item.paid) || 0) : null;
      return `<div class="card holding">
        <div class="row"><span>${ND.esc(item.type === "bar" ? "سبيكة" : item.type === "coin" ? "عملة" : "عيار " + item.type)}
          — ${item.weight} جم ${item.sold ? "(اتباعت)" : ""}</span>
          <b>${value != null ? ND.fmt(value, 0) + " جنيه" : "—"}</b></div>
        <p class="source-note">اشتريتها بـ${ND.fmt(item.paid, 0)} جنيه ${item.date ? "في " + ND.esc(item.date) : ""}
          ${item.place ? "· " + ND.esc(item.place) : ""}
          ${profit != null && !item.sold ? "· الربح/الخسارة " + ND.fmt(profit, 0) + " جنيه" : ""}
          ${item.sold ? "· اتباعت بـ" + ND.fmt(item.soldPrice, 0) + " في " + ND.esc(item.soldDate || "") : ""}</p>
        ${item.photo ? `<img src="${item.photo}" alt="صورة الإيصال">` : ""}
        <div class="btn-row">
          ${item.sold ? "" : `<button class="btn" data-sell="${i}">علامة اتباعت</button>`}
          <button class="btn danger" data-del="${i}">حذف</button>
        </div></div>`;
    }).join("") || "<p class='hint'>خزنتك فاضية، ضيف أول قطعة فوق.</p>";
    // الملخص والزكاة: النصاب 85 جرام عيار 24 والزكاة 2.5%
    const zakat = pureGrams >= 85 ? totalValue * 0.025 : 0;
    ND.$("#vaultSummary").innerHTML =
      `<div class="row"><span>القيمة الحالية</span><b>${ND.fmt(totalValue, 0)} جنيه</b></div>
       <div class="row"><span>إجمالي الشراء</span><b>${ND.fmt(totalPaid, 0)} جنيه</b></div>
       <div class="row"><span>الربح/الخسارة</span>
         <b class="${totalValue - totalPaid >= 0 ? "up" : "down"}">${ND.fmt(totalValue - totalPaid, 0)} جنيه</b></div>
       <div class="row"><span>ذهب خالص مكافئ</span><b>${ND.fmt(pureGrams, 1)} جم / 85</b></div>
       <div class="row"><span>زكاة الذهب</span><b>${zakat ? ND.fmt(zakat, 0) + " جنيه" : "لم تبلغ النصاب"}</b></div>`;
    ND.$("#nisabBar").style.width = Math.min(100, pureGrams / 85 * 100) + "%";
    ND.$$("[data-del]").forEach(el => el.addEventListener("click", () => {
      this.items.splice(Number(el.dataset.del), 1); this.save(); this.render();
    }));
    ND.$$("[data-sell]").forEach(el => el.addEventListener("click", () => {
      const price = prompt("اتباعت بكام؟ (جنيه)");
      if (!price) return;
      const item = this.items[Number(el.dataset.sell)];
      item.sold = true; item.soldPrice = Number(price);
      item.soldDate = new Date().toISOString().slice(0, 10);
      this.save(); this.render();
    }));
  },
  init() {
    ND.$("#addHoldingBtn").addEventListener("click", () => {
      const weight = Number(ND.$("#vWeight").value);
      if (!weight) { ND.toast("اكتب الوزن الأول"); return; }
      const item = {
        type: ND.$("#vType").value, weight,
        paid: Number(ND.$("#vPaid").value) || 0,
        date: ND.$("#vDate").value, place: ND.$("#vPlace").value.trim(),
        photo: null, sold: false
      };
      const file = ND.$("#vPhoto").files[0];
      const finish = () => { this.items.push(item); this.save(); this.render(); ND.toast("اتحفظت في خزنتك ✅"); };
      if (file) { // الصورة بتتحفظ محليًا على الجهاز بس
        const reader = new FileReader();
        reader.onload = () => { item.photo = reader.result; finish(); };
        reader.readAsDataURL(file);
      } else finish();
    });
    this.render();
  }
};
