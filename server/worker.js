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
  prompt_model: "gemini-3.1-flash-lite",
  telegram: "",
  whatsapp: "",
};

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

function accountState(c, s) {
  const now = Date.now();
  let active = c.status === "active";
  let reason = active ? "" : "disabled";
  if (active && c.expires_at && now > c.expires_at) { active = false; reason = "expired"; }
  if (active && c.kind === "coins" && c.coins <= 0) { active = false; reason = "no_coins"; }
  const usedToday = c.used_day === today() ? c.used_today : 0;
  return {
    ok: true,
    code: c.code,
    kind: c.kind,
    coins: c.coins,
    expires_at: c.expires_at,
    daily_limit: c.daily_limit,
    used_today: usedToday,
    active,
    reason,
    costs: { omni: +s.cost_omni, veo: +s.cost_veo, image: +s.cost_image },
    contact: { telegram: s.telegram, whatsapp: s.whatsapp },
  };
}

async function auth(req, env) {
  const t = (req.headers.get("authorization") || "").replace(/^Bearer\s+/i, "").trim();
  const dev = (req.headers.get("x-device") || "").trim();
  if (!t || !dev) return null;
  const c = await env.DB.prepare("SELECT * FROM codes WHERE token = ?").bind(t).first();
  if (!c || c.device !== dev) return null;
  return c;
}

/** Tolak kos. Pulang null kalau berjaya, atau Response ralat (402/429). */
async function charge(env, c, cost, s) {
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
  if (c.kind === "coins") {
    const r = await env.DB.prepare(
      "UPDATE codes SET coins = coins - ?1, total_used = total_used + 1, " +
      "used_today = CASE WHEN used_day = ?2 THEN used_today + 1 ELSE 1 END, used_day = ?2 " +
      "WHERE code = ?3 AND coins >= ?1"
    ).bind(cost, day, c.code).run();
    if (!r.meta.changes) {
      return err(402, `Koin tidak cukup (perlu ${cost}). Sila tambah koin.`, { reason: "no_coins", contact: st.contact });
    }
  } else {
    await env.DB.prepare(
      "UPDATE codes SET total_used = total_used + 1, " +
      "used_today = CASE WHEN used_day = ?1 THEN used_today + 1 ELSE 1 END, used_day = ?1 WHERE code = ?2"
    ).bind(day, c.code).run();
  }
  return null;
}

async function refund(env, code, cost, kind) {
  if (kind === "coins") {
    await env.DB.prepare("UPDATE codes SET coins = coins + ?, used_today = MAX(used_today - 1, 0) WHERE code = ?")
      .bind(cost, code).run();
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

async function proxyNexabot(env, path, req) {
  const s = await settings(env);
  if (!s.nx_key) return err(503, "Server belum ada API key Nexabot. Hubungi admin.");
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
  const denied = await charge(env, c, cost, s);
  if (denied) return denied;
  let r;
  try {
    r = await proxyNexabot(env, model === "veo" ? "/api/v1/veo" : "/api/v1/api", req);
  } catch (e) {
    await refund(env, c.code, cost, c.kind);
    return err(502, "Penyedia video tidak dapat dihubungi");
  }
  const text = await r.text();
  let o = {};
  try { o = JSON.parse(text); } catch (_) {}
  if (!r.ok || !o.ok || !o.job_id) {
    await refund(env, c.code, cost, c.kind);
    return err(r.status >= 400 ? r.status : 502, o.error || `Penyedia: HTTP ${r.status}`);
  }
  await env.DB.prepare("INSERT OR REPLACE INTO jobs(id, code, model, cost, created_at) VALUES(?, ?, ?, ?, ?)")
    .bind(o.job_id, c.code, model, cost, Date.now()).run();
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
    if (upd.meta.changes) await refund(env, c.code, j.cost, c.kind);
  }
  return new Response(text, { status: r.status, headers: { "content-type": "application/json" } });
}

async function image(req, env, c) {
  const s = await settings(env);
  const cost = Math.max(0, parseInt(s.cost_image) || 0);
  const denied = await charge(env, c, cost, s);
  if (denied) return denied;
  let r;
  try {
    r = await proxyNexabot(env, "/api/v1/image", req);
  } catch (e) {
    await refund(env, c.code, cost, c.kind);
    return err(502, "Penyedia gambar tidak dapat dihubungi");
  }
  const text = await r.text();
  let o = {};
  try { o = JSON.parse(text); } catch (_) {}
  if (!r.ok || !o.ok) {
    await refund(env, c.code, cost, c.kind);
    return err(r.status >= 400 ? r.status : 502, o.error || `Penyedia: HTTP ${r.status}`);
  }
  return new Response(text, { status: 200, headers: { "content-type": "application/json" } });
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
      for (const k of ["nx_key", "gemini_key", "telegram", "whatsapp", "cost_omni", "cost_veo", "cost_image", "prompt_model"]) {
        if (b[k] !== undefined && String(b[k]).trim() !== "") await setSetting(env, k, String(b[k]).trim());
      }
      return json({ ok: true });
    }
    return json({
      ok: true,
      nx_key: mask(s.nx_key), gemini_key: mask(s.gemini_key),
      telegram: s.telegram, whatsapp: s.whatsapp,
      cost_omni: +s.cost_omni, cost_veo: +s.cost_veo, cost_image: +s.cost_image, prompt_model: s.prompt_model,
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
    if (!s.nx_key) return err(400, "Tiada key Nexabot");
    const r = await fetch(NX + "/api/v1/api/credit", { headers: { "x-api-key": s.nx_key } });
    return new Response(r.body, { status: r.status, headers: { "content-type": "application/json" } });
  }

  if (what === "codes") {
    const code = parts[3] ? decodeURIComponent(parts[3]).toUpperCase() : "";
    if (!code && req.method === "GET") {
      const { results } = await env.DB.prepare("SELECT * FROM codes ORDER BY created_at DESC LIMIT 500").all();
      return json({ ok: true, codes: results.map((c) => ({ ...accountState(c, s), note: c.note, status: c.status, device: c.device ? "terikat" : "", activated_at: c.activated_at, total_used: c.total_used, days: c.days, created_at: c.created_at })) });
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
      return json({ ok: true });
    }
    if (code && req.method === "POST") {
      const b = await req.json().catch(() => ({}));
      const c = await env.DB.prepare("SELECT * FROM codes WHERE code = ?").bind(code).first();
      if (!c) return err(404, "Kod tidak dijumpai");
      const n = parseInt(b.value) || 0;
      switch (b.action) {
        case "add_coins":
          await env.DB.prepare("UPDATE codes SET coins = MAX(coins + ?, 0) WHERE code = ?").bind(n, code).run(); break;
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
      if (parts[1] === "admin") return await admin(req, env, url, parts);
      if (parts[1] === "activate" && req.method === "POST") return await activate(req, env);
      if (parts[1] === "contact") {
        const s = await settings(env);
        return json({ ok: true, telegram: s.telegram, whatsapp: s.whatsapp });
      }

      const c = await auth(req, env);
      if (!c) return err(401, "Sila aktifkan app dengan kod anda", { reason: "unauthorized" });

      if (parts[1] === "me") return json(accountState(c, await settings(env)));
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
