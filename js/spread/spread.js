// سعر الشراء والبيع وفرق الصاغة: تقديري للاسترشاد وبيتحرك مع السعر اللحظي
// الأساس: سعر صاغة مصر المنشور لجرام 21 لو متاح، وإلا المحسوب لحظيًا من الأونصة.
// سعر بيع المحل = الأساس، وسعر شرائه أقل بفرق صاغة تقديري 1% من الأساس.
ND.spread = {
  RATE: 0.01, // فرق الصاغة التقديري: 1% من سعر الجرام
  // حساب البيع والشراء والفرق لعيار معين من أساس جرام 21
  calc(base21, karat) {
    if (!base21) return null;
    const sell = base21 * karat / 21;
    const spread = sell * this.RATE;
    return { sell, buy: sell - spread, spread };
  },
  // الأساس الحالي ووصفه بصراحة: منشور ولا محسوب
  base() {
    if (ND.state.egyptQuote) return {
      price: ND.state.egyptQuote.price,
      note: "الأساس: سعر الصاغة المنشور لجرام 21 من " +
        ND.state.egyptQuote.source + "."
    };
    const computed = ND.gramEGP(21);
    return computed ? {
      price: computed,
      note: "الأساس: جرام 21 المحسوب لحظيًا من الأونصة (سعر الصاغة المنشور غير متاح حاليًا)."
    } : null;
  },
  render() {
    const box = ND.$("#spreadRows");
    if (!box) return;
    const base = this.base();
    if (!base) {
      box.innerHTML = "<p class='hint'>استنى السعر اللحظي الأول…</p>";
      return;
    }
    box.innerHTML = [24, 21, 18].map(karat => {
      const c = this.calc(base.price, karat);
      return "<div class='row'><span>عيار " + karat + "</span><b>" +
        "بيع " + ND.fmt(c.sell, 0) + " · شراء " + ND.fmt(c.buy, 0) +
        " · فرق " + ND.fmt(c.spread, 0) + " جنيه</b></div>";
    }).join("");
    ND.$("#spreadNote").textContent = base.note +
      " فرق الصاغة تقديري 1% للاسترشاد بس، وكل محل له سياسته،" +
      " وسعر الشراء النهائي من غير مصنعية وبيختلف حسب حالة القطعة.";
  },
  init() { this.render(); }
};
