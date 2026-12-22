// أخبار الذهب: عناوين حقيقية من RSS أخبار جوجل بالعربي
// المتصفح بيمنع جلب RSS جوجل مباشرة (CORS)، فالجلب بيعدي على وسيط عام
// (allorigins) من غير مفاتيح. لو فشل أي مصدر، الواجهة بتقول «غير متاح حاليًا»
// بصراحة وبتحط رابط البحث الأصلي، من غير اختراع عناوين.
ND.news = {
  feedUrl: "https://news.google.com/rss/search?q=" +
    encodeURIComponent("سعر الذهب") + "&hl=ar&gl=EG&ceid=EG:ar",
  searchUrl: "https://news.google.com/search?q=" +
    encodeURIComponent("سعر الذهب") + "&hl=ar&gl=EG&ceid=EG:ar",
  items: [],
  // جلب الخلاصة وتحويلها لعناوين: عنوان ومصدر ووقت ورابط أصلي
  async load() {
    const box = ND.$("#newsList");
    if (!box) return;
    try {
      const proxy = "https://api.allorigins.win/raw?url=" +
        encodeURIComponent(this.feedUrl);
      const r = await fetch(proxy, { cache: "no-store" });
      if (!r.ok) throw new Error(r.status);
      const xml = new DOMParser().parseFromString(await r.text(), "text/xml");
      const items = Array.from(xml.querySelectorAll("item")).slice(0, 12).map(it => ({
        title: (it.querySelector("title") || {}).textContent || "",
        link: (it.querySelector("link") || {}).textContent || "",
        source: (it.querySelector("source") || {}).textContent || "أخبار جوجل",
        at: (it.querySelector("pubDate") || {}).textContent || ""
      })).filter(x => x.title && x.link);
      if (!items.length) throw new Error("empty");
      this.items = items;
      this.render();
    } catch (e) {
      this.items = [];
      box.innerHTML =
        "<p class='hint'>أخبار الذهب غير متاحة حاليًا من المصدر.</p>" +
        "<p class='source-note'>تقدر تشوفها مباشرة من " +
        "<a href='" + this.searchUrl + "' target='_blank' rel='noopener'>بحث أخبار جوجل عن سعر الذهب</a>.</p>";
      ND.$("#newsSource").textContent =
        "المصدر: RSS أخبار جوجل (سعر الذهب) — الجلب اتمنع أو فشل دلوقتي.";
    }
  },
  // عرض العناوين بمصدرها ووقتها، والضغط بيفتح الخبر الأصلي
  render() {
    ND.$("#newsList").innerHTML = this.items.map(x => {
      const when = x.at ? new Date(x.at).toLocaleString("ar-EG",
        { day: "numeric", month: "short", hour: "2-digit", minute: "2-digit" }) : "";
      return "<a class='news-item' href='" + ND.esc(x.link) +
        "' target='_blank' rel='noopener'><b>" + ND.esc(x.title) + "</b>" +
        "<small>" + ND.esc(x.source) + (when ? " · " + when : "") + "</small></a>";
    }).join("");
    ND.$("#newsSource").textContent =
      "المصدر: RSS أخبار جوجل بالعربي عن «سعر الذهب»، والعناوين بتتحدث مع كل فتح للصفحة.";
  },
  init() {
    const btn = ND.$("#newsRefreshBtn");
    if (btn) btn.addEventListener("click", () => this.load());
    this.load();
  }
};
