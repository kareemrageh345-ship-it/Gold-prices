// حاسبة المصنعية والدمغة: السعر النهائي وإعادة البيع وخسارة المصنعية
ND.calc = {
  render() {
    const w = Number(ND.$("#mkWeight").value) || 0;
    const karat = Number(ND.$("#mkKarat").value);
    const making = Number(ND.$("#mkMaking").value) || 0;
    const stamp = Number(ND.$("#mkStamp").value) || 0;
    const gram = ND.gramEGP(karat);
    const box = ND.$("#makingResult");
    if (!gram || !w) { box.innerHTML = "<p class='hint'>استنى السعر اللحظي…</p>"; return; }
    const gold = gram * w;
    const makingTotal = making * w;
    const vat = makingTotal * 0.14; // ضريبة 14% على المصنعية بس
    const stampTotal = stamp * w;
    const final = gold + makingTotal + vat + stampTotal;
    const resale = gold; // إعادة البيع التقديرية بقيمة الذهب نفسه
    const row = (label, v, cls) =>
      `<div class="row"><span>${label}</span><b class="${cls || ""}">${ND.fmt(v, 0)} جنيه</b></div>`;
    box.innerHTML =
      row("قيمة الذهب", gold) +
      row("المصنعية", makingTotal) +
      row("ضريبة المصنعية 14%", vat) +
      row("الدمغة", stampTotal) +
      row("السعر النهائي في المحل", final) +
      row("إعادة البيع التقديرية", resale) +
      row("خسارة المصنعية لو بعت", final - resale, "down");
  },
  init() {
    ["mkWeight", "mkKarat", "mkMaking", "mkStamp"].forEach(id =>
      ND.$("#" + id).addEventListener("input", () => this.render()));
  }
};
