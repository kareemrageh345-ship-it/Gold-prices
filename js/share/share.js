// مشاركة السعر: صورة بهوية التطبيق وأيقونته، أو نسخ الملخص
ND.share = {
  async image() {
    const s = ND.state, g21 = ND.gramEGP(21);
    if (!s.ounce || !g21) { ND.toast("استنى السعر اللحظي الأول"); return; }
    const c = document.createElement("canvas");
    c.width = 1080; c.height = 1080;
    const ctx = c.getContext("2d");
    const grad = ctx.createLinearGradient(0, 0, 0, 1080);
    grad.addColorStop(0, "#0a3328"); grad.addColorStop(1, "#06231c");
    ctx.fillStyle = grad; ctx.fillRect(0, 0, 1080, 1080);
    ctx.strokeStyle = "#d4af37"; ctx.lineWidth = 6;
    ctx.strokeRect(36, 36, 1008, 1008);
    // أيقونة التطبيق على الصورة
    await new Promise(resolve => {
      const img = new Image();
      img.onload = () => { ctx.drawImage(img, 390, 90, 300, 300); resolve(); };
      img.onerror = resolve;
      img.src = "icons/icon-512.png";
    });
    ctx.textAlign = "center"; ctx.fillStyle = "#f3d27a";
    ctx.font = "bold 92px Tahoma, Arial";
    ctx.fillText("نبض الدهب", 540, 500);
    ctx.fillStyle = "#f7f2df"; ctx.font = "52px Tahoma, Arial";
    ctx.fillText("سعر الذهب لحظة بلحظة", 540, 575);
    ctx.font = "bold 76px Tahoma, Arial"; ctx.fillStyle = "#d4af37";
    ctx.fillText("الأونصة $" + ND.fmt(s.ounce), 540, 730);
    ctx.fillText("جرام 21: " + ND.fmt(g21, 0) + " جنيه", 540, 840);
    ctx.font = "40px Tahoma, Arial"; ctx.fillStyle = "#b9c9bf";
    ctx.fillText(new Date().toLocaleString("ar-EG"), 540, 960);
    c.toBlob(async blob => {
      const file = new File([blob], "nabd-al-dahab.png", { type: "image/png" });
      if (navigator.canShare && navigator.canShare({ files: [file] })) {
        try { await navigator.share({ files: [file], title: "نبض الدهب" }); return; }
        catch (e) { /* المستخدم لغى المشاركة */ return; }
      }
      const a = document.createElement("a");
      a.href = URL.createObjectURL(blob);
      a.download = "nabd-al-dahab.png";
      a.click();
      ND.toast("الصورة اتنزلت، شاركها من جهازك ✅");
    }, "image/png");
  },
  init() {
    ND.$("#shareImageBtn").addEventListener("click", () => this.image());
    ND.$("#copySummaryBtn").addEventListener("click", async () => {
      const text = ND.render.summaryText();
      if (!text) { ND.toast("استنى السعر اللحظي الأول"); return; }
      try { await navigator.clipboard.writeText(text); ND.toast("الملخص اتنسخ ✅"); }
      catch (e) { ND.toast(text); }
    });
  }
};
