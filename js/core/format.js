// تنسيق الأرقام والتواريخ وحسابات الذهب الأساسية
ND.OUNCE_GRAMS = 31.1034768; // جرامات الأونصة التروي
ND.fmt = function (n, digits) {
  if (n == null || !isFinite(n)) return "—";
  return n.toLocaleString("en-US", {
    minimumFractionDigits: digits == null ? 2 : digits,
    maximumFractionDigits: digits == null ? 2 : digits
  });
};
ND.fmtTime = function (d) {
  return d ? new Date(d).toLocaleTimeString("ar-EG", { hour: "2-digit", minute: "2-digit" }) : "—";
};
// سعر جرام عيار معين بالدولار من سعر الأونصة
ND.gramUSD = function (karat) {
  if (!ND.state.ounce) return null;
  return ND.state.ounce / ND.OUNCE_GRAMS * (karat / 24);
};
// سعر الجرام بالجنيه المصري بسعر صرف الدولار الحالي
ND.gramEGP = function (karat) {
  const usd = ND.gramUSD(karat), egp = ND.state.fx.EGP;
  return (usd && egp) ? usd * egp : null;
};
// سعر الجرام بالعملة المختارة في الواجهة
ND.gramIn = function (karat, currency) {
  return currency === "USD" ? ND.gramUSD(karat) : ND.gramEGP(karat);
};
ND.esc = function (s) {
  return String(s == null ? "" : s).replace(/[&<>"']/g, c =>
    ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
};
