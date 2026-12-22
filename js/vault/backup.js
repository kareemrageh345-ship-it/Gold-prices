// نسخة خزنتي الاحتياطية المشفرة: AES-256-GCM بمفتاح من كلمة مرور المستخدم
ND.backup = {
  async key(pass, salt) {
    const base = await crypto.subtle.importKey("raw",
      new TextEncoder().encode(pass), "PBKDF2", false, ["deriveKey"]);
    return crypto.subtle.deriveKey(
      { name: "PBKDF2", salt, iterations: 150000, hash: "SHA-256" },
      base, { name: "AES-GCM", length: 256 }, false, ["encrypt", "decrypt"]);
  },
  b64: buf => btoa(String.fromCharCode(...new Uint8Array(buf))),
  unb64: s => Uint8Array.from(atob(s), c => c.charCodeAt(0)),
  async export() {
    const pass = ND.$("#backupPass").value;
    if (!pass) { ND.toast("اكتب كلمة مرور النسخة الأول"); return; }
    const salt = crypto.getRandomValues(new Uint8Array(16));
    const iv = crypto.getRandomValues(new Uint8Array(12));
    // الصور مش بتتضمن في النسخة، وده موضّح في الواجهة
    const data = ND.vault.items.map(({ photo, ...rest }) => rest);
    const cipher = await crypto.subtle.encrypt({ name: "AES-GCM", iv },
      await this.key(pass, salt), new TextEncoder().encode(JSON.stringify(data)));
    const blob = new Blob([JSON.stringify({
      app: "nabd-al-dahab", salt: this.b64(salt), iv: this.b64(iv), data: this.b64(cipher)
    })], { type: "application/json" });
    const a = document.createElement("a");
    a.href = URL.createObjectURL(blob);
    a.download = "nabd-vault-backup.json";
    a.click();
    ND.toast("النسخة المشفرة اتنزلت ✅");
  },
  async import(file) {
    const pass = ND.$("#backupPass").value;
    if (!pass) { ND.toast("اكتب كلمة مرور النسخة الأول"); return; }
    try {
      const pack = JSON.parse(await file.text());
      const plain = await crypto.subtle.decrypt(
        { name: "AES-GCM", iv: this.unb64(pack.iv) },
        await this.key(pass, this.unb64(pack.salt)), this.unb64(pack.data));
      ND.vault.items = JSON.parse(new TextDecoder().decode(plain));
      ND.vault.save(); ND.vault.render();
      ND.toast("النسخة اتسترجعت ✅");
    } catch (e) { ND.toast("كلمة المرور غلط أو الملف مش سليم"); }
  },
  init() {
    ND.$("#exportBtn").addEventListener("click", () => this.export());
    ND.$("#importFile").addEventListener("change", e => {
      if (e.target.files[0]) this.import(e.target.files[0]);
    });
  }
};
