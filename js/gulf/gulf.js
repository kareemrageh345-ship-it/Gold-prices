// أسعار الخليج: جرام 21 و24 بعملات الدول الست، محسوبة من الأونصة والصرف
ND.gulf = {
  countries: [
    ["AED", "الإمارات", "درهم"], ["SAR", "السعودية", "ريال"],
    ["KWD", "الكويت", "دينار"], ["QAR", "قطر", "ريال"],
    ["OMR", "عُمان", "ريال"], ["BHD", "البحرين", "دينار"]
  ],
  render() {
    const box = ND.$("#gulfPrices");
    if (!ND.state.ounce || !Object.keys(ND.state.fx).length) {
      box.innerHTML = "<p class='hint'>جاري الجلب…</p>"; return;
    }
    box.innerHTML = this.countries.map(([code, name, unit]) => {
      const rate = ND.state.fx[code];
      if (!rate) return "";
      const g21 = ND.gramUSD(21) * rate, g24 = ND.gramUSD(24) * rate;
      return `<div class="row"><span>${name} (${unit})</span>
        <b>21: ${ND.fmt(g21)} · 24: ${ND.fmt(g24)}</b></div>`;
    }).join("");
  }
};
