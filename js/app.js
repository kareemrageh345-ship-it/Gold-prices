// بداية التطبيق: التنقل بين الصفحات، شرائح العيار والعملة، حالة الاتصال
(function () {
  // شاشة بداية قصيرة
  setTimeout(() => ND.$("#splash").classList.add("hide"), 1150);

  // التنقل السفلي
  ND.$$(".nav-btn").forEach(btn => btn.addEventListener("click", () => {
    ND.$$(".nav-btn").forEach(b => b.classList.toggle("active", b === btn));
    ND.$$(".page").forEach(p =>
      p.classList.toggle("active", p.id === "page-" + btn.dataset.page));
    window.scrollTo({ top: 0, behavior: "smooth" });
  }));

  // تبديل العيار والعملة فوري من الأرقام الموجودة، من غير أي جلب أو لاج
  ND.$$(".karat-chip").forEach(chip => chip.addEventListener("click", () => {
    ND.state.karat = Number(chip.dataset.karat);
    ND.$$(".karat-chip").forEach(c => c.classList.toggle("active", c === chip));
    ND.render.home();
  }));
  ND.$$(".currency-chip").forEach(chip => chip.addEventListener("click", () => {
    ND.state.currency = chip.dataset.currency;
    ND.$$(".currency-chip").forEach(c => c.classList.toggle("active", c === chip));
    ND.render.home();
  }));
  ND.$$(".range-chip").forEach(chip => chip.addEventListener("click", () => {
    ND.state.range = Number(chip.dataset.range);
    ND.$$(".range-chip").forEach(c => c.classList.toggle("active", c === chip));
    ND.chart.history();
  }));

  // LIVE / OFFLINE حسب الاتصال
  function connection() {
    const on = navigator.onLine;
    ND.state.online = on;
    ND.$("#livePill").classList.toggle("offline", !on);
    ND.$("#liveText").textContent = on ? "LIVE مباشر" : "OFFLINE";
    if (on) ND.tick.once();
  }
  window.addEventListener("online", connection);
  window.addEventListener("offline", connection);
  connection();

  // تهيئة كل وحدة من ملفها
  ND.settings.init();
  ND.calc.init();
  ND.fair.init();
  ND.vault.init();
  ND.backup.init();
  ND.alerts.init();
  ND.share.init();
  ND.qr.init();
  ND.spread.init();
  ND.goal.init();
  ND.news.init();
  ND.banks.render();
  ND.tick.start();
})();
