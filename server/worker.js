/**
 * Studio Jana API (Cloudflare Worker + D1)
 *
 * Semua API key (Nexabot, Gemini) disimpan di server sahaja. App user hanya pegang token
 * aktivasi. Setiap jana video/gambar ditolak koin (atau dikira dalam had harian pakej unlimited).
 *
 * Badan permintaan besar (gambar base64) TIDAK di-parse — terus dialirkan ke penyedia
 * supaya kekal dalam had CPU pelan percuma.
 */

const NX = "https://nexabot.id";
const GEMINI = "https://generativelanguage.googleapis.com/v1beta/models/";
const DAY = 86400000;

const json = (o, status = 200) =>
  new Response(JSON.stringify(o), { status, headers: { "content-type": "application/json" } });
const err = (status, error, extra = {}) => json({ ok: false, error, ...extra }, status);

// Hari ikut waktu Malaysia (UTC+8) untuk had harian
const today = () => new Date(Date.now() + 8 * 3600000).toISOString().slice(0, 10);

function rand(n) {
  const a = new Uint8Array(n);
  crypto.getRandomValues(a);
  return [...a].map((b) => b.toString(16).padStart(2, "0")).join("");
}

function newCode() {
  const chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
  const a = new Uint8Array(8);
  crypto.getRandomValues(a);
  const s = [...a].map((b) => chars[b % chars.length]).join("");
  return `SJ-${s.slice(0, 4)}-${s.slice(4)}`;
}

async function sha256(s) {
  const h = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(s));
  return [...new Uint8Array(h)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

// ---------- tetapan ----------

const DEFAULTS = {
  cost_omni: "1",
  cost_veo: "1",
  cost_image: "1",
  cost_image_ref: "2",
  prompt_model: "gemini-3.1-flash-lite",
  telegram: "",
  whatsapp: "",
  // Earn (roda)
  spin_limit: "3",      // pusingan sehari
  earn_links: "",       // satu pautan setiap baris (Shopee / TikTok / laman web)
  earn_wait: "15",      // saat minimum di pautan sebelum boleh tuntut
  p_one: "45",          // % peluang dapat 1 koin (selebihnya 0)
  p_five: "25",         // % peluang dapat 5 koin pada hari ke-5 berturut-turut
  signup_coins: "0",    // koin percuma untuk akaun baru
  // Bayaran
  ty_key: "", ty_cat: "", ty_sandbox: "0", ty_qr: "1", ty_fee_customer: "0", ty_email: "", ty_on: "0",
  tng_on: "0",
  // Produk hot (Scrapier TikTok Shop)
  nxs_key: "", hot_provider: "scrapier", rank_on: "0",
  rank_categories: "Furniture|Furniture|katil,almari,meja,rak buku,sofa\nFurniture > Indoor Furniture|Indoor Furniture|almari,kabinet,sofa,katil\nFurniture > Beds|Beds|katil,rangka katil,katil besi\nFurniture > Tables & Desks|Tables & Desks|meja,meja makan,meja belajar\nFurniture > Chairs|Chairs|kerusi,kerusi makan,kerusi lipat\nFurniture > Shelves & Racks|Shelves & Racks|rak,rak kasut,rak dapur\nHome Supplies|Home Supplies|kotak simpanan,rak simpanan,penyangkut baju,bakul\nHome Supplies > Home Organizers|Home Organizers|kotak simpanan,bekas simpanan,penyangkut baju\nHome Supplies > Bathroom Supplies|Bathroom Supplies|rak bilik air,aksesori bilik air,tikar bilik air\nHome Supplies > Home Decor|Home Decor|hiasan rumah,bunga hiasan,jam dinding\nHome Supplies > Household Cleaning|Household Cleaning|mop,penyapu,pencuci\nKitchenware|Kitchenware|periuk,kuali,bekas makanan,pisau dapur\nKitchenware > Cookware|Cookware|periuk,kuali,periuk tekanan\nKitchenware > Kitchen Utensils & Gadgets|Kitchen Utensils & Gadgets|senduk,pisau dapur,pemotong sayur\nKitchenware > Tableware|Tableware|pinggan,mangkuk,set pinggan\nKitchenware > Drinkware|Drinkware|botol air,tumbler,cawan\nTextiles & Soft Furnishings|Textiles & Soft Furnishings|cadar,sarung sofa,langsir,toto,bantal\nTextiles & Soft Furnishings > Bedding|Bedding|cadar,selimut,comforter,toto\nTextiles & Soft Furnishings > Curtains|Curtains|langsir,curtain\nTextiles & Soft Furnishings > Cushions & Pillows|Cushions & Pillows|bantal,sarung kusyen,bantal peluk\nTextiles & Soft Furnishings > Sofa Covers|Sofa Covers|sarung sofa,cover sofa\nHousehold Appliances|Household Appliances|air fryer,blender,vacuum,kipas\nHousehold Appliances > Kitchen Appliances|Kitchen Appliances|air fryer,blender,periuk nasi,ketuhar\nHousehold Appliances > Cleaning Appliances|Cleaning Appliances|vacuum,robot vacuum,steam mop\nHousehold Appliances > Fans & Cooling|Fans & Cooling|kipas,air cooler\nHome Improvement|Home Improvement|lampu,mentol,alat pertukangan\nHome Improvement > Lighting|Lighting|lampu,lampu led,mentol\nHome Improvement > Tools & Hardware|Tools & Hardware|alat pertukangan,gerudi,spanar\nBeauty & Personal Care|Beauty & Personal Care|skincare,makeup,serum\nBeauty & Personal Care > Makeup|Makeup|lipstik,bedak,foundation\nBeauty & Personal Care > Skincare|Skincare|serum,pencuci muka,sunscreen\nBeauty & Personal Care > Hair Care|Hair Care|syampu,minyak rambut,hair serum\nBeauty & Personal Care > Fragrance|Fragrance|minyak wangi,perfume\nBeauty & Personal Care > Bath & Body Care|Bath & Body Care|sabun mandi,losyen badan,body wash\nWomenswear & Underwear|Womenswear & Underwear|baju wanita,seluar wanita,dress\nWomenswear & Underwear > Women's Tops|Women's Tops|blouse,baju wanita,t shirt wanita\nWomenswear & Underwear > Women's Bottoms|Women's Bottoms|seluar wanita,skirt,palazzo\nWomenswear & Underwear > Dresses|Dresses|dress,jubah\nWomenswear & Underwear > Women's Underwear|Women's Underwear|bra,seluar dalam wanita\nWomenswear & Underwear > Sleepwear|Sleepwear|baju tidur,pyjamas\nMuslim Fashion|Muslim Fashion|tudung,baju kurung,baju melayu,telekung\nMuslim Fashion > Hijabs|Hijabs|tudung,bawal,shawl,tudung sarung\nMuslim Fashion > Women's Islamic Clothing|Women's Islamic Clothing|baju kurung,jubah,kurung moden\nMuslim Fashion > Men's Islamic Clothing|Men's Islamic Clothing|baju melayu,jubah lelaki,kurta\nMuslim Fashion > Prayer Attire|Prayer Attire|telekung,sejadah,kopiah\nMenswear & Underwear|Menswear & Underwear|baju lelaki,seluar lelaki\nMenswear & Underwear > Men's Tops|Men's Tops|t shirt lelaki,kemeja,polo\nMenswear & Underwear > Men's Bottoms|Men's Bottoms|seluar lelaki,seluar slack,jeans lelaki\nMenswear & Underwear > Men's Underwear|Men's Underwear|seluar dalam lelaki,boxer\nFashion Accessories|Fashion Accessories|jam tangan,cermin mata,aksesori rambut\nFashion Accessories > Watches|Watches|jam tangan,smart watch\nFashion Accessories > Hair Accessories|Hair Accessories|klip rambut,getah rambut,anak tudung\nFashion Accessories > Eyewear|Eyewear|cermin mata,spek,sunglasses\nFashion Accessories > Jewellery|Jewellery|rantai,cincin,gelang\nShoes|Shoes|kasut,selipar,sandal\nShoes > Women's Shoes|Women's Shoes|kasut wanita,sandal wanita,kasut tumit\nShoes > Men's Shoes|Men's Shoes|kasut lelaki,sneakers lelaki,selipar lelaki\nShoes > Kids' Shoes|Kids' Shoes|kasut budak,kasut sekolah\nPhones & Electronics|Phones & Electronics|earbuds,casing phone,charger\nPhones & Electronics > Phone Accessories|Phone Accessories|casing phone,charger,kabel,powerbank\nPhones & Electronics > Audio|Audio & Video|earbuds,headphone,speaker\nPhones & Electronics > Smart Wearables|Smart & Wearable Devices|smart watch,smart band\nPhones & Electronics > Cameras|Cameras & Photography|kamera,tripod,ring light\nFood & Beverages|Food & Beverages|snek,minuman,makanan\nFood & Beverages > Snacks|Snacks|snek,kerepek,coklat\nFood & Beverages > Drinks|Drinks|kopi,minuman,teh\nFood & Beverages > Instant Food|Instant Food|mi segera,makanan segera\nFood & Beverages > Cooking Essentials|Cooking Essentials|sos,rempah,minyak masak\nHealth|Health|vitamin,supplement\nHealth > Supplements|Supplements|vitamin,supplement,kolagen\nHealth > Medical Supplies|Medical Supplies|alat kesihatan,penimbang,termometer\nBaby & Maternity|Baby & Maternity|lampin,botol susu,baju baby\nBaby & Maternity > Baby Care|Baby Care|losyen baby,sabun baby,tisu basah\nBaby & Maternity > Feeding|Baby Feeding|botol susu,susu formula,pam susu\nBaby & Maternity > Diapers|Diapers|lampin,pampers\nBaby & Maternity > Maternity|Maternity|baju mengandung,bengkung\nToys & Hobbies|Toys & Hobbies|mainan,mainan budak,lego\nSports & Outdoor|Sports & Outdoor|baju sukan,peralatan gym,camping\nPet Supplies|Pet Supplies|makanan kucing,pasir kucing,mainan kucing\nAutomotive & Motorcycle|Automotive & Motorcycle|aksesori kereta,helmet,aksesori motor",
  scr_key: "", hot_on: "0", hot_country: "MY", hot_cache_hours: "6", hot_daily: "30",
  hot_keywords: "sarung sofa\ntilam\ncadar\nlangsir\nperabot rumah\nperalatan dapur\nbekas makanan\nrak simpanan",
  // Mesej siaran
  bc_id: "0", bc_on: "0", bc_title: "", bc_text: "", bc_btn_label: "", bc_btn_link: "",
};

const yesterday = () => new Date(Date.now() + 8 * 3600000 - DAY).toISOString().slice(0, 10);

// ---------- skema (migrasi automatik) ----------

let schemaOk = false;
async function ensureSchema(env) {
  if (schemaOk) return;
  const v = await env.DB.prepare("SELECT v FROM settings WHERE k = 'schema_v'").first().catch(() => null);
  if (v && +v.v >= 9) { schemaOk = true; return; }
  const cols = [
    "username TEXT", "pw_hash TEXT", "spent_total INTEGER NOT NULL DEFAULT 0",
    "earned_total INTEGER NOT NULL DEFAULT 0", "last_seen INTEGER NOT NULL DEFAULT 0",
    "streak INTEGER NOT NULL DEFAULT 0", "streak_day TEXT NOT NULL DEFAULT ''",
    "spins_day TEXT NOT NULL DEFAULT ''", "spins_today INTEGER NOT NULL DEFAULT 0",
    "links_used TEXT NOT NULL DEFAULT ''", "link_ptr INTEGER NOT NULL DEFAULT 0", "phone TEXT",
  ];
  for (const c of cols) {
    try { await env.DB.prepare("ALTER TABLE codes ADD COLUMN " + c).run(); } catch (_) {}
  }
  const stmts = [
    "CREATE UNIQUE INDEX IF NOT EXISTS codes_user ON codes(username)",
    "CREATE INDEX IF NOT EXISTS codes_device ON codes(device)",
    "CREATE UNIQUE INDEX IF NOT EXISTS codes_phone ON codes(phone)",
    "CREATE TABLE IF NOT EXISTS ledger (id INTEGER PRIMARY KEY AUTOINCREMENT, code TEXT NOT NULL, delta INTEGER NOT NULL, kind TEXT NOT NULL, note TEXT NOT NULL DEFAULT '', created_at INTEGER NOT NULL)",
    "CREATE INDEX IF NOT EXISTS ledger_code ON ledger(code, created_at)",
    "CREATE TABLE IF NOT EXISTS packages (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, kind TEXT NOT NULL, coins INTEGER NOT NULL DEFAULT 0, days INTEGER NOT NULL DEFAULT 0, daily_limit INTEGER NOT NULL DEFAULT 0, price INTEGER NOT NULL, tag TEXT NOT NULL DEFAULT '', active INTEGER NOT NULL DEFAULT 1, sort INTEGER NOT NULL DEFAULT 0)",
    "CREATE TABLE IF NOT EXISTS orders (id TEXT PRIMARY KEY, code TEXT NOT NULL, pkg TEXT NOT NULL, amount INTEGER NOT NULL, method TEXT NOT NULL, status TEXT NOT NULL DEFAULT 'pending', bill_code TEXT NOT NULL DEFAULT '', ref TEXT NOT NULL DEFAULT '', note TEXT NOT NULL DEFAULT '', created_at INTEGER NOT NULL, paid_at INTEGER NOT NULL DEFAULT 0)",
    "CREATE INDEX IF NOT EXISTS orders_code ON orders(code, created_at)",
    "CREATE INDEX IF NOT EXISTS orders_status ON orders(status, created_at)",
    "CREATE TABLE IF NOT EXISTS blobs (k TEXT PRIMARY KEY, v TEXT NOT NULL)",
    "CREATE TABLE IF NOT EXISTS spins (id TEXT PRIMARY KEY, code TEXT NOT NULL, prize INTEGER NOT NULL, link TEXT NOT NULL DEFAULT '', created_at INTEGER NOT NULL, claimed INTEGER NOT NULL DEFAULT 0)",
  ];
  for (const q of stmts) await env.DB.prepare(q).run();
  try { await env.DB.prepare("ALTER TABLE packages ADD COLUMN discount INTEGER NOT NULL DEFAULT 0").run(); } catch (_) {}
  // v6–v8: kategori ranking rasmi TikTok Shop (English) + sub-kategori + kata kunci BM
  await env.DB.prepare("DELETE FROM settings WHERE k = 'rank_categories'").run();
  await env.DB.prepare("INSERT INTO settings(k, v) VALUES('schema_v', '9') ON CONFLICT(k) DO UPDATE SET v = '9'").run();
  schemaOk = true;
}

async function ledger(env, code, delta, kind, note) {
  await env.DB.prepare("INSERT INTO ledger(code, delta, kind, note, created_at) VALUES(?, ?, ?, ?, ?)")
    .bind(code, delta, kind, note || "", Date.now()).run();
}

// ---------- kata laluan user (PBKDF2) ----------

async function pbkdf2(pw, saltHex) {
  const key = await crypto.subtle.importKey("raw", new TextEncoder().encode(pw), "PBKDF2", false, ["deriveBits"]);
  const salt = new Uint8Array(saltHex.match(/../g).map((h) => parseInt(h, 16)));
  const bits = await crypto.subtle.deriveBits({ name: "PBKDF2", hash: "SHA-256", salt, iterations: 20000 }, key, 256);
  return [...new Uint8Array(bits)].map((b) => b.toString(16).padStart(2, "0")).join("");
}
async function hashUserPw(pw) {
  const salt = rand(16);
  return salt + ":" + (await pbkdf2(pw, salt));
}
async function checkUserPw(pw, stored) {
  if (!stored || !stored.includes(":")) return false;
  const [salt, h] = stored.split(":");
  return (await pbkdf2(pw, salt)) === h;
}

async function settings(env) {
  const { results } = await env.DB.prepare("SELECT k, v FROM settings").all();
  const s = { ...DEFAULTS };
  for (const r of results) s[r.k] = r.v;
  return s;
}

async function setSetting(env, k, v) {
  await env.DB.prepare("INSERT INTO settings(k, v) VALUES(?, ?) ON CONFLICT(k) DO UPDATE SET v = excluded.v")
    .bind(k, String(v)).run();
}

// ---------- status akaun ----------

/** Unlimited yang sudah tamat jatuh balik kepada baki koin. */
function effKind(c) {
  return c.kind === "unlimited" && c.expires_at && Date.now() > c.expires_at ? "coins" : c.kind;
}

function accountState(c, s) {
  const now = Date.now();
  const ek = effKind(c);
  let active = c.status === "active";
  let reason = active ? "" : "disabled";
  if (active && c.kind === "coins" && c.expires_at && now > c.expires_at) { active = false; reason = "expired"; }
  if (active && c.kind === "unlimited" && ek === "coins" && c.coins <= 0) { active = false; reason = "expired"; }
  if (active && ek === "coins" && c.coins <= 0) { active = false; reason = "no_coins"; }
  const usedToday = c.used_day === today() ? c.used_today : 0;
  return {
    ok: true,
    code: c.code,
    kind: ek,
    coins: c.coins,
    expires_at: c.expires_at,
    daily_limit: c.daily_limit,
    used_today: usedToday,
    active,
    reason,
    costs: { omni: +s.cost_omni, veo: +s.cost_veo, image: +s.cost_image, image_ref: +s.cost_image_ref },
    contact: { telegram: s.telegram, whatsapp: s.whatsapp },
    username: c.username || "",
    phone: c.phone || "",
    spent_total: c.spent_total || 0,
    earned_total: c.earned_total || 0,
    total_used: c.total_used || 0,
    created_at: c.activated_at || c.created_at || 0,
  };
}

function earnState(c, s) {
  const d = today();
  const links = earnLinks(s);
  const used = c.spins_day === d ? c.spins_today : 0;
  const usedLinks = c.spins_day === d && c.links_used ? c.links_used.split(",").filter(Boolean).length : 0;
  const limit = Math.max(parseInt(s.spin_limit) || 0, 0);
  let left = Math.max(limit - used, 0);
  if (links.length) left = Math.min(left, Math.max(links.length - usedLinks, 0));
  // streak semasa (kalau belum pusing hari ini, kira apa jadi bila pusing)
  const live = c.streak_day === d || c.streak_day === yesterday() ? c.streak || 0 : 0;
  const next = c.streak_day === d ? live : live + 1;
  return {
    ok: true, spins_left: left, spin_limit: limit, spins_today: used,
    streak: live, streak_today: next, bonus_day: next % 5 === 0 && used === 0,
    days_to_bonus: (5 - (next % 5)) % 5,
    wait: Math.max(parseInt(s.earn_wait) || 0, 0), has_links: links.length > 0,
  };
}

const earnLinks = (s) => String(s.earn_links || "").split(/\r?\n/).map((x) => x.trim()).filter((x) => /^https?:\/\//i.test(x));

async function auth(req, env) {
  const t = (req.headers.get("authorization") || "").replace(/^Bearer\s+/i, "").trim();
  const dev = (req.headers.get("x-device") || "").trim();
  if (!t || !dev) return null;
  const c = await env.DB.prepare("SELECT * FROM codes WHERE token = ?").bind(t).first();
  if (!c || c.device !== dev) return null;
  if (Date.now() - (c.last_seen || 0) > 10 * 60000) {
    await env.DB.prepare("UPDATE codes SET last_seen = ? WHERE code = ?").bind(Date.now(), c.code).run();
  }
  return c;
}

/** Tolak kos. Pulang null kalau berjaya, atau Response ralat (402/429). */
async function charge(env, c, cost, s, label) {
  const st = accountState(c, s);
  if (!st.active) {
    return err(402, st.reason === "expired" ? "Pakej anda telah tamat. Sila langgan semula."
      : st.reason === "no_coins" ? "Koin anda telah habis. Sila tambah koin."
      : "Kod anda telah dinyahaktifkan. Hubungi admin.", { reason: st.reason, contact: st.contact });
  }
  const day = today();
  if (c.daily_limit > 0) {
    const used = c.used_day === day ? c.used_today : 0;
    if (used + 1 > c.daily_limit) {
      return err(402, `Had harian ${c.daily_limit} sudah dicapai. Cuba lagi esok.`, { reason: "daily_limit", contact: st.contact });
    }
  }
  if (effKind(c) === "coins") {
    const r = await env.DB.prepare(
      "UPDATE codes SET coins = coins - ?1, total_used = total_used + 1, spent_total = spent_total + ?1, " +
      "used_today = CASE WHEN used_day = ?2 THEN used_today + 1 ELSE 1 END, used_day = ?2 " +
      "WHERE code = ?3 AND coins >= ?1"
    ).bind(cost, day, c.code).run();
    if (!r.meta.changes) {
      return err(402, `Koin tidak cukup (perlu ${cost}). Sila tambah koin.`, { reason: "no_coins", contact: st.contact });
    }
    await ledger(env, c.code, -cost, "spend", label);
  } else {
    await env.DB.prepare(
      "UPDATE codes SET total_used = total_used + 1, " +
      "used_today = CASE WHEN used_day = ?1 THEN used_today + 1 ELSE 1 END, used_day = ?1 WHERE code = ?2"
    ).bind(day, c.code).run();
    await ledger(env, c.code, 0, "spend", label + " (unlimited)");
  }
  return null;
}

async function refund(env, code, cost, kind) {
  if (kind === "coins") {
    await env.DB.prepare("UPDATE codes SET coins = coins + ?1, spent_total = MAX(spent_total - ?1, 0), used_today = MAX(used_today - 1, 0) WHERE code = ?2")
      .bind(cost, code).run();
    await ledger(env, code, cost, "refund", "Pulangan (jana gagal)");
  } else {
    await env.DB.prepare("UPDATE codes SET used_today = MAX(used_today - 1, 0) WHERE code = ?").bind(code).run();
  }
}

// ---------- laluan user ----------

async function activate(req, env) {
  const b = await req.json().catch(() => ({}));
  const code = String(b.code || "").trim().toUpperCase();
  const dev = String(b.device || "").trim();
  if (!code || !dev) return err(400, "Masukkan kod");
  const c = await env.DB.prepare("SELECT * FROM codes WHERE code = ?").bind(code).first();
  if (!c) return err(404, "Kod tidak sah");
  if (c.status === "redeemed") return err(409, "Kod ini sudah ditebus sebagai kupon");
  if (c.status !== "active") return err(403, "Kod ini telah dinyahaktifkan");
  if (c.device && c.device !== dev) return err(409, "Kod ini sudah digunakan pada telefon lain. Hubungi admin.");
  const now = Date.now();
  const token = c.token || rand(24);
  const first = !c.activated_at;
  const expires = first ? (c.days > 0 ? now + c.days * DAY : 0) : c.expires_at;
  await env.DB.prepare(
    "UPDATE codes SET device = ?, token = ?, activated_at = ?, expires_at = ? WHERE code = ?"
  ).bind(dev, token, first ? now : c.activated_at, expires, code).run();
  const s = await settings(env);
  return json({ ...accountState({ ...c, device: dev, token, expires_at: expires }, s), token });
}

const USER_RE = /^[a-z0-9_.]{3,20}$/;

/** Normalkan no telefon: digit sahaja, 01x -> 601x, 1x -> 601x. Pulang "" kalau tidak sah. */
function normPhone(v) {
  let d = String(v || "").replace(/\D/g, "");
  if (d.startsWith("0")) d = "6" + d;
  else if (d.startsWith("1") && d.length <= 10) d = "60" + d;
  return d.length >= 10 && d.length <= 15 ? d : "";
}

async function signup(req, env) {
  const b = await req.json().catch(() => ({}));
  const u = String(b.username || "").trim().toLowerCase();
  const pw = String(b.password || "");
  const dev = String(b.device || "").trim();
  if (!USER_RE.test(u)) return err(400, "Nama pengguna 3–20 aksara (huruf kecil, nombor, _ atau .)");
  if (pw.length < 6) return err(400, "Kata laluan sekurang-kurangnya 6 aksara");
  const phone = normPhone(b.phone);
  if (!phone) return err(400, "Masukkan no telefon yang sah (cth 0123456789)");
  if (!dev) return err(400, "Peranti tidak dikenali");
  const owned = await env.DB.prepare("SELECT username FROM codes WHERE device = ? AND username IS NOT NULL LIMIT 1").bind(dev).first();
  if (owned) return err(409, `Telefon ini sudah ada akaun (${owned.username}). Sila log masuk.`);
  const exists = await env.DB.prepare("SELECT 1 FROM codes WHERE username = ?").bind(u).first();
  if (exists) return err(409, "Nama pengguna sudah diambil");
  const phoneUsed = await env.DB.prepare("SELECT 1 FROM codes WHERE phone = ?").bind(phone).first();
  if (phoneUsed) return err(409, "No telefon ini sudah didaftarkan. Sila log masuk.");
  const s = await settings(env);
  const coins = Math.max(parseInt(s.signup_coins) || 0, 0);
  const code = "U-" + newCode().slice(3);
  const token = rand(24);
  const now = Date.now();
  await env.DB.prepare(
    "INSERT INTO codes(code, kind, coins, created_at, activated_at, device, token, username, pw_hash, last_seen, phone) VALUES(?, 'coins', ?, ?, ?, ?, ?, ?, ?, ?, ?)"
  ).bind(code, coins, now, now, dev, token, u, await hashUserPw(pw), now, phone).run();
  if (coins > 0) await ledger(env, code, coins, "bonus", "Bonus akaun baru");
  const c = await env.DB.prepare("SELECT * FROM codes WHERE code = ?").bind(code).first();
  return json({ ...accountState(c, s), token });
}

async function login(req, env) {
  const b = await req.json().catch(() => ({}));
  const u = String(b.username || "").trim().toLowerCase();
  const pw = String(b.password || "");
  const dev = String(b.device || "").trim();
  if (!u || !pw || !dev) return err(400, "Masukkan nama pengguna / no telefon dan kata laluan");
  const ph = normPhone(u);
  const c = await env.DB.prepare("SELECT * FROM codes WHERE username = ?1 OR (?2 != '' AND phone = ?2)").bind(u, ph).first();
  if (!c || !(await checkUserPw(pw, c.pw_hash))) {
    await new Promise((r) => setTimeout(r, 800));
    return err(401, "Nama pengguna / no telefon atau kata laluan salah");
  }
  if (c.status !== "active") return err(403, "Akaun ini telah dinyahaktifkan. Hubungi admin.");
  if (c.device && c.device !== dev) return err(409, "Akaun ini terikat pada telefon lain. Hubungi admin untuk tukar telefon.");
  const token = c.token || rand(24);
  await env.DB.prepare("UPDATE codes SET device = ?, token = ?, last_seen = ? WHERE code = ?").bind(dev, token, Date.now(), c.code).run();
  const s = await settings(env);
  return json({ ...accountState({ ...c, device: dev, token }, s), token });
}

async function history(env, c) {
  const { results } = await env.DB.prepare(
    "SELECT delta, kind, note, created_at FROM ledger WHERE code = ? ORDER BY id DESC LIMIT 150"
  ).bind(c.code).all();
  return json({ ok: true, items: results });
}

async function spin(env, c) {
  const s = await settings(env);
  if (c.status !== "active") return err(403, "Akaun dinyahaktifkan");
  const st = earnState(c, s);
  if (st.spins_left <= 0) return err(429, "Pusingan hari ini sudah habis. Datang lagi esok!", { reason: "spin_limit" });
  const d = today();
  const first = c.spins_day !== d;
  const used = first ? 0 : c.spins_today;
  const streak = first ? st.streak_today : c.streak || 1;

  // pilih pautan seterusnya ikut urutan, tak ulang dalam hari yang sama
  const links = earnLinks(s);
  const usedIdx = first ? [] : String(c.links_used || "").split(",").filter(Boolean).map(Number);
  let link = "", idx = -1, ptr = c.link_ptr || 0;
  if (links.length) {
    for (let k = 0; k < links.length; k++) {
      const i = (ptr + k) % links.length;
      if (!usedIdx.includes(i)) { idx = i; break; }
    }
    if (idx < 0) return err(429, "Semua pautan hari ini sudah dilawati. Datang lagi esok!", { reason: "spin_limit" });
    link = links[idx];
    ptr = idx + 1;
  }

  // keputusan roda (ditentukan server)
  const r = new Uint32Array(2);
  crypto.getRandomValues(r);
  const roll = (r[0] % 10000) / 100; // 0–99.99
  let prize = 0;
  if (streak % 5 === 0 && used === 0 && roll < Math.min(Math.max(parseFloat(s.p_five) || 0, 0), 100)) prize = 5;
  else if ((r[1] % 10000) / 100 < Math.min(Math.max(parseFloat(s.p_one) || 0, 0), 100)) prize = 1;

  const newUsed = [...usedIdx, ...(idx >= 0 ? [idx] : [])].join(",");
  const upd = await env.DB.prepare(
    "UPDATE codes SET spins_day = ?1, spins_today = ?2, streak = ?3, streak_day = ?1, links_used = ?4, link_ptr = ?5 " +
    "WHERE code = ?6 AND spins_day = ?7 AND spins_today = ?8"
  ).bind(d, used + 1, streak, newUsed, ptr, c.code, c.spins_day, c.spins_today).run();
  if (!upd.meta.changes) return err(409, "Cuba lagi");

  const id = rand(12);
  await env.DB.prepare("INSERT INTO spins(id, code, prize, link, created_at) VALUES(?, ?, ?, ?, ?)")
    .bind(id, c.code, prize, link, Date.now()).run();
  const fresh = await env.DB.prepare("SELECT * FROM codes WHERE code = ?").bind(c.code).first();
  return json({ ok: true, spin_id: id, prize, link, wait: st.wait, earn: earnState(fresh, s) });
}

async function claim(req, env, c) {
  const b = await req.json().catch(() => ({}));
  const sp = await env.DB.prepare("SELECT * FROM spins WHERE id = ?").bind(String(b.spin_id || "")).first();
  if (!sp || sp.code !== c.code) return err(404, "Pusingan tidak dijumpai");
  if (sp.claimed !== 0) return err(409, "Pusingan ini sudah dituntut");
  const s = await settings(env);
  const wait = Math.max(parseInt(s.earn_wait) || 0, 0);
  const elapsed = Date.now() - sp.created_at;
  let fail = "";
  if (!b.verified) fail = "Anda keluar sebelum halaman habis dimuatkan.";
  else if (sp.link && elapsed < wait * 1000 - 1000) fail = `Perlu tunggu sekurang-kurangnya ${wait} saat di pautan.`;
  else if (elapsed > 30 * 60000) fail = "Tempoh tuntutan sudah tamat.";
  const ok = !fail;
  const upd = await env.DB.prepare("UPDATE spins SET claimed = ? WHERE id = ? AND claimed = 0").bind(ok ? 1 : -1, sp.id).run();
  if (!upd.meta.changes) return err(409, "Pusingan ini sudah dituntut");
  if (ok && sp.prize > 0) {
    await env.DB.prepare("UPDATE codes SET coins = coins + ?1, earned_total = earned_total + ?1 WHERE code = ?2").bind(sp.prize, c.code).run();
    await ledger(env, c.code, sp.prize, "earn", "Putar roda");
  }
  const fresh = await env.DB.prepare("SELECT * FROM codes WHERE code = ?").bind(c.code).first();
  return json({ ok: true, credited: ok ? sp.prize : 0, message: fail, account: accountState(fresh, s), earn: earnState(fresh, s) });
}

async function setPhone(req, env, c) {
  const b = await req.json().catch(() => ({}));
  const phone = normPhone(b.phone);
  if (!phone) return err(400, "Masukkan no telefon yang sah (cth 0123456789)");
  const used = await env.DB.prepare("SELECT code FROM codes WHERE phone = ?").bind(phone).first();
  if (used && used.code !== c.code) return err(409, "No telefon ini sudah digunakan akaun lain");
  await env.DB.prepare("UPDATE codes SET phone = ? WHERE code = ?").bind(phone, c.code).run();
  const s = await settings(env);
  const fresh = await env.DB.prepare("SELECT * FROM codes WHERE code = ?").bind(c.code).first();
  return json({ ...accountState(fresh, s) });
}

/** Masukkan pakej (koin / unlimited) ke akaun. Pulang mesej. */
async function applyPackage(env, code, k, kind, label) {
  const c = await env.DB.prepare("SELECT * FROM codes WHERE code = ?").bind(code).first();
  if (!c) throw new Error("Akaun tidak dijumpai");
  const now = Date.now();
  if (k.kind === "unlimited") {
    const stillOn = c.kind === "unlimited" && (!c.expires_at || c.expires_at > now);
    const base = stillOn && c.expires_at ? c.expires_at : now;
    const exp = k.days > 0 ? base + k.days * DAY : 0;
    await env.DB.prepare("UPDATE codes SET kind = 'unlimited', expires_at = ?, daily_limit = ? WHERE code = ?")
      .bind(stillOn && !c.expires_at ? 0 : exp, k.daily_limit || 0, code).run();
    await ledger(env, code, 0, kind, `${label}: Unlimited` + (k.days > 0 ? ` ${k.days} hari` : ""));
    return "Langganan Unlimited" + (k.days > 0 ? ` ${k.days} hari` : "") + " diaktifkan";
  }
  await env.DB.prepare("UPDATE codes SET coins = coins + ? WHERE code = ?").bind(k.coins, code).run();
  await ledger(env, code, k.coins, kind, label);
  return `+${k.coins} koin dimasukkan`;
}

// ---------- pakej & bayaran ----------

const rm = (cents) => "RM" + (cents / 100).toFixed(2);
const tyHost = (s) => (s.ty_sandbox === "1" ? "https://dev.toyyibpay.com" : "https://toyyibpay.com");
const clean = (v, n) => String(v || "").replace(/[^A-Za-z0-9 _]/g, " ").replace(/\s+/g, " ").trim().slice(0, n);
/** Harga selepas diskaun (sen), minimum RM1. */
const finalPrice = (p) => Math.max(100, Math.round(p.price * (100 - Math.min(Math.max(p.discount || 0, 0), 90)) / 100));
const pkgOut = (p) => ({ id: p.id, name: p.name, kind: p.kind, coins: p.coins, days: p.days, daily_limit: p.daily_limit, price: p.price, discount: p.discount || 0, final_price: finalPrice(p), tag: p.tag, active: !!p.active, sort: p.sort });

async function listPackages(env, all) {
  const { results } = await env.DB.prepare(
    "SELECT * FROM packages" + (all ? "" : " WHERE active = 1") + " ORDER BY sort ASC, price ASC"
  ).all();
  return results.map(pkgOut);
}

function payMethods(s) {
  return {
    toyyib: s.ty_on === "1" && !!s.ty_key && !!s.ty_cat,
    tng: s.tng_on === "1",
    sandbox: s.ty_sandbox === "1",
  };
}

async function createOrder(req, env, c, url) {
  const b = await req.json().catch(() => ({}));
  const s = await settings(env);
  const p = await env.DB.prepare("SELECT * FROM packages WHERE id = ? AND active = 1").bind(parseInt(b.pkg_id) || 0).first();
  if (!p) return err(404, "Pakej tidak dijumpai");
  const m = payMethods(s);
  const method = b.method === "tng" ? "tng" : "toyyib";
  if (method === "toyyib" && !m.toyyib) return err(400, "Bayaran online belum diaktifkan admin");
  if (method === "tng" && !m.tng) return err(400, "Bayaran QR belum diaktifkan admin");
  const id = "SJ" + Date.now().toString(36).toUpperCase() + rand(3).toUpperCase();
  const now = Date.now();
  const amount = finalPrice(p);
  let billCode = "", payUrl = "";
  if (method === "toyyib") {
    const base = url.origin;
    const f = new URLSearchParams({
      userSecretKey: s.ty_key,
      categoryCode: s.ty_cat,
      billName: clean("Studio Jana " + p.name, 30) || "Studio Jana",
      billDescription: clean(`${p.name}${p.discount ? ` diskaun ${p.discount}` : ""} untuk ${c.username || c.code}`, 100) || "Pakej Studio Jana",
      billPriceSetting: "1",
      billPayorInfo: "0",
      billAmount: String(amount),
      billReturnUrl: `${base}/v1/pay/return`,
      billCallbackUrl: `${base}/v1/pay/callback`,
      billExternalReferenceNo: id,
      billTo: c.username || c.code,
      billPaymentChannel: "0",
      billExpiryDays: "1",
    });
    if (s.ty_email) f.set("billEmail", s.ty_email);
    if (c.phone) f.set("billPhone", c.phone.startsWith("60") ? "0" + c.phone.slice(2) : c.phone);
    if (s.ty_fee_customer === "1") f.set("billChargeToCustomer", "0");
    if (s.ty_qr === "1") {
      f.set("enableDuitNowQR", "1");
      f.set("chargeDuitNowQR", s.ty_fee_customer === "1" ? "1" : "0");
    }
    const r = await fetch(tyHost(s) + "/index.php/api/createBill", { method: "POST", body: f });
    const text = await r.text();
    let o = null;
    try { o = JSON.parse(text); } catch (_) {}
    billCode = Array.isArray(o) && o[0] && o[0].BillCode ? o[0].BillCode : "";
    if (!billCode) return err(502, "ToyyibPay: " + (o && o.msg ? o.msg : text.slice(0, 120)));
    payUrl = `${tyHost(s)}/${billCode}`;
  }
  await env.DB.prepare(
    "INSERT INTO orders(id, code, pkg, amount, method, status, bill_code, created_at) VALUES(?, ?, ?, ?, ?, 'pending', ?, ?)"
  ).bind(id, c.code, JSON.stringify(pkgOut(p)), amount, method, billCode, now).run();
  return json({ ok: true, order_id: id, method, amount, pay_url: payUrl, qr_url: method === "tng" ? `${url.origin}/v1/pay/tngqr` : "" });
}

/** Tandakan pesanan berjaya & masukkan pakej (sekali sahaja). */
async function fulfill(env, o, how, ref) {
  const upd = await env.DB.prepare(
    "UPDATE orders SET status = 'paid', paid_at = ?, ref = CASE WHEN ? != '' THEN ? ELSE ref END WHERE id = ? AND status IN ('pending', 'review')"
  ).bind(Date.now(), ref || "", ref || "", o.id).run();
  if (!upd.meta.changes) return false;
  const p = JSON.parse(o.pkg);
  await applyPackage(env, o.code, p, "purchase", `Beli ${p.name} (${how})`);
  return true;
}

/** Sahkan dengan ToyyibPay sendiri (tidak percaya data callback / app). */
async function verifyToyyib(env, s, o) {
  if (o.method !== "toyyib" || !o.bill_code || o.status !== "pending") return o.status;
  const f = new URLSearchParams({ billCode: o.bill_code, userSecretKey: s.ty_key });
  const r = await fetch(tyHost(s) + "/index.php/api/getBillTransactions", { method: "POST", body: f });
  let arr = [];
  try { arr = JSON.parse(await r.text()); } catch (_) {}
  if (!Array.isArray(arr)) return o.status;
  const paid = arr.find((t) => String(t.billpaymentStatus) === "1" &&
    Math.round(parseFloat(t.billpaymentAmount || "0") * 100) >= o.amount);
  if (paid) {
    await fulfill(env, o, paid.billpaymentChannel || "ToyyibPay", paid.billpaymentInvoiceNo || "");
    return "paid";
  }
  if (arr.length && arr.every((t) => String(t.billpaymentStatus) === "3")) {
    await env.DB.prepare("UPDATE orders SET status = 'failed' WHERE id = ? AND status = 'pending'").bind(o.id).run();
    return "failed";
  }
  return o.status;
}

async function payCallback(req, env) {
  const form = await req.formData().catch(() => null);
  const id = form ? String(form.get("order_id") || "") : "";
  const bill = form ? String(form.get("billcode") || "") : "";
  const o = await env.DB.prepare("SELECT * FROM orders WHERE id = ? OR (bill_code != '' AND bill_code = ?)").bind(id, bill).first();
  if (o) await verifyToyyib(env, await settings(env), o);
  return new Response("OK");
}

function payReturnPage(url) {
  const ok = url.searchParams.get("status_id") === "1";
  const html = `<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><title>Studio Jana</title>
<style>body{margin:0;font-family:system-ui,sans-serif;background:#0d0a1e;color:#f4f2ff;display:flex;min-height:100vh;align-items:center;justify-content:center;text-align:center}
.c{padding:28px;max-width:360px}.e{font-size:64px}a{display:inline-block;margin-top:18px;padding:14px 26px;border-radius:30px;background:linear-gradient(90deg,#7c4dff,#e040fb);color:#fff;text-decoration:none;font-weight:700}</style></head>
<body><div class="c"><div class="e">${ok ? "🎉" : "⏳"}</div><h2>${ok ? "Pembayaran berjaya!" : "Pembayaran sedang diproses"}</h2>
<p>${ok ? "Koin / pakej akan masuk ke akaun anda sebentar lagi." : "Jika anda sudah bayar, status akan dikemas kini secara automatik."}</p>
<a href="studiojana://pay">Kembali ke Studio Jana</a></div></body></html>`;
  return new Response(html, { headers: { "content-type": "text/html; charset=utf-8" } });
}

async function submitProof(req, env, c) {
  const b = await req.json().catch(() => ({}));
  const o = await env.DB.prepare("SELECT * FROM orders WHERE id = ?").bind(String(b.order_id || "")).first();
  if (!o || o.code !== c.code) return err(404, "Pesanan tidak dijumpai");
  if (o.method !== "tng") return err(400, "Pesanan ini dibayar secara online");
  if (o.status !== "pending" && o.status !== "review") return err(409, "Pesanan ini sudah diproses");
  const ref = String(b.ref || "").trim().slice(0, 60);
  const img = String(b.image || "");
  if (!ref && !img) return err(400, "Masukkan no rujukan atau muat naik resit");
  if (img && (!img.startsWith("data:image/") || img.length > 1500000)) return err(400, "Gambar resit tidak sah / terlalu besar");
  if (img) {
    await env.DB.prepare("INSERT INTO blobs(k, v) VALUES(?, ?) ON CONFLICT(k) DO UPDATE SET v = excluded.v").bind("proof:" + o.id, img).run();
  }
  await env.DB.prepare("UPDATE orders SET status = 'review', ref = ? WHERE id = ?").bind(ref, o.id).run();
  return json({ ok: true });
}

function orderOut(o) {
  let p = {};
  try { p = JSON.parse(o.pkg); } catch (_) {}
  return { id: o.id, pkg: p, amount: o.amount, method: o.method, status: o.status, ref: o.ref, note: o.note, created_at: o.created_at, paid_at: o.paid_at, code: o.code };
}

async function blobResponse(env, k) {
  const r = await env.DB.prepare("SELECT v FROM blobs WHERE k = ?").bind(k).first();
  if (!r) return new Response("Tiada", { status: 404 });
  const m = /^data:([^;]+);base64,(.*)$/s.exec(r.v);
  if (!m) return new Response("Rosak", { status: 500 });
  const bin = Uint8Array.from(atob(m[2]), (ch) => ch.charCodeAt(0));
  return new Response(bin, { headers: { "content-type": m[1], "cache-control": "no-store" } });
}

// ---------- produk hot (Scrapier) ----------

const SCRAPIER = "https://api.scrapier.io/api/v2/tiktok-shop-search/";

function hotKeywords(s) {
  return String(s.hot_keywords || "").split(/\r?\n/).map((x) => x.trim()).filter(Boolean).slice(0, 40);
}

function mapProduct(p) {
  const num = (v) => (v === null || v === undefined || v === "" ? null : Number(v));
  return {
    id: String(p.product_id || ""),
    name: String(p.product_name || p.product_title || ""),
    price: num(p.real_price) ?? num(p.min_price),
    orig: num(p.original_price),
    off: p.off ?? null,
    sold: num(p.total_sale_cnt) ?? 0,
    rating: num(p.product_rating),
    reviews: num(p.review_count) ?? 0,
    img: String(p.cover_url || ""),
    url: String(p.product_url || ""),
    seller: typeof p.seller === "object" && p.seller ? String(p.seller.name || p.seller.seller_name || "") : String(p.seller || ""),
  };
}

// ---------- Nexscope (FastMoss) ----------

const NEXSCOPE = "https://api.nexscope.ai/api/skill-api/v1/skills/";

function rankCategories(s) {
  return String(s.rank_categories || "").split(/\r?\n/).map((x) => x.trim()).filter(Boolean).slice(0, 120).map((x) => {
    const [name, en, kw] = x.split("|").map((y) => y.trim());
    const [parent, sub] = name.includes(">") ? name.split(">").map((y) => y.trim()) : ["", name];
    return {
      label: sub, parent, value: en || sub,
      keywords: String(kw || "").split(",").map((k) => k.trim()).filter(Boolean).slice(0, 5),
    };
  });
}

async function nexscope(s, slug, body) {
  let r, text = "";
  try {
    r = await fetch(NEXSCOPE + slug + "/run", {
      method: "POST",
      headers: { Authorization: "Bearer " + s.nxs_key, "content-type": "application/json", accept: "application/json" },
      body: JSON.stringify(body),
    });
    text = await r.text();
  } catch (e) {
    throw new Error("Tidak dapat hubungi Nexscope. Cuba lagi sebentar.");
  }
  let o = {};
  try { o = JSON.parse(text); } catch (_) {}
  const msg = o.msg || o.message || o.errmsg || (o.error && (o.error.message || o.error)) || text.slice(0, 140);
  if (r.status === 401 || r.status === 403) throw new Error("API key Nexscope tidak sah. Hubungi admin.");
  if (r.status === 402) throw new Error("Kredit Nexscope admin sudah habis. Hubungi admin.");
  if (r.status === 429) throw new Error("Nexscope sibuk (429). Cuba lagi sebentar.");
  if (!r.ok) throw new Error(`Nexscope ralat ${r.status}: ${String(msg).slice(0, 140)}`);
  if (o.code !== undefined && o.code !== null && +o.code !== 0) throw new Error("Nexscope: " + String(msg).slice(0, 160));
  if (o.errcode && +o.errcode !== 0) throw new Error("Nexscope: " + String(o.errmsg || msg).slice(0, 160));
  const d = o.data && typeof o.data === "object" ? o.data : o;
  return { products: Array.isArray(d.products) ? d.products : [], total: d.total || 0, totalPage: d.totalPage || 0 };
}

function mapNx(p, soldKey) {
  const num = (v) => (v === null || v === undefined || v === "" ? null : Number(v));
  const id = String(p.productId || "");
  return {
    id,
    name: String(p.title || ""),
    price: num(p.price) ?? num(p.minPrice),
    orig: null,
    off: null,
    sold: num(p[soldKey]) ?? num(p.totalSaleCnt) ?? 0,
    total_sold: num(p.totalSaleCnt) ?? 0,
    gmv: num(p.totalSaleGmvAmt),
    growth: num(p.growthRate),
    commission: num(p.productCommissionRate),
    rating: num(p.productRating),
    reviews: num(p.reviewCount) ?? 0,
    img: String(p.imageUrl || ""),
    url: String(p.tiktokUrl || (id ? `https://www.tiktok.com/view/product/${id}` : "")),
    seller: String(p.shopName || ""),
    category: String(p.categoryName || ""),
  };
}

/** Tarikh untuk ranking: hari = semalam, minggu = minggu lepas (ISO), bulan = bulan semasa. Waktu Malaysia. */
function rankDate(period, back) {
  const now = new Date(Date.now() + 8 * 3600000);
  if (period === "week") {
    const d = new Date(now.getTime() - 7 * DAY * (1 + back));
    const t = new Date(Date.UTC(d.getUTCFullYear(), d.getUTCMonth(), d.getUTCDate()));
    const dayNum = t.getUTCDay() || 7;
    t.setUTCDate(t.getUTCDate() + 4 - dayNum);
    const y0 = new Date(Date.UTC(t.getUTCFullYear(), 0, 1));
    const wk = Math.ceil(((t - y0) / DAY + 1) / 7);
    return { type: "week", value: `${t.getUTCFullYear()}-${wk}` };
  }
  if (period === "month") {
    const d = new Date(Date.UTC(now.getUTCFullYear(), now.getUTCMonth() - back, 1));
    return { type: "month", value: d.toISOString().slice(0, 7) };
  }
  return { type: "day", value: new Date(now.getTime() - DAY * (1 + back)).toISOString().slice(0, 10) };
}

async function hotLimitCheck(env, s, c) {
  const limit = parseInt(s.hot_daily) || 0;
  const ck = "hotcnt:" + c.code + ":" + today();
  if (limit > 0) {
    const r = await env.DB.prepare("SELECT v FROM blobs WHERE k = ?").bind(ck).first();
    if (r && +r.v >= limit) return { blocked: err(429, `Had carian hari ini (${limit}) sudah dicapai. Cuba yang sudah dicari, atau esok.`) };
  }
  return {
    count: async () => {
      if (limit > 0) await env.DB.prepare("INSERT INTO blobs(k, v) VALUES(?, '1') ON CONFLICT(k) DO UPDATE SET v = CAST(v AS INTEGER) + 1").bind(ck).run();
    },
  };
}

async function cacheGet(env, s, key) {
  const ttl = Math.max(parseFloat(s.hot_cache_hours) || 0, 0) * 3600000;
  if (ttl <= 0) return null;
  const hit = await env.DB.prepare("SELECT v FROM blobs WHERE k = ?").bind(key).first();
  if (!hit) return null;
  const o = JSON.parse(hit.v);
  return Date.now() - o.at < ttl ? o : null;
}
const cachePut = (env, key, o) =>
  env.DB.prepare("INSERT INTO blobs(k, v) VALUES(?, ?) ON CONFLICT(k) DO UPDATE SET v = excluded.v").bind(key, JSON.stringify(o)).run();

/** Ranking produk paling laris ikut kategori (Nexscope / FastMoss). */
async function hotRank(req, env, c) {
  const s = await settings(env);
  if (s.rank_on !== "1" || !s.nxs_key) return err(503, "Ranking kategori belum diaktifkan admin");
  const b = await req.json().catch(() => ({}));
  const period = ["day", "week", "month"].includes(b.period) ? b.period : "week";
  const category = String(b.category || "").trim().slice(0, 60);
  const page = Math.min(Math.max(parseInt(b.page) || 1, 1), 20);
  const region = /^[A-Z]{2}$/.test(s.hot_country) ? s.hot_country : "MY";
  const soldKey = period === "day" ? "totalSale1dCnt" : period === "week" ? "totalSale7dCnt" : "totalSale30dCnt";
  for (let back = 0; back < 2; back++) {
    const dateInfo = rankDate(period, back);
    const key = `rank2:${region}:${category}:${dateInfo.type}:${dateInfo.value}:${page}`;
    const hit = await cacheGet(env, s, key);
    if (hit) return json({ ok: true, cached: true, ...hit });
    const lim = await hotLimitCheck(env, s, c);
    if (lim.blocked) return lim.blocked;
    let res, fallback = false;
    try {
      res = await nexscope(s, "tiktok-top-selling-products", {
        region, dateInfo, page, pageSize: 10, orderby: { field: "units_sold", order: "desc" },
        ...(category ? { category } : {}),
      });
    } catch (e) {
      // kategori tidak dikenali -> cari ikut kata kunci BM kategori itu (atau nama kategori), gabung & susun ikut jualan
      if (!category || !/category/i.test(e.message)) return err(502, e.message);
      const def = rankCategories(s).find((x) => x.value === category);
      const kws = def && def.keywords.length ? def.keywords : [category.replace(/&/g, " ").replace(/\s+/g, " ").trim()];
      const results = await Promise.all(kws.map((kw) =>
        nexscope(s, "tiktok-product-discovery", { keyword: kw, region, orderField: "day7_units_sold", page, pageSize: 10 })
          .catch((e2) => ({ error: e2.message, products: [] }))
      ));
      const ok = results.filter((x) => !x.error);
      if (!ok.length) return err(502, results[0].error || e.message);
      const seen = new Set();
      const merged = [];
      for (const r of ok) for (const p of r.products) {
        const id = String(p.productId || p.title);
        if (!seen.has(id)) { seen.add(id); merged.push(p); }
      }
      merged.sort((a, b) => (Number(b.totalSale7dCnt) || 0) - (Number(a.totalSale7dCnt) || 0));
      // ada halaman seterusnya jika mana-mana kata kunci masih ada data
      const anyMore = ok.some((r) => (r.totalPage ? page < r.totalPage : r.products.length > 0));
      res = { products: merged, total: merged.length, totalPage: anyMore ? page + 1 : page };
      fallback = true;
    }
    await lim.count();
    // data tempoh semasa mungkin belum siap — cuba tempoh sebelumnya sekali
    if (!res.products.length && page === 1 && back === 0 && !fallback) continue;
    const out = {
      at: Date.now(), period, date: fallback ? "7 hari" : dateInfo.value, category, page, fallback,
      has_more: res.totalPage ? page < res.totalPage : res.products.length >= 10,
      products: res.products.map((p) => mapNx(p, fallback ? "totalSale7dCnt" : soldKey)).filter((p) => p.name),
    };
    await cachePut(env, key, out);
    return json({ ok: true, cached: false, ...out });
  }
  return json({ ok: true, cached: false, at: Date.now(), period, products: [], has_more: false });
}

async function hotSearchNexscope(env, s, c, q, page) {
  const region = /^[A-Z]{2}$/.test(s.hot_country) ? s.hot_country : "MY";
  const key = `nxq:${region}:${q.toLowerCase()}:${page}`;
  const hit = await cacheGet(env, s, key);
  if (hit) return json({ ok: true, cached: true, ...hit });
  const lim = await hotLimitCheck(env, s, c);
  if (lim.blocked) return lim.blocked;
  let res;
  try {
    res = await nexscope(s, "tiktok-product-discovery", { keyword: q, region, orderField: "day7_units_sold", page, pageSize: 10 });
  } catch (e) {
    return err(502, e.message);
  }
  await lim.count();
  const products = res.products.map((p) => mapNx(p, "totalSale7dCnt")).filter((p) => p.name);
  const more = res.totalPage ? page < res.totalPage : products.length >= 10;
  const out = { q, at: Date.now(), products, next_cursor: more ? "nx:" + (page + 1) : "" };
  await cachePut(env, key, out);
  return json({ ok: true, cached: false, ...out });
}

async function hotSearch(req, env, c) {
  const s = await settings(env);
  if (s.hot_provider === "nexscope") {
    if (s.hot_on !== "1" || !s.nxs_key) return err(503, "Carian produk hot belum diaktifkan admin");
    const b0 = await req.json().catch(() => ({}));
    const q0 = String(b0.q || "").trim().slice(0, 80);
    if (!q0) return err(400, "Masukkan kata kunci");
    const page = String(b0.cursor || "").startsWith("nx:") ? parseInt(String(b0.cursor).slice(3)) || 1 : 1;
    return hotSearchNexscope(env, s, c, q0, Math.min(page, 20));
  }
  if (s.hot_on !== "1" || !s.scr_key) return err(503, "Carian produk hot belum diaktifkan admin");
  const b = await req.json().catch(() => ({}));
  const q = String(b.q || "").trim().slice(0, 80);
  const cursor = String(b.cursor || "");
  if (!q && !cursor) return err(400, "Masukkan kata kunci");
  const country = /^[A-Z]{2}$/.test(s.hot_country) ? s.hot_country : "MY";
  const key = "hot:" + country + ":" + q.toLowerCase() + ":" + (cursor ? cursor.slice(0, 200) : "p1");
  const ttl = Math.max(parseFloat(s.hot_cache_hours) || 0, 0) * 3600000;
  if (ttl > 0) {
    const hit = await env.DB.prepare("SELECT v FROM blobs WHERE k = ?").bind(key).first();
    if (hit) {
      const o = JSON.parse(hit.v);
      if (Date.now() - o.at < ttl) return json({ ok: true, cached: true, ...o });
    }
  }
  // had carian baharu (tanpa cache) setiap user sehari — jimat kredit Scrapier
  const limit = parseInt(s.hot_daily) || 0;
  const ck = "hotcnt:" + c.code + ":" + today();
  if (limit > 0) {
    const r = await env.DB.prepare("SELECT v FROM blobs WHERE k = ?").bind(ck).first();
    if (r && +r.v >= limit) return err(429, `Had carian hari ini (${limit}) sudah dicapai. Cuba kata kunci yang sudah dicari, atau esok.`);
  }
  const base = cursor ? { cursor, country_code: country } : { queries: q, country_code: country, order: "total_sale_nd_cnt" };
  // 5xx / 429 = gangguan di pihak Scrapier (tidak dicaj). Cuba beberapa cara sebelum mengalah.
  const tries = [
    { method: "GET", url: SCRAPIER + "?" + new URLSearchParams(base).toString() },
    { method: "POST", url: SCRAPIER, body: JSON.stringify(base) },
    { method: "GET", url: SCRAPIER + "?" + new URLSearchParams({ ...base, use_proxy: "false" }).toString() },
  ];
  let r = null, text = "";
  const log = [];
  for (let i = 0; i < tries.length; i++) {
    const t = tries[i];
    try {
      r = await fetch(t.url, {
        method: t.method,
        headers: { "X-API-Key": s.scr_key, accept: "application/json", ...(t.body ? { "content-type": "application/json" } : {}) },
        body: t.body,
      });
      text = await r.text();
      log.push(`${t.method}${i === 2 ? "/np" : ""}:${r.status}`);
    } catch (e) {
      r = null;
      text = String(e && e.message || e);
      log.push(`${t.method}:ERR`);
    }
    if (r && r.status < 500 && r.status !== 429) break;
    if (i < tries.length - 1) await new Promise((res) => setTimeout(res, 1500 * (i + 1)));
  }
  if (r && (r.status >= 500 || r.status === 429)) {
    let msg = "";
    try { const j = JSON.parse(text); msg = j.detail || (j.error && (j.error.message || j.error)) || j.message || ""; } catch (_) { msg = text; }
    return err(502, `Scrapier gangguan [${log.join(" ")}] ${String(msg).replace(/\s+/g, " ").slice(0, 140)}`.trim());
  }
  if (!r) return err(502, "Tidak dapat hubungi Scrapier. Cuba lagi sebentar.");
  let o = {};
  try { o = JSON.parse(text); } catch (_) {}
  if (!r.ok) {
    if (r.status === 402) return err(502, "Kredit Scrapier admin sudah habis. Hubungi admin.");
    if (r.status === 401 || r.status === 403) return err(502, "API key Scrapier tidak sah. Hubungi admin.");
    if (r.status >= 500 || r.status === 429) return err(502, `Scrapier sedang sibuk / gangguan (${r.status}). Cuba lagi sebentar.`);
    return err(502, "Scrapier: " + (o.detail || (o.error && (o.error.message || o.error)) || o.message || text.slice(0, 120)));
  }
  const data = o.data && typeof o.data === "object" ? o.data : {};
  const list = Array.isArray(data.products) ? data.products : [];
  const out = { q, at: Date.now(), products: list.map(mapProduct).filter((p) => p.name), next_cursor: data.next_cursor || "" };
  await env.DB.prepare("INSERT INTO blobs(k, v) VALUES(?, ?) ON CONFLICT(k) DO UPDATE SET v = excluded.v").bind(key, JSON.stringify(out)).run();
  if (limit > 0) {
    await env.DB.prepare("INSERT INTO blobs(k, v) VALUES(?, '1') ON CONFLICT(k) DO UPDATE SET v = CAST(v AS INTEGER) + 1").bind(ck).run();
  }
  return json({ ok: true, cached: false, ...out });
}

/** Tebus kupon (kod admin yang belum diguna) ke dalam akaun yang sedang log masuk. */
async function redeem(req, env, c) {
  const b = await req.json().catch(() => ({}));
  const code = String(b.code || "").trim().toUpperCase();
  if (!code) return err(400, "Masukkan kod kupon");
  if (code === c.code) return err(400, "Ini kod akaun anda sendiri");
  const k = await env.DB.prepare("SELECT * FROM codes WHERE code = ?").bind(code).first();
  if (!k || k.username) return err(404, "Kod kupon tidak sah");
  if (k.status === "redeemed" || k.activated_at) return err(409, "Kupon ini sudah digunakan");
  if (k.status !== "active") return err(403, "Kupon ini telah dinyahaktifkan");
  const now = Date.now();
  const who = c.username || c.code;
  const claimed = await env.DB.prepare(
    "UPDATE codes SET status = 'redeemed', activated_at = ?1, note = TRIM(note || ' · ditebus oleh ' || ?2) " +
    "WHERE code = ?3 AND activated_at = 0 AND status = 'active'"
  ).bind(now, who, code).run();
  if (!claimed.meta.changes) return err(409, "Kupon ini sudah digunakan");

  const msg = await applyPackage(env, c.code, k, "coupon", `Kupon ${code}`);
  const s = await settings(env);
  const fresh = await env.DB.prepare("SELECT * FROM codes WHERE code = ?").bind(c.code).first();
  return json({ ok: true, message: msg, account: accountState(fresh, s) });
}

function publicConfig(s) {
  return {
    ok: true,
    telegram: s.telegram, whatsapp: s.whatsapp,
    broadcast: s.bc_on === "1" && (s.bc_title || s.bc_text) ? {
      id: s.bc_id, title: s.bc_title, text: s.bc_text, btn_label: s.bc_btn_label, btn_link: s.bc_btn_link,
    } : null,
  };
}

async function proxyNexabot(env, path, req) {
  const s = await settings(env);
  if (!s.nx_key) return err(503, "Server belum ada API key. Hubungi admin.");
  return fetch(NX + path, {
    method: req ? req.method : "GET",
    headers: { "x-api-key": s.nx_key, "content-type": "application/json" },
    body: req ? req.body : undefined,
  });
}

async function video(req, env, c, url) {
  const model = url.searchParams.get("model") === "veo" ? "veo" : "omni";
  const s = await settings(env);
  const cost = Math.max(0, parseInt(model === "veo" ? s.cost_veo : s.cost_omni) || 0);
  const denied = await charge(env, c, cost, s, model === "veo" ? "Video Veo 3.1" : "Video Omni");
  if (denied) return denied;
  let r;
  try {
    r = await proxyNexabot(env, model === "veo" ? "/api/v1/veo" : "/api/v1/api", req);
  } catch (e) {
    await refund(env, c.code, cost, effKind(c));
    return err(502, "Penyedia video tidak dapat dihubungi");
  }
  const text = await r.text();
  let o = {};
  try { o = JSON.parse(text); } catch (_) {}
  if (!r.ok || !o.ok || !o.job_id) {
    await refund(env, c.code, cost, effKind(c));
    return err(r.status >= 400 ? r.status : 502, o.error || `Penyedia: HTTP ${r.status}`);
  }
  await env.DB.prepare("INSERT OR REPLACE INTO jobs(id, code, model, cost, created_at) VALUES(?, ?, ?, ?, ?)")
    .bind(o.job_id, c.code, model, effKind(c) === "coins" ? cost : 0, Date.now()).run();
  const fresh = await env.DB.prepare("SELECT * FROM codes WHERE code = ?").bind(c.code).first();
  return json({ ok: true, job_id: o.job_id, status: o.status, account: accountState(fresh, s) });
}

async function videoStatus(env, c, model, id, download) {
  const j = await env.DB.prepare("SELECT * FROM jobs WHERE id = ?").bind(id).first();
  if (!j || j.code !== c.code) return err(404, "Job tidak dijumpai");
  const base = model === "veo" ? `/api/v1/veo/jobs/${id}` : `/api/v1/jobs/${id}`;
  if (download) {
    const r = await proxyNexabot(env, base + "/download");
    return new Response(r.body, { status: r.status, headers: { "content-type": r.headers.get("content-type") || "video/mp4" } });
  }
  const r = await proxyNexabot(env, base);
  const text = await r.text();
  let o = {};
  try { o = JSON.parse(text); } catch (_) {}
  const job = o.job || o;
  if (job && job.status === "failed" && !j.refunded) {
    const upd = await env.DB.prepare("UPDATE jobs SET refunded = 1 WHERE id = ? AND refunded = 0").bind(id).run();
    if (upd.meta.changes) await refund(env, c.code, j.cost, j.cost > 0 ? "coins" : "unlimited");
  }
  return new Response(text, { status: r.status, headers: { "content-type": "application/json" } });
}

// Gambar:
//  - Tanpa gambar rujukan: Nano Banana Pro (mode "img") — job_id, server tunggu siap.
//  - Dengan gambar rujukan (image to image): Nano Banana Pro 2.1 (/api/v1/image, segerak).
// Kedua-dua pulangkan { ok, image: { url } } kepada app.
const IMG_ASPECT = { "1:1": 1, "16:9": 2, "9:16": 5 };
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

async function image(req, env, c) {
  let body = {};
  try { body = await req.json(); } catch (_) {}
  const prompt = String(body.prompt || "").trim().slice(0, 4000);
  if (prompt.length < 3) return err(400, "Tulis prompt dulu");
  const refs = Array.isArray(body.images) ? body.images.filter((x) => typeof x === "string" && x.startsWith("data:image/")).slice(0, 10) : [];
  const aspect = IMG_ASPECT[body.aspect] || 5; // default 9:16

  const s = await settings(env);
  if (!s.nx_key) return err(503, "Server belum ada API key. Hubungi admin.");
  const cost = Math.max(0, parseInt(refs.length ? s.cost_image_ref : s.cost_image) || 0);
  const denied = await charge(env, c, cost, s, refs.length ? "Gambar AI (dari gambar)" : "Gambar AI");
  if (denied) return denied;
  const fail = async (status, msg) => {
    await refund(env, c.code, cost, effKind(c));
    return err(status, msg);
  };
  const call = (path, payload) => fetch(NX + path, {
    method: payload ? "POST" : "GET",
    headers: { "x-api-key": s.nx_key, "content-type": "application/json" },
    body: payload ? JSON.stringify(payload) : undefined,
  }).then(async (r) => {
    let o = {};
    try { o = JSON.parse(await r.text()); } catch (_) {}
    return { r, o };
  });

  if (refs.length) {
    // Image to image: Nano Banana Pro 2.1
    let res;
    try {
      res = await call("/api/v1/image", { prompt, images: refs, aspect: IMG_ASPECT[body.aspect] ? body.aspect : "9:16" });
    } catch (e) {
      return fail(502, "Penyedia gambar tidak dapat dihubungi");
    }
    const url = res.o.image && res.o.image.url;
    if (!res.r.ok || !res.o.ok || !url) {
      return fail(res.r.status >= 400 ? res.r.status : 502, res.o.error || `Penyedia: HTTP ${res.r.status}`);
    }
    return json({ ok: true, image: res.o.image, model_label: "Nano Banana Pro 2.1" });
  }

  let start;
  try {
    start = await call("/api/v1/api", { mode: "img", prompt, aspect });
  } catch (e) {
    return fail(502, "Penyedia gambar tidak dapat dihubungi");
  }
  const { r, o } = start;
  if (!r.ok || !o.ok || !o.job_id) {
    return fail(r.status >= 400 ? r.status : 502, o.error || `Penyedia: HTTP ${r.status}`);
  }

  // Semak status setiap 3 saat, maksimum ~2 minit
  for (let i = 0; i < 40; i++) {
    await sleep(3000);
    let st;
    try { st = await call(`/api/v1/jobs/${o.job_id}`); } catch (_) { continue; }
    const job = st.o.job || st.o;
    if (job.status === "failed") return fail(502, job.error || "Jana gambar gagal");
    if (job.status === "done") {
      const url = job.storage_url;
      if (!url) return fail(502, "Penyedia tak pulangkan URL gambar");
      return json({
        ok: true,
        image: { url, width: job.width || null, height: job.height || null },
        model_label: "Nano Banana Pro",
      });
    }
  }
  return fail(504, "Gambar mengambil masa terlalu lama. Cuba lagi.");
}

async function gemini(req, env, c, model) {
  const s = await settings(env);
  if (!accountState(c, s).active) return err(402, "Pakej tamat / koin habis", { reason: "inactive", contact: { telegram: s.telegram, whatsapp: s.whatsapp } });
  if (!s.gemini_key) return err(503, "Server belum ada API key Gemini. Hubungi admin.");
  // hanya model teks yang ditetapkan admin (elak guna proxy ini untuk jana gambar percuma)
  const m = String(s.prompt_model).replace(/[^a-zA-Z0-9.\-]/g, "");
  const r = await fetch(`${GEMINI}${m}:generateContent`, {
    method: "POST",
    headers: { "x-goog-api-key": s.gemini_key, "content-type": "application/json" },
    body: req.body,
  });
  return new Response(r.body, { status: r.status, headers: { "content-type": "application/json" } });
}

// ---------- admin ----------

async function isAdmin(req, env) {
  const pw = req.headers.get("x-admin") || "";
  if (!pw) return false;
  const s = await settings(env);
  const ok = s.admin_pw_hash ? (await sha256(pw)) === s.admin_pw_hash : (env.ADMIN_PASSWORD && pw === env.ADMIN_PASSWORD);
  if (!ok) await new Promise((r) => setTimeout(r, 1500)); // perlahankan teka kata laluan
  return ok;
}

const mask = (v) => (v ? "…" + String(v).slice(-4) : "");

async function admin(req, env, url, parts) {
  if (!(await isAdmin(req, env))) return err(401, "Kata laluan admin salah");
  const what = parts[2] || "";
  const s = await settings(env);

  if (what === "login") return json({ ok: true });

  if (what === "settings") {
    if (req.method === "POST") {
      const b = await req.json().catch(() => ({}));
      for (const k of ["nx_key", "gemini_key", "cost_omni", "cost_veo", "cost_image", "cost_image_ref", "prompt_model", "ty_key", "ty_cat", "scr_key", "nxs_key", "hot_country", "hot_cache_hours", "hot_daily",
        "spin_limit", "earn_wait", "p_one", "p_five", "signup_coins"]) {
        if (b[k] !== undefined && String(b[k]).trim() !== "") await setSetting(env, k, String(b[k]).trim());
      }
      // medan yang boleh dikosongkan
      for (const k of ["telegram", "whatsapp", "earn_links", "ty_email", "ty_sandbox", "ty_qr", "ty_fee_customer", "ty_on", "tng_on", "hot_on", "hot_keywords", "hot_provider", "rank_on", "rank_categories"]) {
        if (b[k] !== undefined) await setSetting(env, k, String(b[k]).trim());
      }
      return json({ ok: true });
    }
    return json({
      ok: true,
      nx_key: mask(s.nx_key), gemini_key: mask(s.gemini_key),
      telegram: s.telegram, whatsapp: s.whatsapp,
      cost_omni: +s.cost_omni, cost_veo: +s.cost_veo, cost_image: +s.cost_image, cost_image_ref: +s.cost_image_ref, prompt_model: s.prompt_model,
      spin_limit: +s.spin_limit, earn_wait: +s.earn_wait, p_one: +s.p_one, p_five: +s.p_five,
      signup_coins: +s.signup_coins, earn_links: s.earn_links,
      ty_key: mask(s.ty_key), ty_cat: s.ty_cat, ty_email: s.ty_email, ty_sandbox: s.ty_sandbox === "1", ty_qr: s.ty_qr === "1",
      ty_fee_customer: s.ty_fee_customer === "1", ty_on: s.ty_on === "1", tng_on: s.tng_on === "1",
      callback_url: `${url.origin}/v1/pay/callback`,
      scr_key: mask(s.scr_key), hot_on: s.hot_on === "1", hot_country: s.hot_country, hot_cache_hours: +s.hot_cache_hours,
      hot_daily: +s.hot_daily, hot_keywords: s.hot_keywords,
      nxs_key: mask(s.nxs_key), hot_provider: s.hot_provider, rank_on: s.rank_on === "1", rank_categories: s.rank_categories,
      bc_on: s.bc_on === "1", bc_title: s.bc_title, bc_text: s.bc_text, bc_btn_label: s.bc_btn_label, bc_btn_link: s.bc_btn_link,
    });
  }

  if (what === "broadcast" && req.method === "POST") {
    const b = await req.json().catch(() => ({}));
    await setSetting(env, "bc_title", String(b.title || "").trim());
    await setSetting(env, "bc_text", String(b.text || "").trim());
    await setSetting(env, "bc_btn_label", String(b.btn_label || "").trim());
    await setSetting(env, "bc_btn_link", String(b.btn_link || "").trim());
    await setSetting(env, "bc_on", b.on ? "1" : "0");
    if (b.on) await setSetting(env, "bc_id", String(Date.now())); // id baru = popup keluar semula pada semua user
    return json({ ok: true });
  }

  if (what === "tngqr" && req.method === "POST") {
    const b = await req.json().catch(() => ({}));
    const img = String(b.image || "");
    if (!img.startsWith("data:image/") || img.length > 1500000) return err(400, "Gambar QR tidak sah / terlalu besar");
    await env.DB.prepare("INSERT INTO blobs(k, v) VALUES('tngqr', ?) ON CONFLICT(k) DO UPDATE SET v = excluded.v").bind(img).run();
    return json({ ok: true });
  }

  if (what === "packages") {
    const id = parseInt(parts[3]) || 0;
    if (req.method === "GET") return json({ ok: true, packages: await listPackages(env, true) });
    if (req.method === "DELETE" && id) {
      await env.DB.prepare("DELETE FROM packages WHERE id = ?").bind(id).run();
      return json({ ok: true });
    }
    if (req.method === "POST") {
      const b = await req.json().catch(() => ({}));
      const kind = b.kind === "unlimited" ? "unlimited" : "coins";
      const price = Math.round(parseFloat(b.price) * 100) || 0;
      if (!String(b.name || "").trim()) return err(400, "Masukkan nama pakej");
      if (price < 100) return err(400, "Harga minimum RM1.00");
      const vals = [String(b.name).trim().slice(0, 40), kind, kind === "coins" ? Math.max(parseInt(b.coins) || 0, 1) : 0,
        Math.max(parseInt(b.days) || 0, 0), Math.max(parseInt(b.daily_limit) || 0, 0), price,
        String(b.tag || "").trim().slice(0, 20), b.active === false ? 0 : 1, parseInt(b.sort) || 0,
        Math.min(Math.max(parseInt(b.discount) || 0, 0), 90)];
      if (id) {
        await env.DB.prepare("UPDATE packages SET name=?, kind=?, coins=?, days=?, daily_limit=?, price=?, tag=?, active=?, sort=?, discount=? WHERE id=?")
          .bind(...vals, id).run();
      } else {
        await env.DB.prepare("INSERT INTO packages(name, kind, coins, days, daily_limit, price, tag, active, sort, discount) VALUES(?,?,?,?,?,?,?,?,?,?)")
          .bind(...vals).run();
      }
      return json({ ok: true });
    }
  }

  if (what === "orders") {
    const id = parts[3] || "";
    if (!id) {
      const st = url.searchParams.get("status") || "";
      const { results } = st
        ? await env.DB.prepare("SELECT o.*, c.username, c.phone FROM orders o LEFT JOIN codes c ON c.code = o.code WHERE o.status = ? ORDER BY o.created_at DESC LIMIT 200").bind(st).all()
        : await env.DB.prepare("SELECT o.*, c.username, c.phone FROM orders o LEFT JOIN codes c ON c.code = o.code ORDER BY o.created_at DESC LIMIT 200").all();
      return json({ ok: true, orders: results.map((o) => ({ ...orderOut(o), username: o.username || "", phone: o.phone || "" })) });
    }
    if (parts[4] === "proof") return await blobResponse(env, "proof:" + id);
    const o = await env.DB.prepare("SELECT * FROM orders WHERE id = ?").bind(id).first();
    if (!o) return err(404, "Pesanan tidak dijumpai");
    const b = await req.json().catch(() => ({}));
    if (b.action === "approve") {
      const done = await fulfill(env, o, o.method === "tng" ? "QR TNG" : "disahkan admin", "");
      if (!done) return err(409, "Pesanan ini sudah diproses");
    } else if (b.action === "reject") {
      await env.DB.prepare("UPDATE orders SET status = 'rejected', note = ? WHERE id = ? AND status IN ('pending', 'review')")
        .bind(String(b.note || "").slice(0, 200), id).run();
    } else if (b.action === "check") {
      await verifyToyyib(env, s, o);
    } else return err(400, "Tindakan tidak dikenali");
    return json({ ok: true });
  }

  if (what === "stats") {
    const now = Date.now(), d = today();
    const q = async (sql, ...a) => (await env.DB.prepare(sql).bind(...a).first()) || {};
    const total = await q("SELECT COUNT(*) n FROM codes WHERE activated_at > 0");
    const day = await q("SELECT COUNT(*) n FROM codes WHERE last_seen > ?", now - DAY);
    const week = await q("SELECT COUNT(*) n FROM codes WHERE last_seen > ?", now - 7 * DAY);
    const signups = await q("SELECT COUNT(*) n FROM codes WHERE username IS NOT NULL");
    const spent = await q("SELECT COALESCE(SUM(spent_total),0) n FROM codes");
    const earned = await q("SELECT COALESCE(SUM(earned_total),0) n FROM codes");
    const spinsToday = await q("SELECT COALESCE(SUM(spins_today),0) n FROM codes WHERE spins_day = ?", d);
    const jobsToday = await q("SELECT COUNT(*) n FROM ledger WHERE kind = 'spend' AND created_at > ?", now - DAY);
    const review = await q("SELECT COUNT(*) n FROM orders WHERE status = 'review'");
    const sales = await q("SELECT COALESCE(SUM(amount),0) n FROM orders WHERE status = 'paid'");
    const sales30 = await q("SELECT COALESCE(SUM(amount),0) n FROM orders WHERE status = 'paid' AND paid_at > ?", now - 30 * DAY);
    return json({
      ok: true, users_total: total.n || 0, active_24h: day.n || 0, active_7d: week.n || 0, signups: signups.n || 0,
      coins_spent: spent.n || 0, coins_earned: earned.n || 0, spins_today: spinsToday.n || 0, jobs_24h: jobsToday.n || 0,
      orders_review: review.n || 0, sales_total: sales.n || 0, sales_30d: sales30.n || 0,
    });
  }

  if (what === "password" && req.method === "POST") {
    const b = await req.json().catch(() => ({}));
    const n = String(b.new || "");
    if (n.length < 6) return err(400, "Sekurang-kurangnya 6 aksara");
    await setSetting(env, "admin_pw_hash", await sha256(n));
    return json({ ok: true });
  }

  if (what === "credit") {
    if (!s.nx_key) return err(400, "Tiada API key");
    const r = await fetch(NX + "/api/v1/api/credit", { headers: { "x-api-key": s.nx_key } });
    return new Response(r.body, { status: r.status, headers: { "content-type": "application/json" } });
  }

  if (what === "codes") {
    let code = parts[3] ? decodeURIComponent(parts[3]).toUpperCase() : "";
    if (code) {
      const byUser = await env.DB.prepare("SELECT code FROM codes WHERE username = ?").bind(code.toLowerCase()).first();
      if (byUser) code = byUser.code;
    }
    if (!code && req.method === "GET") {
      const qs = (url.searchParams.get("q") || "").trim();
      const { results } = qs
        ? await env.DB.prepare("SELECT * FROM codes WHERE code LIKE ?1 OR username LIKE ?1 OR note LIKE ?1 OR phone LIKE ?2 ORDER BY created_at DESC LIMIT 500")
            .bind("%" + qs + "%", "%" + (qs.replace(/\D/g, "").replace(/^0/, "") || qs) + "%").all()
        : await env.DB.prepare("SELECT * FROM codes ORDER BY created_at DESC LIMIT 500").all();
      return json({ ok: true, codes: results.map((c) => ({ ...accountState(c, s), note: c.note, status: c.status, device: c.device ? "terikat" : "", activated_at: c.activated_at, total_used: c.total_used, days: c.days, created_at: c.created_at, last_seen: c.last_seen || 0 })) });
    }
    if (!code && req.method === "POST") {
      const b = await req.json().catch(() => ({}));
      const kind = b.kind === "unlimited" ? "unlimited" : "coins";
      const n = Math.min(Math.max(parseInt(b.count) || 1, 1), 50);
      const made = [];
      for (let i = 0; i < n; i++) {
        const cd = n === 1 && b.code ? String(b.code).trim().toUpperCase() : newCode();
        await env.DB.prepare(
          "INSERT INTO codes(code, kind, coins, days, daily_limit, note, created_at) VALUES(?, ?, ?, ?, ?, ?, ?)"
        ).bind(cd, kind, kind === "coins" ? Math.max(parseInt(b.coins) || 0, 0) : 0,
          Math.max(parseInt(b.days) || 0, 0), Math.max(parseInt(b.daily_limit) || 0, 0),
          String(b.note || ""), Date.now()).run();
        made.push(cd);
      }
      return json({ ok: true, codes: made });
    }
    if (code && req.method === "DELETE") {
      await env.DB.prepare("DELETE FROM codes WHERE code = ?").bind(code).run();
      await env.DB.prepare("DELETE FROM ledger WHERE code = ?").bind(code).run();
      return json({ ok: true });
    }
    if (code && req.method === "POST") {
      const b = await req.json().catch(() => ({}));
      const c = await env.DB.prepare("SELECT * FROM codes WHERE code = ?").bind(code).first();
      if (!c) return err(404, "Kod tidak dijumpai");
      const n = parseInt(b.value) || 0;
      switch (b.action) {
        case "add_coins":
          await env.DB.prepare("UPDATE codes SET coins = MAX(coins + ?, 0) WHERE code = ?").bind(n, code).run();
          if (n) await ledger(env, code, n, "admin", n > 0 ? "Tambahan daripada admin" : "Ditolak oleh admin");
          break;
        case "add_days": {
          const base = c.expires_at && c.expires_at > Date.now() ? c.expires_at : Date.now();
          if (c.activated_at) {
            await env.DB.prepare("UPDATE codes SET expires_at = ? WHERE code = ?").bind(base + n * DAY, code).run();
          } else {
            await env.DB.prepare("UPDATE codes SET days = MAX(days + ?, 0) WHERE code = ?").bind(n, code).run();
          }
          break;
        }
        case "daily_limit":
          await env.DB.prepare("UPDATE codes SET daily_limit = ? WHERE code = ?").bind(Math.max(n, 0), code).run(); break;
        case "reset_device":
          await env.DB.prepare("UPDATE codes SET device = NULL, token = NULL WHERE code = ?").bind(code).run(); break;
        case "disable":
          await env.DB.prepare("UPDATE codes SET status = 'disabled' WHERE code = ?").bind(code).run(); break;
        case "enable":
          await env.DB.prepare("UPDATE codes SET status = 'active' WHERE code = ?").bind(code).run(); break;
        case "note":
          await env.DB.prepare("UPDATE codes SET note = ? WHERE code = ?").bind(String(b.text || ""), code).run(); break;
        default:
          return err(400, "Tindakan tidak dikenali");
      }
      return json({ ok: true });
    }
  }
  return err(404, "Tidak dijumpai");
}

// ---------- penghala ----------

export default {
  async fetch(req, env) {
    const url = new URL(req.url);
    const parts = url.pathname.split("/").filter(Boolean); // ["v1", ...]
    try {
      if (parts[0] !== "v1") return json({ ok: true, name: "Studio Jana API" });
      await ensureSchema(env);
      if (parts[1] === "admin") return await admin(req, env, url, parts);
      if (parts[1] === "activate" && req.method === "POST") return await activate(req, env);
      if (parts[1] === "signup" && req.method === "POST") return await signup(req, env);
      if (parts[1] === "login" && req.method === "POST") return await login(req, env);
      if (parts[1] === "contact" || parts[1] === "config") return json(publicConfig(await settings(env)));
      if (parts[1] === "hot" && parts[2] === "keywords") {
        const s = await settings(env);
        const searchOn = s.hot_on === "1" && !!(s.hot_provider === "nexscope" ? s.nxs_key : s.scr_key);
        return json({
          ok: true, on: searchOn, keywords: hotKeywords(s), country: s.hot_country,
          rank_on: s.rank_on === "1" && !!s.nxs_key,
          categories: rankCategories(s).map((c) => ({ label: c.label, value: c.value, parent: c.parent })),
        });
      }
      if (parts[1] === "packages") {
        const s = await settings(env);
        return json({ ok: true, packages: await listPackages(env, false), methods: payMethods(s) });
      }
      if (parts[1] === "pay" && parts[2] === "callback") return await payCallback(req, env);
      if (parts[1] === "pay" && parts[2] === "return") return payReturnPage(url);
      if (parts[1] === "pay" && parts[2] === "tngqr") return await blobResponse(env, "tngqr");

      const c = await auth(req, env);
      if (!c) return err(401, "Sila log masuk dahulu", { reason: "unauthorized" });

      if (parts[1] === "me") {
        const s = await settings(env);
        return json({ ...accountState(c, s), earn: earnState(c, s) });
      }
      if (parts[1] === "history") return await history(env, c);
      if (parts[1] === "redeem" && req.method === "POST") return await redeem(req, env, c);
      if (parts[1] === "phone" && req.method === "POST") return await setPhone(req, env, c);
      if (parts[1] === "hot" && parts[2] === "search" && req.method === "POST") return await hotSearch(req, env, c);
      if (parts[1] === "hot" && parts[2] === "rank" && req.method === "POST") return await hotRank(req, env, c);
      if (parts[1] === "pay" && parts[2] === "create" && req.method === "POST") return await createOrder(req, env, c, url);
      if (parts[1] === "pay" && parts[2] === "proof" && req.method === "POST") return await submitProof(req, env, c);
      if (parts[1] === "pay" && parts[2] === "orders") {
        const { results } = await env.DB.prepare("SELECT * FROM orders WHERE code = ? ORDER BY created_at DESC LIMIT 50").bind(c.code).all();
        return json({ ok: true, orders: results.map(orderOut) });
      }
      if (parts[1] === "pay" && parts[2] === "status" && parts[3]) {
        const o = await env.DB.prepare("SELECT * FROM orders WHERE id = ?").bind(parts[3]).first();
        if (!o || o.code !== c.code) return err(404, "Pesanan tidak dijumpai");
        const s = await settings(env);
        const st = await verifyToyyib(env, s, o).catch(() => o.status);
        const fresh = await env.DB.prepare("SELECT * FROM codes WHERE code = ?").bind(c.code).first();
        return json({ ok: true, status: st, account: accountState(fresh, s) });
      }
      if (parts[1] === "earn" && !parts[2]) return json(earnState(c, await settings(env)));
      if (parts[1] === "earn" && parts[2] === "spin" && req.method === "POST") return await spin(env, c);
      if (parts[1] === "earn" && parts[2] === "claim" && req.method === "POST") return await claim(req, env, c);
      if (parts[1] === "video" && req.method === "POST" && !parts[2]) return await video(req, env, c, url);
      if (parts[1] === "video" && parts[2] && parts[3]) return await videoStatus(env, c, parts[2], parts[3], parts[4] === "download");
      if (parts[1] === "image" && req.method === "POST") return await image(req, env, c);
      if (parts[1] === "gemini" && req.method === "POST") return await gemini(req, env, c, parts[2]);
      return err(404, "Tidak dijumpai");
    } catch (e) {
      return err(500, "Ralat server: " + (e && e.message ? e.message : e));
    }
  },
};
