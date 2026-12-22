// مولّد QR مكتوب في المشروع نفسه من غير أي مكتبة خارجية
// بيدعم روابط لحد 213 بايت (إصدارات 1–10، تصحيح خطأ M، وضع البايتات UTF-8)
// وبطاقة الرابط العام: لصق الرابط مرة واحدة فيظهر QR ويتنزّل صورة للمشاركة
ND.qr = (function () {
  // جداول جالوا GF(256) لتصحيح الخطأ Reed-Solomon
  const EXP = new Array(512), LOG = new Array(256);
  let x = 1;
  for (let i = 0; i < 255; i++) {
    EXP[i] = x; LOG[x] = i;
    x <<= 1; if (x & 0x100) x ^= 0x11d;
  }
  for (let i = 255; i < 512; i++) EXP[i] = EXP[i - 255];
  const mul = (a, b) => (a && b) ? EXP[LOG[a] + LOG[b]] : 0;

  // كثيرة حدود المولّد لتصحيح الخطأ
  function rsGen(n) {
    let poly = [1];
    for (let i = 0; i < n; i++) {
      const next = new Array(poly.length + 1).fill(0);
      for (let j = 0; j < poly.length; j++) {
        next[j] ^= mul(poly[j], EXP[i]);
        next[j + 1] ^= poly[j];
      }
      poly = next;
    }
    return poly;
  }
  function rsEncode(data, n) {
    const gen = rsGen(n), res = new Array(n).fill(0);
    for (const byte of data) {
      const factor = byte ^ res.shift(); res.push(0);
      for (let i = 0; i < n; i++) res[i] ^= mul(gen[n - 1 - i], factor);
    }
    return res;
  }

  // مواصفات الإصدارات 1–10 لتصحيح M: [كلمات تصحيح لكل كتلة، [[عدد الكتل، كلمات بيانات الكتلة]...]]
  const SPECS = [
    null,
    [10, [[1, 16]]], [16, [[1, 28]]], [26, [[1, 44]]], [18, [[2, 32]]],
    [24, [[2, 43]]], [16, [[4, 27]]], [18, [[4, 31]]],
    [22, [[2, 38], [2, 39]]], [22, [[3, 36], [2, 37]]],
    [26, [[4, 43], [1, 44]]]
  ];
  const ALIGN = [null, [], [6, 18], [6, 22], [6, 26], [6, 30], [6, 34],
    [6, 22, 38], [6, 24, 42], [6, 26, 46], [6, 28, 50]];
  // بتات معلومات الإصدار للإصدارات 7–10
  const VERSION_BITS = { 7: 0x07c94, 8: 0x085bc, 9: 0x09a99, 10: 0x0a4d3 };

  function dataCapacity(version) {
    return SPECS[version][1].reduce((s, g) => s + g[0] * g[1], 0);
  }

  // تحويل النص لبايتات UTF-8 وتجهيز كلمات البيانات مع الحشو
  function encodeData(bytes, version) {
    const bits = [];
    const push = (val, len) => { for (let i = len - 1; i >= 0; i--) bits.push((val >>> i) & 1); };
    push(0b0100, 4);                              // وضع البايتات
    push(bytes.length, version >= 10 ? 16 : 8);   // طول البيانات
    bytes.forEach(b => push(b, 8));
    const cap = dataCapacity(version) * 8;
    push(0, Math.min(4, cap - bits.length));      // إنهاء
    while (bits.length % 8) bits.push(0);
    const words = [];
    for (let i = 0; i < bits.length; i += 8)
      words.push(parseInt(bits.slice(i, i + 8).join(""), 2));
    const pads = [0xec, 0x11];
    for (let i = 0; words.length < dataCapacity(version); i++)
      words.push(pads[i % 2]);
    return words;
  }

  // تقسيم البيانات لكتل وإضافة تصحيح الخطأ وتداخل الكل
  function interleave(words, version) {
    const [ecLen, groups] = SPECS[version];
    const blocks = []; let pos = 0;
    for (const [count, size] of groups)
      for (let i = 0; i < count; i++) {
        const data = words.slice(pos, pos + size); pos += size;
        blocks.push({ data, ec: rsEncode(data, ecLen) });
      }
    const out = [];
    const maxData = Math.max(...blocks.map(b => b.data.length));
    for (let i = 0; i < maxData; i++)
      blocks.forEach(b => { if (i < b.data.length) out.push(b.data[i]); });
    for (let i = 0; i < ecLen; i++)
      blocks.forEach(b => out.push(b.ec[i]));
    return out;
  }

  // بناء مصفوفة QR: الأنماط الثابتة ثم البيانات بقناع ثابت رقم 0
  function matrix(text) {
    const bytes = Array.from(new TextEncoder().encode(text));
    let version = 0;
    for (let v = 1; v <= 10; v++) {
      const need = 4 + (v >= 10 ? 16 : 8) + bytes.length * 8;
      if (need <= dataCapacity(v) * 8) { version = v; break; }
    }
    if (!version) return null; // الرابط أطول من سعة المولّد
    const size = version * 4 + 17;
    const mod = Array.from({ length: size }, () => new Array(size).fill(null));
    const set = (r, c, v) => { if (r >= 0 && r < size && c >= 0 && c < size) mod[r][c] = v; };

    // مربعات المواضع الثلاثة مع الفواصل
    const finder = (r0, c0) => {
      for (let dr = -1; dr <= 7; dr++) for (let dc = -1; dc <= 7; dc++) {
        const edge = dr === 0 || dr === 6 || dc === 0 || dc === 6;
        const core = dr >= 2 && dr <= 4 && dc >= 2 && dc <= 4;
        const inside = dr >= 0 && dr <= 6 && dc >= 0 && dc <= 6;
        set(r0 + dr, c0 + dc, inside && (edge || core) ? 1 : 0);
      }
    };
    finder(0, 0); finder(0, size - 7); finder(size - 7, 0);
    // خطوط التوقيت
    for (let i = 8; i < size - 8; i++) {
      if (mod[6][i] === null) mod[6][i] = i % 2 === 0 ? 1 : 0;
      if (mod[i][6] === null) mod[i][6] = i % 2 === 0 ? 1 : 0;
    }
    // مربعات المحاذاة
    for (const r of ALIGN[version]) for (const c of ALIGN[version]) {
      // بنتخطى بس اللي فوق مربعات المواضع، واللي على خطوط التوقيت بيترسم عادي
      const onFinder = (r <= 8 && c <= 8) || (r <= 8 && c >= size - 9) ||
        (r >= size - 9 && c <= 8);
      if (onFinder) continue;
      for (let dr = -2; dr <= 2; dr++) for (let dc = -2; dc <= 2; dc++)
        set(r + dr, c + dc, Math.max(Math.abs(dr), Math.abs(dc)) !== 1 ? 1 : 0);
    }
    // حجز أماكن معلومات الشكل والوحدة الداكنة
    for (let i = 0; i < 9; i++) {
      if (mod[8][i] === null) mod[8][i] = 0;
      if (mod[i][8] === null) mod[i][8] = 0;
    }
    for (let i = 0; i < 8; i++) {
      if (mod[8][size - 1 - i] === null) mod[8][size - 1 - i] = 0;
      if (mod[size - 1 - i][8] === null) mod[size - 1 - i][8] = 0;
    }
    mod[size - 8][8] = 1; // الوحدة الداكنة الثابتة
    // معلومات الإصدار من 7 وطالع
    if (version >= 7) {
      const bits = VERSION_BITS[version];
      for (let i = 0; i < 18; i++) {
        const bit = (bits >>> i) & 1;
        mod[Math.floor(i / 3)][size - 11 + (i % 3)] = bit;
        mod[size - 11 + (i % 3)][Math.floor(i / 3)] = bit;
      }
    }

    // وضع البيانات متعرجة من تحت يمين، وقناع 0: (صف+عمود) زوجي ينعكس
    const words = interleave(encodeData(bytes, version), version);
    const bits = [];
    words.forEach(w => { for (let i = 7; i >= 0; i--) bits.push((w >>> i) & 1); });
    let bi = 0, upward = true;
    for (let col = size - 1; col > 0; col -= 2) {
      if (col === 6) col = 5; // تخطي عمود التوقيت
      for (let n = 0; n < size; n++) {
        const row = upward ? size - 1 - n : n;
        for (const c of [col, col - 1]) {
          if (mod[row][c] !== null) continue;
          let bit = bi < bits.length ? bits[bi++] : 0;
          if ((row + c) % 2 === 0) bit ^= 1;
          mod[row][c] = bit;
        }
      }
      upward = !upward;
    }

    // معلومات الشكل: تصحيح M (00) وقناع 0، مع BCH وقناع الشكل الثابت
    let fmt = 0; const fmtData = 0b00000;
    let rem = fmtData;
    for (let i = 0; i < 10; i++) rem = (rem << 1) ^ (((rem >>> 9) & 1) ? 0x537 : 0);
    fmt = ((fmtData << 10) | (rem & 0x3ff)) ^ 0x5412;
    const fmtBit = i => (fmt >>> (14 - i)) & 1; // بتات الشكل بتتحط من الأعلى للأدنى
    for (let i = 0; i <= 5; i++) mod[8][i] = fmtBit(i);
    mod[8][7] = fmtBit(6); mod[8][8] = fmtBit(7); mod[7][8] = fmtBit(8);
    for (let i = 9; i < 15; i++) mod[14 - i][8] = fmtBit(i);
    for (let i = 0; i < 7; i++) mod[size - 1 - i][8] = fmtBit(i);
    for (let i = 7; i < 15; i++) mod[8][size - 15 + i] = fmtBit(i);
    mod[size - 8][8] = 1;
    return mod;
  }

  // رسم QR على كانفس بهوية التطبيق: زمردي على دهبي فاتح وإطار
  function draw(canvas, text, withBrand) {
    const mod = matrix(text);
    if (!mod) return false;
    const n = mod.length, quiet = 4, scale = 12;
    const qrSize = (n + quiet * 2) * scale;
    canvas.width = qrSize;
    canvas.height = withBrand ? qrSize + 190 : qrSize;
    const ctx = canvas.getContext("2d");
    ctx.fillStyle = "#06231c"; ctx.fillRect(0, 0, canvas.width, canvas.height);
    ctx.fillStyle = "#fdf6dd";
    ctx.fillRect(18, 18, qrSize - 36, qrSize - 36);
    ctx.fillStyle = "#06231c";
    const cell = (qrSize - 36) / (n + quiet * 2);
    for (let r = 0; r < n; r++) for (let c = 0; c < n; c++)
      if (mod[r][c]) ctx.fillRect(18 + (c + quiet) * cell, 18 + (r + quiet) * cell,
        Math.ceil(cell), Math.ceil(cell));
    if (withBrand) {
      ctx.textAlign = "center";
      ctx.fillStyle = "#f3d27a"; ctx.font = "bold 64px Tahoma, Arial";
      ctx.fillText("نبض الدهب", canvas.width / 2, qrSize + 78);
      ctx.fillStyle = "#b9c9bf"; ctx.font = "34px Tahoma, Arial";
      ctx.fillText("سعر الذهب لحظة بلحظة — امسح وافتح", canvas.width / 2, qrSize + 140);
    }
    return true;
  }

  // بطاقة الرابط العام في الإعدادات
  function init() {
    const input = ND.$("#publicUrl"), canvas = ND.$("#qrCanvas");
    if (!input || !canvas) return;
    const render = () => {
      const url = input.value.trim();
      ND.store.set("publicUrl", url);
      const ok = url && draw(canvas, url, true);
      canvas.style.display = ok ? "block" : "none";
      ND.$("#qrNote").textContent = !url
        ? "الصق الرابط العام مرة واحدة وهيظهر QR فورًا ويتحفظ على جهازك."
        : ok ? "امسح الكود أو نزّل الصورة وشاركها."
             : "الرابط أطول من سعة مولّد QR في المشروع (213 بايت) — استخدم رابط أقصر.";
    };
    input.value = ND.store.get("publicUrl", "");
    input.addEventListener("input", render);
    render();
    ND.$("#qrDownloadBtn").addEventListener("click", () => {
      if (canvas.style.display === "none") { ND.toast("الصق الرابط العام الأول"); return; }
      const a = document.createElement("a");
      a.href = canvas.toDataURL("image/png");
      a.download = "nabd-al-dahab-qr.png";
      a.click();
      ND.toast("صورة QR اتنزلت ✅");
    });
    ND.$("#qrCopyBtn").addEventListener("click", async () => {
      const url = input.value.trim();
      if (!url) { ND.toast("الصق الرابط العام الأول"); return; }
      try { await navigator.clipboard.writeText(url); ND.toast("الرابط اتنسخ ✅"); }
      catch (e) { ND.toast(url); }
    });
  }

  return { matrix, draw, init };
})();
