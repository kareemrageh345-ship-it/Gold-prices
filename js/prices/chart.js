// الرسوم: رسم حي لحركة الأونصة ورسم تاريخي 30/90 يوم على canvas
ND.chart = {
  line(canvas, values, color) {
    if (!canvas || values.length < 2) return;
    const dpr = window.devicePixelRatio || 1;
    const w = canvas.clientWidth, h = canvas.clientHeight || 120;
    canvas.width = w * dpr; canvas.height = h * dpr;
    const ctx = canvas.getContext("2d");
    ctx.scale(dpr, dpr);
    const min = Math.min(...values), max = Math.max(...values), span = (max - min) || 1;
    const x = i => i / (values.length - 1) * (w - 8) + 4;
    const y = v => h - 8 - (v - min) / span * (h - 16);
    // تعبئة خفيفة تحت الخط
    ctx.beginPath();
    values.forEach((v, i) => i ? ctx.lineTo(x(i), y(v)) : ctx.moveTo(x(i), y(v)));
    ctx.strokeStyle = color || "#d4af37"; ctx.lineWidth = 2; ctx.stroke();
    ctx.lineTo(x(values.length - 1), h); ctx.lineTo(x(0), h); ctx.closePath();
    ctx.fillStyle = "rgba(212,175,55,.14)"; ctx.fill();
    // نقطة آخر سعر نابضة الشكل
    ctx.beginPath();
    ctx.arc(x(values.length - 1), y(values[values.length - 1]), 4, 0, Math.PI * 2);
    ctx.fillStyle = "#f3d27a"; ctx.fill();
  },
  live() {
    this.line(ND.$("#liveChart"), ND.state.ticks.map(t => t.price));
  },
  history() {
    const rows = ND.state.history.slice(-ND.state.range);
    this.line(ND.$("#historyChart"), rows.map(r => r.close));
  }
};
