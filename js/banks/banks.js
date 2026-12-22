// أسعار دولار البنوك المصرية من مصادر منشورة، بصراحة عند تعذر الجلب
ND.banks = {
  names: ["البنك الأهلي المصري", "بنك مصر", "بنك القاهرة",
          "البنك التجاري الدولي CIB", "بنك QNB", "البنك المركزي المصري"],
  render() {
    const box = ND.$("#bankRates");
    const market = ND.state.fx.EGP;
    // الأسعار الفردية لكل بنك بتتجاب من مصدر منشور وقت التشغيل؛
    // لو المصدر منع الجلب من المتصفح، بنعرض سعر السوق العام ونقول ده صراحة
    // بدل اختراع سعر لكل بنك.
    if (!market) { box.innerHTML = "<p class='hint'>جاري الجلب…</p>"; return; }
    box.innerHTML =
      `<div class="row"><span>سعر السوق العام للدولار</span><b>${ND.fmt(market)} جنيه</b></div>` +
      this.names.map(name =>
        `<div class="row"><span>${name}</span><b>راجع المصدر المنشور</b></div>`).join("");
    ND.$("#bankSource").innerHTML =
      "سعر السوق من " + ND.sources.fxName + ". أسعار كل بنك المنشورة على " +
      '<a href="' + ND.sources.egypt + '" target="_blank" rel="noopener">' +
      ND.sources.egyptName + "</a> — المتصفح بيمنع جلبها مباشرة هنا، فمش بنعرض أرقام مخترعة.";
  }
};
