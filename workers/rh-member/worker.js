var __defProp = Object.defineProperty;
var __name = (target, value) => __defProp(target, "name", { value, configurable: true });

// worker.js
import { connect } from "cloudflare:sockets";
var __defProp2 = Object.defineProperty;
var __name2 = /* @__PURE__ */ __name((target, value) => __defProp2(target, "name", { value, configurable: true }), "__name");
var __defProp22 = Object.defineProperty;
var __name22 = /* @__PURE__ */ __name2((target, value) => __defProp22(target, "name", { value, configurable: true }), "__name");
var RELAY_BLOCK_HOSTS = /^(localhost$|127\.|10\.|192\.168\.|172\.(1[6-9]|2[0-9]|3[01])\.|169\.254\.|0\.|::1$)/;
async function relayFetch(request) {
  let body;
  try {
    body = await request.json();
  } catch (e) {
    return json({ error: "bad_body" }, 400);
  }
  let u;
  try {
    u = new URL(body.url || "");
  } catch (e) {
    return json({ error: "bad_url" }, 400);
  }
  if (RELAY_BLOCK_HOSTS.test(u.hostname.toLowerCase())) return json({ error: "host_not_allowed" }, 403);
  const port = u.port ? parseInt(u.port, 10) : u.protocol === "https:" ? 443 : 80;
  const method = (body.method || "GET").toUpperCase();
  const inHeaders = body.headers || {};
  let reqBody = null;
  if (body.bodyB64) reqBody = Uint8Array.from(atob(body.bodyB64), (c) => c.charCodeAt(0));
  let socket;
  try {
    socket = connect(`${u.hostname}:${port}`);
    const writer = socket.writable.getWriter();
    const enc = new TextEncoder();
    const lines = [`${method} ${u.pathname}${u.search} HTTP/1.1`, `Host: ${u.host}`];
    for (const [k, v] of Object.entries(inHeaders)) {
      if (!v) continue;
      const lk = k.toLowerCase();
      if (lk === "host" || lk === "connection" || lk === "content-length" || lk === "accept-encoding") continue;
      lines.push(`${k}: ${v}`);
    }
    lines.push("Connection: close", "Accept-Encoding: identity");
    if (reqBody) lines.push(`Content-Length: ${reqBody.length}`);
    await writer.write(enc.encode(lines.join("\r\n") + "\r\n\r\n"));
    if (reqBody) await writer.write(reqBody);
    writer.releaseLock();
    const reader = socket.readable.getReader();
    const chunks = [];
    let total = 0;
    for (; ; ) {
      const { done, value } = await reader.read();
      if (done) break;
      chunks.push(value);
      total += value.length;
      if (total > 8 * 1024 * 1024) break;
    }
    const raw = new Uint8Array(total);
    let off = 0;
    for (const c of chunks) {
      raw.set(c, off);
      off += c.length;
    }
    let headEnd = -1;
    for (let i = 0; i + 3 < total; i++) {
      if (raw[i] === 13 && raw[i + 1] === 10 && raw[i + 2] === 13 && raw[i + 3] === 10) {
        headEnd = i;
        break;
      }
    }
    if (headEnd < 0) return json({ error: "bad_response" }, 502);
    const headText = new TextDecoder().decode(raw.subarray(0, headEnd));
    const headLines = headText.split("\r\n");
    const status = parseInt(headLines[0].split(" ")[1] || "502", 10) || 502;
    const outHeaders = {};
    let chunked = false;
    for (let i = 1; i < headLines.length; i++) {
      const idx = headLines[i].indexOf(":");
      if (idx < 0) continue;
      const k = headLines[i].slice(0, idx).trim();
      const v = headLines[i].slice(idx + 1).trim();
      const lk = k.toLowerCase();
      if (lk === "transfer-encoding" && v.toLowerCase().includes("chunked")) {
        chunked = true;
        continue;
      }
      if (lk === "content-length" || lk === "connection" || lk.startsWith("cf-")) continue;
      outHeaders[k] = v;
    }
    let bodyBytes = raw.subarray(headEnd + 4);
    if (chunked) bodyBytes = dechunk(bodyBytes);
    return json({
      status,
      bodyB64: btoa(chunkArray(bodyBytes)),
      headers: outHeaders
    });
  } catch (e) {
    return json({ error: "relay_fail", detail: String(e && e.message || e).slice(0, 200) }, 502);
  } finally {
    try {
      if (socket) socket.close();
    } catch (e) {
    }
  }
}
__name(relayFetch, "relayFetch");
__name2(relayFetch, "relayFetch");
var BRIDGE_UPSTREAM = "https://comic.nianxinxz.com/bridge";
async function bridgeRelay(request) {
  const up = request.headers.get("Upgrade");
  if (!up || up.toLowerCase() !== "websocket") {
    return json({ error: "expected_websocket" }, 426);
  }
  let upResp;
  try {
    upResp = await fetch(BRIDGE_UPSTREAM, {
      headers: {
        "Upgrade": "websocket",
        "Origin": "https://comic.nianxinxz.com",
        "User-Agent": "okhttp/4.12.0"
      }
    });
  } catch (e) {
    return json({ error: "upstream_ws_fail", detail: String(e && e.message || e).slice(0, 150) }, 502);
  }
  const upWs = upResp.webSocket;
  if (!upWs) {
    return json({ error: "upstream_no_ws", status: upResp.status }, 502);
  }
  upWs.accept();
  const pair = new WebSocketPair();
  const client = pair[0];
  const server = pair[1];
  server.accept();
  server.addEventListener("message", (e) => {
    try {
      upWs.send(e.data);
    } catch (err) {
    }
  });
  upWs.addEventListener("message", (e) => {
    try {
      server.send(e.data);
    } catch (err) {
    }
  });
  const closeBoth = /* @__PURE__ */ __name2(() => {
    try {
      server.close();
    } catch (e) {
    }
    try {
      upWs.close();
    } catch (e) {
    }
  }, "closeBoth");
  server.addEventListener("close", closeBoth);
  upWs.addEventListener("close", closeBoth);
  return new Response(null, { status: 101, webSocket: client });
}
__name(bridgeRelay, "bridgeRelay");
__name2(bridgeRelay, "bridgeRelay");
function dechunk(bytes) {
  const dec = new TextDecoder();
  const out = [];
  let i = 0;
  for (; ; ) {
    let j = i;
    while (j + 1 < bytes.length && !(bytes[j] === 13 && bytes[j + 1] === 10)) j++;
    if (j + 1 >= bytes.length) break;
    const size = parseInt(dec.decode(bytes.subarray(i, j)).split(";")[0].trim(), 16);
    if (!size || isNaN(size)) break;
    const start = j + 2;
    out.push(bytes.subarray(start, start + size));
    i = start + size + 2;
    if (size === 0) break;
  }
  const total = out.reduce((s, c) => s + c.length, 0);
  const res = new Uint8Array(total);
  let off = 0;
  for (const c of out) {
    res.set(c, off);
    off += c.length;
  }
  return res;
}
__name(dechunk, "dechunk");
__name2(dechunk, "dechunk");
function chunkArray(bytes) {
  const parts = [];
  for (let i = 0; i < bytes.length; i += 4096) {
    parts.push(String.fromCharCode.apply(null, bytes.subarray(i, i + 4096)));
  }
  return parts.join("");
}
__name(chunkArray, "chunkArray");
__name2(chunkArray, "chunkArray");
var KV_CODES = "MEMBER_CODES";
var KV_ABUSE = "ABUSE_KV";
var KV_ACCOUNTS = "MEMBER_ACCOUNTS";
var NOTICE_KEY = "notice:current";
// 【消息管理】App「消息管理」页的系统消息列表：KV 存一个 JSON 数组，
// 每条 { id, title, content, ts }，数组顺序即 App 展示顺序（后台可上移/下移）。
var MESSAGES_KEY = "messages:list";
var UPDATE_META_KEY = "update:current";
var UPDATE_PENDING_PREFIX = "update:pending:";
var UPDATE_BIN_PREFIX = "update:bin:";
var UPDATE_CHUNK_MAX = 8 * 1024 * 1024;
var UPDATE_CHUNKS_MAX = 40;
var SYNC_KEY = "sync:current";
var ADMIN_KEY = "rh_admin_7c4e1a9f2d6b";
var HMAC_SECRET = "rh_hmac_2b9f7e1c4a8d";
var TS_TOLERANCE_MS = 5 * 60 * 1e3;
var TOKEN_TTL_MS = 30 * 24 * 60 * 60 * 1e3;
var GRACE_PERIOD_MS = 7 * 24 * 60 * 60 * 1e3;
var IPBAN_PREFIX = "ipban:";
var IPCNT_PREFIX = "ipcnt:";
var ACCBAN_PREFIX = "accban:";
var IPDRY_PREFIX = "ipdry:";
var IPFREQ_PREFIX = "ipfreq:";
var ABUSE_THRESHOLD = 3;
var ABUSE_WINDOW_MS = 24 * 60 * 60 * 1e3;
var ACT_FREQ_PER_MIN = 6;
var ABUSE_ENFORCE = false;
var PRESCREEN_MAX_BODY = 1e5;
var KNOWN_PATHS = /* @__PURE__ */ new Set([
  "/auth/register|POST",
  "/auth/login|POST",
  "/auth/verify|POST",
  "/activate|POST",
  "/verify|POST",
  // 【KV 配额修复】/relay 忘了登记：App 的 Nivii 中转每次调用都被记成
  // scan 异常 → 每次 1 次 KV 写。两个 CF Worker 同一天能白烧 50+ 次。
  "/relay|POST",
  // 【bridge】WS 中转端点也要登记：旧版 App 打它会命中 KV 写配额修复的白名单
  "/bridge|GET",
  "/admin/gen|POST",
  "/admin/migrate|POST",
  "/admin/export|POST",
  "/admin/list|POST",
  "/admin/revoke|POST",
  "/admin/release|POST",
  "/sync/upload|POST",
  "/sync/download|POST",
  "/profile/update|POST",
  "/feedback|POST",
  "/admin/feedback|POST",
  "/admin/feedback/delete|POST",
  "/admin/mirror|POST",
  "/ban/check|POST",
  "/admin/ban/list|POST",
  "/admin/ban/ip|POST",
  "/admin/ban/account|POST",
  "/admin/ban/remove|POST",
  "/admin/accounts|POST",
  "/admin/account/delete|POST",
  "/admin/member/set|POST",
  "/admin/credential/get|POST",
  "/admin/credential/set|POST",
  "/admin/credential/generate|POST"
]);
var SIGN_FIELDS = {
  "/auth/register": ["email", "password"],
  "/auth/login": ["email", "password"],
  "/activate": ["code", "username"]
};
function json(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      "Content-Type": "application/json",
      "Access-Control-Allow-Origin": "*",
      "Access-Control-Allow-Methods": "POST, OPTIONS",
      "Access-Control-Allow-Headers": "Content-Type"
    }
  });
}
__name(json, "json");
__name2(json, "json");
__name22(json, "json");
function randomCode() {
  const chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
  const seg = /* @__PURE__ */ __name22((n) => Array.from(crypto.getRandomValues(new Uint8Array(n))).map((b) => chars[b % chars.length]).join(""), "seg");
  return `RH-${seg(8)}-${seg(8)}`;
}
__name(randomCode, "randomCode");
__name2(randomCode, "randomCode");
__name22(randomCode, "randomCode");
async function hmacHex(message, secret) {
  const key = await crypto.subtle.importKey(
    "raw",
    new TextEncoder().encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const sig = await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(message));
  return [...new Uint8Array(sig)].map((b) => b.toString(16).padStart(2, "0")).join("");
}
__name(hmacHex, "hmacHex");
__name2(hmacHex, "hmacHex");
__name22(hmacHex, "hmacHex");
async function sha256Hex(salt, password) {
  const data = new TextEncoder().encode(salt + password);
  const digest = await crypto.subtle.digest("SHA-256", data);
  return [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, "0")).join("");
}
__name(sha256Hex, "sha256Hex");
__name2(sha256Hex, "sha256Hex");
__name22(sha256Hex, "sha256Hex");
async function verifySig(body, fields) {
  const { ts, sig } = body;
  if (!ts || !sig) return false;
  const now = Date.now();
  if (Math.abs(now - Number(ts)) > TS_TOLERANCE_MS) return false;
  const parts = fields.map((f) => String(body[f] ?? ""));
  parts.push(String(ts));
  const expect = await hmacHex(parts.join("|"), HMAC_SECRET);
  return expect === sig;
}
__name(verifySig, "verifySig");
__name2(verifySig, "verifySig");
__name22(verifySig, "verifySig");
function ipOf(request) {
  return request.headers.get("CF-Connecting-IP") || request.headers.get("X-Real-IP") || "unknown";
}
__name(ipOf, "ipOf");
__name2(ipOf, "ipOf");
__name22(ipOf, "ipOf");
var __ipCnt = globalThis.__rhIpCnt || (globalThis.__rhIpCnt = /* @__PURE__ */ new Map());
async function bumpAbuse(env, ip, reason, detail) {
  if (!ip || ip === "unknown") return;
  const now = Date.now();
  const key = `${IPCNT_PREFIX}${ip}`;
  let rec = __ipCnt.get(key);
  if (!rec) {
    try {
      const raw = await env[KV_ABUSE].get(key);
      if (raw) rec = JSON.parse(raw);
    } catch (e) {
    }
  }
  if (!rec) rec = { c: 0, w: now, r: [] };
  if (now - rec.w > ABUSE_WINDOW_MS) rec = { c: 0, w: now, r: [] };
  rec.c += 1;
  if (rec.r.length < 20) rec.r.push(`${reason}${detail ? ":" + detail : ""}@${now}`);
  __ipCnt.set(key, rec);
  if (__ipCnt.size > 4096) __ipCnt.clear();
  if (rec.c < ABUSE_THRESHOLD) return;
  if (!rec.confirmed) {
    rec.confirmed = true;
    rec.snap = rec.c;
    if (ABUSE_ENFORCE) {
      const existing = await env[KV_ABUSE].get(`${IPBAN_PREFIX}${ip}`);
      if (!existing) {
        await env[KV_ABUSE].put(`${IPBAN_PREFIX}${ip}`, JSON.stringify({
          ip,
          reason,
          evidence: rec.r,
          bannedAt: now,
          byAdmin: false
        }));
      }
      __ipCnt.delete(key);
      await env[KV_ABUSE].delete(key);
    } else {
      await env[KV_ABUSE].put(
        `${IPDRY_PREFIX}${ip}`,
        JSON.stringify({ ip, reason, evidence: rec.r, at: now, count: rec.c }),
        { expirationTtl: 259200 }
      );
      await env[KV_ABUSE].put(key, JSON.stringify(rec), { expirationTtl: 86400 });
    }
    return;
  }
  if (rec.c - (rec.snap || 0) >= 64) {
    rec.snap = rec.c;
    await env[KV_ABUSE].put(key, JSON.stringify(rec), { expirationTtl: 86400 });
  }
}
__name(bumpAbuse, "bumpAbuse");
__name2(bumpAbuse, "bumpAbuse");
__name22(bumpAbuse, "bumpAbuse");
function tokenLooksForged(tok) {
  if (typeof tok !== "string" || tok.length < 20) return true;
  try {
    let b64 = tok.replace(/-/g, "+").replace(/_/g, "/");
    while (b64.length % 4) b64 += "=";
    return atob(b64).split("|").length < 3;
  } catch (e) {
    return true;
  }
}
__name(tokenLooksForged, "tokenLooksForged");
__name2(tokenLooksForged, "tokenLooksForged");
__name22(tokenLooksForged, "tokenLooksForged");
async function verifySigEx(body, fields) {
  const { ts, sig } = body || {};
  if (!ts || !sig) return "missing";
  if (Math.abs(Date.now() - Number(ts)) > TS_TOLERANCE_MS) return "stale";
  const parts = fields.map((f) => String(body[f] ?? ""));
  parts.push(String(ts));
  const expect = await hmacHex(parts.join("|"), HMAC_SECRET);
  return expect === sig ? "ok" : "bad";
}
__name(verifySigEx, "verifySigEx");
__name2(verifySigEx, "verifySigEx");
__name22(verifySigEx, "verifySigEx");
async function preScreen(env, request, path, ip) {
  if (!ip || ip === "unknown") return;
  const key = `${path}|${request.method}`;
  if (!KNOWN_PATHS.has(key)) {
    await bumpAbuse(env, ip, "scan", path);
    return;
  }
  if (Number(request.headers.get("content-length") || 0) > PRESCREEN_MAX_BODY) return;
  let body = null;
  try {
    body = await request.clone().json();
  } catch (e) {
    body = null;
  }
  if (SIGN_FIELDS[path] || path === "/verify") {
    const fields = path === "/verify" ? body && body.code ? ["code", "username"] : ["username"] : SIGN_FIELDS[path];
    const verdict = await verifySigEx(body, fields);
    if (verdict === "missing" || verdict === "bad") {
      await bumpAbuse(env, ip, "bad_sig", path);
    }
  }
  if (path === "/auth/verify" && (!body || tokenLooksForged(body.token))) {
    await bumpAbuse(env, ip, "bad_token", path);
  }
  if ((path === "/activate" || path === "/verify") && body && body.code) {
    const code = String(body.code).toUpperCase();
    const raw = await env[KV_ABUSE].get(code);
    if (raw) {
      try {
        const rec = JSON.parse(raw);
        const who = String(body.username || "").trim().toLowerCase();
        if (rec.username && who && rec.username.toLowerCase() !== who) {
          await bumpAbuse(env, ip, "code_mismatch", code);
        }
      } catch (e) {
      }
    }
  }
  if (path === "/activate") {
    const fk = `${IPFREQ_PREFIX}${ip}:${Math.floor(Date.now() / 6e4)}`;
    const freqMap = globalThis.__rhActFreq || (globalThis.__rhActFreq = /* @__PURE__ */ new Map());
    if (freqMap.size > 2048) {
      const cutoff = Math.floor(Date.now() / 6e4) - 5;
      for (const k of freqMap.keys()) {
        const min = Number(k.slice(k.lastIndexOf(":") + 1));
        if (min < cutoff) freqMap.delete(k);
      }
    }
    const n = (freqMap.get(fk) || 0) + 1;
    freqMap.set(fk, n);
    if (n > ACT_FREQ_PER_MIN) await bumpAbuse(env, ip, "act_freq", `x${n}/min`);
  }
}
__name(preScreen, "preScreen");
__name2(preScreen, "preScreen");
__name22(preScreen, "preScreen");
async function banCheck(request, env) {
  try {
    const body = await request.json();
    const tok = body && body.token;
    if (typeof tok === "string" && tok) {
      const payload = await verifyToken(tok);
      if (payload && payload.email) {
        const raw = await env[KV_ABUSE].get(`${ACCBAN_PREFIX}${payload.email}`);
        if (raw) {
          try {
            const rec = JSON.parse(raw);
            if (!rec.until || rec.until > Date.now()) {
              return json({
                ok: false,
                error: "account_banned",
                reason: rec.reason || "",
                until: rec.until || null
              }, 403);
            }
          } catch (e) {
          }
        }
      }
    }
  } catch (e) {
  }
  return json({ ok: true });
}
__name(banCheck, "banCheck");
__name2(banCheck, "banCheck");
__name22(banCheck, "banCheck");
async function kvCollect(env, prefix) {
  const out = [];
  let cursor;
  do {
    const page = await env[KV_ABUSE].list({ prefix, cursor });
    for (const k of page.keys) {
      const raw = await env[KV_ABUSE].get(k.name);
      if (raw) {
        try {
          const obj = JSON.parse(raw);
          obj._key = k.name;
          out.push(obj);
        } catch (e) {
        }
      }
    }
    cursor = page.list_complete ? null : page.cursor;
  } while (cursor);
  return out;
}
__name(kvCollect, "kvCollect");
__name2(kvCollect, "kvCollect");
__name22(kvCollect, "kvCollect");
async function adminAccounts(request, env) {
  const { adminKey } = await request.json().catch(() => ({}));
  if (!await adminKeyValid(env, adminKey)) return json({ error: "admin_forbidden" }, 403);
  const now = Date.now();
  const banMap = {};
  for (const b of await kvCollect(env, ACCBAN_PREFIX)) {
    if (!b.until || b.until > now) {
      const email = String(b.email || "").toLowerCase();
      if (email) banMap[email] = { reason: b.reason || "", until: b.until || 0, bannedAt: b.bannedAt || 0 };
    }
  }
  const users = [];
  let cursor;
  do {
    const page = await env[KV_ACCOUNTS].list({ cursor });
    for (const k of page.keys) {
      if (k.name.startsWith("sys:") || k.name.startsWith("update:") || k.name.startsWith("sync:") || k.name.startsWith("fb:")) continue;
      const raw = await env[KV_ACCOUNTS].get(k.name);
      if (!raw) continue;
      let a;
      try {
        a = JSON.parse(raw);
      } catch (e) {
        continue;
      }
      const email = String(a.email || k.name).toLowerCase();
      const ms = a.membership || { tier: "svip", expiresAt: 0 };
      const tier = String(ms.tier || "svip").toLowerCase();
      const exp = Number(ms.expiresAt || 0);
      const valid = tier !== "none" && (exp === 0 || exp > now);
      users.push({
        email,
        nickname: a.nickname || email.split("@")[0] || "",
        createdAt: Number(a.createdAt || 0),
        memberTier: valid ? tier : "none",
        memberExpires: exp,
        isMember: valid,
        permanent: valid && exp === 0,
        banned: !!banMap[email],
        banReason: banMap[email] ? banMap[email].reason : "",
        banUntil: banMap[email] ? banMap[email].until : 0,
        bannedAt: banMap[email] ? banMap[email].bannedAt : 0
      });
    }
    cursor = page.list_complete ? null : page.cursor;
  } while (cursor);
  users.sort((a, b) => b.createdAt - a.createdAt);
  return json({ ok: true, total: users.length, bannedCount: users.filter((u) => u.banned).length, users });
}
__name(adminAccounts, "adminAccounts");
__name2(adminAccounts, "adminAccounts");
__name22(adminAccounts, "adminAccounts");
async function adminAccountDelete(request, env) {
  const { adminKey, email } = await request.json().catch(() => ({}));
  if (!await adminKeyValid(env, adminKey)) return json({ error: "admin_forbidden" }, 403);
  const acc = String(email || "").trim().toLowerCase();
  if (!acc) return json({ error: "missing email" }, 400);
  await env[KV_ACCOUNTS].delete(acc);
  await mirrorToPeers("accounts", "delete", acc);
  for (const t of ["avatar", "followed", "history", "points"]) {
    const k = "sync:" + acc + ":" + t;
    await env[KV_ACCOUNTS].delete(k);
    await mirrorToPeers("accounts", "delete", k);
  }
  await env[KV_ABUSE].delete(ACCBAN_PREFIX + acc);
  await mirrorToPeers("abuse", "delete", ACCBAN_PREFIX + acc);
  globalThis.__rhSyncCache = null;
  return json({ ok: true, deleted: acc });
}
__name(adminAccountDelete, "adminAccountDelete");
__name2(adminAccountDelete, "adminAccountDelete");
__name22(adminAccountDelete, "adminAccountDelete");
async function adminMemberSet(request, env) {
  const { adminKey, email, tier, days } = await request.json().catch(() => ({}));
  if (!await adminKeyValid(env, adminKey)) return json({ error: "admin_forbidden" }, 403);
  const acc = String(email || "").trim().toLowerCase();
  if (!acc) return json({ error: "missing email" }, 400);
  const t = String(tier || "").toLowerCase();
  if (!["none", "vip", "svip"].includes(t)) return json({ error: "bad_tier" }, 400);
  const raw = await env[KV_ACCOUNTS].get(acc);
  if (!raw) return json({ error: "user_not_found" }, 404);
  let account;
  try {
    account = JSON.parse(raw);
  } catch (e) {
    return json({ error: "bad_account" }, 500);
  }
  const d = Number(days);
  let expiresAt = 0;
  if (t !== "none" && Number.isFinite(d) && d > 0) {
    expiresAt = Date.now() + Math.floor(d) * 864e5;
  }
  account.membership = { tier: t, expiresAt, updatedAt: Date.now() };
  const accJson = JSON.stringify(account);
  await env[KV_ACCOUNTS].put(acc, accJson);
  await mirrorToPeers("accounts", "put", acc, accJson);
  globalThis.__rhSyncCache = null;
  return json({ ok: true, email: acc, tier: t, expiresAt, days: expiresAt ? d : 0 });
}
__name(adminMemberSet, "adminMemberSet");
__name2(adminMemberSet, "adminMemberSet");
__name22(adminMemberSet, "adminMemberSet");
async function adminBanList(request, env) {
  const { adminKey } = await request.json();
  if (!await adminKeyValid(env, adminKey)) return json({ error: "admin_forbidden" }, 403);
  const now = Date.now();
  const banned = (await kvCollect(env, IPBAN_PREFIX)).sort((a, b) => (b.bannedAt || 0) - (a.bannedAt || 0));
  const accountsRaw = await kvCollect(env, ACCBAN_PREFIX);
  const accounts = accountsRaw.filter((a) => !a.until || a.until > now).sort((a, b) => (b.bannedAt || 0) - (a.bannedAt || 0));
  const dry = await kvCollect(env, IPDRY_PREFIX);
  const cnt = (await kvCollect(env, IPCNT_PREFIX)).filter((c) => (c.c || 0) >= 2);
  const suspectMap = /* @__PURE__ */ new Map();
  for (const d of dry) {
    suspectMap.set(d.ip, { ip: d.ip, count: d.count || ABUSE_THRESHOLD, evidence: d.evidence || [], at: d.at || 0, dry: true });
  }
  for (const c of cnt) {
    const ip = String(c._key || "").slice(IPCNT_PREFIX.length);
    const prev = suspectMap.get(ip);
    if (!prev) suspectMap.set(ip, { ip, count: c.c, evidence: c.r || [], at: c.w || 0, dry: false });
  }
  const suspects = [...suspectMap.values()].sort((a, b) => b.at - a.at).slice(0, 100);
  return json({ ok: true, banned, accounts, suspects, enforce: ABUSE_ENFORCE });
}
__name(adminBanList, "adminBanList");
__name2(adminBanList, "adminBanList");
__name22(adminBanList, "adminBanList");
function normalizeHours(hours) {
  const h = Number(hours);
  if (!h || h <= 0 || !isFinite(h)) return null;
  return Math.min(h, 24 * 365);
}
__name(normalizeHours, "normalizeHours");
__name2(normalizeHours, "normalizeHours");
__name22(normalizeHours, "normalizeHours");
async function adminBanIp(request, env) {
  const { adminKey, ip, hours, reason } = await request.json();
  if (!await adminKeyValid(env, adminKey)) return json({ error: "admin_forbidden" }, 403);
  const target = String(ip || "").trim();
  if (!target) return json({ error: "missing_ip" }, 400);
  const now = Date.now();
  const until = normalizeHours(hours) ? now + normalizeHours(hours) * 36e5 : null;
  const banVal = JSON.stringify({
    ip: target,
    reason: reason || "manual",
    evidence: [],
    bannedAt: now,
    until,
    byAdmin: true
  });
  await env[KV_ABUSE].put(`${IPBAN_PREFIX}${target}`, banVal, until ? { expirationTtl: Math.ceil((until - now) / 1e3) } : void 0);
  await env[KV_ABUSE].delete(`${IPCNT_PREFIX}${target}`);
  await env[KV_ABUSE].delete(`${IPDRY_PREFIX}${target}`);
  await mirrorToPeers("abuse", "put", `${IPBAN_PREFIX}${target}`, banVal);
  return json({ ok: true, ip: target, until });
}
__name(adminBanIp, "adminBanIp");
__name2(adminBanIp, "adminBanIp");
__name22(adminBanIp, "adminBanIp");
async function adminBanAccount(request, env) {
  const { adminKey, email, hours, reason } = await request.json();
  if (!await adminKeyValid(env, adminKey)) return json({ error: "admin_forbidden" }, 403);
  const target = String(email || "").trim().toLowerCase();
  if (!target) return json({ error: "missing_email" }, 400);
  const now = Date.now();
  const hours2 = normalizeHours(hours);
  const until = hours2 ? now + hours2 * 36e5 : null;
  const banVal = JSON.stringify({
    email: target,
    reason: reason || "manual",
    bannedAt: now,
    until,
    byAdmin: true
  });
  await env[KV_ABUSE].put(`${ACCBAN_PREFIX}${target}`, banVal, until ? { expirationTtl: Math.ceil((until - now) / 1e3) } : void 0);
  await mirrorToPeers("abuse", "put", `${ACCBAN_PREFIX}${target}`, banVal);
  return json({ ok: true, email: target, until });
}
__name(adminBanAccount, "adminBanAccount");
__name2(adminBanAccount, "adminBanAccount");
__name22(adminBanAccount, "adminBanAccount");
async function adminBanRemove(request, env) {
  const { adminKey, type, value } = await request.json();
  if (!await adminKeyValid(env, adminKey)) return json({ error: "admin_forbidden" }, 403);
  const v = String(value || "").trim();
  if (!v) return json({ error: "missing_value" }, 400);
  if (type === "account") {
    const email = v.toLowerCase();
    await env[KV_ABUSE].delete(`${ACCBAN_PREFIX}${email}`);
    await mirrorToPeers("abuse", "delete", `${ACCBAN_PREFIX}${email}`);
    return json({ ok: true, unbanned: email, type: "account" });
  }
  await env[KV_ABUSE].delete(`${IPBAN_PREFIX}${v}`);
  await env[KV_ABUSE].delete(`${IPCNT_PREFIX}${v}`);
  await env[KV_ABUSE].delete(`${IPDRY_PREFIX}${v}`);
  await mirrorToPeers("abuse", "delete", `${IPBAN_PREFIX}${v}`);
  return json({ ok: true, unbanned: v, type: "ip" });
}
__name(adminBanRemove, "adminBanRemove");
__name2(adminBanRemove, "adminBanRemove");
__name22(adminBanRemove, "adminBanRemove");
async function makeToken(email) {
  const exp = Date.now() + TOKEN_TTL_MS;
  const payload = `${email}|${exp}`;
  const sig = await hmacHex(payload, HMAC_SECRET);
  const raw = `${payload}|${sig}`;
  const b64 = btoa(raw);
  return b64.replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}
__name(makeToken, "makeToken");
__name2(makeToken, "makeToken");
__name22(makeToken, "makeToken");
async function verifyToken(token) {
  if (!token || typeof token !== "string") return { ok: false };
  let raw;
  try {
    let b64 = token.replace(/-/g, "+").replace(/_/g, "/");
    while (b64.length % 4) b64 += "=";
    raw = atob(b64);
  } catch (e) {
    return { ok: false };
  }
  const parts = raw.split("|");
  if (parts.length < 3) return { ok: false };
  const email = parts.slice(0, -2).join("|");
  const exp = Number(parts[parts.length - 2]);
  const sig = parts[parts.length - 1];
  if (!email || !exp || !sig) return { ok: false };
  if (exp < Date.now()) return { ok: false, reason: "expired" };
  const expect = await hmacHex(`${email}|${exp}`, HMAC_SECRET);
  if (expect !== sig) return { ok: false };
  return { ok: true, email, exp };
}
__name(verifyToken, "verifyToken");
__name2(verifyToken, "verifyToken");
__name22(verifyToken, "verifyToken");
async function findMemberByUsername(env, username) {
  const normUsername = String(username || "").trim().toLowerCase();
  if (!normUsername) return null;
  let cursor;
  do {
    const page = await env[KV_CODES].list({ cursor });
    for (const k of page.keys) {
      if (k.name.includes(":")) continue;
      const raw = await env[KV_CODES].get(k.name);
      if (!raw) continue;
      try {
        const rec = JSON.parse(raw);
        if (rec.username && rec.username === normUsername) {
          if (rec.durationMs === -1) return { code: k.name, expiresAt: 0 };
          if (!rec.expiresAt && rec.durationMs > 0) {
            rec.expiresAt = Date.now() + rec.durationMs;
            const healed = JSON.stringify(rec);
            await env[KV_CODES].put(k.name, healed);
            await mirrorToPeers("codes", "put", k.name, healed);
            return { code: k.name, expiresAt: rec.expiresAt };
          }
          return { code: k.name, expiresAt: rec.expiresAt || 0 };
        }
      } catch (e) {
      }
    }
    cursor = page.list_complete ? null : page.cursor;
  } while (cursor);
  return null;
}
__name(findMemberByUsername, "findMemberByUsername");
__name2(findMemberByUsername, "findMemberByUsername");
__name22(findMemberByUsername, "findMemberByUsername");
var worker_default = {
  async fetch(request, env) {
    const url = new URL(request.url);
    const path = url.pathname;
    if (request.method === "OPTIONS") {
      return new Response(null, { headers: {
        "Access-Control-Allow-Origin": "*",
        "Access-Control-Allow-Methods": "POST, OPTIONS",
        "Access-Control-Allow-Headers": "Content-Type"
      } });
    }
    try {
      if (path === "/" && request.method === "GET") {
        return new Response(ADMIN_HTML, {
          headers: {
            "Content-Type": "text/html; charset=utf-8",
            // 【duck.12】面板禁缓存：否则 CF 边缘/浏览器会缓存旧版面板，更新后打不开
            "Cache-Control": "no-store, must-revalidate"
          }
        });
      }
      const ip = request.headers.get("CF-Connecting-IP") || request.headers.get("X-Real-IP") || "unknown";
      const isAdminPath = path.startsWith("/admin/");
      if (!isAdminPath) {
        const banRaw = await env[KV_ABUSE].get(`${IPBAN_PREFIX}${ip}`);
        if (banRaw) return json({ error: "ip_banned" }, 403);
      }
      if (path === "/ban/check" && request.method === "POST") return await banCheck(request, env);
      if (path === "/notice" && request.method === "GET") return await noticeGet(env);
      // 【消息管理】公开读取 App 系统消息列表（无需鉴权，与 /notice 同级）。
      if (path === "/messages" && request.method === "GET") return await messagesGet(env);
      if (path === "/sync" && request.method === "GET") return await syncGet(env);
      if (path === "/update/check" && request.method === "POST") return await updateCheck(request, env);
      if (path === "/update/apk" && request.method === "GET") return await updateApk(env);
      if (path === "/relay" && request.method === "POST") return await relayFetch(request);
      if (path === "/bridge" && request.method === "GET") return await bridgeRelay(request);
      if (path.startsWith("/qr/")) {
        if (!env.QR_SERVICE) return json({ error: "qr_unavailable" }, 503);
        try {
          return await env.QR_SERVICE.fetch(request);
        } catch (e) {
          return json({ error: "qr_upstream_fail" }, 502);
        }
      }
      if (path === "/admin/ban/list" && request.method === "POST") return await adminBanList(request, env);
      if (path === "/admin/ban/ip" && request.method === "POST") return await adminBanIp(request, env);
      if (path === "/admin/ban/account" && request.method === "POST") return await adminBanAccount(request, env);
      if (path === "/admin/ban/remove" && request.method === "POST") return await adminBanRemove(request, env);
      if (!isAdminPath) await preScreen(env, request, path, ip);
      if (path === "/auth/register" && request.method === "POST") return await authRegister(request, env);
      if (path === "/auth/login" && request.method === "POST") return await authLogin(request, env);
      if (path === "/auth/verify" && request.method === "POST") return await authVerify(request, env);
      if (path === "/activate" && request.method === "POST") return await activate(request, env);
      if (path === "/verify" && request.method === "POST") return await verify(request, env);
      if (path === "/admin/gen" && request.method === "POST") return await adminGen(request, env);
      if (path === "/admin/migrate" && request.method === "POST") return await adminMigrate(request, env);
      if (path === "/admin/export" && request.method === "POST") return await adminExport(request, env);
      if (path === "/admin/accounts" && request.method === "POST") return await adminAccounts(request, env);
      if (path === "/admin/account/delete" && request.method === "POST") return await adminAccountDelete(request, env);
      if (path === "/admin/member/set" && request.method === "POST") return await adminMemberSet(request, env);
      if (path === "/admin/list" && request.method === "POST") return await adminList(request, env);
      if (path === "/admin/credential/get" && request.method === "POST") return await adminCredentialGet(request, env);
      if (path === "/admin/credential/set" && request.method === "POST") return await adminCredentialSet(request, env, false);
      if (path === "/admin/credential/generate" && request.method === "POST") return await adminCredentialSet(request, env, true);
      if (path === "/admin/repair-codes" && request.method === "POST") return await adminRepairCodes(request, env);
      if (path === "/admin/revoke" && request.method === "POST") return await adminRevoke(request, env);
      if (path === "/admin/release" && request.method === "POST") return await adminRelease(request, env);
      if (path === "/sync/upload" && request.method === "POST") return await syncUpload(request, env);
      if (path === "/sync/download" && request.method === "POST") return await syncDownload(request, env);
      if (path === "/profile/update" && request.method === "POST") return await profileUpdate(request, env);
      if (path === "/feedback" && request.method === "POST") return await submitFeedback(request, env);
      if (path === "/admin/feedback" && request.method === "POST") return await adminFeedback(request, env);
      if (path === "/admin/feedback/delete" && request.method === "POST") return await adminFeedbackDelete(request, env);
      if (path === "/admin/notice" && request.method === "POST") return await adminNotice(request, env);
      // 【消息管理】后台增删改排序。
      if (path === "/admin/messages" && request.method === "POST") return await adminMessages(request, env);
      if (path === "/admin/mirror" && request.method === "POST") return await adminMirror(request, env);
      if (path === "/admin/update/status" && request.method === "POST") return await adminUpdateStatus(request, env);
      if (path === "/admin/update/begin" && request.method === "POST") return await adminUpdateBegin(request, env);
      if (path === "/admin/update/chunk" && request.method === "POST") return await adminUpdateChunk(request, env);
      if (path === "/admin/update/publish" && request.method === "POST") return await adminUpdatePublish(request, env);
      if (path === "/admin/update/unpublish" && request.method === "POST") return await adminUpdateUnpublish(request, env);
      if (path === "/comment/post" && request.method === "POST") return await submitComment(request, env);
      if (path === "/comment/list" && (request.method === "GET" || request.method === "POST")) return await listComments(request, env);
      if (path === "/admin/comment" && request.method === "POST") return await adminComment(request, env);
      if (path === "/admin/comment/delete" && request.method === "POST") return await adminCommentDelete(request, env);
      return json({ error: "not found" }, 404);
    } catch (e) {
      return json({ error: "server error", msg: e.message }, 500);
    }
  }
};
async function noticeGet(env) {
  const raw = await env[KV_ACCOUNTS].get(NOTICE_KEY);
  if (!raw) return json({ on: false });
  try {
    const n = JSON.parse(raw);
    if (!n || !n.on || !String(n.content || "").trim()) return json({ on: false });
    return json({ on: true, id: n.id || 0, content: n.content, ts: n.ts || 0, frequency: n.frequency || "once" });
  } catch (e) {
    return json({ on: false });
  }
}
__name(noticeGet, "noticeGet");
__name2(noticeGet, "noticeGet");
__name22(noticeGet, "noticeGet");

// ===== 【消息管理】App「消息管理」页系统消息列表 =====
// 列表存 KV:MESSAGES_KEY，为 JSON 数组 [{id,title,content,ts}]，数组顺序即展示顺序。
async function messagesRead(env) {
  const raw = await env[KV_ACCOUNTS].get(MESSAGES_KEY);
  if (!raw) return [];
  try {
    const arr = JSON.parse(raw);
    return Array.isArray(arr) ? arr : [];
  } catch (e) {
    return [];
  }
}
__name(messagesRead, "messagesRead");
async function messagesWrite(env, list) {
  await env[KV_ACCOUNTS].put(MESSAGES_KEY, JSON.stringify(list));
  globalThis.__rhSyncCache = null;
}
__name(messagesWrite, "messagesWrite");
// 公开读取：返回完整列表（顺序即展示顺序）。
async function messagesGet(env) {
  const list = await messagesRead(env);
  return json({ list });
}
__name(messagesGet, "messagesGet");
// 多端同步：把最新列表写复制到其它 peer（_sync:true 防回环）。
async function syncMessagesToPeer(list) {
  const targets = ALL_PEERS.filter((u) => u !== SELF_BASE);
  await Promise.all(targets.map(async (base) => {
    try {
      await fetch(base + "/admin/messages", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ adminKey: ADMIN_KEY, action: "set", list, _sync: true })
      });
    } catch (e) {}
  }));
}
__name(syncMessagesToPeer, "syncMessagesToPeer");
async function adminMessages(request, env) {
  const body = await request.json().catch(() => ({}));
  const { adminKey, action, _sync } = body;
  if (adminKey !== ADMIN_KEY) return json({ error: "admin_forbidden" }, 403);
  let list = await messagesRead(env);
  if (action === "get" || action === "list") {
    return json({ ok: true, list });
  }
  if (action === "set") {
    if (!Array.isArray(body.list)) return json({ error: "bad_list" }, 400);
    list = body.list;
    await messagesWrite(env, list);
    return json({ ok: true, list });
  }
  if (action === "save") {
    const title = String(body.title || "").trim();
    const content = String(body.content || "").trim();
    if (!title && !content) return json({ error: "empty" }, 400);
    if (title.length > 100 || content.length > 2000) return json({ error: "too_long" }, 400);
    const id = body.id ? String(body.id) : "";
    const now = Date.now();
    if (id) {
      let found = false;
      for (let i = 0; i < list.length; i++) {
        if (String(list[i].id) === id) {
          list[i] = { id, title, content, ts: list[i].ts || now };
          found = true;
          break;
        }
      }
      if (!found) return json({ error: "not_found" }, 404);
    } else {
      list.push({ id: String(now) + "-" + Math.floor(Math.random() * 1e4), title, content, ts: now });
    }
    await messagesWrite(env, list);
    if (!_sync) await syncMessagesToPeer(list);
    return json({ ok: true, list });
  }
  if (action === "delete") {
    const id = String(body.id || "");
    const before = list.length;
    list = list.filter((m) => String(m.id) !== id);
    if (list.length === before) return json({ error: "not_found" }, 404);
    await messagesWrite(env, list);
    if (!_sync) await syncMessagesToPeer(list);
    return json({ ok: true, list });
  }
  if (action === "move") {
    const id = String(body.id || "");
    const delta = body.delta === -1 ? -1 : body.delta === 1 ? 1 : 0;
    if (!delta) return json({ error: "bad_delta" }, 400);
    const i = list.findIndex((m) => String(m.id) === id);
    const j = i + delta;
    if (i < 0 || j < 0 || j >= list.length) return json({ ok: true, list });
    const tmp = list[i]; list[i] = list[j]; list[j] = tmp;
    await messagesWrite(env, list);
    if (!_sync) await syncMessagesToPeer(list);
    return json({ ok: true, list });
  }
  return json({ error: "unknown_action" }, 400);
}
__name(adminMessages, "adminMessages");
function syncSafeParse(s) {
  try {
    return s ? JSON.parse(s) : null;
  } catch (e) {
    return null;
  }
}
__name(syncSafeParse, "syncSafeParse");
__name2(syncSafeParse, "syncSafeParse");
__name22(syncSafeParse, "syncSafeParse");
async function syncReadState(env) {
  const raw = await env[KV_ACCOUNTS].get(SYNC_KEY);
  const parsed = syncSafeParse(raw);
  if (parsed && typeof parsed === "object") return parsed;
  const parts = await Promise.all([
    env[KV_ACCOUNTS].get(NOTICE_KEY),
    env[KV_ACCOUNTS].get(UPDATE_META_KEY)
  ]);
  const s = { notice: syncSafeParse(parts[0]), update: syncSafeParse(parts[1]) };
  await env[KV_ACCOUNTS].put(SYNC_KEY, JSON.stringify(s));
  return s;
}
__name(syncReadState, "syncReadState");
__name2(syncReadState, "syncReadState");
__name22(syncReadState, "syncReadState");
async function syncWriteState(env, s) {
  globalThis.__rhSyncCache = null;
  await env[KV_ACCOUNTS].put(SYNC_KEY, JSON.stringify(s));
}
__name(syncWriteState, "syncWriteState");
__name2(syncWriteState, "syncWriteState");
__name22(syncWriteState, "syncWriteState");
async function syncGet(env) {
  const c = globalThis.__rhSyncCache;
  if (c && Date.now() - c.t < 4e3) return json(c.d);
  const s = await syncReadState(env);
  const n = s && s.notice;
  const m = s && s.update;
  const d = {
    notice: n && n.on && String(n.content || "").trim() ? { on: true, id: n.id || 0, content: n.content, ts: n.ts || 0, frequency: n.frequency || "once" } : { on: false },
    update: m && m.on ? { need: true, code: m.code, name: m.name, notes: m.notes, size: m.size, ts: m.ts, force: !!m.force } : { need: false }
  };
  globalThis.__rhSyncCache = { t: Date.now(), d };
  return json(d);
}
__name(syncGet, "syncGet");
__name2(syncGet, "syncGet");
__name22(syncGet, "syncGet");
var SELF_BASE = "https://flym.de5.net";
var ALL_PEERS = [
  "https://flym.de5.net",
  "https://xyt.de5.net",
  "https://resourcehub.zy-api.deno.net"
];
async function syncNoticeToPeer(action, content, freq) {
  const targets = ALL_PEERS.filter((u) => u !== SELF_BASE);
  await Promise.all(targets.map(async (base) => {
    try {
      await fetch(base + "/admin/notice", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ adminKey: ADMIN_KEY, action, content, frequency: freq, _sync: true })
      });
    } catch (e) {
    }
  }));
}
__name(syncNoticeToPeer, "syncNoticeToPeer");
__name2(syncNoticeToPeer, "syncNoticeToPeer");
__name22(syncNoticeToPeer, "syncNoticeToPeer");
async function mirrorToPeers(ns, op, key, value) {
  const targets = ALL_PEERS.filter((u) => u !== SELF_BASE);
  await Promise.all(targets.map(async (base) => {
    try {
      await fetch(base + "/admin/mirror", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ adminKey: ADMIN_KEY, ns, op, key, value, _sync: true })
      });
    } catch (e) {
    }
  }));
}
__name(mirrorToPeers, "mirrorToPeers");
__name2(mirrorToPeers, "mirrorToPeers");
__name22(mirrorToPeers, "mirrorToPeers");
async function adminMirror(request, env) {
  const body = await request.json().catch(() => ({}));
  const { adminKey, ns, op, key, value } = body;
  if (!await adminKeyValid(env, adminKey)) return json({ error: "admin_forbidden" }, 403);
  const kvName = ns === "codes" ? KV_CODES : ns === "abuse" ? KV_ABUSE : ns === "accounts" ? KV_ACCOUNTS : null;
  if (!kvName || !key) return json({ error: "bad_request" }, 400);
  const kv = env[kvName];
  if (op === "put") {
    if (value == null) return json({ error: "missing_value" }, 400);
    await kv.put(String(key), String(value));
    if (key === LOGIN_CRED_KV) globalThis.__loginCredCache = { v: String(value), t: Date.now() };
    if (kvName === KV_ACCOUNTS) globalThis.__rhSyncCache = null;
    return json({ ok: true });
  }
  if (op === "delete") {
    await kv.delete(String(key));
    if (kvName === KV_ACCOUNTS) globalThis.__rhSyncCache = null;
    return json({ ok: true });
  }
  return json({ error: "unknown_op" }, 400);
}
__name(adminMirror, "adminMirror");
__name2(adminMirror, "adminMirror");
__name22(adminMirror, "adminMirror");
var LOGIN_CRED_KV = "sys:login_credential";
async function getLoginCredential(env) {
  if (globalThis.__loginCredCache && Date.now() - globalThis.__loginCredCache.t < 3e5) {
    return globalThis.__loginCredCache.v;
  }
  try {
    const v = (await env[KV_ACCOUNTS].get(LOGIN_CRED_KV) || "").trim();
    globalThis.__loginCredCache = { v, t: Date.now() };
    return v;
  } catch (e) {
    return "";
  }
}
__name(getLoginCredential, "getLoginCredential");
__name2(getLoginCredential, "getLoginCredential");
async function adminKeyValid(env, provided) {
  if (typeof provided !== "string" || !provided) return false;
  if (provided === ADMIN_KEY) return true;
  const custom = await getLoginCredential(env);
  if (custom && provided === custom) return true;
  return false;
}
__name(adminKeyValid, "adminKeyValid");
__name2(adminKeyValid, "adminKeyValid");
__name22(adminKeyValid, "adminKeyValid");
async function adminCredentialGet(request, env) {
  const { adminKey } = await request.json().catch(() => ({}));
  if (!await adminKeyValid(env, adminKey)) return json({ error: "admin_forbidden" }, 403);
  return json({ ok: true, credential: await getLoginCredential(env) || ADMIN_KEY });
}
__name(adminCredentialGet, "adminCredentialGet");
__name2(adminCredentialGet, "adminCredentialGet");
__name22(adminCredentialGet, "adminCredentialGet");
async function adminCredentialSet(request, env, autoGenerate) {
  const { adminKey, credential } = await request.json().catch(() => ({}));
  if (!await adminKeyValid(env, adminKey)) return json({ error: "admin_forbidden" }, 403);
  let val = autoGenerate ? "" : String(credential || "").trim();
  if (autoGenerate) {
    const bytes = crypto.getRandomValues(new Uint8Array(12));
    val = "duck-" + Array.from(bytes).map((b) => b.toString(16).padStart(2, "0")).join("");
  }
  if (!val || val.length < 6 || val.length > 128) return json({ error: "bad_credential" }, 400);
  if (val === ADMIN_KEY) return json({ error: "reserved_credential" }, 400);
  await env[KV_ACCOUNTS].put(LOGIN_CRED_KV, val);
  globalThis.__loginCredCache = { v: val, t: Date.now() };
  globalThis.__rhSyncCache = null;
  await mirrorToPeers("accounts", "put", LOGIN_CRED_KV, val);
  return json({ ok: true, credential: val });
}
__name(adminCredentialSet, "adminCredentialSet");
__name2(adminCredentialSet, "adminCredentialSet");
__name22(adminCredentialSet, "adminCredentialSet");
async function adminNotice(request, env) {
  const { adminKey, action, content, frequency: noticeFreq, _sync } = await request.json();
  if (!await adminKeyValid(env, adminKey)) return json({ error: "admin_forbidden" }, 403);
  if (action === "get") {
    const raw = await env[KV_ACCOUNTS].get(NOTICE_KEY);
    if (!raw) return json({ ok: true, notice: null });
    try {
      return json({ ok: true, notice: JSON.parse(raw) });
    } catch (e) {
      return json({ ok: true, notice: null });
    }
  }
  if (action === "save") {
    const text = String(content || "").trim();
    if (!text) return json({ error: "empty_content" }, 400);
    if (text.length > 2e3) return json({ error: "too_long" }, 400);
    const now = Date.now();
    const freq = String(noticeFreq || "") === "every" ? "every" : "once";
    const nObj = { id: now, content: text, on: true, ts: now, frequency: freq };
    await env[KV_ACCOUNTS].put(NOTICE_KEY, JSON.stringify(nObj));
    const st = await syncReadState(env);
    st.notice = nObj;
    await syncWriteState(env, st);
    if (!_sync) await syncNoticeToPeer("save", text, freq);
    return json({ ok: true, id: now, frequency: freq });
  }
  if (action === "toggle") {
    const raw = await env[KV_ACCOUNTS].get(NOTICE_KEY);
    if (!raw) return json({ error: "no_notice" }, 404);
    const n = JSON.parse(raw);
    n.on = !n.on;
    await env[KV_ACCOUNTS].put(NOTICE_KEY, JSON.stringify(n));
    const st = await syncReadState(env);
    st.notice = n;
    await syncWriteState(env, st);
    if (!_sync) await syncNoticeToPeer("toggle");
    return json({ ok: true, on: n.on });
  }
  if (action === "delete") {
    await env[KV_ACCOUNTS].delete(NOTICE_KEY);
    const st = await syncReadState(env);
    st.notice = null;
    await syncWriteState(env, st);
    if (!_sync) await syncNoticeToPeer("delete");
    return json({ ok: true });
  }
  return json({ error: "unknown_action" }, 400);
}
__name(adminNotice, "adminNotice");
__name2(adminNotice, "adminNotice");
__name22(adminNotice, "adminNotice");
async function updateCheck(request, env) {
  const body = await request.json().catch(() => ({}));
  const code = Number(body && body.code) || 0;
  const raw = await env[KV_ACCOUNTS].get(UPDATE_META_KEY);
  if (!raw) return json({ need: false });
  let m;
  try {
    m = JSON.parse(raw);
  } catch (e) {
    return json({ need: false });
  }
  if (!m || !m.on || !(m.code > code)) return json({ need: false });
  return json({ need: true, code: m.code, name: m.name, notes: m.notes, size: m.size, ts: m.ts, force: !!m.force });
}
__name(updateCheck, "updateCheck");
__name2(updateCheck, "updateCheck");
__name22(updateCheck, "updateCheck");
async function updateApk(env) {
  const raw = await env[KV_ACCOUNTS].get(UPDATE_META_KEY);
  if (!raw) return json({ error: "no_update" }, 404);
  let m;
  try {
    m = JSON.parse(raw);
  } catch (e) {
    return json({ error: "bad_meta" }, 404);
  }
  if (!m || !m.on) return json({ error: "update_off" }, 404);
  if (m.url) return new Response(null, { status: 302, headers: { "Location": m.url } });
  const stream = new ReadableStream({
    async start(controller) {
      try {
        for (let i = 0; i < m.chunks; i++) {
          const key = `${UPDATE_BIN_PREFIX}${m.fileId}:${i}`;
          let buf = null;
          for (let t = 0; t < 3; t++) {
            buf = await env[KV_ACCOUNTS].get(key, "arrayBuffer");
            if (buf) break;
            if (t < 2) await new Promise((r) => setTimeout(r, 400));
          }
          if (!buf) throw new Error("chunk_missing_" + i);
          controller.enqueue(new Uint8Array(buf));
        }
        controller.close();
      } catch (e) {
        controller.error(e);
      }
    }
  });
  const fname = "ResourceHub-" + String(m.name || "update").replace(/[^\w.\-]/g, "") + ".apk";
  return new Response(stream, { headers: {
    "Content-Type": "application/vnd.android.package-archive",
    "Content-Length": String(m.size),
    "Content-Disposition": 'attachment; filename="' + fname + '"'
  } });
}
__name(updateApk, "updateApk");
__name2(updateApk, "updateApk");
__name22(updateApk, "updateApk");
async function clearUpdateBins(env, fileId, metaMaybe) {
  if (metaMaybe && metaMaybe.chunks) {
    for (let i = 0; i < metaMaybe.chunks; i++) {
      await env[KV_ACCOUNTS].delete(`${UPDATE_BIN_PREFIX}${fileId}:${i}`);
    }
    return;
  }
  let cursor;
  do {
    const page = await env[KV_ACCOUNTS].list({ prefix: `${UPDATE_BIN_PREFIX}${fileId}:`, limit: 100, cursor });
    for (const k of page.keys) await env[KV_ACCOUNTS].delete(k.name);
    cursor = page.list_complete ? void 0 : page.cursor;
  } while (cursor);
}
__name(clearUpdateBins, "clearUpdateBins");
__name2(clearUpdateBins, "clearUpdateBins");
__name22(clearUpdateBins, "clearUpdateBins");
async function adminUpdateStatus(request, env) {
  const { adminKey } = await request.json();
  if (!await adminKeyValid(env, adminKey)) return json({ error: "admin_forbidden" }, 403);
  const cur = await env[KV_ACCOUNTS].get(UPDATE_META_KEY);
  let meta = null;
  try {
    meta = cur ? JSON.parse(cur) : null;
  } catch (e) {
  }
  return json({ ok: true, meta });
}
__name(adminUpdateStatus, "adminUpdateStatus");
__name2(adminUpdateStatus, "adminUpdateStatus");
__name22(adminUpdateStatus, "adminUpdateStatus");
async function adminUpdateBegin(request, env) {
  const { adminKey, code, name, notes, size, chunks, chunkSize, url, force } = await request.json();
  if (!await adminKeyValid(env, adminKey)) return json({ error: "admin_forbidden" }, 403);
  const c = Number(code), s = Number(size);
  if (!c || c <= 0 || c > 1e9) return json({ error: "bad_code" }, 400);
  if (!String(name || "").trim()) return json({ error: "bad_name" }, 400);
  if (String(notes || "").length > 4e3) return json({ error: "notes_too_long" }, 400);
  if (!(s >= 0) || s > 200 * 1024 * 1024) return json({ error: "bad_size" }, 400);
  const u = String(url || "").trim();
  const fileId = String(c);
  if (u) {
    if (!/^https:\/\//i.test(u)) return json({ error: "bad_url", hint: "\u5916\u94FE\u5FC5\u987B\u662F https:// \u5F00\u5934\u7684\u76F4\u94FE" }, 400);
    await clearUpdateBins(env, fileId, null);
    await env[KV_ACCOUNTS].put(UPDATE_PENDING_PREFIX + fileId, JSON.stringify({
      fileId,
      code: c,
      name: String(name).trim(),
      notes: String(notes || ""),
      size: s,
      url: u,
      force: !!force,
      ts: Date.now()
    }));
    return json({ ok: true, mode: "url" });
  }
  const n = Number(chunks), cs = Number(chunkSize);
  if (!n || n <= 0 || n > UPDATE_CHUNKS_MAX) return json({ error: "bad_chunks" }, 400);
  if (!cs || cs <= 0 || cs > UPDATE_CHUNK_MAX) return json({ error: "bad_chunk_size" }, 400);
  await clearUpdateBins(env, fileId, null);
  await env[KV_ACCOUNTS].put(UPDATE_PENDING_PREFIX + fileId, JSON.stringify({
    fileId,
    code: c,
    name: String(name).trim(),
    notes: String(notes || ""),
    size: s,
    chunks: n,
    chunkSize: cs,
    force: !!force,
    ts: Date.now()
  }));
  return json({ ok: true, mode: "chunks" });
}
__name(adminUpdateBegin, "adminUpdateBegin");
__name2(adminUpdateBegin, "adminUpdateBegin");
__name22(adminUpdateBegin, "adminUpdateBegin");
async function adminUpdateChunk(request, env) {
  const form = await request.formData();
  const adminKey = String(form.get("adminKey") || "");
  if (!await adminKeyValid(env, adminKey)) return json({ error: "admin_forbidden" }, 403);
  const idx = Number(form.get("idx"));
  const fileId = String(form.get("fileId") || "");
  const file = form.get("data");
  if (!/^\d+$/.test(fileId)) return json({ error: "bad_fileid" }, 400);
  if (!Number.isInteger(idx) || idx < 0 || idx >= UPDATE_CHUNKS_MAX) return json({ error: "bad_idx" }, 400);
  if (!file || typeof file === "string") return json({ error: "bad_chunk" }, 400);
  if (file.size > UPDATE_CHUNK_MAX) return json({ error: "chunk_too_large" }, 400);
  let pendRaw = null;
  for (let t = 0; t < 3; t++) {
    pendRaw = await env[KV_ACCOUNTS].get(UPDATE_PENDING_PREFIX + fileId);
    if (pendRaw) break;
    if (t < 2) await new Promise((r) => setTimeout(r, 600));
  }
  if (!pendRaw) return json({ error: "no_session" }, 404);
  await env[KV_ACCOUNTS].put(`${UPDATE_BIN_PREFIX}${fileId}:${idx}`, await file.arrayBuffer());
  return json({ ok: true, idx });
}
__name(adminUpdateChunk, "adminUpdateChunk");
__name2(adminUpdateChunk, "adminUpdateChunk");
__name22(adminUpdateChunk, "adminUpdateChunk");
async function adminUpdatePublish(request, env) {
  const { adminKey, fileId, _sync } = await request.json();
  if (!await adminKeyValid(env, adminKey)) return json({ error: "admin_forbidden" }, 403);
  const fid = String(fileId || "");
  if (!/^\d+$/.test(fid)) return json({ error: "bad_fileid" }, 400);
  let pendRaw = null;
  for (let t = 0; t < 3; t++) {
    pendRaw = await env[KV_ACCOUNTS].get(UPDATE_PENDING_PREFIX + fid);
    if (pendRaw) break;
    if (t < 2) await new Promise((r) => setTimeout(r, 600));
  }
  if (!pendRaw) return json({ error: "no_session" }, 404);
  const p = JSON.parse(pendRaw);
  if (p.chunks && !p.url) {
    const keys = /* @__PURE__ */ new Set();
    let cursor;
    do {
      const page = await env[KV_ACCOUNTS].list({ prefix: `${UPDATE_BIN_PREFIX}${p.fileId}:`, limit: 100, cursor });
      for (const k of page.keys) keys.add(k.name);
      cursor = page.list_complete ? void 0 : page.cursor;
    } while (cursor);
    let missing = [];
    for (let i = 0; i < p.chunks; i++) {
      if (!keys.has(`${UPDATE_BIN_PREFIX}${p.fileId}:${i}`)) missing.push(i);
    }
    if (missing.length) {
      const recheck = [];
      for (const i of missing) {
        let ok = false;
        for (let t = 0; t < 3; t++) {
          const b = await env[KV_ACCOUNTS].get(`${UPDATE_BIN_PREFIX}${p.fileId}:${i}`);
          if (b) {
            ok = true;
            break;
          }
          if (t < 2) await new Promise((r) => setTimeout(r, 800));
        }
        if (!ok) recheck.push(i);
      }
      if (recheck.length) {
        return json({
          error: "chunks_missing",
          missing: recheck,
          hint: "\u7B2C " + recheck.join(", ") + " \u5757\u7F3A\u5931\uFF08\u591A\u4E3A\u4E0A\u4F20\u4E2D\u65AD\u6216 KV \u4F20\u64AD\u5EF6\u8FDF\uFF09\uFF0C\u8BF7\u7B49\u5F85 1 \u5206\u949F\u540E\u91CD\u65B0\u63A8\u9001"
        }, 409);
      }
    }
  }
  const curRaw = await env[KV_ACCOUNTS].get(UPDATE_META_KEY);
  if (curRaw) {
    try {
      const old = JSON.parse(curRaw);
      if (old && old.fileId && old.fileId !== fid) await clearUpdateBins(env, old.fileId, old);
    } catch (e) {
    }
  }
  const meta = {
    fileId: p.fileId,
    code: p.code,
    name: p.name,
    notes: p.notes,
    size: p.size,
    chunks: p.chunks || 0,
    chunkSize: p.chunkSize || 0,
    url: p.url || "",
    force: !!p.force,
    on: true,
    ts: Date.now()
  };
  await env[KV_ACCOUNTS].put(UPDATE_META_KEY, JSON.stringify(meta));
  const st = await syncReadState(env);
  st.update = meta;
  await syncWriteState(env, st);
  if (!_sync) await mirrorToPeers("accounts", "put", UPDATE_META_KEY, JSON.stringify(meta));
  await env[KV_ACCOUNTS].delete(UPDATE_PENDING_PREFIX + fid);
  return json({ ok: true, meta });
}
__name(adminUpdatePublish, "adminUpdatePublish");
__name2(adminUpdatePublish, "adminUpdatePublish");
__name22(adminUpdatePublish, "adminUpdatePublish");
async function adminUpdateUnpublish(request, env) {
  const { adminKey, _sync } = await request.json();
  if (!await adminKeyValid(env, adminKey)) return json({ error: "admin_forbidden" }, 403);
  const curRaw = await env[KV_ACCOUNTS].get(UPDATE_META_KEY);
  if (curRaw) {
    try {
      const m = JSON.parse(curRaw);
      if (m && m.fileId) await clearUpdateBins(env, m.fileId, m);
    } catch (e) {
    }
  }
  await env[KV_ACCOUNTS].delete(UPDATE_META_KEY);
  const st = await syncReadState(env);
  st.update = null;
  await syncWriteState(env, st);
  if (!_sync) await mirrorToPeers("accounts", "delete", UPDATE_META_KEY);
  return json({ ok: true });
}
__name(adminUpdateUnpublish, "adminUpdateUnpublish");
__name2(adminUpdateUnpublish, "adminUpdateUnpublish");
__name22(adminUpdateUnpublish, "adminUpdateUnpublish");
async function authRegister(request, env) {
  const body = await request.json();
  if (!await verifySig(body, ["email", "password"])) {
    return json({ error: "bad_signature" }, 403);
  }
  const email = String(body.email || "").trim().toLowerCase();
  const password = String(body.password || "");
  if (!email || !password) return json({ error: "missing params" }, 400);
  if (password.length < 6 || password.length > 64) return json({ error: "weak_password" }, 400);
  const existing = await env[KV_ACCOUNTS].get(email);
  if (existing) return json({ error: "email_exists", msg: "\u8BE5\u90AE\u7BB1\u5DF2\u6CE8\u518C" }, 409);
  const passwordHash = await sha256Hex("resource-hub::", password);
  const nickname = email.split("@")[0];
  const account = {
    email,
    nickname,
    passwordHash,
    createdAt: Date.now(),
    // 【默认SVIP】新账号默认 SVIP 永久会员，后台可改。
    membership: { tier: "svip", expiresAt: 0 }
  };
  const accJson = JSON.stringify(account);
  await env[KV_ACCOUNTS].put(email, accJson);
  await mirrorToPeers("accounts", "put", email, accJson);
  const token = await makeToken(email);
  return json({ ok: true, token, user: { email, nickname } });
}
__name(authRegister, "authRegister");
__name2(authRegister, "authRegister");
__name22(authRegister, "authRegister");
async function authLogin(request, env) {
  const body = await request.json();
  if (!await verifySig(body, ["email", "password"])) {
    return json({ error: "bad_signature" }, 403);
  }
  const email = String(body.email || "").trim().toLowerCase();
  const password = String(body.password || "");
  if (!email || !password) return json({ error: "missing params" }, 400);
  {
    const banRaw = await env[KV_ABUSE].get(`${ACCBAN_PREFIX}${email}`);
    if (banRaw) {
      try {
        const rec = JSON.parse(banRaw);
        if (!rec.until || rec.until > Date.now()) {
          return json({
            error: "account_banned",
            msg: "\u8BE5\u8D26\u53F7\u5DF2\u88AB\u5C01\u7981",
            reason: rec.reason || "",
            until: rec.until || null
          }, 403);
        }
      } catch (e) {
      }
    }
  }
  const raw = await env[KV_ACCOUNTS].get(email);
  if (!raw) return json({ error: "user_not_found", msg: "\u8D26\u53F7\u4E0D\u5B58\u5728\uFF0C\u8BF7\u5148\u6CE8\u518C" }, 404);
  const account = JSON.parse(raw);
  const passwordHash = await sha256Hex("resource-hub::", password);
  if (account.passwordHash !== passwordHash) {
    return json({ error: "wrong_credentials", msg: "\u90AE\u7BB1\u6216\u5BC6\u7801\u4E0D\u6B63\u786E" }, 401);
  }
  const token = await makeToken(email);
  const user = {
    email: account.email,
    nickname: account.nickname || account.email.split("@")[0]
  };
  const _ms = account.membership || { tier: "svip", expiresAt: 0 };
  const _tier = String(_ms.tier || "svip").toLowerCase();
  const _exp = Number(_ms.expiresAt || 0);
  if (_tier !== "none" && (_exp === 0 || _exp > Date.now())) {
    user.memberCode = "SYS-" + _tier.toUpperCase();
    user.memberTier = _tier;
    user.memberExpires = _exp;
    user.memberDaysLeft = _exp === 0 ? 0 : Math.floor((_exp - Date.now()) / 864e5);
  }
  return json({ ok: true, token, user });
}
__name(authLogin, "authLogin");
__name2(authLogin, "authLogin");
__name22(authLogin, "authLogin");
async function authVerify(request, env) {
  const body = await request.json();
  const { token } = body;
  const v = await verifyToken(token);
  if (!v.ok) return json({ error: "invalid_token" });
  {
    const banRaw = await env[KV_ABUSE].get(`${ACCBAN_PREFIX}${v.email}`);
    if (banRaw) {
      try {
        const rec = JSON.parse(banRaw);
        if (!rec.until || rec.until > Date.now()) {
          return json({
            error: "account_banned",
            msg: "\u8BE5\u8D26\u53F7\u5DF2\u88AB\u5C01\u7981",
            reason: rec.reason || "",
            until: rec.until || null
          }, 403);
        }
      } catch (e) {
      }
    }
  }
  const raw = await env[KV_ACCOUNTS].get(v.email);
  if (!raw) return json({ error: "user_not_found" });
  const account = JSON.parse(raw);
  const user = {
    email: account.email,
    nickname: account.nickname || account.email.split("@")[0]
  };
  const _ms = account.membership || { tier: "svip", expiresAt: 0 };
  const _tier = String(_ms.tier || "svip").toLowerCase();
  const _exp = Number(_ms.expiresAt || 0);
  if (_tier !== "none" && (_exp === 0 || _exp > Date.now())) {
    user.memberCode = "SYS-" + _tier.toUpperCase();
    user.memberTier = _tier;
    user.memberExpires = _exp;
    user.memberDaysLeft = _exp === 0 ? 0 : Math.floor((_exp - Date.now()) / 864e5);
  }
  return json({ ok: true, user });
}
__name(authVerify, "authVerify");
__name2(authVerify, "authVerify");
__name22(authVerify, "authVerify");
async function activate(request, env) {
  const body = await request.json();
  if (!await verifySig(body, ["code", "username"])) return json({ error: "bad_signature", msg: "\u7B7E\u540D\u6821\u9A8C\u5931\u8D25" }, 403);
  const { code, username } = body;
  if (!code || !username) return json({ error: "missing params" }, 400);
  const normUsername = String(username).trim().toLowerCase();
  const normCode = String(code).toUpperCase();
  const raw = await env[KV_CODES].get(normCode);
  if (!raw) return json({ error: "invalid_code", msg: "\u6FC0\u6D3B\u7801\u4E0D\u5B58\u5728" }, 404);
  const record = JSON.parse(raw);
  if (record.username && record.username !== normUsername) {
    return json({ error: "device_mismatch", msg: "\u6B64\u7801\u5DF2\u7ED1\u5B9A\u5176\u4ED6\u8D26\u53F7" }, 403);
  }
  if (!record.username && record.deviceId && record.deviceId !== normUsername) {
    return json({ error: "device_mismatch", msg: "\u6B64\u7801\u5DF2\u7ED1\u5B9A\u5176\u4ED6\u8D26\u53F7" }, 403);
  }
  if (record.expiresAt && record.expiresAt < Date.now()) {
    return json({ error: "expired", msg: "\u6B64\u7801\u5DF2\u8FC7\u671F" }, 403);
  }
  if (!record.username) {
    record.username = normUsername;
    record.activatedAt = Date.now();
    if (!record.expiresAt && record.durationMs !== -1) {
      record.expiresAt = Date.now() + (record.durationMs || 365 * 864e5);
    }
    const recJson = JSON.stringify(record);
    await env[KV_CODES].put(normCode, recJson);
    await mirrorToPeers("codes", "put", normCode, recJson);
  }
  const accRaw = await env[KV_ACCOUNTS].get(normUsername);
  if (accRaw) {
    try {
      const acc = JSON.parse(accRaw);
      acc.memberCode = normCode;
      acc.memberExpires = record.expiresAt;
      const accJson = JSON.stringify(acc);
      await env[KV_ACCOUNTS].put(normUsername, accJson);
      await mirrorToPeers("accounts", "put", normUsername, accJson);
    } catch (e) {
    }
  }
  const permanent = record.durationMs === -1;
  return json({
    ok: true,
    expiresAt: record.expiresAt,
    daysLeft: permanent ? 0 : Math.floor((record.expiresAt - Date.now()) / 864e5),
    permanent
  });
}
__name(activate, "activate");
__name2(activate, "activate");
__name22(activate, "activate");
async function verify(request, env) {
  const body = await request.json();
  const { code, username } = body;
  if (!username) return json({ active: false, error: "missing params" });
  const sigFields = code ? ["code", "username"] : ["username"];
  if (!await verifySig(body, sigFields)) return json({ active: false, error: "bad_signature" });
  const normUsername = String(username).trim().toLowerCase();
  let record;
  let normCode;
  if (code) {
    normCode = String(code).toUpperCase();
    if (normCode.startsWith("SYS-")) {
      const accRaw = await env[KV_ACCOUNTS].get(normUsername);
      if (!accRaw) return json({ active: false, error: "no_member" });
      let acc;
      try {
        acc = JSON.parse(accRaw);
      } catch (e) {
        return json({ active: false, error: "no_member" });
      }
      const ms = acc.membership || { tier: "svip", expiresAt: 0 };
      const tier = String(ms.tier || "svip").toLowerCase();
      const exp = Number(ms.expiresAt || 0);
      if (tier === "none") return json({ active: false, error: "no_member" });
      if (exp && exp < Date.now()) return json({ active: false, error: "expired" });
      return json({
        active: true,
        code: normCode,
        tier,
        expiresAt: exp,
        daysLeft: exp ? Math.floor((exp - Date.now()) / 864e5) : 0,
        permanent: exp === 0
      });
    }
    const raw = await env[KV_CODES].get(normCode);
    if (!raw) return json({ active: false, error: "invalid_code" });
    record = JSON.parse(raw);
    if (record.username !== normUsername && record.deviceId !== normUsername) {
      return json({ active: false, error: "device_mismatch" });
    }
  } else {
    let boundCode = null;
    const accRaw = await env[KV_ACCOUNTS].get(normUsername);
    if (accRaw) {
      try {
        const acc = JSON.parse(accRaw);
        if (acc.memberCode) boundCode = acc.memberCode;
      } catch (e) {
      }
    }
    if (!boundCode) {
      const m = await findMemberByUsername(env, normUsername);
      if (!m) return json({ active: false, error: "no_member" });
      boundCode = m.code;
      if (accRaw) {
        try {
          const acc = JSON.parse(accRaw);
          acc.memberCode = boundCode;
          acc.memberExpires = m.expiresAt;
          const accJson = JSON.stringify(acc);
          await env[KV_ACCOUNTS].put(normUsername, accJson);
          await mirrorToPeers("accounts", "put", normUsername, accJson);
        } catch (e) {
        }
      }
    }
    normCode = boundCode;
    const raw = await env[KV_CODES].get(normCode);
    if (!raw) return json({ active: false, error: "no_member" });
    record = JSON.parse(raw);
  }
  if (!record.expiresAt && record.durationMs > 0 && (record.username || record.deviceId)) {
    record.expiresAt = Date.now() + record.durationMs;
    const recJson = JSON.stringify(record);
    await env[KV_CODES].put(normCode, recJson);
    await mirrorToPeers("codes", "put", normCode, recJson);
  }
  if (record.expiresAt && record.expiresAt < Date.now()) {
    return json({ active: false, error: "expired", code: normCode });
  }
  const permanent = record.durationMs === -1;
  return json({
    active: true,
    code: normCode,
    expiresAt: record.expiresAt,
    daysLeft: permanent ? 0 : Math.floor((record.expiresAt - Date.now()) / 864e5),
    permanent
  });
}
__name(verify, "verify");
__name2(verify, "verify");
__name22(verify, "verify");
async function adminGen(request, env) {
  const { adminKey, count = 1, days, minutes, durationMs: durInput, permanent } = await request.json();
  if (!await adminKeyValid(env, adminKey)) return json({ error: "admin_forbidden" }, 403);
  let durationMs;
  let plan;
  if (permanent) {
    durationMs = -1;
    plan = "permanent";
  } else if (durInput && Number(durInput) > 0) {
    durationMs = Number(durInput);
    plan = durationMs >= 365 * 864e5 ? "year" : durationMs >= 30 * 864e5 ? "month" : durationMs >= 7 * 864e5 ? "week" : "day";
  } else if (minutes && Number(minutes) > 0) {
    durationMs = Number(minutes) * 60 * 1e3;
    plan = "custom_minutes";
  } else {
    const d = Number(days) > 0 ? Number(days) : 365;
    durationMs = d * 864e5;
    plan = d >= 365 ? "year" : d >= 30 ? "month" : d >= 7 ? "week" : "day";
  }
  const codes = [];
  for (let i = 0; i < count; i++) {
    const code = randomCode();
    const record = {
      username: null,
      deviceId: null,
      // 【duck.13】未激活不计时：expiresAt=0 表示未激活；首次激活那一刻才按 durationMs 起算
      expiresAt: 0,
      durationMs,
      plan,
      activatedAt: null,
      createdAt: Date.now()
    };
    const recJson = JSON.stringify(record);
    await env[KV_CODES].put(code, recJson);
    await mirrorToPeers("codes", "put", code, recJson);
    codes.push({ code, expiresAt: record.expiresAt, durationMs: record.durationMs, plan: record.plan });
  }
  return json({ ok: true, count: codes.length, codes });
}
__name(adminGen, "adminGen");
__name2(adminGen, "adminGen");
__name22(adminGen, "adminGen");
async function adminMigrate(request, env) {
  const { adminKey, accounts, codes, abuse } = await request.json().catch(() => ({}));
  if (!await adminKeyValid(env, adminKey)) return json({ error: "admin_forbidden" }, 403);
  let n = 0;
  const ingest = /* @__PURE__ */ __name2(async (ns, arr) => {
    if (!Array.isArray(arr)) return;
    for (const item of arr) {
      if (item && typeof item.key === "string" && item.value != null) {
        await env[ns].put(item.key, String(item.value));
        n++;
      }
    }
  }, "ingest");
  await ingest(KV_ACCOUNTS, accounts);
  await ingest(KV_CODES, codes);
  await ingest(KV_ABUSE, abuse);
  return json({ ok: true, imported: n });
}
__name(adminMigrate, "adminMigrate");
__name2(adminMigrate, "adminMigrate");
__name22(adminMigrate, "adminMigrate");
async function adminExport(request, env) {
  const body = await request.json().catch(() => ({}));
  if (!await adminKeyValid(env, body.adminKey)) return json({ error: "admin_forbidden" }, 403);
  const dump = /* @__PURE__ */ __name2(async (kv) => {
    const out = [];
    let cursor;
    do {
      const page = await kv.list({ cursor, limit: 1e3 });
      for (const k of page.keys) {
        const v = await kv.get(k.name);
        if (v != null) out.push({ key: k.name, value: String(v) });
      }
      cursor = page.list_complete ? null : page.cursor;
    } while (cursor);
    return out;
  }, "dump");
  const [accounts, codes, abuse] = await Promise.all([
    dump(env[KV_ACCOUNTS]),
    dump(env[KV_CODES]),
    dump(env[KV_ABUSE])
  ]);
  return json({
    ok: true,
    counts: { accounts: accounts.length, codes: codes.length, abuse: abuse.length },
    accounts,
    codes,
    abuse
  });
}
__name(adminExport, "adminExport");
__name2(adminExport, "adminExport");
__name22(adminExport, "adminExport");
async function adminList(request, env) {
  const { adminKey } = await request.json();
  if (!await adminKeyValid(env, adminKey)) return json({ error: "admin_forbidden" }, 403);
  const list = [];
  let cursor;
  do {
    const page = await env[KV_CODES].list({ cursor });
    for (const k of page.keys) {
      if (k.name.includes(":")) continue;
      const raw = await env[KV_CODES].get(k.name);
      if (raw) list.push({ code: k.name, ...JSON.parse(raw) });
    }
    cursor = page.list_complete ? null : page.cursor;
  } while (cursor);
  return json({ ok: true, total: list.length, codes: list });
}
__name(adminList, "adminList");
__name2(adminList, "adminList");
__name22(adminList, "adminList");
async function adminRepairCodes(request, env) {
  const { adminKey } = await request.json();
  if (!await adminKeyValid(env, adminKey)) return json({ error: "admin_forbidden" }, 403);
  const fixed = [];
  let cursor;
  do {
    const page = await env[KV_CODES].list({ cursor });
    for (const k of page.keys) {
      if (k.name.includes(":")) continue;
      const raw = await env[KV_CODES].get(k.name);
      if (!raw) continue;
      let rec;
      try {
        rec = JSON.parse(raw);
      } catch (e) {
        continue;
      }
      const bound = !!(rec.username || rec.deviceId || rec.activatedAt);
      if (!bound && rec.expiresAt && rec.createdAt && rec.expiresAt > rec.createdAt) {
        const dur = rec.durationMs || rec.expiresAt - rec.createdAt;
        const fixedRec = { ...rec, durationMs: dur, expiresAt: 0, activatedAt: null };
        const recJson = JSON.stringify(fixedRec);
        await env[KV_CODES].put(k.name, recJson);
        await mirrorToPeers("codes", "put", k.name, recJson);
        fixed.push({ code: k.name, durationMs: dur });
      }
    }
    cursor = page.list_complete ? null : page.cursor;
  } while (cursor);
  return json({ ok: true, fixed: fixed.length, codes: fixed });
}
__name(adminRepairCodes, "adminRepairCodes");
__name2(adminRepairCodes, "adminRepairCodes");
__name22(adminRepairCodes, "adminRepairCodes");
async function adminRevoke(request, env) {
  const { adminKey, code } = await request.json();
  if (!await adminKeyValid(env, adminKey)) return json({ error: "admin_forbidden" }, 403);
  if (!code) return json({ error: "missing code" }, 400);
  await env[KV_CODES].delete(code.toUpperCase());
  await mirrorToPeers("codes", "delete", code.toUpperCase());
  return json({ ok: true, deleted: code });
}
__name(adminRevoke, "adminRevoke");
__name2(adminRevoke, "adminRevoke");
__name22(adminRevoke, "adminRevoke");
async function adminRelease(request, env) {
  const { adminKey, code } = await request.json();
  if (!await adminKeyValid(env, adminKey)) return json({ error: "admin_forbidden" }, 403);
  if (!code) return json({ error: "missing code" }, 400);
  const normCode = code.toUpperCase();
  const raw = await env[KV_CODES].get(normCode);
  if (!raw) return json({ error: "invalid_code", msg: "\u6FC0\u6D3B\u7801\u4E0D\u5B58\u5728" }, 404);
  const record = JSON.parse(raw);
  const boundUsername = record.username;
  record.username = null;
  record.deviceId = null;
  record.activatedAt = null;
  const recJson = JSON.stringify(record);
  await env[KV_CODES].put(normCode, recJson);
  await mirrorToPeers("codes", "put", normCode, recJson);
  if (boundUsername) {
    const accRaw = await env[KV_ACCOUNTS].get(boundUsername);
    if (accRaw) {
      try {
        const acc = JSON.parse(accRaw);
        delete acc.memberCode;
        delete acc.memberExpires;
        const accJson = JSON.stringify(acc);
        await env[KV_ACCOUNTS].put(boundUsername, accJson);
        await mirrorToPeers("accounts", "put", boundUsername, accJson);
      } catch (e) {
      }
    }
  }
  return json({ ok: true, released: code });
}
__name(adminRelease, "adminRelease");
__name2(adminRelease, "adminRelease");
__name22(adminRelease, "adminRelease");
var SYNC_TYPES = /* @__PURE__ */ new Set(["avatar", "followed", "history", "points"]);
var NICK_MAX_LEN = 24;
async function profileUpdate(request, env) {
  const body = await request.json();
  const token = body && body.token;
  if (!token) return json({ error: "missing params" }, 400);
  const v = await verifyToken(token);
  if (!v.ok) return json({ error: "invalid_token" }, 401);
  const raw = await env[KV_ACCOUNTS].get(v.email);
  if (!raw) return json({ error: "user_not_found" }, 404);
  const account = JSON.parse(raw);
  const nickname = String(body.nickname || "").trim();
  if (!nickname) return json({ error: "empty_nickname" }, 400);
  if (nickname.length > NICK_MAX_LEN) return json({ error: "nickname_too_long" }, 400);
  account.nickname = nickname;
  const accJson = JSON.stringify(account);
  await env[KV_ACCOUNTS].put(v.email, accJson);
  await mirrorToPeers("accounts", "put", v.email, accJson);
  return json({ ok: true, nickname });
}
__name(profileUpdate, "profileUpdate");
__name2(profileUpdate, "profileUpdate");
__name22(profileUpdate, "profileUpdate");
async function syncUpload(request, env) {
  const body = await request.json();
  const { token, type, data } = body;
  if (!token || !type || !SYNC_TYPES.has(type)) return json({ error: "missing params" }, 400);
  const v = await verifyToken(token);
  if (!v.ok) return json({ error: "invalid_token" }, 401);
  if (typeof data !== "string" || data.length > 5 * 1024 * 1024) {
    return json({ error: "data_too_large" }, 413);
  }
  const key = `sync:${v.email}:${type}`;
  await env[KV_ACCOUNTS].put(key, data);
  return json({ ok: true, type, updatedAt: Date.now() });
}
__name(syncUpload, "syncUpload");
__name2(syncUpload, "syncUpload");
__name22(syncUpload, "syncUpload");
async function syncDownload(request, env) {
  const body = await request.json();
  const { token, type } = body;
  if (!token || !type || !SYNC_TYPES.has(type)) return json({ error: "missing params" }, 400);
  const v = await verifyToken(token);
  if (!v.ok) return json({ error: "invalid_token" }, 401);
  const key = `sync:${v.email}:${type}`;
  const data = await env[KV_ACCOUNTS].get(key);
  return json({ ok: true, type, data: data || "" });
}
__name(syncDownload, "syncDownload");
__name2(syncDownload, "syncDownload");
__name22(syncDownload, "syncDownload");
var FEEDBACK_PREFIX = "fb:";
var FEEDBACK_MAX_LEN = 4e3;
async function submitFeedback(request, env) {
  const body = await request.json();
  const content = String(body.content || "").trim();
  if (!content) return json({ error: "empty_content" }, 400);
  if (content.length > FEEDBACK_MAX_LEN) return json({ error: "content_too_long" }, 413);
  const category = String(body.category || "\u5176\u5B83").slice(0, 32);
  const contact = String(body.contact || "").slice(0, 128);
  const device = String(body.device || "").slice(0, 128);
  const android = String(body.android || "").slice(0, 64);
  const appVersion = String(body.appVersion || "").slice(0, 64);
  const now = Date.now();
  const rand = Array.from(crypto.getRandomValues(new Uint8Array(4))).map((b) => b.toString(16).padStart(2, "0")).join("");
  const id = `${now}-${rand}`;
  const rec = {
    id,
    content,
    category,
    contact,
    device,
    android,
    appVersion,
    createdAt: now
  };
  await env[KV_CODES].put(`${FEEDBACK_PREFIX}${id}`, JSON.stringify(rec));
  await mirrorToPeers("codes", "put", `${FEEDBACK_PREFIX}${id}`, JSON.stringify(rec));
  return json({ ok: true, id });
}
__name(submitFeedback, "submitFeedback");
__name2(submitFeedback, "submitFeedback");
__name22(submitFeedback, "submitFeedback");
async function adminFeedback(request, env) {
  const body = await request.json();
  const { adminKey, limit = 200 } = body;
  if (!await adminKeyValid(env, adminKey)) return json({ error: "admin_forbidden" }, 403);
  const list = [];
  let cursor;
  do {
    const page = await env[KV_CODES].list({ prefix: FEEDBACK_PREFIX, cursor });
    for (const k of page.keys) {
      const raw = await env[KV_CODES].get(k.name);
      if (raw) {
        try {
          list.push(JSON.parse(raw));
        } catch (e) {
        }
      }
    }
    cursor = page.list_complete ? null : page.cursor;
  } while (cursor);
  list.sort((a, b) => (b.createdAt || 0) - (a.createdAt || 0));
  return json({ ok: true, total: list.length, items: list.slice(0, Number(limit) || 200) });
}
__name(adminFeedback, "adminFeedback");
__name2(adminFeedback, "adminFeedback");
__name22(adminFeedback, "adminFeedback");
async function adminFeedbackDelete(request, env) {
  const body = await request.json();
  const { adminKey, id, all } = body;
  if (!await adminKeyValid(env, adminKey)) return json({ error: "admin_forbidden" }, 403);
  if (all) {
    let deleted = 0;
    let cursor;
    const mirrorKeys = [];
    do {
      const page = await env[KV_CODES].list({ prefix: FEEDBACK_PREFIX, cursor });
      for (const k of page.keys) {
        await env[KV_CODES].delete(k.name);
        mirrorKeys.push(k.name);
        deleted++;
      }
      cursor = page.list_complete ? null : page.cursor;
    } while (cursor);
    await Promise.all(mirrorKeys.map((k) => mirrorToPeers("codes", "delete", k)));
    return json({ ok: true, deleted });
  }
  if (!id) return json({ error: "missing_id" }, 400);
  const key = `${FEEDBACK_PREFIX}${id}`;
  const existing = await env[KV_CODES].get(key);
  if (!existing) return json({ error: "not_found" }, 404);
  await env[KV_CODES].delete(key);
  await mirrorToPeers("codes", "delete", key);
  return json({ ok: true, deleted: 1, id });
}
__name(adminFeedbackDelete, "adminFeedbackDelete");
__name2(adminFeedbackDelete, "adminFeedbackDelete");
__name22(adminFeedbackDelete, "adminFeedbackDelete");
var COMMENT_PREFIX = "cmt:";
var COMMENT_MAX_LEN = 2e3;
async function submitComment(request, env) {
  let body;
  try {
    body = await request.json();
  } catch (e) {
    body = {};
  }
  const title = String(body.title || "").trim();
  const content = String(body.content || "").trim();
  let nickname = String(body.nickname || "\u6E38\u5BA2").trim().slice(0, 32);
  if (!nickname) nickname = "\u6E38\u5BA2";
  let avatarUri = String(body.avatarUri || "").slice(0, 2e5);
  if (avatarUri && !avatarUri.startsWith("http") && avatarUri.length > 120 * 1024) avatarUri = "";
  if (!title || !content) return json({ error: "missing params" }, 400);
  if (content.length > COMMENT_MAX_LEN) return json({ error: "content_too_long" }, 413);
  const now = Date.now();
  const rand = Array.from(crypto.getRandomValues(new Uint8Array(6))).map((b) => b.toString(16).padStart(2, "0")).join("");
  const id = `${now}-${rand}`;
  const safeTitle = title.slice(0, 200);
  const rec = { id, title: safeTitle, nickname, avatarUri, content: content.slice(0, COMMENT_MAX_LEN), createdAt: now };
  await env[KV_CODES].put(`${COMMENT_PREFIX}${safeTitle}::${id}`, JSON.stringify(rec));
  return json({ ok: true, comment: rec });
}
__name(submitComment, "submitComment");
__name2(submitComment, "submitComment");
__name22(submitComment, "submitComment");
async function listComments(request, env) {
  let title = "";
  if (request.method === "POST") {
    try {
      const b = await request.json();
      title = String(b.title || "");
    } catch (e) {
    }
  } else {
    title = new URL(request.url).searchParams.get("title") || "";
  }
  title = (title || "").trim();
  if (!title) return json({ ok: true, comments: [] });
  const prefix = `${COMMENT_PREFIX}${title.slice(0, 200)}::`;
  const list = [];
  let cursor;
  do {
    const page = await env[KV_CODES].list({ prefix, cursor });
    for (const k of page.keys) {
      const raw = await env[KV_CODES].get(k.name);
      if (raw) {
        try {
          list.push(JSON.parse(raw));
        } catch (e) {
        }
      }
    }
    cursor = page.list_complete ? null : page.cursor;
  } while (cursor);
  list.sort((a, b) => (a.createdAt || 0) - (b.createdAt || 0));
  return json({ ok: true, comments: list });
}
__name(listComments, "listComments");
__name2(listComments, "listComments");
__name22(listComments, "listComments");
async function adminComment(request, env) {
  const { adminKey, limit = 200 } = await request.json().catch(() => ({}));
  if (!await adminKeyValid(env, adminKey)) return json({ error: "admin_forbidden" }, 403);
  const list = [];
  let cursor;
  do {
    const page = await env[KV_CODES].list({ prefix: COMMENT_PREFIX, cursor });
    for (const k of page.keys) {
      const raw = await env[KV_CODES].get(k.name);
      if (raw) {
        try {
          list.push(JSON.parse(raw));
        } catch (e) {
        }
      }
    }
    cursor = page.list_complete ? null : page.cursor;
  } while (cursor);
  list.sort((a, b) => (b.createdAt || 0) - (a.createdAt || 0));
  return json({ ok: true, total: list.length, items: list.slice(0, Number(limit) || 200) });
}
__name(adminComment, "adminComment");
__name2(adminComment, "adminComment");
__name22(adminComment, "adminComment");
async function adminCommentDelete(request, env) {
  const { adminKey, id, title, all } = await request.json().catch(() => ({}));
  if (!await adminKeyValid(env, adminKey)) return json({ error: "admin_forbidden" }, 403);
  if (all) {
    let deleted = 0;
    let cursor2;
    const prefix = title ? `${COMMENT_PREFIX}${String(title).slice(0, 200)}::` : COMMENT_PREFIX;
    do {
      const page = await env[KV_CODES].list({ prefix, cursor: cursor2 });
      for (const k of page.keys) {
        await env[KV_CODES].delete(k.name);
        deleted++;
      }
      cursor2 = page.list_complete ? null : page.cursor;
    } while (cursor2);
    return json({ ok: true, deleted });
  }
  if (!id) return json({ error: "missing_id" }, 400);
  if (title) {
    const key = `${COMMENT_PREFIX}${String(title).slice(0, 200)}::${id}`;
    const existing = await env[KV_CODES].get(key);
    if (!existing) return json({ error: "not_found" }, 404);
    await env[KV_CODES].delete(key);
    return json({ ok: true, deleted: 1, id });
  }
  let cursor;
  do {
    const page = await env[KV_CODES].list({ prefix: COMMENT_PREFIX, cursor });
    for (const k of page.keys) {
      const raw = await env[KV_CODES].get(k.name);
      if (raw) {
        try {
          const o = JSON.parse(raw);
          if (o.id === id) {
            await env[KV_CODES].delete(k.name);
            return json({ ok: true, deleted: 1, id });
          }
        } catch (e) {
        }
      }
    }
    cursor = page.list_complete ? null : page.cursor;
  } while (cursor);
  return json({ error: "not_found" }, 404);
}
__name(adminCommentDelete, "adminCommentDelete");
__name2(adminCommentDelete, "adminCommentDelete");
__name22(adminCommentDelete, "adminCommentDelete");
var ADMIN_HTML = `<!DOCTYPE html>
<html lang="zh-CN" data-theme="light">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>Duck\u52A8\u6F2B\u540E\u53F0</title>
<link rel="icon" href="data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 64 64'%3E%3Cdefs%3E%3ClinearGradient id='g' x1='0' y1='0' x2='1' y2='1'%3E%3Cstop offset='0' stop-color='%231A73E8'/%3E%3Cstop offset='1' stop-color='%237C3AED'/%3E%3C/linearGradient%3E%3C/defs%3E%3Crect width='64' height='64' rx='16' fill='url(%23g)'/%3E%3Cpath d='M32 12l4.6 11.2 12.1 1-9.2 8 2.7 11.8L32 37.6l-10.2 6.4 2.7-11.8-9.2-8 12.1-1z' fill='white'/%3E%3C/svg%3E">
<style>
  /* ===== \u4E3B\u9898\u53D8\u91CF\uFF08\u4E0E Duck \u52A8\u6F2B App \u914D\u8272\u4E00\u81F4\uFF09 ===== */
  :root {
    --primary: #1A73E8;
    --primary-hover: #1667D1;
    --on-primary: #FFFFFF;
    --primary-container: #E8F0FE;
    --on-primary-container: #0B3D91;
    --surface: #FFFFFF;
    --surface-dim: #F4F6F8;
    --surface-container: #EEF1F4;
    --surface-container-high: #E4E9EF;
    --on-surface: #1A1C1E;
    --on-surface-variant: #5C6168;
    --outline: #C3C8D0;
    --outline-variant: #E2E6EB;
    --error: #B3261E;
    --error-container: #F9DEDC;
    --on-error-container: #410E0B;
    --success: #1E8E3E;
    --success-container: #E6F4EA;
    --on-success-container: #0B3B1C;
    --warning: #B06000;
    --warning-container: #FEF3D8;
    --on-warning-container: #4A2E00;
    --shadow-1: 0 1px 2px rgba(16, 24, 40, 0.06), 0 1px 3px rgba(16, 24, 40, 0.08);
    --shadow-2: 0 4px 12px rgba(16, 24, 40, 0.08), 0 2px 4px rgba(16, 24, 40, 0.06);
    --shadow-3: 0 12px 32px rgba(16, 24, 40, 0.14);
    --scrim: rgba(15, 23, 42, 0.4);
    --hover-overlay: rgba(26, 115, 232, 0.06);
    --active-overlay: rgba(26, 115, 232, 0.12);
  }
  [data-theme="dark"] {
    --primary: #8AB4F8;
    --primary-hover: #AECBFA;
    --on-primary: #0B3D91;
    --primary-container: #1E3A5F;
    --on-primary-container: #D3E3FD;
    --surface: #121417;
    --surface-dim: #0D0F11;
    --surface-container: #1E2227;
    --surface-container-high: #282D34;
    --on-surface: #E3E2E6;
    --on-surface-variant: #9BA1A9;
    --outline: #5C6168;
    --outline-variant: #33383F;
    --error: #F2B8B5;
    --error-container: #601410;
    --on-error-container: #F9DEDC;
    --success: #6DD58C;
    --success-container: #0F3D1E;
    --on-success-container: #C4EED0;
    --warning: #FDD663;
    --warning-container: #4A3800;
    --on-warning-container: #FFE9A8;
    --shadow-1: 0 1px 2px rgba(0, 0, 0, 0.3), 0 1px 3px rgba(0, 0, 0, 0.2);
    --shadow-2: 0 4px 12px rgba(0, 0, 0, 0.35), 0 2px 4px rgba(0, 0, 0, 0.25);
    --shadow-3: 0 12px 32px rgba(0, 0, 0, 0.5);
    --scrim: rgba(0, 0, 0, 0.6);
    --hover-overlay: rgba(138, 180, 248, 0.08);
    --active-overlay: rgba(138, 180, 248, 0.16);
  }

  * { box-sizing: border-box; margin: 0; padding: 0; -webkit-tap-highlight-color: transparent; }
  button, a, .nav-item, .btn, .btn-ghost, .btn-danger, .btn-warn, .icon-btn, .quick-btn { -webkit-tap-highlight-color: transparent; }
  html, body { height: 100%; }
  body {
    font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', 'PingFang SC', 'Microsoft YaHei', sans-serif;
    background: var(--surface-dim);
    color: var(--on-surface);
    font-size: 14px;
    line-height: 1.55;
    -webkit-font-smoothing: antialiased;
    transition: background 0.25s ease, color 0.25s ease;
  }
  button, input, select, textarea { font-family: inherit; font-size: 14px; color: var(--on-surface); }
  a { color: var(--primary); }

  /* ===== 解锁屏（重新设计） ===== */
  .unlock {
    position: fixed; inset: 0; z-index: 60;
    display: flex; align-items: center; justify-content: center;
    padding: 20px; overflow: hidden;
    background: radial-gradient(1200px 600px at 15% 10%, rgba(26,115,232,0.16), transparent 60%),
                radial-gradient(1000px 700px at 85% 90%, rgba(124,58,237,0.14), transparent 55%),
                var(--surface-dim);
  }
  [data-theme="dark"] .unlock {
    background: radial-gradient(1200px 600px at 15% 10%, rgba(138,180,248,0.10), transparent 60%),
                radial-gradient(1000px 700px at 85% 90%, rgba(167,139,250,0.10), transparent 55%),
                var(--surface-dim);
  }
  .unlock::before, .unlock::after {
    content: ''; position: absolute; border-radius: 50%; pointer-events: none;
    filter: blur(2px);
  }
  .unlock::before {
    width: 340px; height: 340px; top: -150px; left: -120px;
    background: radial-gradient(circle, rgba(26,115,232,0.18), transparent 68%);
  }
  .unlock::after {
    width: 300px; height: 300px; bottom: -140px; right: -110px;
    background: radial-gradient(circle, rgba(124,58,237,0.16), transparent 68%);
  }
  .unlock-card {
    position: relative; z-index: 1;
    width: min(400px, 94vw);
    background: var(--surface);
    border: 1px solid var(--outline-variant);
    border-radius: 22px; padding: 38px 32px 30px; text-align: center;
    box-shadow: var(--shadow-3), 0 2px 8px rgba(16,24,40,0.04);
    animation: pop-in 0.4s cubic-bezier(0.2, 0.8, 0.2, 1);
    overflow: hidden;
  }
  .unlock-card::before {
    content: ''; position: absolute; top: 0; left: 0; right: 0; height: 4px;
    background: linear-gradient(90deg, #1A73E8, #7C3AED);
  }
  @keyframes pop-in {
    from { opacity: 0; transform: scale(0.95) translateY(10px); }
    to { opacity: 1; transform: none; }
  }
  .unlock-logo {
    width: 64px; height: 64px; margin: 2px auto 20px; border-radius: 18px;
    background: linear-gradient(135deg, #1A73E8, #7C3AED);
    display: flex; align-items: center; justify-content: center;
    box-shadow: 0 10px 22px rgba(26,115,232,0.32);
  }
  .unlock-logo svg { width: 34px; height: 34px; color: #fff; }
  .unlock-title { font-size: 21px; font-weight: 700; letter-spacing: 0.3px; }
  .unlock-sub { font-size: 12.5px; color: var(--on-surface-variant); margin: 6px 0 28px; }
  .unlock-field { position: relative; margin-bottom: 16px; text-align: left; }
  .unlock-field svg {
    position: absolute; left: 15px; top: 50%; transform: translateY(-50%);
    width: 18px; height: 18px; color: var(--on-surface-variant); pointer-events: none;
  }
  .unlock-card input {
    width: 100%; text-align: left; letter-spacing: 0.3px;
    background: var(--surface-container); border: 1.5px solid var(--outline-variant);
    border-radius: 12px; padding: 13px 14px 13px 44px; outline: none;
    transition: border-color 0.18s, box-shadow 0.18s, background 0.18s;
  }
  .unlock-card input:focus {
    border-color: var(--primary); background: var(--surface);
    box-shadow: 0 0 0 4px var(--hover-overlay);
  }
  .unlock-card input::placeholder { color: var(--on-surface-variant); letter-spacing: 0; }
  .unlock-card .btn {
    width: 100%; justify-content: center; position: relative; overflow: hidden;
    padding: 13px; font-size: 15px; font-weight: 600;
    background: linear-gradient(135deg, #1A73E8, #7C3AED); color: #fff;
    border-radius: 12px; box-shadow: 0 8px 20px rgba(26,115,232,0.28);
  }
  .unlock-card .btn:hover { background: linear-gradient(135deg, #1667D1, #6D2FE0); transform: translateY(-1px); box-shadow: 0 12px 26px rgba(26,115,232,0.36); }
  .unlock-card .btn:active { transform: translateY(0); }
  .unlock-card .btn:disabled { opacity: 0.6; transform: none; box-shadow: none; }
  .unlock-err { font-size: 12px; color: var(--error); margin-top: 12px; min-height: 16px; }
  .unlock-foot {
    margin-top: 22px; padding-top: 18px; border-top: 1px solid var(--outline-variant);
    font-size: 11px; color: var(--on-surface-variant); opacity: 0.8;
    display: flex; align-items: center; justify-content: center; gap: 6px;
  }
  .unlock-foot svg { width: 13px; height: 13px; }

  /* ===== \u6574\u4F53\u5E03\u5C40\uFF1A\u4FA7\u8FB9\u680F + \u4E3B\u533A ===== */
  .app { display: flex; min-height: 100vh; }

  .sidebar {
    width: 236px; flex-shrink: 0;
    background: var(--surface);
    border-right: 1px solid var(--outline-variant);
    display: flex; flex-direction: column;
    position: fixed; top: 0; bottom: 0; left: 0; z-index: 40;
    transition: transform 0.25s ease, background 0.25s ease;
  }
  .sidebar-brand {
    display: flex; align-items: center; gap: 12px;
    padding: 20px 20px 16px;
  }
  .brand-logo {
    width: 38px; height: 38px; border-radius: 10px;
    background: var(--primary); flex-shrink: 0;
    display: flex; align-items: center; justify-content: center;
  }
  .brand-logo svg { width: 21px; height: 21px; color: var(--on-primary); }
  .brand-name { font-size: 16px; font-weight: 600; line-height: 1.2; }
  .brand-sub { font-size: 11px; color: var(--on-surface-variant); margin-top: 2px; }

  .nav { flex: 1; overflow-y: auto; padding: 8px 12px; display: flex; flex-direction: column; gap: 2px; }
  .nav-item {
    display: flex; align-items: center; gap: 12px;
    padding: 10px 12px; border-radius: 10px;
    color: var(--on-surface-variant); font-size: 14px;
    cursor: pointer; user-select: none; border: none; background: transparent;
    width: 100%; text-align: left;
    transition: background 0.15s, color 0.15s;
  }
  .nav-item svg { width: 19px; height: 19px; flex-shrink: 0; }
  .nav-item:hover { background: var(--hover-overlay); color: var(--on-surface); }
  .nav-item.on { background: var(--primary-container); color: var(--on-primary-container); font-weight: 500; }
  [data-theme="dark"] .nav-item.on { color: var(--primary); }

  .sidebar-foot {
    padding: 12px;
    border-top: 1px solid var(--outline-variant);
    display: flex; flex-direction: column; gap: 4px;
  }
  .sidebar-meta { font-size: 11px; color: var(--on-surface-variant); padding: 4px 8px 8px; line-height: 1.5; }

  .main { flex: 1; margin-left: 236px; display: flex; flex-direction: column; min-width: 0; }

  /* ===== \u9876\u680F ===== */
  .topbar {
    position: sticky; top: 0; z-index: 30;
    display: flex; align-items: center; gap: 12px;
    padding: 14px 24px;
    background: var(--surface-dim);
    border-bottom: 1px solid var(--outline-variant);
  }
  .topbar-title { font-size: 18px; font-weight: 600; flex: 1; min-width: 0; }
  .topbar-title small { display: block; font-size: 12px; font-weight: 400; color: var(--on-surface-variant); margin-top: 1px; }
  .icon-btn {
    width: 38px; height: 38px; border-radius: 10px;
    border: 1px solid var(--outline-variant); background: var(--surface);
    color: var(--on-surface-variant); cursor: pointer;
    display: inline-flex; align-items: center; justify-content: center;
    transition: background 0.15s, color 0.15s, border-color 0.15s;
    flex-shrink: 0;
  }
  .icon-btn svg { width: 18px; height: 18px; }
  .icon-btn:hover { background: var(--hover-overlay); color: var(--primary); border-color: var(--primary); }
  .icon-btn.hamburger { display: none; }

  .content { padding: 24px; max-width: 1180px; width: 100%; }
  .page { display: none; }
  .page.on { display: block; animation: fade-up 0.25s ease; }
  @keyframes fade-up {
    from { opacity: 0; transform: translateY(6px); }
    to { opacity: 1; transform: none; }
  }

  /* ===== \u5361\u7247 ===== */
  .card {
    background: var(--surface);
    border: 1px solid var(--outline-variant);
    border-radius: 12px; padding: 22px; margin-bottom: 18px;
    box-shadow: var(--shadow-1);
    transition: background 0.25s, border-color 0.25s;
  }
  .card-head {
    display: flex; align-items: center; gap: 10px; flex-wrap: wrap;
    margin-bottom: 16px;
  }
  .card-title { font-size: 15px; font-weight: 600; flex: 1; min-width: 120px; }
  .card-title .sub { display: block; font-size: 12px; font-weight: 400; color: var(--on-surface-variant); margin-top: 2px; }
  .card-actions { display: flex; gap: 8px; flex-wrap: wrap; }

  /* ===== \u6309\u94AE ===== */
  .btn {
    display: inline-flex; align-items: center; gap: 7px;
    background: var(--primary); color: var(--on-primary);
    border: none; cursor: pointer; padding: 10px 18px;
    font-size: 14px; font-weight: 500; border-radius: 10px;
    transition: background 0.15s, transform 0.1s, box-shadow 0.15s;
    box-shadow: var(--shadow-1);
  }
  .btn svg { width: 15px; height: 15px; }
  .btn:hover { background: var(--primary-hover); }
  .btn:active { transform: translateY(1px); }
  .btn:disabled { opacity: 0.55; cursor: not-allowed; transform: none; }

  .btn-ghost {
    display: inline-flex; align-items: center; gap: 6px;
    background: var(--surface); color: var(--on-surface);
    border: 1px solid var(--outline); cursor: pointer;
    padding: 8px 14px; font-size: 13px; border-radius: 10px;
    transition: background 0.15s, border-color 0.15s, color 0.15s;
  }
  .btn-ghost svg { width: 14px; height: 14px; }
  .btn-ghost:hover { border-color: var(--primary); color: var(--primary); background: var(--hover-overlay); }

  .btn-danger {
    background: transparent; color: var(--error);
    border: 1px solid var(--error);
    cursor: pointer; padding: 7px 13px; font-size: 12px; font-weight: 500;
    border-radius: 8px; transition: background 0.15s;
  }
  .btn-danger:hover { background: var(--error-container); color: var(--on-error-container); }

  .btn-warn {
    background: transparent; color: var(--warning);
    border: 1px solid var(--warning);
    cursor: pointer; padding: 7px 13px; font-size: 12px; font-weight: 500;
    border-radius: 8px; transition: background 0.15s;
    margin-left: 6px;
  }
  .btn-warn:hover { background: var(--warning-container); color: var(--on-warning-container); }

  .btn-sm { padding: 7px 12px; font-size: 13px; }

  /* ===== \u8868\u5355 ===== */
  input, select, textarea {
    background: var(--surface-container);
    border: 1px solid var(--outline-variant);
    border-radius: 10px; padding: 10px 14px; outline: none;
    transition: border-color 0.15s, box-shadow 0.15s, background 0.25s;
  }
  input:focus, select:focus, textarea:focus {
    border-color: var(--primary);
  }
  input::placeholder, textarea::placeholder { color: var(--on-surface-variant); }
  textarea {
    width: 100%; line-height: 1.6; resize: vertical;
  }
  .row { display: flex; gap: 10px; flex-wrap: wrap; align-items: center; }
  .row > * { flex: 1; min-width: 120px; }
  .row .btn, .row .btn-danger, .row .btn-warn, .row .btn-ghost { flex: 0 0 auto; }
  .field-label { font-size: 13px; color: var(--on-surface-variant); margin: 14px 0 6px; display: block; }
  .radio-line { display: flex; gap: 18px; flex-wrap: wrap; font-size: 14px; margin-bottom: 10px; }
  .radio-line label { display: inline-flex; align-items: center; gap: 7px; cursor: pointer; }
  .radio-line input[type="radio"] { width: 16px; height: 16px; accent-color: var(--primary); margin: 0; }

  /* ===== \u4EEA\u8868\u76D8\u7EDF\u8BA1\u5361 ===== */
  .stat-grid {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(170px, 1fr));
    gap: 14px; margin-bottom: 18px;
  }
  .stat-card {
    background: var(--surface);
    border: 1px solid var(--outline-variant);
    border-radius: 12px; padding: 18px;
    box-shadow: var(--shadow-1);
    transition: transform 0.15s, box-shadow 0.15s, background 0.25s;
  }
  .stat-card:hover { transform: translateY(-2px); box-shadow: var(--shadow-2); }
  .stat-top { display: flex; align-items: center; justify-content: space-between; margin-bottom: 12px; }
  .stat-icon {
    width: 38px; height: 38px; border-radius: 10px;
    display: flex; align-items: center; justify-content: center;
  }
  .stat-icon svg { width: 19px; height: 19px; }
  .stat-icon.blue { background: var(--primary-container); color: var(--primary); }
  .stat-icon.green { background: var(--success-container); color: var(--success); }
  .stat-icon.red { background: var(--error-container); color: var(--error); }
  .stat-icon.amber { background: var(--warning-container); color: var(--warning); }
  .stat-num { font-size: 26px; font-weight: 700; line-height: 1.1; letter-spacing: -0.5px; }
  .stat-label { font-size: 12px; color: var(--on-surface-variant); margin-top: 3px; }

  .quick-grid {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(150px, 1fr));
    gap: 10px;
  }
  .quick-btn {
    display: flex; flex-direction: column; align-items: center; gap: 8px;
    padding: 16px 10px; border-radius: 12px;
    background: var(--surface-container); border: 1px solid transparent;
    color: var(--on-surface); cursor: pointer; font-size: 13px; font-weight: 500;
    transition: background 0.15s, border-color 0.15s, transform 0.15s;
  }
  .quick-btn svg { width: 20px; height: 20px; color: var(--primary); }
  .quick-btn:hover { border-color: var(--primary); background: var(--hover-overlay); transform: translateY(-1px); }

  /* ===== \u8868\u683C ===== */
  .table-wrap { overflow-x: auto; border-radius: 10px; border: 1px solid var(--outline-variant); }
  table { width: 100%; border-collapse: collapse; font-size: 13px; }
  th {
    text-align: left; padding: 11px 14px;
    color: var(--on-surface-variant); font-weight: 500; font-size: 12px;
    background: var(--surface-container);
    border-bottom: 1px solid var(--outline-variant);
    white-space: nowrap;
  }
  td { padding: 11px 14px; border-bottom: 1px solid var(--outline-variant); vertical-align: middle; }
  tbody tr:last-child td { border-bottom: none; }
  tbody tr { transition: background 0.12s; }
  tbody tr:hover { background: var(--hover-overlay); }
  .code-cell {
    font-family: 'SF Mono', Menlo, Consolas, monospace;
    color: var(--primary); letter-spacing: 0.3px; user-select: all;
    display: inline-flex; align-items: center; gap: 8px; font-size: 13px;
  }
  .copy-btn {
    background: var(--primary-container); color: var(--primary);
    border: none; border-radius: 6px;
    padding: 2px 8px; font-size: 11px; cursor: pointer;
    transition: background 0.15s, color 0.15s;
  }
  .copy-btn:hover { background: var(--primary); color: var(--on-primary); }
  .copy-btn:active { transform: scale(0.92); }

  .badge {
    display: inline-flex; align-items: center; gap: 5px;
    padding: 3px 10px; border-radius: 999px;
    font-size: 11px; font-weight: 500; white-space: nowrap;
  }
  .badge::before { content: ''; width: 6px; height: 6px; border-radius: 50%; background: currentColor; }
  .badge-active { background: var(--success-container); color: var(--success); }
  .badge-unused { background: var(--primary-container); color: var(--primary); }
  .badge-expired { background: var(--error-container); color: var(--error); }
  .badge-muted { background: var(--surface-container-high); color: var(--on-surface-variant); }

  .empty { text-align: center; padding: 42px 16px; color: var(--on-surface-variant); font-size: 13px; }
  .empty svg { width: 34px; height: 34px; margin: 0 auto 8px; opacity: 0.5; display: block; }

  .toolbar { display: flex; gap: 10px; flex-wrap: wrap; align-items: center; margin-bottom: 14px; }
  .toolbar .search { flex: 1; min-width: 180px; position: relative; }
  .toolbar .search svg {
    position: absolute; left: 12px; top: 50%; transform: translateY(-50%);
    width: 15px; height: 15px; color: var(--on-surface-variant); pointer-events: none;
  }
  .toolbar .search input { width: 100%; padding-left: 36px; }
  .toolbar select { flex: 0 0 auto; }

  .stat-pills { display: flex; gap: 8px; flex-wrap: wrap; margin-bottom: 14px; }
  .pill {
    padding: 6px 13px; border-radius: 999px; font-size: 12px;
    background: var(--surface); border: 1px solid var(--outline-variant);
    color: var(--on-surface-variant);
  }
  .pill b { color: var(--primary); font-weight: 600; margin-left: 2px; }

  /* ===== \u751F\u6210\u7ED3\u679C ===== */
  .gen-result {
    background: var(--success-container);
    border: 1px solid var(--success);
    border-radius: 10px; padding: 14px 16px; margin-top: 14px; display: none;
  }
  .gen-result.show { display: block; animation: fade-up 0.25s ease; }
  .gen-result .title { color: var(--on-success-container); font-size: 13px; font-weight: 600; margin-bottom: 10px; }
  .gen-result-head { display: flex; align-items: center; justify-content: space-between; gap: 8px; flex-wrap: wrap; margin-bottom: 10px; }
  .gen-result-head .title { margin-bottom: 0; }
  .gen-result-actions { display: flex; gap: 8px; }
  .gen-list { display: flex; flex-direction: column; gap: 6px; }
  .gen-list .code {
    font-family: 'SF Mono', Menlo, Consolas, monospace;
    color: var(--on-surface); font-size: 13px; user-select: all;
    background: var(--surface); padding: 8px 12px; border-radius: 8px;
    border: 1px solid var(--outline-variant);
    display: flex; align-items: center; justify-content: space-between; gap: 8px; flex-wrap: wrap;
  }
  .gen-list .code .code-text { flex: 1; min-width: 0; word-break: break-all; }
  .gen-list .code small { color: var(--on-surface-variant); }
  .gen-list .code .perm-tag { color: #8E44AD; font-weight: 600; }
  [data-theme="dark"] .gen-list .code .perm-tag { color: #C39BD3; }
  .field-hint { font-size: 12px; color: var(--primary); margin-top: 8px; min-height: 16px; line-height: 1.5; }
  .btn-perm { background: linear-gradient(135deg, #8E44AD, #6C3483); color: #fff; }
  .btn-perm:hover { filter: brightness(1.08); }

  .hint { font-size: 12px; color: var(--on-surface-variant); margin-top: 10px; line-height: 1.6; }
  .status-line { font-size: 13px; color: var(--on-surface-variant); line-height: 1.7; }
  .status-line b { color: var(--on-surface); }

  /* ===== \u66F4\u65B0\u63A8\u9001 ===== */
  .upd-progress { font-size: 13px; color: var(--on-surface-variant); margin-top: 8px; display: none; }
  .upd-progress.show { display: block; }

  /* ===== \u81EA\u5B9A\u4E49\u786E\u8BA4\u5F39\u7A97 ===== */
  .modal-scrim {
    position: fixed; inset: 0; z-index: 90;
    background: var(--scrim);
    display: flex; align-items: center; justify-content: center;
    padding: 16px; opacity: 0;
    transition: opacity 0.18s ease;
  }
  .modal-scrim.show { opacity: 1; }
  .modal-card {
    width: min(400px, 94vw);
    background: var(--surface);
    border: 1px solid var(--outline-variant);
    border-radius: 16px; padding: 26px 24px 20px;
    box-shadow: var(--shadow-3);
    transform: scale(0.94) translateY(10px);
    transition: transform 0.18s ease;
  }
  .modal-scrim.show .modal-card { transform: none; }
  .modal-icon {
    width: 44px; height: 44px; border-radius: 12px;
    background: var(--error-container); color: var(--error);
    display: flex; align-items: center; justify-content: center;
    margin-bottom: 14px;
  }
  .modal-icon svg { width: 22px; height: 22px; }
  .modal-title { font-size: 17px; font-weight: 600; margin-bottom: 6px; }
  .modal-body {
    font-size: 13.5px; color: var(--on-surface-variant);
    line-height: 1.65; margin-bottom: 20px;
    word-break: break-all; white-space: pre-wrap;
  }
  .modal-actions { display: flex; gap: 10px; justify-content: flex-end; }
  .btn-solid-danger {
    background: var(--error); color: #FFFFFF;
    border: none; cursor: pointer; padding: 9px 18px;
    font-size: 14px; font-weight: 500; border-radius: 10px;
    transition: filter 0.15s, transform 0.1s;
  }
  [data-theme="dark"] .btn-solid-danger { color: #601410; }
  .btn-solid-danger:hover { filter: brightness(1.1); }
  .btn-solid-danger:active { transform: translateY(1px); }

  /* ===== \u6279\u91CF\u64CD\u4F5C\u680F ===== */
  .batch-bar {
    display: flex; align-items: center; gap: 10px; flex-wrap: wrap;
    background: var(--primary-container);
    border: 1px solid color-mix(in srgb, var(--primary) 35%, transparent);
    border-radius: 10px; padding: 10px 14px; margin-bottom: 12px;
    font-size: 13px; color: var(--on-primary-container);
  }
  .batch-bar #batchCount { font-weight: 600; margin-right: 4px; }

  /* ===== \u65E7\u7248\u6570\u636E\u63D0\u793A\u6761 ===== */
  .legacy-banner {
    display: flex; align-items: center; gap: 10px; flex-wrap: wrap;
    background: var(--warning-container);
    border: 1px solid color-mix(in srgb, var(--warning) 45%, transparent);
    border-radius: 10px; padding: 10px 14px; margin-bottom: 12px;
    font-size: 13px; color: var(--on-warning-container);
  }
  .legacy-banner svg { width: 18px; height: 18px; flex-shrink: 0; color: var(--warning); }
  .legacy-banner b { font-weight: 700; }

  /* ===== Toast ===== */
  .toast {
    position: fixed; bottom: 32px; left: 50%; transform: translateX(-50%) translateY(8px);
    background: var(--on-surface); color: var(--surface);
    padding: 12px 20px; border-radius: 10px; font-size: 13px;
    box-shadow: var(--shadow-3); opacity: 0;
    transition: opacity 0.25s, transform 0.25s; pointer-events: none;
    z-index: 80; max-width: 86vw;
  }
  .toast.show { opacity: 1; transform: translateX(-50%) translateY(0); }

  /* ===== \u79FB\u52A8\u7AEF\u906E\u7F69 ===== */
  .backdrop {
    position: fixed; inset: 0; z-index: 35;
    background: var(--scrim); opacity: 0; pointer-events: none;
    transition: opacity 0.25s;
  }
  .backdrop.show { opacity: 1; pointer-events: auto; }

  .footer {
    text-align: center; color: var(--on-surface-variant); font-size: 12px;
    margin-top: 8px; padding: 20px 0 32px;
  }

  @media (max-width: 900px) {
    .sidebar { transform: translateX(-100%); box-shadow: var(--shadow-3); }
    .sidebar.open { transform: none; }
    .main { margin-left: 0; }
    .icon-btn.hamburger { display: inline-flex; }
    .content { padding: 16px; }
    .topbar { padding: 12px 16px; }
  }

  /* ===== UI \u7F8E\u5316\u8986\u76D6\u5C42 ===== */
  /* \u4E3B\u5185\u5BB9\u533A\u80CC\u666F\u52A0\u5E73\u7F13\u6E10\u53D8 */
  .content {
    background: radial-gradient(900px 380px at 100% -5%, rgba(26,115,232,0.05), transparent 55%),
                radial-gradient(700px 500px at 0% 100%, rgba(124,58,237,0.04), transparent 55%);
    min-height: calc(100vh - 66px);
  }
  /* \u4FA7\u8FB9\u680F\FF1A\u54C1\u724C\u533A\u6E10\u53D8 + \u5E95\u90E8\u6E10\u53D8 */
  .sidebar {
    background: linear-gradient(180deg, var(--surface) 0%, var(--surface) 88%, var(--surface-container) 100%);
  }
  .sidebar-brand {
    padding: 22px 20px 18px;
    border-bottom: 1px solid var(--outline-variant);
    margin-bottom: 8px;
  }
  .brand-logo {
    border-radius: 12px;
    background: linear-gradient(135deg, #1A73E8, #7C3AED);
    box-shadow: 0 6px 14px rgba(26,115,232,0.3);
  }
  .brand-name { font-weight: 700; letter-spacing: 0.2px; }
  /* \u5BFC\u822A\u9009\u4E2D\u9879\FF1A\u6E10\u53D8\u5E95 + \u5DE6\u4FA7\u6307\u793A\u6761 */
  .nav { padding: 10px 12px; gap: 4px; }
  .nav-item {
    border-radius: 11px; padding: 11px 12px;
    position: relative; overflow: hidden;
  }
  .nav-item.on {
    background: linear-gradient(90deg, rgba(26,115,232,0.16), rgba(26,115,232,0.06));
    font-weight: 600;
  }
  .nav-item.on::before {
    content: ''; position: absolute; left: 0; top: 16%; bottom: 16%;
    width: 3px; border-radius: 3px;
    background: linear-gradient(180deg, #1A73E8, #7C3AED);
  }
  .nav-item.on svg, .nav-item.on { color: var(--primary); }
  [data-theme="dark"] .nav-item.on { color: var(--primary); }
  /* \u9876\u680F\FF1A\u6A21\u7CCA\u73BB\u7483 + \u6807\u9898\u52A0\u7C97 */
  .topbar {
    background: color-mix(in srgb, var(--surface-dim) 82%, transparent);
    -webkit-backdrop-filter: blur(12px); backdrop-filter: blur(12px);
  }
  .topbar-title { font-weight: 700; font-size: 19px; letter-spacing: 0.2px; }
  .topbar-title small { font-weight: 400; }
  /* \u5361\u7247\FF1A\u66F4\u5927\u5706\u89D2 + \u67D4\u548C\u9634\u5F71 */
  .card {
    border-radius: 16px; padding: 22px 24px;
    box-shadow: var(--shadow-1), 0 1px 2px rgba(16,24,40,0.03);
  }
  .card-title { font-size: 16px; font-weight: 700; }
  /* \u7EDF\u8BA1\u5361\FF1A\u9876\u90E8\u6E10\u53D8\u63CF\u8FB9 + \u56FE\u6807\u5706\u89D2 + \u6570\u5B57\u52A0\u5927 + \u4E0A\u6D6E */
  .stat-grid { gap: 16px; }
  .stat-card {
    border-radius: 16px; padding: 20px;
    position: relative; overflow: hidden;
  }
  .stat-card::before {
    content: ''; position: absolute; top: 0; left: 0; right: 0; height: 3px;
    background: linear-gradient(90deg, #1A73E8, #7C3AED);
    opacity: 0.55;
  }
  .stat-card:hover {
    transform: translateY(-4px);
    box-shadow: 0 14px 30px rgba(16,24,40,0.12);
  }
  .stat-icon {
    width: 44px; height: 44px; border-radius: 13px;
    box-shadow: 0 4px 10px rgba(16,24,40,0.06);
  }
  .stat-icon svg { width: 21px; height: 21px; }
  .stat-num { font-size: 30px; font-weight: 800; letter-spacing: -1px; }
  .stat-label { font-weight: 500; }
  /* \u5FEB\u6377\u6309\u94AE\FF1A\u5706\u5F62\u56FE\u6807\u5E95 + \u8FB9\u6846 + \u4E0A\u6D6E */
  .quick-grid { gap: 12px; }
  .quick-btn {
    border-radius: 14px; padding: 18px 10px;
    border: 1px solid var(--outline-variant);
    font-weight: 600;
  }
  .quick-btn svg {
    width: 22px; height: 22px; padding: 9px; box-sizing: content-box;
    border-radius: 12px; background: var(--primary-container); color: var(--primary);
  }
  .quick-btn:hover {
    border-color: var(--primary); background: var(--hover-overlay);
    transform: translateY(-2px); box-shadow: var(--shadow-2);
  }
  /* \u5FAB\u7AE0\FF1A\u66F4\u5706\u6DA6 */
  .badge { border-radius: 20px; padding: 4px 10px; font-weight: 600; }
  /* \u8868\u683C\uFF1A\u5706\u89D2\u52A0\u5927 */
  .table-wrap { border-radius: 14px; }
  /* \u6309\u94AE\uFF1A\u5706\u89D2 + \u5B57\u91CD */
  .btn { border-radius: 11px; font-weight: 600; }
  /* \u81EA\u5B9A\u4E49\u6587\u4EF6\u9009\u62E9\u5668 */
  .file-picker { display: inline-flex; align-items: center; gap: 10px; flex-wrap: wrap; }
  .file-picker input[type="file"] { position: absolute; width: 1px; height: 1px; opacity: 0; overflow: hidden; clip: rect(0 0 0 0); }
  .file-picker-btn {
    display: inline-flex; align-items: center; gap: 7px; cursor: pointer;
    padding: 0 16px; height: 38px; border-radius: 11px; font-size: 13px; font-weight: 600;
    color: var(--on-primary-container); background: var(--primary-container);
    border: 1px solid color-mix(in srgb, var(--primary) 30%, transparent);
    transition: background .15s, border-color .15s, transform .15s;
    white-space: nowrap;
  }
  .file-picker-btn svg { width: 17px; height: 17px; color: var(--primary); flex-shrink: 0; }
  .file-picker-btn:hover { background: var(--hover-overlay); border-color: var(--primary); transform: translateY(-1px); }
  .file-picker input[type="file"]:focus-visible + .file-picker-btn { outline: 2px solid var(--primary); outline-offset: 2px; }
  .file-picker-name { font-size: 13px; color: var(--on-surface-variant); max-width: 260px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }

  /* ===== 视觉细节打磨 ===== */
  /* 文本选中色 */
  ::selection { background: color-mix(in srgb, var(--primary) 26%, transparent); color: var(--on-surface); }
  /* 滚动条 */
  * { scrollbar-width: thin; scrollbar-color: var(--outline) transparent; }
  *::-webkit-scrollbar { width: 9px; height: 9px; }
  *::-webkit-scrollbar-track { background: transparent; }
  *::-webkit-scrollbar-thumb { background: var(--outline); border-radius: 9px; border: 2px solid transparent; background-clip: padding-box; }
  *::-webkit-scrollbar-thumb:hover { background: var(--on-surface-variant); background-clip: padding-box; }
  /* 输入框 / 文本域聚焦光晕 */
  input:not([type="radio"]):not([type="file"]):focus, textarea:focus, select:focus {
    outline: none; border-color: var(--primary);
    box-shadow: 0 0 0 3px color-mix(in srgb, var(--primary) 16%, transparent);
  }
  /* 快捷操作按钮：柔和渐变 + 悬停浮起 */
  .quick-btn {
    background: linear-gradient(145deg, var(--surface), var(--surface-dim));
    box-shadow: var(--shadow-1);
  }
  .quick-btn:hover {
    background: var(--primary-container);
    box-shadow: var(--shadow-2);
  }
  .quick-btn:hover svg { transform: scale(1.08); }
  .quick-btn svg { transition: transform 0.15s; }
  /* 统计卡片顶部彩色描边更精致 */
  .stat-card { position: relative; overflow: hidden; }
  /* 顶栏标题字重 */
  .topbar-title { font-weight: 650; }

</style>
</head>
<body>

<!-- \u89E3\u9501\u5C4F\uFF1A\u9A8C\u8BC1\u901A\u8FC7\u524D\u552F\u4E00\u53EF\u89C1 -->
<div id="unlockScreen" class="unlock">
  <div class="unlock-card">
    <div class="unlock-logo">
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3l1.9 4.6L19 8.5l-3.4 3.3.8 4.7L12 14.3l-4.4 2.2.8-4.7L5 8.5l5.1-.9z"/><path d="M12 3v2"/></svg>
    </div>
    <div class="unlock-title">Duck\u52A8\u6F2B\u540E\u53F0</div>
    <div class="unlock-sub">Duck \u52A8\u6F2B \xB7 \u670D\u52A1\u7AEF\u7BA1\u7406\u7CFB\u7EDF</div>
    <div class="unlock-field">
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="4" y="10" width="16" height="11" rx="2.5"/><path d="M8 10V7a4 4 0 0 1 8 0v3"/><circle cx="12" cy="15.5" r="1"/></svg>
      <input id="unlockKey" type="password" placeholder="\u8F93\u5165\u7BA1\u7406\u5BC6\u94A5\uFF08rh_admin_...\uFF09" autocomplete="off" />
    </div>
    <button id="unlockBtn" class="btn" onclick="unlock(this)">\u8FDB\u5165\u540E\u53F0</button>
    <div id="unlockErr" class="unlock-err"></div>
    <div class="unlock-foot">
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"/><path d="M9 12l2 2 4-4"/></svg>
      \u5B89\u5168\u9A8C\u8BC1 \xB7 \u4EC5\u9650\u7BA1\u7406\u5458\u8BBF\u95EE
    </div>
  </div>
</div>

<!-- \u4E3B\u754C\u9762\uFF1A\u89E3\u9501\u540E\u663E\u793A -->
<div id="mainApp" class="app" style="display:none;">

  <aside class="sidebar" id="sidebar">
    <div class="sidebar-brand">
      <div class="brand-logo">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3l2.2 5.6L20 9.3l-4 4.1.9 5.6L12 16.4l-4.9 2.6.9-5.6-4-4.1 5.8-.7z"/></svg>
      </div>
      <div>
        <div class="brand-name">Duck\u52A8\u6F2B\u540E\u53F0</div>
        <div class="brand-sub">Duck \u52A8\u6F2B \xB7 \u670D\u52A1\u7AEF</div>
      </div>
    </div>
    <nav class="nav" id="navList">
      <button class="nav-item on" data-page="dash" onclick="switchTab('dash')">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="3" width="7" height="9" rx="1.5"/><rect x="14" y="3" width="7" height="5" rx="1.5"/><rect x="14" y="12" width="7" height="9" rx="1.5"/><rect x="3" y="16" width="7" height="5" rx="1.5"/></svg>
        \u4EEA\u8868\u76D8
      </button>
      <button class="nav-item" data-page="codes" onclick="switchTab('codes')">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="7.5" cy="15.5" r="5.5"/><path d="m21 2-9.6 9.6"/><path d="m15.5 7.5 3 3L22 7l-3-3"/></svg>
        \u6FC0\u6D3B\u7801
      </button>
      <button class="nav-item" data-page="gen" onclick="switchTab('gen')">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 5v14M5 12h14"/></svg>
        \u751F\u6210\u6FC0\u6D3B\u7801
      </button>
      <button class="nav-item" data-page="bans" onclick="switchTab('bans')">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3l7 3v5c0 4.5-3 8.5-7 10-4-1.5-7-5.5-7-10V6z"/><path d="M9.5 9.5l5 5M14.5 9.5l-5 5"/></svg>
        \u5C01\u7981\u7BA1\u7406
      </button>
      <button class="nav-item" data-page="fb" onclick="switchTab('fb')">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 11.5a8.5 8.5 0 0 1-8.5 8.5c-1.5 0-3-.4-4.2-1.1L3 20l1.1-5.3A8.5 8.5 0 1 1 21 11.5z"/></svg>
        \u95EE\u9898\u53CD\u9988
      </button>
      <button class="nav-item" data-page="comments" onclick="switchTab('comments')">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z"/></svg>
        \u8BC4\u8BBA\u7BA1\u7406
      </button>
      <button class="nav-item" data-page="messages" onclick="switchTab('messages')">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M4 4h16a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z"/><path d="M22 6l-10 7L2 6"/></svg>
        \u6D88\u606F\u7BA1\u7406
      </button>
      <button class="nav-item" data-page="notice" onclick="switchTab('notice')">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><path d="M14 2v6h6"/><path d="M16 13H8"/><path d="M16 17H8"/><path d="M10 9H8"/></svg>
        APP \u516C\u544A
      </button>
      <button class="nav-item" data-page="update" onclick="switchTab('update')">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3v12m0 0l-4-4m4 4l4-4"/><path d="M4 17v2a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-2"/></svg>
        \u63A8\u9001\u66F4\u65B0
      </button>
      <button class="nav-item" data-page="settings" onclick="switchTab('settings')">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="3"/><path d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 1 1-4 0v-.09a1.65 1.65 0 0 0-1.08-1.51 1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 1 1 0-4h.09a1.65 1.65 0 0 0 1.51-1.08 1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 1 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 1 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z"/></svg>
        \u8BBE\u7F6E
      </button>
    </nav>
    <div class="sidebar-foot">
      <div class="sidebar-meta">\u4F1A\u5458\u7CFB\u7EDF v1.3 \xB7 Cloudflare Workers</div>
      <button class="nav-item" onclick="logout()">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4"/><path d="M16 17l5-5-5-5M21 12H9"/></svg>
        \u9000\u51FA\u767B\u5F55
      </button>
    </div>
  </aside>

  <div class="main">
    <header class="topbar">
      <button class="icon-btn hamburger" onclick="toggleSidebar()" title="\u83DC\u5355">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><path d="M4 6h16M4 12h16M4 18h16"/></svg>
      </button>
      <div class="topbar-title" id="topbarTitle">\u4EEA\u8868\u76D8<small>\u670D\u52A1\u7AEF\u8FD0\u884C\u6982\u89C8\u4E0E\u5FEB\u6377\u64CD\u4F5C</small></div>
      <button class="icon-btn" id="themeBtn" onclick="toggleTheme()" title="\u5207\u6362\u6DF1\u6D45\u8272">
        <svg id="iconSun" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="4"/><path d="M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"/></svg>
        <svg id="iconMoon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" style="display:none;"><path d="M21 12.8A9 9 0 1 1 11.2 3a7 7 0 0 0 9.8 9.8z"/></svg>
      </button>
    </header>

    <div class="content">

      <!-- ========== \u7B2C 1 \u9875\uFF1A\u4EEA\u8868\u76D8 ========== -->
      <div class="page on" id="page-dash">
        <div class="stat-grid" id="dashStats">
          <div class="stat-card"><div class="stat-top"><div class="stat-icon blue"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="7.5" cy="15.5" r="5.5"/><path d="m21 2-9.6 9.6"/><path d="m15.5 7.5 3 3L22 7l-3-3"/></svg></div></div><div class="stat-num" id="d-total">\u2014</div><div class="stat-label">\u6FC0\u6D3B\u7801\u603B\u6570</div></div>
          <div class="stat-card"><div class="stat-top"><div class="stat-icon green"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M20 6L9 17l-5-5"/></svg></div></div><div class="stat-num" id="d-active">\u2014</div><div class="stat-label">\u5DF2\u6FC0\u6D3B</div></div>
          <div class="stat-card"><div class="stat-top"><div class="stat-icon blue"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/></svg></div></div><div class="stat-num" id="d-unused">\u2014</div><div class="stat-label">\u672A\u6FC0\u6D3B</div></div>
          <div class="stat-card"><div class="stat-top"><div class="stat-icon red"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><path d="M15 9l-6 6M9 9l6 6"/></svg></div></div><div class="stat-num" id="d-expired">\u2014</div><div class="stat-label">\u5DF2\u8FC7\u671F</div></div>
          <div class="stat-card"><div class="stat-top"><div class="stat-icon amber"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3l7 3v5c0 4.5-3 8.5-7 10-4-1.5-7-5.5-7-10V6z"/></svg></div></div><div class="stat-num" id="d-bans">\u2014</div><div class="stat-label">\u5C01\u7981\u4E2D\uFF08IP + \u8D26\u53F7\uFF09</div></div>
          <div class="stat-card"><div class="stat-top"><div class="stat-icon blue"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 11.5a8.5 8.5 0 0 1-8.5 8.5c-1.5 0-3-.4-4.2-1.1L3 20l1.1-5.3A8.5 8.5 0 1 1 21 11.5z"/></svg></div></div><div class="stat-num" id="d-fb">\u2014</div><div class="stat-label">\u7D2F\u8BA1\u53CD\u9988</div></div>
        </div>

        <div class="card">
          <div class="card-head"><div class="card-title">\u5FEB\u6377\u64CD\u4F5C<span class="sub">\u5E38\u7528\u529F\u80FD\u4E00\u952E\u76F4\u8FBE</span></div></div>
          <div class="quick-grid">
            <button class="quick-btn" onclick="genQuick(7, this); switchTab('gen');">
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 5v14M5 12h14"/></svg>
              \u751F\u6210 7 \u5929\u5361
            </button>
            <button class="quick-btn" onclick="genQuick(30, this); switchTab('gen');">
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 5v14M5 12h14"/></svg>
              \u751F\u6210 30 \u5929\u5361
            </button>
            <button class="quick-btn" onclick="switchTab('notice')">
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><path d="M14 2v6h6"/><path d="M16 13H8"/><path d="M16 17H8"/><path d="M10 9H8"/></svg>
              \u53D1\u5E03\u516C\u544A
            </button>
            <button class="quick-btn" onclick="switchTab('update')">
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3v12m0 0l-4-4m4 4l4-4"/><path d="M4 17v2a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-2"/></svg>
              \u63A8\u9001\u66F4\u65B0
            </button>
            <button class="quick-btn" onclick="switchTab('fb')">
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 11.5a8.5 8.5 0 0 1-8.5 8.5c-1.5 0-3-.4-4.2-1.1L3 20l1.1-5.3A8.5 8.5 0 1 1 21 11.5z"/></svg>
              \u67E5\u770B\u53CD\u9988
            </button>
            <button class="quick-btn" onclick="refreshDash()">
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 12a9 9 0 1 1-2.6-6.4"/><path d="M21 3v6h-6"/></svg>
              \u5237\u65B0\u6570\u636E
            </button>
          </div>
        </div>

        <div class="card">
          <div class="card-head">
            <div class="card-title">\u8FD0\u884C\u72B6\u6001<span class="sub">\u66F4\u65B0\u63A8\u9001\u4E0E\u516C\u544A\u5F53\u524D\u914D\u7F6E</span></div>
            <div class="card-actions"><button class="btn-ghost" onclick="refreshDash()">\u5237\u65B0</button></div>
          </div>
          <div id="dashStatus" class="status-line">\u52A0\u8F7D\u4E2D\u2026</div>
        </div>

        <div class="card">
          <div class="card-head">
            <div class="card-title">\u6700\u8FD1\u6FC0\u6D3B\u7801<span class="sub">\u6700\u65B0\u751F\u6210\u7684 6 \u4E2A</span></div>
            <div class="card-actions"><button class="btn-ghost" onclick="switchTab('codes')">\u67E5\u770B\u5168\u90E8</button></div>
          </div>
          <div class="table-wrap">
            <table>
              <thead><tr><th>\u6FC0\u6D3B\u7801</th><th>\u72B6\u6001</th><th>\u5269\u4F59\u65F6\u957F</th><th>\u5230\u671F\u65E5\u671F</th><th>\u7ED1\u5B9A\u8D26\u53F7</th></tr></thead>
              <tbody id="dashRecentBody">
                <tr><td colspan="5" class="empty">\u52A0\u8F7D\u4E2D\u2026</td></tr>
              </tbody>
            </table>
          </div>
        </div>
      </div>

      <!-- ========== \u7B2C 2 \u9875\uFF1A\u6FC0\u6D3B\u7801\u5217\u8868 ========== -->
      <div class="page" id="page-codes">
        <div class="stat-pills">
          <span class="pill">\u603B\u6570<b id="stat-total">\u2014</b></span>
          <span class="pill">\u672A\u6FC0\u6D3B<b id="stat-unused">\u2014</b></span>
          <span class="pill">\u5DF2\u6FC0\u6D3B<b id="stat-active">\u2014</b></span>
          <span class="pill">\u5DF2\u8FC7\u671F<b id="stat-expired">\u2014</b></span>
        </div>
        <div class="card">
          <div class="card-head">
            <div class="card-title">\u6FC0\u6D3B\u7801\u5217\u8868<span class="sub">\u540A\u9500\u4E0D\u53EF\u6062\u590D\uFF1B\u89E3\u7ED1\u540E\u6FC0\u6D3B\u7801\u53EF\u91CD\u65B0\u7ED1\u5B9A\u5176\u4ED6\u8D26\u53F7</span></div>
            <div class="card-actions">
              <button class="btn-ghost" onclick="loadList()">\u5237\u65B0</button>
              <button id="codesToggleBtn" class="btn-ghost" onclick="toggleCodesList()">\u6536\u8D77</button>
            </div>
          </div>
          <div class="toolbar">
            <div class="search">
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="11" cy="11" r="7"/><path d="M21 21l-4.3-4.3"/></svg>
              <input id="codesSearch" type="text" placeholder="\u641C\u7D22\u6FC0\u6D3B\u7801 / \u7ED1\u5B9A\u8D26\u53F7\u2026" oninput="renderCodesTable()" />
            </div>
            <select id="codesFilter" onchange="renderCodesTable()">
              <option value="all">\u5168\u90E8\u72B6\u6001</option>
              <option value="unused">\u672A\u6FC0\u6D3B</option>
              <option value="active">\u5DF2\u6FC0\u6D3B</option>
              <option value="expired">\u5DF2\u8FC7\u671F</option>
            </select>
          </div>
          <div id="legacyBanner" class="legacy-banner" style="display:none;">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3l7 3v5c0 4.5-3 8.5-7 10-4-1.5-7-5.5-7-10V6z"/><path d="M12 8v4M12 16h.01"/></svg>
            <span>\u68C0\u6D4B\u5230 <b id="legacyCount">0</b> \u4E2A\u65E7\u7248\u6FC0\u6D3B\u7801\uFF1A\u672A\u6FC0\u6D3B\u5374\u88AB\u8BBE\u4E3A\u5DF2\u6FC0\u6D3B\u3001\u5929\u6570\u5728\u9012\u51CF\u3002<button class="btn btn-sm" onclick="repairLegacyCodes(this)">\u4E00\u952E\u4FEE\u590D</button></span>
          </div>
          <div id="batchBar" class="batch-bar" style="display:none;">
            <span id="batchCount">\u5DF2\u9009 0 \u4E2A</span>
            <button class="btn-danger" onclick="batchRevoke()">\u6279\u91CF\u540A\u9500</button>
            <button class="btn-warn" onclick="batchRelease()">\u6279\u91CF\u89E3\u7ED1</button>
            <button class="btn-ghost" onclick="clearSelection()">\u53D6\u6D88\u9009\u62E9</button>
          </div>
          <div id="codesTableWrap" class="table-wrap">
            <table>
              <thead>
                <tr>
                  <th style="width:38px;"><input type="checkbox" id="codesCheckAll" onchange="toggleAllCodes(this)" title="\u5168\u9009/\u53D6\u6D88\u5168\u9009"></th>
                  <th>\u6FC0\u6D3B\u7801</th>
                  <th>\u72B6\u6001</th>
                  <th>\u5269\u4F59\u65F6\u957F</th>
                  <th>\u5230\u671F\u65E5\u671F</th>
                  <th>\u7ED1\u5B9A\u8D26\u53F7</th>
                  <th>\u64CD\u4F5C</th>
                </tr>
              </thead>
              <tbody id="codesBody">
                <tr><td colspan="7" class="empty">\u52A0\u8F7D\u4E2D\u2026</td></tr>
              </tbody>
            </table>
          </div>
        </div>
      </div>

      <!-- ========== \u7B2C 3 \u9875\uFF1A\u751F\u6210\u6FC0\u6D3B\u7801 ========== -->
      <div class="page" id="page-gen">
        <div class="card">
          <div class="card-head"><div class="card-title">\u751F\u6210\u6FC0\u6D3B\u7801<span class="sub">\u751F\u6210\u540E\u672A\u6FC0\u6D3B\u4E0D\u8BA1\u65F6\uFF0C\u6FC0\u6D3B\u90A3\u4E00\u523B\u5F00\u59CB\u751F\u6548</span></div></div>
          <div class="row">
            <input id="genCount" type="number" placeholder="\u751F\u6210\u6570\u91CF\uFF08\u6279\u91CF\uFF0C1-100\uFF09" value="1" min="1" max="100" />
          </div>
          <div class="field-label">\u5FEB\u6377\u65F6\u957F</div>
          <div class="row">
            <button class="btn" onclick="genQuick(1, this)">1 \u5929\u5361</button>
            <button class="btn" onclick="genQuick(3, this)">3 \u5929\u5361</button>
            <button class="btn" onclick="genQuick(7, this)">7 \u5929\u5361</button>
            <button class="btn" onclick="genQuick(30, this)">30 \u5929\u5361</button>
            <button class="btn" onclick="genQuick(90, this)">90 \u5929\u5361</button>
            <button class="btn" onclick="genQuick(365, this)">\u5E74\u5361</button>
            <button class="btn btn-perm" onclick="genPermanent(this)">\u6C38\u4E45\u5361</button>
          </div>
          <div class="field-label">\u81EA\u5B9A\u4E49\u65F6\u957F</div>
          <div class="row">
            <input id="genCustom" type="text" placeholder="\u5982\uFF1A5\u5E74\u300190\u5929\u30012\u5C0F\u65F6\u300130\u5206\u949F" oninput="hintCustom()" />
            <button class="btn" id="genCustomBtn" onclick="genCustomBtn(this)">\u751F\u6210</button>
          </div>
          <div id="genHint" class="field-hint"></div>
          <div id="genResult" class="gen-result">
            <div class="gen-result-head">
              <div class="title">\u2713 \u5DF2\u751F\u6210\u4EE5\u4E0B\u6FC0\u6D3B\u7801\uFF1A</div>
              <div class="gen-result-actions">
                <button class="btn-ghost" onclick="copyAllGen()">\u5168\u90E8\u590D\u5236</button>
                <button class="btn-ghost" onclick="exportGenTxt()">\u5BFC\u51FA txt</button>
              </div>
            </div>
            <div id="genList" class="gen-list"></div>
          </div>
        </div>
      </div>

      <!-- ========== \u7B2C 4 \u9875\uFF1A\u7528\u6237\u7BA1\u7406 / \u5C01\u7981 ========== -->
      <div class="page" id="page-bans">
        <div class="card">
          <div class="card-head">
            <div class="card-title">\u7528\u6237\u7BA1\u7406 \xB7 \u5C01\u7981</div>
            <div class="card-actions">
              <button class="btn-ghost" id="userListToggleBtn" onclick="toggleUserList()">\u6536\u8D77\u5217\u8868</button>
              <button class="btn-ghost" onclick="loadBans()">\u5237\u65B0</button>
            </div>
          </div>

          <div class="row" style="margin-bottom:12px;flex-wrap:wrap;gap:8px;">
            <input id="userSearch" placeholder="\u641C\u7D22\u90AE\u7BB1\u6216\u6635\u79F0" style="flex:1 1 220px;" oninput="renderUserList()" />
            <select id="userFilter" style="flex:0 0 130px;" onchange="renderUserList()">
              <option value="all">\u5168\u90E8\u7528\u6237</option>
              <option value="banned">\u5DF2\u5C01\u7981</option>
              <option value="normal">\u6B63\u5E38</option>
            </select>
            <div class="pill">\u603B\u7528\u6237<b id="statUsers">\u2014</b></div>
            <div class="pill">\u5DF2\u5C01\u7981<b id="statBanned">\u2014</b></div>
            <div class="pill">\u6B63\u5E38<b id="statNormal">\u2014</b></div>
          </div>

          <div class="table-wrap" id="userListBox">
            <table>
              <thead><tr><th>\u90AE\u7BB1</th><th>\u6635\u79F0</th><th>\u6CE8\u518C\u65F6\u95F4</th><th>\u4F1A\u5458</th><th>\u72B6\u6001</th><th>\u64CD\u4F5C</th></tr></thead>
              <tbody id="userBody"><tr><td colspan="6" class="empty">\u70B9\u51FB\u300C\u5237\u65B0\u300D\u52A0\u8F7D\u7528\u6237\u5217\u8868</td></tr></tbody>
            </table>
          </div>
        </div>
      </div>

      <!-- ========== \u7B2C 5 \u9875\uFF1A\u95EE\u9898\u53CD\u9988 ========== -->
      <div class="page" id="page-fb">
        <div class="card">
          <div class="card-head">
            <div class="card-title">\u95EE\u9898\u53CD\u9988<span class="sub">\u7528\u6237\u901A\u8FC7 APP \u53CD\u9988\u5165\u53E3\u63D0\u4EA4</span></div>
            <div class="card-actions">
              <button class="btn-ghost" onclick="loadFeedback()">\u5237\u65B0</button>
              <button class="btn-danger" style="margin-left:0;" onclick="clearAllFeedback()">\u6E05\u7A7A\u5168\u90E8</button>
            </div>
          </div>
          <div class="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>\u65F6\u95F4</th>
                  <th>\u5206\u7C7B</th>
                  <th>\u5185\u5BB9</th>
                  <th>\u8054\u7CFB\u65B9\u5F0F</th>
                  <th>\u8BBE\u5907</th>
                  <th>\u7248\u672C</th>
                  <th>\u64CD\u4F5C</th>
                </tr>
              </thead>
              <tbody id="fbBody">
                <tr><td colspan="7" class="empty">\u70B9\u51FB\u300C\u5237\u65B0\u300D\u52A0\u8F7D\u53CD\u9988</td></tr>
              </tbody>
            </table>
          </div>
        </div>
      </div>

      <!-- ========== \u8BC4\u8BBA\u7BA1\u7406 ========== -->
      <div class="page" id="page-comments">
        <div class="card">
          <div class="card-head">
            <div class="card-title">\u8BC4\u8BBA\u7BA1\u7406<span class="sub">\u7528\u6237\u5728\u5404\u4F5C\u54C1\u300C\u8BA8\u8BBA\u300D\u533A\u53D1\u5E03\u7684\u8BC4\u8BBA</span></div>
            <div class="card-actions">
              <button class="btn-ghost" onclick="loadComments()">\u5237\u65B0</button>
              <button class="btn-danger" onclick="clearAllComments()">\u6E05\u7A7A\u5168\u90E8</button>
            </div>
          </div>
          <div class="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>\u65F6\u95F4</th>
                  <th>\u4F5C\u54C1</th>
                  <th>\u6635\u79F0</th>
                  <th>\u5185\u5BB9</th>
                  <th>\u64CD\u4F5C</th>
                </tr>
              </thead>
              <tbody id="cmtBody">
                <tr><td colspan="5" class="empty">\u70B9\u51FB\u300C\u5237\u65B0\u300D\u52A0\u8F7D\u8BC4\u8BBA</td></tr>
              </tbody>
            </table>
          </div>
        </div>
      </div>

      <!-- ========== \u6D88\u606F\u7BA1\u7406 ========== -->
      <div class="page" id="page-messages">
        <div class="card">
          <div class="card-head">
            <div class="card-title">\u6D88\u606F\u7BA1\u7406<span class="sub">\u81EA\u5B9A\u4E49 APP\u300C\u6D88\u606F\u7BA1\u7406\u300D\u9875\u7684\u7CFB\u7EDF\u6D88\u606F \xB7 \u6807\u9898\u4E0E\u5185\u5BB9\u5747\u53EF\u6539</span></div>
            <div class="card-actions"><button class="btn-ghost" onclick="loadMessages()">\u5237\u65B0\u5217\u8868</button></div>
          </div>
          <div class="field-label">\u6807\u9898</div>
          <input id="msgTitle" type="text" maxlength="100" placeholder="\u4F8B\uFF1A\u66F4\u65B0\u63D0\u793A" />
          <div class="field-label">\u5185\u5BB9</div>
          <textarea id="msgContent" rows="4" maxlength="2000" placeholder="\u4F8B\uFF1A\u5F53\u524D\u7248\u672C 3.6.0\uFF0C\u53EF\u5728\u300C\u5173\u4E8E\u6211\u4EEC\u300D\u68C0\u67E5\u6700\u65B0\u66F4\u65B0\u3002"></textarea>
          <input type="hidden" id="msgEditId" value="" />
          <div style="margin-top:12px;display:flex;gap:8px;flex-wrap:wrap;">
            <button class="btn" onclick="msgSave(this)">\u53D1\u9001\u6D88\u606F</button>
            <button class="btn-ghost" onclick="msgReset()">\u6E05\u7A7A\u8F93\u5165</button>
          </div>
          <div class="hint">\u6807\u9898\u5BF9\u5E94 App \u6D88\u606F\u5361\u7247\u7684\u7B2C\u4E00\u884C\uFF08\u52A0\u7C97\uFF09\uFF0C\u5185\u5BB9\u5BF9\u5E94\u7B2C\u4E8C\u884C\u3002\u4E0B\u65B9\u5217\u8868\u987A\u5E8F\u5373 App \u5C55\u793A\u987A\u5E8F\u3002</div>
        </div>
        <div class="card">
          <div class="card-head"><div class="card-title">\u5DF2\u53D1\u9001\u6D88\u606F<span class="sub">\u4E0A\u79FB / \u4E0B\u79FB\u8C03\u6574 App \u5C55\u793A\u987A\u5E8F</span></div></div>
          <div id="msgListBox" class="status-line">\u52A0\u8F7D\u4E2D\u2026</div>
        </div>
      </div>

      <!-- ========== \u7B2C 6 \u9875\uFF1AAPP \u516C\u544A ========== -->
      <div class="page" id="page-notice">
        <div class="card">
          <div class="card-head">
            <div class="card-title">APP \u516C\u544A<span class="sub">\u53D1\u9001\u540E\u7528\u6237\u6253\u5F00 APP \u5F39\u7A97\u5C55\u793A</span></div>
            <div class="card-actions"><button class="btn-ghost" onclick="loadNotice()">\u5237\u65B0\u72B6\u6001</button></div>
          </div>
          <div id="noticeStatus" class="status-line" style="margin-bottom:14px;">\u52A0\u8F7D\u4E2D\u2026</div>
          <textarea id="noticeText" rows="5" placeholder="\u8F93\u5165\u516C\u544A\u5185\u5BB9\uFF0C\u70B9\u300C\u53D1\u9001\u300D\u540E APP \u6253\u5F00\u65F6\u5F39\u7A97\u5C55\u793A"></textarea>
          <div class="field-label">\u5F39\u7A97\u9891\u7387</div>
          <div class="radio-line">
            <label><input type="radio" name="noticeFreq" value="once" checked> \u5355\u6B21\uFF08\u6BCF\u6761\u516C\u544A\u53EA\u5F39\u4E00\u6B21\uFF09</label>
            <label><input type="radio" name="noticeFreq" value="every"> \u6BCF\u6B21\uFF08\u6BCF\u6B21\u6253\u5F00 APP \u90FD\u5F39\uFF09</label>
          </div>
          <div style="margin-top:12px;display:flex;gap:8px;flex-wrap:wrap;">
            <button class="btn" onclick="noticeSave(this)">\u53D1\u9001 / \u66F4\u65B0\uFF08\u5E76\u5F00\u542F\uFF09</button>
            <button class="btn-ghost" onclick="noticeToggle()">\u5F00\u542F / \u5173\u95ED</button>
            <button class="btn-danger" style="margin-left:0;" onclick="noticeDelete()">\u5220\u9664\u516C\u544A</button>
          </div>
          <div class="hint">\u6BCF\u6B21\u66F4\u65B0\u5185\u5BB9\u540E\uFF0C\u7528\u6237 APP \u4E0B\u6B21\u6253\u5F00\u65F6\u91CD\u65B0\u5F39\u51FA\u4E00\u6B21\uFF1B\u540C\u4E00\u6761\u516C\u544A\u4E0D\u4F1A\u53CD\u590D\u9A9A\u6270\u3002</div>
        </div>
      </div>

      <!-- ========== \u7B2C 7 \u9875\uFF1A\u63A8\u9001\u66F4\u65B0 ========== -->
      <div class="page" id="page-update">
        <div class="card">
          <div class="card-head">
            <div class="card-title">\u63A8\u9001\u66F4\u65B0<span class="sub">\u5F53\u524D\u7EBF\u4E0A\u7684\u66F4\u65B0\u914D\u7F6E</span></div>
            <div class="card-actions"><button class="btn-ghost" onclick="loadUpdate()">\u5237\u65B0\u72B6\u6001</button></div>
          </div>
          <div id="updateStatus" class="status-line">\u52A0\u8F7D\u4E2D\u2026</div>
        </div>
        <div class="card">
          <div class="card-head"><div class="card-title">\u53D1\u5E03\u65B0\u7248\u672C<span class="sub">versionCode \u5FC5\u987B\u5927\u4E8E\u7EBF\u4E0A\u7248\u672C</span></div></div>
          <div class="row">
            <input id="updCode" type="number" placeholder="versionCode\uFF0C\u5982 351" />
            <input id="updName" type="text" placeholder="\u7248\u672C\u540D\uFF0C\u5982 2.7.8" />
          </div>
          <div class="field-label">\u66F4\u65B0\u7C7B\u578B</div>
          <div class="radio-line">
            <label><input type="radio" name="updForce" value="normal" checked> \u666E\u901A\u66F4\u65B0\uFF08\u53EF\u5173\u95ED\uFF09</label>
            <label><input type="radio" name="updForce" value="force"> \u5F3A\u5236\u66F4\u65B0\uFF08\u4E0D\u53EF\u5173\u95ED\uFF0C\u53EA\u6709\u66F4\u65B0\u6309\u94AE\uFF09</label>
          </div>
          <div class="field-label">\u66F4\u65B0\u5185\u5BB9\uFF08\u5F39\u7A97\u5C55\u793A\uFF09</div>
          <textarea id="updNotes" rows="4" placeholder="\u5199\u7ED9\u7528\u6237\u770B\u7684\u66F4\u65B0\u8BF4\u660E\uFF0C\u4F8B\u5982\uFF1A&#10;1. \u65B0\u589E\u63A8\u9001\u66F4\u65B0&#10;2. \u4F18\u5316\u542F\u52A8\u901F\u5EA6"></textarea>
          <div class="field-label">APK \u6765\u6E90\uFF08\u4E8C\u9009\u4E00\uFF09</div>
          <div class="radio-line">
            <label><input type="radio" name="updSrc" value="file" checked onchange="updSrcMode()"> \u4E0A\u4F20\u5B89\u88C5\u5305\uFF08\u5206\u5757\u5B58 KV\uFF09</label>
            <label><input type="radio" name="updSrc" value="url" onchange="updSrcMode()"> \u586B\u5916\u94FE\uFF08302 \u8DF3\u8F6C\uFF0C\u4E0D\u5360 KV\uFF0C\u63A8\u8350\uFF09</label>
          </div>
          <div id="updFileRow" style="display:flex;gap:10px;align-items:center;flex-wrap:wrap;">
            <div class="file-picker">
              <input id="updFile" type="file" accept=".apk,application/vnd.android.package-archive" onchange="updFileChanged()" />
              <label class="file-picker-btn" for="updFile">
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><path d="M17 8l-5-5-5 5M12 3v12"/></svg>
                \u9009\u62E9 APK \u6587\u4EF6
              </label>
              <span id="updFileName" class="file-picker-name">\u672A\u9009\u62E9\u6587\u4EF6</span>
            </div>
            <button class="btn" onclick="updatePublish(this)">\u4E0A\u4F20\u5E76\u63A8\u9001\u66F4\u65B0</button>
          </div>
          <div id="updUrlRow" style="display:none;">
            <input id="updUrl" type="url" placeholder="https:// \u5F00\u5934\u7684 APK \u76F4\u94FE\uFF08App \u4E0B\u8F7D\u65F6 302 \u8DF3\u8F6C\uFF0C\u5EFA\u8BAE\u56FD\u5185\u53EF\u8FBE\u6E90\uFF09" style="width:100%;" />
            <div style="margin-top:8px;display:flex;gap:10px;align-items:center;flex-wrap:wrap;">
              <input id="updUrlSize" type="number" step="0.1" min="0" placeholder="\u6587\u4EF6\u5927\u5C0F MB\uFF08\u9009\u586B\uFF0C\u7528\u4E8E\u4E0B\u8F7D\u8FDB\u5EA6\u663E\u793A\uFF09" style="width:280px;" />
              <button class="btn" onclick="updatePublish(this)">\u63A8\u9001\u5916\u94FE\u66F4\u65B0</button>
            </div>
          </div>
          <div id="updProgress" class="upd-progress"></div>
        </div>
        <div class="card">
          <div class="card-head"><div class="card-title">\u7BA1\u7406<span class="sub">\u64A4\u56DE\u540E APP \u4E0D\u518D\u63D0\u793A\u66F4\u65B0\uFF0C\u5B89\u88C5\u5305\u4E00\u5E76\u4ECE\u5B58\u50A8\u4E2D\u5220\u9664</span></div></div>
          <div style="display:flex;gap:8px;flex-wrap:wrap;">
            <button class="btn-danger" style="margin-left:0;" onclick="updateUnpublish()">\u64A4\u56DE\u5F53\u524D\u63A8\u9001</button>
          </div>
          <div class="hint">\u5B89\u88C5\u5305\u5206\u5757\u5B58\u4E8E KV\uFF0C\u5355\u5757 5MB\uFF0C\u4E0A\u9650 200MB\u3002</div>
        </div>
      </div>

      <!-- ========== \u8BBE\u7F6E\u9875 ========== -->
      <div class="page" id="page-settings">
        <div class="card">
          <div class="card-head"><div class="card-title">\u8BBE\u7F6E<span class="sub">\u767B\u5F55\u51ED\u8BC1\u4E0E\u4F1A\u8BDD\u7BA1\u7406</span></div></div>
          <div class="field-label" style="margin-bottom:6px;">\u5F53\u524D\u767B\u5F55\u51ED\u8BC1</div>
          <div class="row" style="margin-bottom:14px;gap:8px;flex-wrap:wrap;">
            <input id="credCurrent" readonly style="flex:1 1 320px;font-family:monospace;" />
            <button class="btn-ghost" onclick="copyCredential()">\u590D\u5236</button>
          </div>
          <div class="hint" style="margin-bottom:18px;">\u6B64\u51ED\u8BC1\u7528\u4E8E\u767B\u5F55\u7BA1\u7406\u540E\u53F0\u3002\u6839\u5BC6\u94A5\u59CB\u7EC8\u53EF\u7528\uFF1B\u6B64\u5904\u4FEE\u6539\u7684\u662F\u989D\u5916\u767B\u5F55\u51ED\u8BC1\uFF0C\u4F1A\u540C\u6B65\u5230\u6240\u6709\u540E\u7AEF\u3002</div>

          <div class="field-label" style="margin-bottom:6px;">\u4FEE\u6539\u767B\u5F55\u51ED\u8BC1</div>
          <div class="row" style="margin-bottom:14px;gap:8px;flex-wrap:wrap;">
            <input id="credNew" placeholder="\u8F93\u5165\u65B0\u7684\u767B\u5F55\u51ED\u8BC1\uFF08\u81F3\u5C11 6 \u4F4D\uFF09" style="flex:1 1 320px;" />
            <button class="btn" onclick="saveCredential(this)">\u4FDD\u5B58\u4FEE\u6539</button>
          </div>

          <div class="field-label" style="margin-bottom:6px;">\u751F\u6210\u767B\u5F55\u51ED\u8BC1</div>
          <div class="row" style="margin-bottom:14px;gap:8px;flex-wrap:wrap;">
            <button class="btn-ghost" onclick="generateCredential(this)">\u751F\u6210\u968F\u673A\u51ED\u8BC1\u5E76\u5E94\u7528</button>
            <span class="hint">\u7CFB\u7EDF\u751F\u6210\u4E00\u4E32\u968F\u673A\u5F3A\u51ED\u8BC1\u5E76\u7ACB\u5373\u542F\u7528\u3002</span>
          </div>

          <div class="field-label" style="margin-bottom:6px;">\u4F1A\u8BDD</div>
          <div><button class="btn-danger" onclick="logout()">\u9000\u51FA\u767B\u5F55</button></div>
        </div>
      </div>

      <div class="footer">Duck\u52A8\u6F2B\u540E\u53F0 \xB7 \u7531 Cloudflare Workers \u9A71\u52A8</div>
    </div>
  </div>
</div>

<div id="backdrop" class="backdrop" onclick="toggleSidebar()"></div>

<!-- \u81EA\u5B9A\u4E49\u786E\u8BA4\u5F39\u7A97\uFF08\u66FF\u4EE3\u6D4F\u89C8\u5668\u539F\u751F confirm\uFF09 -->
<div id="confirmModal" class="modal-scrim" style="display:none;">
  <div class="modal-card" role="dialog" aria-modal="true">
    <div class="modal-icon" id="confirmIcon">
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 9v4M12 17h.01"/><path d="M10.3 3.9L1.8 18a2 2 0 0 0 1.7 3h17a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0z"/></svg>
    </div>
    <div class="modal-title" id="confirmTitle">\u786E\u8BA4\u64CD\u4F5C</div>
    <div class="modal-body" id="confirmBody"></div>
    <div class="modal-actions">
      <button class="btn-ghost" id="confirmCancel">\u53D6\u6D88</button>
      <button class="btn-solid-danger" id="confirmOk">\u786E\u8BA4</button>
    </div>
  </div>
</div>

<div id="memberModal" class="modal-scrim" style="display:none;">
  <div class="modal-card" role="dialog" aria-modal="true">
    <div class="modal-title" id="memberModalTitle">\u4FEE\u6539\u4F1A\u5458\u72B6\u6001</div>
    <div class="modal-body" id="memberModalBody" style="display:flex;flex-direction:column;gap:12px;">
      <div id="memberDesc" style="font-size:13px;color:var(--on-surface-variant);"></div>
      <div class="field">
        <div class="field-label">\u4F1A\u5458\u6863\u4F4D</div>
        <select id="memberTierSel">
          <option value="svip">SVIP \u4F1A\u5458</option>
          <option value="vip">VIP \u4F1A\u5458</option>
          <option value="none">\u666E\u901A\u7528\u6237\uFF08\u53D6\u6D88\u4F1A\u5458\uFF09</option>
        </select>
      </div>
      <div class="field" id="memberDaysField">
        <div class="field-label">\u6709\u6548\u65F6\u957F</div>
        <select id="memberDaysSel" onchange="onMemberDaysChange()">
          <option value="0">\u6C38\u4E45</option>
          <option value="3">3 \u5929</option>
          <option value="7">7 \u5929</option>
          <option value="30">30 \u5929</option>
          <option value="90">90 \u5929</option>
          <option value="365">365 \u5929</option>
          <option value="custom">\u81EA\u5B9A\u4E49\u2026</option>
        </select>
        <input id="memberDaysCustom" type="number" min="1" placeholder="\u8F93\u5165\u5929\u6570" style="display:none;margin-top:8px;" />
      </div>
    </div>
    <div class="modal-actions">
      <button class="btn-ghost" id="memberCancel">\u53D6\u6D88</button>
      <button class="btn-solid" id="memberOk">\u4FDD\u5B58</button>
    </div>
  </div>
</div>

<div id="toast" class="toast"></div>

<script>
var API = location.origin;
var adminKey = localStorage.getItem('rh_admin_key') || '';
var loaded = { dash: false, codes: false, gen: true, bans: false, fb: false, comments: false, messages: false, notice: false, update: false, settings: false };

// ===== \u4E3B\u9898\uFF08\u6DF1\u6D45\u8272\uFF0C\u8DDF\u968F\u7CFB\u7EDF + \u624B\u52A8\u5207\u6362\uFF0C\u6301\u4E45\u5316\uFF09 =====
function initTheme() {
  var saved = null;
  try { saved = localStorage.getItem('rh_admin_theme'); } catch (e) {}
  if (!saved) {
    saved = (window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches) ? 'dark' : 'light';
  }
  applyTheme(saved);
}
function applyTheme(t) {
  document.documentElement.setAttribute('data-theme', t);
  try { localStorage.setItem('rh_admin_theme', t); } catch (e) {}
  var sun = document.getElementById('iconSun'), moon = document.getElementById('iconMoon');
  if (sun && moon) {
    sun.style.display = (t === 'dark') ? 'none' : 'block';
    moon.style.display = (t === 'dark') ? 'block' : 'none';
  }
}
function toggleTheme() {
  var cur = document.documentElement.getAttribute('data-theme') === 'dark' ? 'dark' : 'light';
  applyTheme(cur === 'dark' ? 'light' : 'dark');
}

function $(id) { return document.getElementById(id); }
function toast(msg) {
  var t = $('toast'); t.textContent = msg; t.classList.add('show');
  clearTimeout(toast._t); toast._t = setTimeout(function () { t.classList.remove('show'); }, 2000);
}

// ===== \u81EA\u5B9A\u4E49\u786E\u8BA4\u5F39\u7A97\uFF08\u66FF\u4EE3\u6D4F\u89C8\u5668\u539F\u751F confirm\uFF09 =====
var confirmResolver = null;
function showConfirm(opts) {
  opts = opts || {};
  return new Promise(function (resolve) {
    confirmResolver = resolve;
    $('confirmTitle').textContent = opts.title || '\u786E\u8BA4\u64CD\u4F5C';
    $('confirmBody').textContent = opts.body || '';
    $('confirmOk').textContent = opts.okText || '\u786E\u8BA4';
    var m = $('confirmModal');
    m.style.display = 'flex';
    // \u5F3A\u5236 reflow \u540E\u52A0 show\uFF0C\u8FC7\u6E21\u52A8\u753B\u624D\u751F\u6548
    void m.offsetWidth;
    m.classList.add('show');
    $('confirmOk').focus();
  });
}
function closeConfirm(result) {
  var m = $('confirmModal');
  m.classList.remove('show');
  setTimeout(function () { m.style.display = 'none'; }, 180);
  if (confirmResolver) { var r = confirmResolver; confirmResolver = null; r(result); }
}
$('confirmOk').addEventListener('click', function () { closeConfirm(true); });
$('confirmCancel').addEventListener('click', function () { closeConfirm(false); });
$('memberCancel').addEventListener('click', closeMemberModal);
$('memberOk').addEventListener('click', submitMember);
$('memberModal').addEventListener('click', function (e) { if (e.target === this) closeMemberModal(); });
document.addEventListener('keydown', function (e) {
  if (e.key === 'Escape' && $('memberModal').style.display !== 'none') closeMemberModal();
});
$('confirmModal').addEventListener('click', function (e) { if (e.target === this) closeConfirm(false); });
document.addEventListener('keydown', function (e) {
  if (e.key === 'Escape' && confirmResolver) closeConfirm(false);
  if (e.key === 'Enter' && confirmResolver && document.activeElement !== $('confirmCancel')) closeConfirm(true);
});

async function post(path, body) {
  var res = await fetch(API + path, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body)
  });
  return res.json();
}

// ===== \u4FA7\u8FB9\u680F\uFF08\u79FB\u52A8\u7AEF\u62BD\u5C49\uFF09 =====
function toggleSidebar() {
  $('sidebar').classList.toggle('open');
  $('backdrop').classList.toggle('show');
}

// ===== \u9875\u9762\u5143\u4FE1\u606F\uFF08\u6807\u9898 + \u526F\u6807\u9898\uFF09 =====
var PAGE_META = {
  dash:    ['\u4EEA\u8868\u76D8', '\u670D\u52A1\u7AEF\u8FD0\u884C\u6982\u89C8\u4E0E\u5FEB\u6377\u64CD\u4F5C'],
  codes:   ['\u6FC0\u6D3B\u7801', '\u6FC0\u6D3B\u7801\u5217\u8868 \xB7 \u540A\u9500 / \u89E3\u7ED1 / \u641C\u7D22'],
  gen:     ['\u751F\u6210\u6FC0\u6D3B\u7801', '\u6279\u91CF\u751F\u6210 \xB7 \u81EA\u5B9A\u4E49\u65F6\u957F \xB7 \u6C38\u4E45\u5361'],
  bans:    ['\u5C01\u7981\u7BA1\u7406', 'IP / \u8D26\u53F7\u5C01\u7981\u4E0E\u5F02\u5E38\u89C2\u5BDF'],
  fb:      ['\u95EE\u9898\u53CD\u9988', '\u7528\u6237\u53CD\u9988\u6536\u96C6\u4E0E\u6E05\u7406'],
  comments:['\u8BC4\u8BBA\u7BA1\u7406', '\u4F5C\u54C1\u8BC4\u8BBA\u5BA1\u6838\u4E0E\u6E05\u7406'],
  messages:['\u6D88\u606F\u7BA1\u7406', '\u81EA\u5B9A\u4E49\u6807\u9898\u4E0E\u5185\u5BB9 \xB7 \u6392\u5E8F / \u4FEE\u6539 / \u5220\u9664'],
  notice:  ['APP \u516C\u544A', '\u5F39\u7A97\u516C\u544A \xB7 \u53D1\u9001 / \u5F00\u5173 / \u5220\u9664'],
  update:  ['\u63A8\u9001\u66F4\u65B0', 'APP \u7248\u672C\u66F4\u65B0\u63A8\u9001'],
  settings:['\u8BBE\u7F6E', '\u767B\u5F55\u51ED\u8BC1\u4E0E\u4F1A\u8BDD\u7BA1\u7406']
};

// ===== \u89E3\u9501 / \u9000\u51FA =====
async function unlock(btn) {
  var v = $('unlockKey').value.trim();
  if (!v) { $('unlockErr').textContent = '\u8BF7\u8F93\u5165\u7BA1\u7406\u5BC6\u94A5'; return; }
  if (!btn) btn = $('unlockBtn');
  btn.disabled = true; btn.textContent = '\u9A8C\u8BC1\u4E2D\u2026';
  var j;
  try { j = await post('/admin/list', { adminKey: v }); }
  catch (e) {
    btn.disabled = false; btn.textContent = '\u8FDB\u5165\u540E\u53F0';
    $('unlockErr').textContent = '\u7F51\u7EDC\u9519\u8BEF\uFF0C\u8BF7\u91CD\u8BD5'; return;
  }
  btn.disabled = false; btn.textContent = '\u8FDB\u5165\u540E\u53F0';
  if (!j.ok) {
    $('unlockErr').textContent = j.error === 'admin_forbidden' ? '\u5BC6\u94A5\u65E0\u6548\uFF0C\u8BF7\u68C0\u67E5\u540E\u91CD\u8BD5' : '\u9A8C\u8BC1\u5931\u8D25\uFF0C\u8BF7\u91CD\u8BD5';
    return;
  }
  adminKey = v;
  localStorage.setItem('rh_admin_key', v);
  $('unlockErr').textContent = '';
  $('unlockScreen').style.display = 'none';
  $('mainApp').style.display = 'flex';
  loaded.codes = true;
  loadList();
  switchTab('dash');
}

async function logout() {
  if (!await showConfirm({ title: '\u9000\u51FA\u767B\u5F55', body: '\u9000\u51FA\u5E76\u6E05\u9664\u672C\u673A\u4FDD\u5B58\u7684\u5BC6\u94A5\uFF1F', okText: '\u9000\u51FA' })) return;
  localStorage.removeItem('rh_admin_key');
  adminKey = '';
  loaded = { dash: false, codes: false, gen: true, bans: false, fb: false, comments: false, messages: false, notice: false, update: false, settings: false };
  $('mainApp').style.display = 'none';
  $('unlockScreen').style.display = 'flex';
  $('unlockKey').value = '';
}

// ===== \u6807\u7B7E\u5207\u6362\uFF08\u9996\u6B21\u8FDB\u5165\u81EA\u52A8\u52A0\u8F7D\uFF09 =====
function switchTab(name) {
  document.querySelectorAll('.page').forEach(function (p) { p.classList.remove('on'); });
  var pg = $('page-' + name);
  if (pg) pg.classList.add('on');
  document.querySelectorAll('.nav-item').forEach(function (t) {
    t.classList.toggle('on', t.dataset.page === name);
  });
  var meta = PAGE_META[name];
  if (meta) $('topbarTitle').innerHTML = meta[0] + '<small>' + meta[1] + '</small>';
  // \u79FB\u52A8\u7AEF\uFF1A\u5207\u9875\u540E\u6536\u8D77\u4FA7\u8FB9\u680F
  if (window.innerWidth <= 900) { $('sidebar').classList.remove('open'); $('backdrop').classList.remove('show'); }
  // \u9996\u6B21\u8FDB\u5165\u61D2\u52A0\u8F7D
  if (loaded[name]) return;
  loaded[name] = true;
  if (name === 'dash') refreshDash();
  else if (name === 'codes') loadList();
  else if (name === 'bans') loadBans();
  else if (name === 'fb') loadFeedback();
  else if (name === 'comments') loadComments();
  else if (name === 'messages') loadMessages();
  else if (name === 'notice') loadNotice();
  else if (name === 'update') loadUpdate();
  else if (name === 'settings') loadCredential();
}

// ===== \u6FC0\u6D3B\u7801\u5217\u8868 =====
var codesData = [];
var codesStats = { total: 0, unused: 0, active: 0, expired: 0 };
// \u3010duck.13 \u4FEE\u590D\u3011\u53EA\u6709\u771F\u6B63\u7ED1\u5B9A\u8FC7\u7684\u7801\u624D\u7B97\u300C\u5DF2\u6FC0\u6D3B\u300D\uFF1B\u672A\u7ED1\u5B9A\u7684\u7801\u6C38\u8FDC\u662F\u672A\u6FC0\u6D3B\uFF0C
// \u4E0D\u56E0\u65E7\u6570\u636E\u6B8B\u7559\u7684 expiresAt \u8BEF\u663E\u793A\u4E3A\u5DF2\u6FC0\u6D3B\u3001\u5929\u6570\u9012\u51CF\u3002
function isBound(c) { return !!(c.username || c.deviceId || c.activatedAt); }
// \u65E7\u6570\u636E\uFF08duck.13 \u524D\u751F\u6210\uFF09\u6CA1\u6709 durationMs\uFF0C\u7528 expiresAt - createdAt \u8FD8\u539F\u65F6\u957F
function durationOf(c) {
  if (c.durationMs) return c.durationMs;
  if (c.expiresAt && c.createdAt && c.expiresAt > c.createdAt) return c.expiresAt - c.createdAt;
  return 0;
}

async function loadList() {
  var j = await post('/admin/list', { adminKey });
  if (!j.ok) { if (j.error === 'admin_forbidden') { toast('\u5BC6\u94A5\u65E0\u6548\uFF0C\u8BF7\u91CD\u65B0\u767B\u5F55'); } return; }
  codesData = j.codes || [];
  var now = Date.now();
  var total = 0, unused = 0, active = 0, expired = 0;
  codesData.forEach(function (c) {
    total++;
    if (!isBound(c)) unused++;
    else if (c.expiresAt && c.expiresAt < now) expired++;
    else active++;
  });
  codesStats = { total: total, unused: unused, active: active, expired: expired };
  $('stat-total').textContent = total;
  $('stat-unused').textContent = unused;
  $('stat-active').textContent = active;
  $('stat-expired').textContent = expired;
  renderCodesTable();
  updateLegacyBanner();
  // \u4EEA\u8868\u76D8\u6570\u5B57\u540C\u6B65
  if (loaded.dash) {
    $('d-total').textContent = total;
    $('d-active').textContent = active;
    $('d-unused').textContent = unused;
    $('d-expired').textContent = expired;
    renderDashRecent();
  }
}

function codeStatus(c, now) {
  if (!isBound(c)) return 'unused';
  if (c.expiresAt && c.expiresAt < now) return 'expired';
  return 'active';
}

function statusBadge(c, now) {
  var s = codeStatus(c, now);
  if (s === 'expired') return '<span class="badge badge-expired">\u5DF2\u8FC7\u671F</span>';
  if (s === 'active') return '<span class="badge badge-active">\u5DF2\u6FC0\u6D3B</span>';
  return '<span class="badge badge-unused">\u672A\u6FC0\u6D3B</span>';
}

function daysText(c, now) {
  var bound = isBound(c);
  var isExpired = bound && c.expiresAt && c.expiresAt < now;
  var msLeft = (bound && c.expiresAt) ? c.expiresAt - now : null;
  if (msLeft !== null && !isExpired) {
    var min = Math.floor(msLeft / 60000);
    if (min < 60) return min + ' \u5206\u949F';
    if (min < 1440) return Math.floor(min / 60) + ' \u5C0F\u65F6';
    return Math.floor(min / 1440) + ' \u5929';
  }
  // \u672A\u6FC0\u6D3B\uFF1A\u663E\u793A\u65F6\u957F\uFF0C\u6CE8\u660E\u6FC0\u6D3B\u90A3\u4E00\u523B\u624D\u5F00\u59CB\u8BA1\u65F6
  var dur = durationOf(c);
  if (dur === -1) return bound ? '\u6C38\u4E45' : '\u6C38\u4E45\uFF08\u6FC0\u6D3B\u8D77\u7B97\uFF09';
  if (dur) {
    if (dur < 864e5) return Math.round(dur / 60000) + ' \u5206\u949F\uFF08\u6FC0\u6D3B\u8D77\u7B97\uFF09';
    return Math.round(dur / 864e5) + ' \u5929\uFF08\u6FC0\u6D3B\u8D77\u7B97\uFF09';
  }
  return '\u2014';
}

function renderCodesTable() {
  var now = Date.now();
  var kw = ($('codesSearch').value || '').trim().toLowerCase();
  var filter = $('codesFilter').value;
  var body = $('codesBody');
  var rows = [];
  codesData.forEach(function (c) {
    var s = codeStatus(c, now);
    if (filter !== 'all' && s !== filter) return;
    var acc = (c.username || (c.deviceId ? c.deviceId.slice(0, 12) + '\u2026' : '') || '');
    if (kw && (c.code || '').toLowerCase().indexOf(kw) < 0 && acc.toLowerCase().indexOf(kw) < 0) return;
    rows.push({ c: c, s: s, acc: acc });
  });
  // \u65B0\u7684\u5728\u524D
  rows.sort(function (a, b) { return (b.c.createdAt || 0) - (a.c.createdAt || 0); });
  if (!rows.length) {
    body.innerHTML = '<tr><td colspan="7" class="empty"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="11" cy="11" r="7"/><path d="M21 21l-4.3-4.3"/></svg>\u6CA1\u6709\u5339\u914D\u7684\u6FC0\u6D3B\u7801</td></tr>';
    syncCheckAllState();
    updateBatchBar();
    return;
  }
  var html = rows.map(function (r) {
    var c = r.c;
    var hasBind = !!(c.username || c.deviceId);
    var releaseBtn = hasBind
      ? '<button class="btn-warn" onclick="release(\\'' + c.code + '\\')">\u89E3\u7ED1</button>'
      : '';
    var checked = selectedCodes[c.code] ? ' checked' : '';
    return '<tr>' +
      '<td><input type="checkbox" class="code-check" data-code="' + escHtml(c.code) + '"' + checked + ' onchange="onCodeCheck()"></td>' +
      '<td><span class="code-cell">' + escHtml(c.code) +
        ' <button class="copy-btn" onclick="copyCode(this, \\'' + c.code + '\\')">\u590D\u5236</button></span></td>' +
      '<td>' + statusBadge(c, now) + '</td>' +
      '<td>' + daysText(c, now) + '</td>' +
      '<td>' + (isBound(c) && c.expiresAt ? new Date(c.expiresAt).toISOString().slice(0, 10) : '\u2014') + '</td>' +
      '<td>' + (r.acc || '\u2014') + '</td>' +
      '<td style="white-space:nowrap;"><button class="btn-danger" onclick="revoke(\\'' + c.code + '\\')">\u540A\u9500</button>' + releaseBtn + '</td>' +
      '</tr>';
  }).join('');
  body.innerHTML = html;
  syncCheckAllState();
  updateBatchBar();
}

// ===== \u5168\u9009 / \u6279\u91CF\u64CD\u4F5C =====
var selectedCodes = {};
function toggleAllCodes(cb) {
  var checks = document.querySelectorAll('.code-check');
  for (var i = 0; i < checks.length; i++) {
    checks[i].checked = cb.checked;
    if (cb.checked) selectedCodes[checks[i].dataset.code] = 1;
    else delete selectedCodes[checks[i].dataset.code];
  }
  updateBatchBar();
}
function onCodeCheck() {
  var checks = document.querySelectorAll('.code-check');
  for (var i = 0; i < checks.length; i++) {
    if (checks[i].checked) selectedCodes[checks[i].dataset.code] = 1;
    else delete selectedCodes[checks[i].dataset.code];
  }
  syncCheckAllState();
  updateBatchBar();
}
function syncCheckAllState() {
  var checks = document.querySelectorAll('.code-check');
  var all = $('codesCheckAll');
  if (!all) return;
  var allChecked = checks.length > 0;
  for (var i = 0; i < checks.length; i++) {
    if (!checks[i].checked) { allChecked = false; break; }
  }
  all.checked = allChecked;
}
function updateBatchBar() {
  var n = Object.keys(selectedCodes).length;
  $('batchBar').style.display = n ? 'flex' : 'none';
  $('batchCount').textContent = '\u5DF2\u9009 ' + n + ' \u4E2A';
}
function clearSelection() {
  selectedCodes = {};
  var checks = document.querySelectorAll('.code-check');
  for (var i = 0; i < checks.length; i++) checks[i].checked = false;
  var all = $('codesCheckAll');
  if (all) all.checked = false;
  updateBatchBar();
}
async function batchRevoke() {
  var codes = Object.keys(selectedCodes);
  if (!codes.length) return;
  if (!await showConfirm({ title: '\u6279\u91CF\u540A\u9500\u6FC0\u6D3B\u7801', body: '\u5C06\u540A\u9500 ' + codes.length + ' \u4E2A\u6FC0\u6D3B\u7801\uFF0C\u540A\u9500\u540E\u7ACB\u5373\u5931\u6548\u4E14\u4E0D\u53EF\u6062\u590D\u3002', okText: '\u786E\u8BA4\u540A\u9500' })) return;
  var done = 0, fail = 0;
  for (var i = 0; i < codes.length; i++) {
    var j = await post('/admin/revoke', { adminKey: adminKey, code: codes[i] });
    if (j.ok) done++; else fail++;
  }
  toast('\u540A\u9500\u5B8C\u6210\uFF1A\u6210\u529F ' + done + ' \u4E2A' + (fail ? '\uFF0C\u5931\u8D25 ' + fail + ' \u4E2A' : ''));
  clearSelection();
  loadList();
  refreshDashIfVisible();
}
async function batchRelease() {
  var codes = Object.keys(selectedCodes);
  if (!codes.length) return;
  if (!await showConfirm({ title: '\u6279\u91CF\u89E3\u7ED1\u6FC0\u6D3B\u7801', body: '\u5C06\u89E3\u7ED1 ' + codes.length + ' \u4E2A\u6FC0\u6D3B\u7801\uFF0C\u89E3\u7ED1\u540E\u53EF\u91CD\u65B0\u7ED1\u5B9A\u5176\u4ED6\u8D26\u53F7\u3002', okText: '\u786E\u8BA4\u89E3\u7ED1' })) return;
  var done = 0, fail = 0;
  for (var i = 0; i < codes.length; i++) {
    var j = await post('/admin/release', { adminKey: adminKey, code: codes[i] });
    if (j.ok) done++; else fail++;
  }
  toast('\u89E3\u7ED1\u5B8C\u6210\uFF1A\u6210\u529F ' + done + ' \u4E2A' + (fail ? '\uFF0C\u5931\u8D25 ' + fail + ' \u4E2A' : ''));
  clearSelection();
  loadList();
  refreshDashIfVisible();
}

// ===== \u65E7\u7248\u6570\u636E\u68C0\u6D4B\u4E0E\u4FEE\u590D =====
function updateLegacyBanner() {
  var n = 0;
  codesData.forEach(function (c) { if (!isBound(c) && c.expiresAt) n++; });
  var banner = $('legacyBanner');
  if (banner) {
    banner.style.display = n ? 'flex' : 'none';
    $('legacyCount').textContent = n;
  }
}
async function repairLegacyCodes(btn) {
  if (!await showConfirm({ title: '\u4FEE\u590D\u65E7\u7248\u6FC0\u6D3B\u7801', body: '\u5C06\u628A\u8FD9\u4E9B\u7801\u91CD\u7F6E\u4E3A\u672A\u6FC0\u6D3B\u72B6\u6001\uFF08\u6FC0\u6D3B\u90A3\u4E00\u523B\u624D\u5F00\u59CB\u8BA1\u65F6\uFF09\uFF0C\u65F6\u957F\u4FDD\u6301\u4E0D\u53D8\u3002', okText: '\u5F00\u59CB\u4FEE\u590D' })) return;
  btn.disabled = true;
  var old = btn.textContent;
  btn.textContent = '\u4FEE\u590D\u4E2D\u2026';
  var j = await post('/admin/repair-codes', { adminKey: adminKey });
  btn.disabled = false;
  btn.textContent = old;
  if (j.ok) { toast('\u5DF2\u4FEE\u590D ' + j.fixed + ' \u4E2A\u6FC0\u6D3B\u7801'); loadList(); refreshDashIfVisible(); }
  else toast('\u4FEE\u590D\u5931\u8D25: ' + (j.error || ''));
}

function renderDashRecent() {
  var now = Date.now();
  var recent = codesData.slice().sort(function (a, b) { return (b.createdAt || 0) - (a.createdAt || 0); }).slice(0, 6);
  var body = $('dashRecentBody');
  if (!recent.length) {
    body.innerHTML = '<tr><td colspan="5" class="empty">\u8FD8\u6CA1\u6709\u6FC0\u6D3B\u7801\uFF0C\u53BB\u300C\u751F\u6210\u6FC0\u6D3B\u7801\u300D\u521B\u5EFA\u4E00\u4E2A\u5427</td></tr>';
    return;
  }
  body.innerHTML = recent.map(function (c) {
    var acc = c.username || (c.deviceId ? c.deviceId.slice(0, 12) + '\u2026' : '') || '\u2014';
    return '<tr>' +
      '<td><span class="code-cell">' + escHtml(c.code) + ' <button class="copy-btn" onclick="copyCode(this, \\'' + c.code + '\\')">\u590D\u5236</button></span></td>' +
      '<td>' + statusBadge(c, now) + '</td>' +
      '<td>' + daysText(c, now) + '</td>' +
      '<td>' + (isBound(c) && c.expiresAt ? new Date(c.expiresAt).toISOString().slice(0, 10) : '\u2014') + '</td>' +
      '<td>' + escHtml(acc) + '</td>' +
      '</tr>';
  }).join('');
}

// ===== \u590D\u5236 =====
function copyCode(btn, code) {
  var done = function () { btn.textContent = '\u5DF2\u590D\u5236'; setTimeout(function () { btn.textContent = '\u590D\u5236'; }, 1500); };
  if (navigator.clipboard && navigator.clipboard.writeText) {
    navigator.clipboard.writeText(code).then(done).catch(function () { fallbackCopy(code, done); });
  } else fallbackCopy(code, done);
}
function fallbackCopy(text, done) {
  var ta = document.createElement('textarea');
  ta.value = text; ta.style.position = 'fixed'; ta.style.opacity = '0';
  document.body.appendChild(ta); ta.select();
  try { document.execCommand('copy'); done(); } catch (e) { toast('\u590D\u5236\u5931\u8D25\uFF0C\u8BF7\u624B\u52A8\u590D\u5236'); }
  document.body.removeChild(ta);
}

// ===== \u540A\u9500 / \u89E3\u7ED1 =====
async function revoke(code) {
  if (!await showConfirm({ title: '\u540A\u9500\u6FC0\u6D3B\u7801', body: '\u540A\u9500 ' + code + ' \uFF1F\\n\u540A\u9500\u540E\u7ACB\u5373\u5931\u6548\u4E14\u4E0D\u53EF\u6062\u590D\u3002', okText: '\u786E\u8BA4\u540A\u9500' })) return;
  var j = await post('/admin/revoke', { adminKey, code });
  if (j.ok) { toast('\u5DF2\u540A\u9500'); loadList(); refreshDashIfVisible(); }
  else toast('\u5931\u8D25: ' + (j.error || ''));
}

async function release(code) {
  if (!await showConfirm({ title: '\u89E3\u7ED1\u6FC0\u6D3B\u7801', body: '\u89E3\u7ED1 ' + code + ' \u7684\u8D26\u53F7\uFF1F\\n\u89E3\u7ED1\u540E\u8BE5\u6FC0\u6D3B\u7801\u53EF\u91CD\u65B0\u7ED1\u5B9A\u5176\u4ED6\u8D26\u53F7\u3002', okText: '\u786E\u8BA4\u89E3\u7ED1' })) return;
  var j = await post('/admin/release', { adminKey, code });
  if (j.ok) { toast('\u5DF2\u89E3\u7ED1'); loadList(); refreshDashIfVisible(); }
  else toast('\u5931\u8D25: ' + (j.error || ''));
}

// \u3010fix199\u3011\u6FC0\u6D3B\u7801\u5217\u8868\u6298\u53E0
var codesCollapsed = false;
function toggleCodesList() {
  var wrap = $('codesTableWrap');
  var btn = $('codesToggleBtn');
  if (!wrap || !btn) return;
  codesCollapsed = !codesCollapsed;
  wrap.style.display = codesCollapsed ? 'none' : 'block';
  btn.textContent = codesCollapsed ? '\u5C55\u5F00' : '\u6536\u8D77';
}

// ===== \u4EEA\u8868\u76D8 =====
async function refreshDash() {
  $('dashStatus').textContent = '\u52A0\u8F7D\u4E2D\u2026';
  var results = await Promise.all([
    post('/admin/list', { adminKey }).catch(function () { return { ok: false }; }),
    post('/admin/ban/list', { adminKey }).catch(function () { return { ok: false }; }),
    post('/admin/feedback', { adminKey }).catch(function () { return { ok: false }; })
  ]);
  var jList = results[0], jBan = results[1], jFb = results[2];
  if (jList.ok) {
    codesData = jList.codes || [];
    var now = Date.now();
    var total = 0, unused = 0, active = 0, expired = 0;
    codesData.forEach(function (c) {
      total++;
      if (!isBound(c)) unused++;
      else if (c.expiresAt && c.expiresAt < now) expired++;
      else active++;
    });
    codesStats = { total: total, unused: unused, active: active, expired: expired };
    $('d-total').textContent = total;
    $('d-active').textContent = active;
    $('d-unused').textContent = unused;
    $('d-expired').textContent = expired;
    renderDashRecent();
  }
  if (jBan.ok) {
    var banCount = (jBan.banned ? jBan.banned.length : 0) + (jBan.accounts ? jBan.accounts.length : 0);
    $('d-bans').textContent = banCount;
  } else $('d-bans').textContent = '\u2014';
  if (jFb.ok) $('d-fb').textContent = (jFb.items || jFb.list || []).length;
  else $('d-fb').textContent = '\u2014';
  // \u8FD0\u884C\u72B6\u6001
  renderDashStatus();
}
function refreshDashIfVisible() {
  if ($('page-dash') && $('page-dash').classList.contains('on')) refreshDash();
}
async function renderDashStatus() {
  var box = $('dashStatus');
  var lines = [];
  // \u66F4\u65B0\u63A8\u9001\u72B6\u6001
  try {
    var ju = await post('/admin/update/status', { adminKey });
    if (ju.ok && ju.meta) {
      lines.push('<b>\u66F4\u65B0\u63A8\u9001\uFF1A</b>\u7EBF\u4E0A\u7248\u672C code ' + escHtml(String(ju.meta.code)) + '\uFF08' + escHtml(ju.meta.name || '') + '\uFF09\xB7 ' + (ju.meta.force ? '\u5F3A\u5236\u66F4\u65B0' : '\u666E\u901A\u66F4\u65B0'));
    } else if (ju.ok) {
      lines.push('<b>\u66F4\u65B0\u63A8\u9001\uFF1A</b>\u65E0\uFF08\u672A\u63A8\u9001\u65B0\u7248\u672C\uFF09');
    } else {
      lines.push('<b>\u66F4\u65B0\u63A8\u9001\uFF1A</b>\u67E5\u8BE2\u5931\u8D25\uFF08' + escHtml(ju.error || '') + '\uFF09');
    }
  } catch (e) { lines.push('<b>\u66F4\u65B0\u63A8\u9001\uFF1A</b>\u67E5\u8BE2\u5F02\u5E38'); }
  // \u516C\u544A\u72B6\u6001
  try {
    var jn = await post('/admin/notice', { adminKey, action: 'get' });
    if (jn.ok) {
      var n = jn.notice;
      if (n) lines.push('<b>\u516C\u544A\uFF1A</b>' + (n.on ? '\u5F00\u542F\u4E2D\uFF08' + (n.frequency === 'every' ? '\u6BCF\u6B21\u6253\u5F00\u5F39\u7A97' : '\u5355\u6B21\u5F39\u7A97') + '\uFF09' : '\u5DF2\u5173\u95ED'));
      else lines.push('<b>\u516C\u544A\uFF1A</b>\u672A\u8BBE\u7F6E');
    }
  } catch (e) {}
  box.innerHTML = lines.join('<br>');
}

// ===== \u751F\u6210\u6FC0\u6D3B\u7801 =====
function genCountVal() {
  var n = parseInt($('genCount').value, 10);
  if (!n || n < 1) n = 1;
  if (n > 100) n = 100;
  return n;
}

async function genQuick(days, btn) {
  if (!btn) return;
  btn.disabled = true;
  var j = await post('/admin/gen', { adminKey, count: genCountVal(), days: days });
  btn.disabled = false;
  if (j.ok) showGenResult(j, days + ' \u5929');
  else toast('\u751F\u6210\u5931\u8D25: ' + (j.error || ''));
  loadList();
  refreshDashIfVisible();
}

// ===== \u81EA\u5B9A\u4E49\u65F6\u957F\u89E3\u6790\uFF1A5\u5E74 / 3\u4E2A\u6708 / 2\u5468 / 90\u5929 / 90\u65E5 / 2\u5C0F\u65F6 / 2\u65F6 / 30\u5206\u949F / 30\u5206 / 45\u79D2 / \u7EAF\u6570\u5B57\uFF08\u6309\u5206\u949F\uFF09 =====
var DUR_UNITS = [
  [/^(?:\u5E74|y|yr|year|years)$/, 365 * 864e5],
  [/^(?:\u4E2A\u6708|\u6708|mon|month|months)$/, 30 * 864e5],
  [/^(?:\u5468|\u661F\u671F|w|week|weeks)$/, 7 * 864e5],
  [/^(?:\u5929|\u65E5|d|day|days)$/, 864e5],
  [/^(?:\u5C0F\u65F6|\u65F6|h|hr|hour|hours)$/, 36e5],
  [/^(?:\u5206\u949F|\u5206|m|min|mins|minute|minutes)$/, 6e4],
  [/^(?:\u79D2|s|sec|secs|second|seconds)$/, 1e3]
];
function parseDurationMs(str) {
  var m = String(str || '').trim().match(/^(\\d+(?:\\.\\d+)?)\\s*([a-zA-Z\\u4e00-\\u9fa5]*)$/);
  if (!m) return 0;
  var n = parseFloat(m[1]);
  if (!(n > 0)) return 0;
  var u = (m[2] || '').toLowerCase();
  if (u === '') return Math.round(n * 6e4); // \u7EAF\u6570\u5B57\u6309\u5206\u949F\uFF08\u517C\u5BB9\u65E7\u4E60\u60EF\uFF09
  for (var i = 0; i < DUR_UNITS.length; i++) {
    if (DUR_UNITS[i][0].test(u)) return Math.round(n * DUR_UNITS[i][1]);
  }
  return 0;
}
function durationLabel(ms) {
  if (!(ms > 0)) return '';
  if (ms >= 365 * 864e5) return +(Math.round(ms / (365 * 864e5) * 10) / 10) + ' \u5E74';
  if (ms >= 864e5) return Math.round(ms / 864e5) + ' \u5929';
  if (ms >= 2 * 36e5) return Math.round(ms / 36e5) + ' \u5C0F\u65F6';
  return Math.round(ms / 6e4) + ' \u5206\u949F';
}
function hintCustom() {
  var v = ($('genCustom').value || '').trim();
  if (v === '') { $('genHint').textContent = ''; return; }
  var ms = parseDurationMs(v);
  $('genHint').textContent = ms > 0
    ? '\u5C06\u751F\u6210\uFF1A' + durationLabel(ms) + '\u5361 \xD7 ' + genCountVal() + ' \u5F20'
    : '\u65E0\u6CD5\u8BC6\u522B\uFF0C\u8BD5\u8BD5\uFF1A5\u5E74\u300190\u5929\u30012\u5C0F\u65F6\u300130\u5206\u949F';
}
async function genCustomBtn(btn) {
  var ms = parseDurationMs($('genCustom').value);
  if (ms <= 0) { toast('\u65F6\u957F\u683C\u5F0F\u4E0D\u6B63\u786E\uFF0C\u8BD5\u8BD5\uFF1A5\u5E74\u300190\u5929\u30012\u5C0F\u65F6\u300130\u5206\u949F'); return; }
  btn.disabled = true;
  var j = await post('/admin/gen', { adminKey, count: genCountVal(), durationMs: ms });
  btn.disabled = false;
  if (j.ok) showGenResult(j, durationLabel(ms));
  else toast('\u751F\u6210\u5931\u8D25: ' + (j.error || ''));
  loadList();
  refreshDashIfVisible();
}
async function genPermanent(btn) {
  btn.disabled = true;
  var j = await post('/admin/gen', { adminKey, count: genCountVal(), permanent: true });
  btn.disabled = false;
  if (j.ok) showGenResult(j, '\u6C38\u4E45');
  else toast('\u751F\u6210\u5931\u8D25: ' + (j.error || ''));
  loadList();
  refreshDashIfVisible();
}

// \u6700\u8FD1\u4E00\u6B21\u751F\u6210\u7ED3\u679C\uFF08\u4F9B\u5168\u90E8\u590D\u5236 / \u5BFC\u51FA txt \u4F7F\u7528\uFF09
var lastGen = { codes: [], label: '' };
function copyText(text, done) {
  if (navigator.clipboard && navigator.clipboard.writeText) {
    navigator.clipboard.writeText(text).then(done).catch(function () { fallbackCopy(text, done); });
  } else fallbackCopy(text, done);
}
function showGenResult(j, label) {
  var codes = j.codes || [];
  if (!codes.length) { toast('\u751F\u6210\u5931\u8D25'); return; }
  lastGen = {
    codes: codes.map(function (c) { return (typeof c === 'string') ? c : c.code; }),
    label: label
  };
  var isPerm = label === '\u6C38\u4E45';
  var exp = isPerm ? '<span class="perm-tag">\u6C38\u4E45</span>' : '<small>\u7EA6 ' + label + '\uFF08\u6FC0\u6D3B\u8D77\u7B97\uFF09</small>';
  $('genList').innerHTML = lastGen.codes.map(function (code) {
    return '<div class="code"><span class="code-text">' + escHtml(code) + '</span>' + exp +
      '<button class="copy-btn" onclick="copyGenCode(this, \\'' + code + '\\')">\u590D\u5236</button></div>';
  }).join('');
  $('genResult').classList.add('show');
  toast('\u5DF2\u751F\u6210 ' + codes.length + ' \u4E2A\uFF08' + label + '\uFF09');
}
function copyGenCode(btn, code) {
  copyText(code, function () {
    btn.textContent = '\u5DF2\u590D\u5236';
    setTimeout(function () { btn.textContent = '\u590D\u5236'; }, 1500);
  });
}
function copyAllGen() {
  if (!lastGen.codes.length) { toast('\u6CA1\u6709\u53EF\u590D\u5236\u7684\u6FC0\u6D3B\u7801'); return; }
  copyText(lastGen.codes.join('\\n'), function () { toast('\u5DF2\u590D\u5236 ' + lastGen.codes.length + ' \u4E2A\u6FC0\u6D3B\u7801'); });
}
function exportGenTxt() {
  if (!lastGen.codes.length) { toast('\u6CA1\u6709\u53EF\u5BFC\u51FA\u7684\u6FC0\u6D3B\u7801'); return; }
  var d = new Date();
  var pad = function (x) { return (x < 10 ? '0' : '') + x; };
  var name = '\u6FC0\u6D3B\u7801-' + lastGen.label.replace(/\\s+/g, '') + '-' +
    d.getFullYear() + pad(d.getMonth() + 1) + pad(d.getDate()) + '-' + pad(d.getHours()) + pad(d.getMinutes()) + '.txt';
  var blob = new Blob([lastGen.codes.join('\\n')], { type: 'text/plain;charset=utf-8' });
  var a = document.createElement('a');
  a.href = URL.createObjectURL(blob);
  a.download = name;
  document.body.appendChild(a);
  a.click();
  setTimeout(function () { URL.revokeObjectURL(a.href); a.remove(); }, 500);
  toast('\u5DF2\u5BFC\u51FA ' + lastGen.codes.length + ' \u4E2A\u6FC0\u6D3B\u7801');
}

// ===== \u5C01\u7981\u7BA1\u7406 =====

// ===== \u8BBE\u7F6E\uFF1A\u767B\u5F55\u51ED\u8BC1 =====
async function loadCredential() {
  var el = $('credCurrent');
  if (!el) return;
  el.value = '\u52A0\u8F7D\u4E2D\u2026';
  var j = await post('/admin/credential/get', { adminKey });
  el.value = j.ok ? (j.credential || '') : (j.error === 'admin_forbidden' ? '\u5BC6\u94A5\u65E0\u6548\uFF0C\u8BF7\u91CD\u65B0\u767B\u5F55' : '\u52A0\u8F7D\u5931\u8D25');
}
function copyCredential() {
  var v = $('credCurrent').value;
  if (!v || v.indexOf('\u2026') >= 0) { toast('\u6682\u65E0\u53EF\u590D\u5236\u7684\u51ED\u8BC1'); return; }
  copyText(v);
  toast('\u51ED\u8BC1\u5DF2\u590D\u5236');
}
async function saveCredential(btn) {
  var v = $('credNew').value.trim();
  if (!v || v.length < 6) { toast('\u51ED\u8BC1\u81F3\u5C11 6 \u4F4D'); return; }
  if (!btn) btn = $('credNew').nextElementSibling;
  var old = btn.textContent; btn.disabled = true; btn.textContent = '\u4FDD\u5B58\u4E2D\u2026';
  var j = await post('/admin/credential/set', { adminKey, credential: v });
  btn.disabled = false; btn.textContent = old;
  if (!j.ok) { toast(j.error === 'admin_forbidden' ? '\u5BC6\u94A5\u65E0\u6548' : (j.error === 'reserved_credential' ? '\u8BE5\u51ED\u8BC1\u4E3A\u4FDD\u7559\u6839\u5BC6\u94A5\uFF0C\u8BF7\u6362\u4E00\u4E2A' : '\u4FEE\u6539\u5931\u8D25')); return; }
  toast('\u767B\u5F55\u51ED\u8BC1\u5DF2\u66F4\u65B0');
  $('credNew').value = '';
  loadCredential();
}
async function generateCredential(btn) {
  if (!await showConfirm({ title: '\u751F\u6210\u767B\u5F55\u51ED\u8BC1', body: '\u5C06\u751F\u6210\u4E00\u4E32\u968F\u673A\u51ED\u8BC1\u5E76\u7ACB\u5373\u542F\u7528\uFF0C\u786E\u5B9A\u7EE7\u7EED\uFF1F', okText: '\u751F\u6210' })) return;
  var old = btn.textContent; btn.disabled = true; btn.textContent = '\u751F\u6210\u4E2D\u2026';
  var j = await post('/admin/credential/generate', { adminKey });
  btn.disabled = false; btn.textContent = old;
  if (!j.ok) { toast(j.error === 'admin_forbidden' ? '\u5BC6\u94A5\u65E0\u6548' : '\u751F\u6210\u5931\u8D25'); return; }
  toast('\u65B0\u51ED\u8BC1\u5DF2\u751F\u6210\u5E76\u542F\u7528');
  loadCredential();
}


// ===== \u6539\u7528\u6237\u4F1A\u5458\u72B6\u6001\uFF08\u6863\u4F4D + \u65F6\u957F\uFF09=====
var __memberEmail = '';
function openMemberModal(email, tier, expiresAt) {
  __memberEmail = email;
  var cur = String(tier || 'none').toLowerCase();
  var exp = Number(expiresAt || 0);
  var desc = '\u8D26\u53F7\uFF1A' + email;
  if (cur === 'none') desc += '\u3000\u5F53\u524D\uFF1A\u666E\u901A\u7528\u6237';
  else if (exp === 0) desc += '\u3000\u5F53\u524D\uFF1A' + cur.toUpperCase() + ' \u6C38\u4E45';
  else desc += '\u3000\u5F53\u524D\uFF1A' + cur.toUpperCase() + '\uFF08' + new Date(exp).toLocaleDateString() + ' \u5230\u671F\uFF09';
  $('memberDesc').textContent = desc;
  $('memberTierSel').value = ['svip', 'vip', 'none'].indexOf(cur) >= 0 ? cur : 'svip';
  $('memberDaysSel').value = '0';
  $('memberDaysCustom').style.display = 'none';
  $('memberDaysCustom').value = '';
  onMemberDaysChange();
  var m = $('memberModal');
  m.style.display = 'flex';
  void m.offsetWidth;
  m.classList.add('show');
}
function closeMemberModal() {
  var m = $('memberModal');
  m.classList.remove('show');
  setTimeout(function () { m.style.display = 'none'; }, 180);
}
function onMemberDaysChange() {
  var v = $('memberDaysSel').value;
  $('memberDaysCustom').style.display = (v === 'custom') ? 'block' : 'none';
  $('memberDaysField').style.display = $('memberTierSel').value === 'none' ? 'none' : 'block';
}
async function submitMember() {
  var tier = $('memberTierSel').value;
  var days = 0;
  if (tier !== 'none') {
    var dv = $('memberDaysSel').value;
    if (dv === 'custom') {
      days = Number($('memberDaysCustom').value);
      if (!days || days <= 0) { toast('\u8BF7\u586B\u5199\u6709\u6548\u5929\u6570'); return; }
    } else {
      days = Number(dv || 0);
    }
  }
  var btn = $('memberOk');
  var old = btn.textContent; btn.disabled = true; btn.textContent = '\u4FDD\u5B58\u4E2D\u2026';
  var j = await post('/admin/member/set', { adminKey: adminKey, email: __memberEmail, tier: tier, days: days });
  btn.disabled = false; btn.textContent = old;
  if (!j.ok) { toast(j.error === 'admin_forbidden' ? '\u5BC6\u94A5\u65E0\u6548' : '\u4FEE\u6539\u5931\u8D25\uFF1A' + (j.error || '')); return; }
  closeMemberModal();
  toast('\u5DF2\u66F4\u65B0 ' + __memberEmail + ' \u7684\u4F1A\u5458\u72B6\u6001');
  loadBans();
}

var __allUsers = [];
var __userListCollapsed = false;
async function loadBans() {
  $('userBody').innerHTML = '<tr><td colspan="6" class="empty">\u52A0\u8F7D\u4E2D\u2026</td></tr>';
  var jr = await post('/admin/accounts', { adminKey });
  if (jr.ok) {
    __allUsers = jr.users || [];
    $('statUsers').textContent = jr.total != null ? jr.total : __allUsers.length;
    $('statBanned').textContent = jr.bannedCount != null ? jr.bannedCount : __allUsers.filter(function(u){return u.banned;}).length;
    $('statNormal').textContent = Math.max(0, ($('statUsers').textContent) - ($('statBanned').textContent));
    renderUserList();
  } else {
    var msg = jr.error === 'admin_forbidden' ? '\u5BC6\u94A5\u65E0\u6548\uFF0C\u8BF7\u91CD\u65B0\u767B\u5F55' : '\u52A0\u8F7D\u5931\u8D25';
    $('userBody').innerHTML = '<tr><td colspan="6" class="empty">' + msg + '</td></tr>';
  }
}

async function deleteAccQuick(email) {
  if (!await showConfirm({ title: '\u5220\u9664\u8D26\u53F7', body: '\u786E\u5B9A\u5220\u9664\u8D26\u53F7 ' + email + '\uFF1F\u8BE5\u8D26\u53F7\u7684\u79EF\u5206\u3001\u6210\u957F\u503C\u3001\u7B7E\u5230\u3001\u6536\u85CF\u548C\u5386\u53F2\u8BB0\u5F55\u4F1A\u4E00\u5E76\u5220\u9664\uFF0C\u65E0\u6CD5\u6062\u590D\u3002', okText: '\u786E\u8BA4\u5220\u9664' })) return;
  var j = await post('/admin/account/delete', { adminKey: adminKey, email: email });
  toast(j.ok ? '\u5DF2\u5220\u9664 ' + email : (j.error === 'admin_forbidden' ? '\u5BC6\u94A5\u65E0\u6548' : '\u5220\u9664\u5931\u8D25'));
  loadBans();
  refreshDashIfVisible();
}

function toggleUserList() {
  __userListCollapsed = !__userListCollapsed;
  var box = $('userListBox'), btn = $('userListToggleBtn');
  if (box) box.style.display = __userListCollapsed ? 'none' : '';
  if (btn) btn.textContent = __userListCollapsed ? '\u5C55\u5F00\u5217\u8868' : '\u6536\u8D77\u5217\u8868';
}

function renderUserList() {
  var q = ($('userSearch').value || '').trim().toLowerCase();
  var filter = $('userFilter').value;
  var list = __allUsers.filter(function (u) {
    if (filter === 'banned' && !u.banned) return false;
    if (filter === 'normal' && u.banned) return false;
    if (q && (u.email || '').toLowerCase().indexOf(q) < 0 && (u.nickname || '').toLowerCase().indexOf(q) < 0) return false;
    return true;
  });
  var body = $('userBody');
  if (!list.length) { body.innerHTML = '<tr><td colspan="6" class="empty">\u6CA1\u6709\u5339\u914D\u7684\u7528\u6237</td></tr>'; return; }
  body.innerHTML = list.map(function (u) {
    var mem = u.banned ? '\u2014' : (u.memberTier === 'svip'
      ? '<span class="badge badge-active">SVIP' + (u.permanent ? ' \u6C38\u4E45' : (u.memberExpires ? ' \xB7 ' + fmtTime(u.memberExpires) + ' \u5230\u671F' : '')) + '</span>'
      : u.memberTier === 'vip'
      ? '<span class="badge badge-active">VIP' + (u.permanent ? ' \u6C38\u4E45' : (u.memberExpires ? ' \xB7 ' + fmtTime(u.memberExpires) + ' \u5230\u671F' : '')) + '</span>'
      : '<span class="badge">\u666E\u901A</span>');
    var status = u.banned
      ? '<span class="badge badge-expired">\u5DF2\u5C01\u7981</span>'
      : '<span class="badge badge-active">\u6B63\u5E38</span>';
    var op = (u.banned
      ? '<button class="btn-warn" onclick="unbanAccQuick(\\'' + escHtml(u.email) + '\\')">\u89E3\u5C01</button>'
      : '<button class="btn-danger" onclick="banAccQuick(\\'' + escHtml(u.email) + '\\')">\u5C01\u7981</button>')
      + ' <button class="btn-ghost" onclick="openMemberModal(\\'' + escHtml(u.email) + '\\',\\'' + escHtml(u.memberTier || 'none') + '\\',' + (u.memberExpires || 0) + ')">\u6539\u4F1A\u5458</button>'
      + ' <button class="btn-danger" onclick="deleteAccQuick(\\'' + escHtml(u.email) + '\\')">\u5220\u9664</button>';
    return '<tr>' +
      '<td class="code-cell">' + escHtml(u.email) + '</td>' +
      '<td>' + escHtml(u.nickname || '\u2014') + '</td>' +
      '<td style="white-space:nowrap;">' + fmtTime(u.createdAt) + '</td>' +
      '<td>' + mem + '</td>' +
      '<td>' + status + (u.banned && u.banReason ? '<div style="font-size:11px;color:var(--on-surface-variant);">' + escHtml(u.banReason) + '</div>' : '') + '</td>' +
      '<td style="white-space:nowrap;">' + op + '</td></tr>';
  }).join('');
}

async function banAccQuick(email) {
  if (!await showConfirm({ title: '\u5C01\u7981\u8D26\u53F7', body: '\u786E\u5B9A\u5C01\u7981 ' + email + ' 24 \u5C0F\u65F6\uFF1F', okText: '\u5C01\u7981' })) return;
  var j = await post('/admin/ban/account', { adminKey, email, hours: 24, reason: '\u540E\u53F0\u5FEB\u901F\u5C01\u7981' });
  toast(j.ok ? '\u5DF2\u5C01\u7981 ' + email : (j.error === 'admin_forbidden' ? '\u5BC6\u94A5\u65E0\u6548' : '\u5C01\u7981\u5931\u8D25'));
  loadBans();
}
async function unbanAccQuick(email) {
  if (!await showConfirm({ title: '\u89E3\u5C01\u8D26\u53F7', body: '\u786E\u5B9A\u89E3\u5C01 ' + email + '\uFF1F', okText: '\u89E3\u5C01' })) return;
  var j = await post('/admin/ban/remove', { adminKey, type: 'account', value: email });
  toast(j.ok ? '\u5DF2\u89E3\u5C01 ' + email : (j.error === 'admin_forbidden' ? '\u5BC6\u94A5\u65E0\u6548' : '\u89E3\u5C01\u5931\u8D25'));
  loadBans();
}

// ===== \u53CD\u9988 =====
async function loadFeedback() {
  var body = $('fbBody');
  body.innerHTML = '<tr><td colspan="7" class="empty">\u52A0\u8F7D\u4E2D\u2026</td></tr>';
  var j = await post('/admin/feedback', { adminKey });
  if (!j.ok) { body.innerHTML = '<tr><td colspan="7" class="empty">\u52A0\u8F7D\u5931\u8D25</td></tr>'; return; }
  var items = j.items || [];
  if (!items.length) {
    body.innerHTML = '<tr><td colspan="7" class="empty">\u6682\u65E0\u53CD\u9988</td></tr>';
    return;
  }
  body.innerHTML = items.map(function (it) {
    var t = it.createdAt ? new Date(it.createdAt).toLocaleString('zh-CN') : '\u2014';
    return '<tr>' +
      '<td style="white-space:nowrap;">' + escHtml(t) + '</td>' +
      '<td style="white-space:nowrap;">' + escHtml(it.category || '\u2014') + '</td>' +
      '<td style="max-width:400px;white-space:pre-wrap;word-break:break-word;">' + escHtml(it.content) + '</td>' +
      '<td style="word-break:break-all;">' + escHtml(it.contact || '\u2014') + '</td>' +
      '<td style="font-size:12px;color:var(--on-surface-variant);">' + escHtml(it.device) + (it.android ? '<br>' + escHtml(it.android) : '') + '</td>' +
      '<td style="white-space:nowrap;font-size:12px;">' + escHtml(it.appVersion || '\u2014') + '</td>' +
      '<td><button class="btn-warn" onclick="delFeedback(\\'' + escHtml(it.id) + '\\')">\u5220\u9664</button></td>' +
      '</tr>';
  }).join('');
  toast('\u5171 ' + (j.total || items.length) + ' \u6761\u53CD\u9988');
}

async function delFeedback(id) {
  if (!await showConfirm({ title: '\u5220\u9664\u53CD\u9988', body: '\u5220\u9664\u8FD9\u6761\u53CD\u9988\uFF1F', okText: '\u5220\u9664' })) return;
  var j = await post('/admin/feedback/delete', { adminKey: adminKey, id: id });
  if (j.ok) { toast('\u5DF2\u5220\u9664'); loadFeedback(); }
  else toast('\u5931\u8D25: ' + (j.error || ''));
}

async function clearAllFeedback() {
  if (!await showConfirm({ title: '\u6E05\u7A7A\u53CD\u9988', body: '\u6E05\u7A7A\u5168\u90E8\u53CD\u9988\uFF1F\\n\u6B64\u64CD\u4F5C\u4E0D\u53EF\u6062\u590D\uFF01', okText: '\u5168\u90E8\u6E05\u7A7A' })) return;
  var j = await post('/admin/feedback/delete', { adminKey: adminKey, all: true });
  if (j.ok) { toast('\u5DF2\u6E05\u7A7A'); loadFeedback(); }
  else toast('\u5931\u8D25: ' + (j.error || ''));
}

// ===== \u8BC4\u8BBA\u7BA1\u7406 =====
async function loadComments() {
  if (!adminKey) { toast('\u8BF7\u5148\u4FDD\u5B58\u7BA1\u7406\u5BC6\u94A5'); return; }
  var body = $('cmtBody');
  body.innerHTML = '<tr><td colspan="5" class="empty">\u52A0\u8F7D\u4E2D\u2026</td></tr>';
  var j = await post('/admin/comment', { adminKey: adminKey });
  if (!j.ok) { body.innerHTML = '<tr><td colspan="5" class="empty">\u52A0\u8F7D\u5931\u8D25</td></tr>'; return; }
  var items = j.items || [];
  if (!items.length) { body.innerHTML = '<tr><td colspan="5" class="empty">\u6682\u65E0\u8BC4\u8BBA</td></tr>'; return; }
  body.innerHTML = items.map(function (it) {
    var t = it.createdAt ? new Date(it.createdAt).toLocaleString('zh-CN') : '\u2014';
    var av = (it.avatarUri && it.avatarUri.indexOf('http') === 0)
      ? '<img src="' + escHtml(it.avatarUri) + '" style="width:24px;height:24px;border-radius:6px;vertical-align:middle;margin-right:6px;">'
      : '';
    return '<tr>'
      + '<td style="white-space:nowrap;font-size:12px;">' + escHtml(t) + '</td>'
      + '<td style="max-width:160px;word-break:break-word;">' + escHtml(it.title || '\u2014') + '</td>'
      + '<td style="white-space:nowrap;">' + av + escHtml(it.nickname || '\u6E38\u5BA2') + '</td>'
      + '<td style="max-width:420px;white-space:pre-wrap;word-break:break-word;">' + escHtml(it.content) + '</td>'
      + '<td><button class="btn-warn" onclick="delComment(\\'' + escHtml(it.id) + '\\', \\'' + escHtml(it.title || '') + '\\')">\u5220\u9664</button></td>'
      + '</tr>';
  }).join('');
  toast('\u5171 ' + (j.total || items.length) + ' \u6761\u8BC4\u8BBA');
}

async function delComment(id, title) {
  if (!await showConfirm({ title: '\u5220\u9664\u8BC4\u8BBA', body: '\u5220\u9664\u8FD9\u6761\u8BC4\u8BBA\uFF1F', okText: '\u5220\u9664' })) return;
  var j = await post('/admin/comment/delete', { adminKey: adminKey, id: id, title: title });
  if (j.ok) { toast('\u5DF2\u5220\u9664'); loadComments(); }
  else toast('\u5931\u8D25: ' + (j.error || ''));
}

async function clearAllComments() {
  if (!await showConfirm({ title: '\u6E05\u7A7A\u8BC4\u8BBA', body: '\u6E05\u7A7A\u5168\u90E8\u8BC4\u8BBA\uFF1F\\n\u6B64\u64CD\u4F5C\u4E0D\u53EF\u6062\u590D\uFF01', okText: '\u5168\u90E8\u6E05\u7A7A' })) return;
  var j = await post('/admin/comment/delete', { adminKey: adminKey, all: true });
  if (j.ok) { toast('\u5DF2\u6E05\u7A7A ' + (j.deleted || 0) + ' \u6761'); loadComments(); }
  else toast('\u5931\u8D25: ' + (j.error || ''));
}

// ===== \u6D88\u606F\u7BA1\u7406 =====
var msgList = [];
async function loadMessages() {
  var j = await post('/admin/messages', { adminKey: adminKey, action: 'get' });
  if (!j.ok) { $('msgListBox').textContent = '\u67E5\u8BE2\u5931\u8D25\uFF1A' + (j.error || ''); return; }
  msgList = j.list || [];
  renderMsgList();
}
function renderMsgList() {
  var box = $('msgListBox');
  if (!msgList.length) {
    box.innerHTML = '<div class="empty">\u6682\u65E0\u6D88\u606F\u3002\u5728\u4E0A\u65B9\u586B\u5199\u6807\u9898\u4E0E\u5185\u5BB9\u540E\u70B9\u300C\u53D1\u9001\u6D88\u606F\u300D\u3002</div>';
    return;
  }
  var h = [];
  h.push('<div style="display:flex;flex-direction:column;gap:10px;">');
  for (var i = 0; i < msgList.length; i++) {
    var m = msgList[i];
    h.push('<div style="border:1px solid var(--outline-variant,#e5e7eb);border-radius:10px;padding:12px;">');
    h.push('<div style="display:flex;align-items:center;gap:8px;">');
    h.push('<span style="font-weight:600;flex:1;">' + (i + 1) + '. ' + escHtml(m.title || '(\u65E0\u6807\u9898)') + '</span>');
    h.push('<button class="btn-ghost" style="padding:4px 10px;" onclick="msgMove(\\'' + escHtml(m.id) + '\\',-1)" ' + (i === 0 ? 'disabled' : '') + '>\u4E0A\u79FB</button>');
    h.push('<button class="btn-ghost" style="padding:4px 10px;" onclick="msgMove(\\'' + escHtml(m.id) + '\\',1)" ' + (i === msgList.length - 1 ? 'disabled' : '') + '>\u4E0B\u79FB</button>');
    h.push('<button class="btn-ghost" style="padding:4px 10px;" onclick="msgEdit(\\'' + escHtml(m.id) + '\\')">\u4FEE\u6539</button>');
    h.push('<button class="btn-danger" style="padding:4px 10px;margin-left:0;" onclick="msgDelete(\\'' + escHtml(m.id) + '\\')">\u5220\u9664</button>');
    h.push('</div>');
    h.push('<div style="color:var(--on-surface-variant,#6b7280);font-size:13px;margin-top:6px;white-space:pre-wrap;">' + escHtml(m.content || '') + '</div>');
    h.push('</div>');
  }
  h.push('</div>');
  box.innerHTML = h.join('');
}
function msgReset() {
  $('msgTitle').value = '';
  $('msgContent').value = '';
  $('msgEditId').value = '';
}
async function msgSave(btn) {
  var title = $('msgTitle').value.trim();
  var content = $('msgContent').value.trim();
  if (!title && !content) { toast('\u6807\u9898\u6216\u5185\u5BB9\u81F3\u5C11\u586B\u4E00\u9879'); return; }
  var editId = $('msgEditId').value.trim();
  btn.disabled = true;
  var body = { adminKey: adminKey, action: 'save', title: title, content: content };
  if (editId) body.id = editId;
  var j = await post('/admin/messages', body);
  btn.disabled = false;
  if (!j.ok) { toast('\u5931\u8D25: ' + (j.error || '')); return; }
  toast(editId ? '\u5DF2\u4FEE\u6539' : '\u6D88\u606F\u5DF2\u53D1\u9001');
  msgReset();
  msgList = j.list || [];
  renderMsgList();
}
function msgEdit(id) {
  var m = null;
  for (var i = 0; i < msgList.length; i++) { if (String(msgList[i].id) === String(id)) { m = msgList[i]; break; } }
  if (!m) return;
  $('msgTitle').value = m.title || '';
  $('msgContent').value = m.content || '';
  $('msgEditId').value = m.id;
  $('msgTitle').focus();
}
async function msgMove(id, delta) {
  var j = await post('/admin/messages', { adminKey: adminKey, action: 'move', id: id, delta: delta });
  if (!j.ok) { toast('\u5931\u8D25: ' + (j.error || '')); return; }
  msgList = j.list || [];
  renderMsgList();
}
async function msgDelete(id) {
  if (!await showConfirm({ title: '\u5220\u9664\u6D88\u606F', body: '\u786E\u5B9A\u5220\u9664\u8FD9\u6761\u6D88\u606F\uFF1F', okText: '\u5220\u9664' })) return;
  var j = await post('/admin/messages', { adminKey: adminKey, action: 'delete', id: id });
  if (!j.ok) { toast('\u5931\u8D25: ' + (j.error || '')); return; }
  toast('\u5DF2\u5220\u9664');
  if ($('msgEditId').value.trim() === String(id)) msgReset();
  msgList = j.list || [];
  renderMsgList();
}

// ===== \u516C\u544A =====
async function loadNotice() {
  var j = await post('/admin/notice', { adminKey: adminKey, action: 'get' });
  if (!j.ok) { $('noticeStatus').textContent = '\u67E5\u8BE2\u5931\u8D25\uFF1A' + (j.error || ''); return; }
  noticeStatusRender(j.notice);
  $('noticeText').value = (j.notice && j.notice.content) || '';
  var f = (j.notice && j.notice.frequency) === 'every' ? 'every' : 'once';
  document.querySelectorAll('input[name="noticeFreq"]').forEach(function (r) { r.checked = (r.value === f); });
}

function noticeStatusRender(n) {
  var el = $('noticeStatus');
  if (!n) { el.innerHTML = '\u5F53\u524D\u6CA1\u6709\u516C\u544A\u3002\u586B\u5199\u5185\u5BB9\u540E\u70B9\u300C\u53D1\u9001\u300D\u5373\u53EF\u63A8\u9001\u3002'; return; }
  el.innerHTML = n.on
    ? '\u516C\u544A\u72B6\u6001\uFF1A<b style="color:var(--success);">\u5F00\u542F\u4E2D</b>\uFF08' + (n.frequency === 'every' ? '\u6BCF\u6B21\u6253\u5F00 APP \u5F39\u7A97' : '\u5355\u6B21\u5F39\u7A97') + '\uFF09'
    : '\u516C\u544A\u72B6\u6001\uFF1A<b style="color:var(--warning);">\u5DF2\u5173\u95ED</b>';
}

async function noticeSave(btn) {
  var content = $('noticeText').value.trim();
  if (!content) { toast('\u516C\u544A\u5185\u5BB9\u4E0D\u80FD\u4E3A\u7A7A'); return; }
  if (content.length > 2000) { toast('\u516C\u544A\u5185\u5BB9\u8D85\u957F\uFF08\u4E0A\u9650 2000 \u5B57\uFF09'); return; }
  var frequency = (document.querySelector('input[name="noticeFreq"]:checked') || {}).value || 'once';
  btn.disabled = true;
  var j = await post('/admin/notice', { adminKey: adminKey, action: 'save', content: content, frequency: frequency });
  btn.disabled = false;
  if (!j.ok) { toast('\u5931\u8D25: ' + (j.error || '')); return; }
  toast(frequency === 'every' ? '\u516C\u544A\u5DF2\u53D1\u9001\uFF08\u6BCF\u6B21\u6253\u5F00\u90FD\u5F39\uFF09' : '\u516C\u544A\u5DF2\u53D1\u9001\uFF08\u53EA\u5F39\u4E00\u6B21\uFF09');
  loadNotice();
}

async function noticeToggle() {
  var j = await post('/admin/notice', { adminKey: adminKey, action: 'toggle' });
  if (!j.ok) { toast('\u5931\u8D25: ' + (j.error || '')); return; }
  toast(j.on ? '\u5DF2\u5F00\u542F' : '\u5DF2\u5173\u95ED\uFF08APP \u4E0D\u518D\u5F39\u51FA\uFF09');
  loadNotice();
}

async function noticeDelete() {
  if (!await showConfirm({ title: '\u5220\u9664\u516C\u544A', body: '\u786E\u5B9A\u5220\u9664\u516C\u544A\uFF1F\\nAPP \u5C06\u4E0D\u518D\u5F39\u51FA\u3002', okText: '\u5220\u9664' })) return;
  var j = await post('/admin/notice', { adminKey: adminKey, action: 'delete' });
  if (!j.ok) { toast('\u5931\u8D25: ' + (j.error || '')); return; }
  toast('\u5DF2\u5220\u9664');
  $('noticeText').value = '';
  loadNotice();
}

// ===== \u63A8\u9001\u66F4\u65B0 =====
function updSrcMode() {
  var v = document.querySelector('input[name="updSrc"]:checked').value;
  $('updFileRow').style.display = (v === 'file') ? 'flex' : 'none';
  $('updUrlRow').style.display = (v === 'url') ? 'block' : 'none';
}
function updFileChanged() {
  var el = $('updFile');
  var f = el.files && el.files[0];
  $('updFileName').textContent = f ? f.name : '\u672A\u9009\u62E9\u6587\u4EF6';
}

async function loadUpdate() {
  $('updateStatus').textContent = '\u52A0\u8F7D\u4E2D\u2026';
  var j = await post('/admin/update/status', { adminKey });
  if (!j.ok) { $('updateStatus').textContent = '\u67E5\u8BE2\u5931\u8D25\uFF1A' + (j.error || '\u7F51\u7EDC\u9519\u8BEF'); return; }
  updateStatusRender(j.meta);
}

function updateStatusRender(m) {
  var el = $('updateStatus');
  if (!m) { el.innerHTML = '\u5F53\u524D<b>\u6CA1\u6709</b>\u5DF2\u63A8\u9001\u7684\u66F4\u65B0\u3002'; return; }
  var mb = m.size ? (m.size / 1048576).toFixed(1) : '?';
  var tag = m.force
    ? '<b style="color:var(--error);">\u5F3A\u5236\u66F4\u65B0\uFF08\u7528\u6237\u65E0\u6CD5\u5173\u95ED\uFF09</b>'
    : '<span style="color:var(--success);">\u666E\u901A\u66F4\u65B0</span>';
  var srcTag = m.url
    ? ' \xB7 <span style="color:var(--primary);">\u5916\u94FE\u6A21\u5F0F\uFF08302 \u8DF3\u8F6C\uFF09</span>'
    : ' \xB7 \u5206\u5757\u5B58\u50A8';
  var t = m.ts ? new Date(m.ts).toLocaleString('zh-CN') : '\u2014';
  el.innerHTML = '\u5DF2\u63A8\u9001\uFF1A<b style="color:var(--success);">v' + escHtml(m.name) + ' (code ' + m.code + ')</b> ' + tag
    + srcTag + ' \xB7 ' + mb + ' MB \xB7 ' + escHtml(t)
    + '<br><span style="white-space:pre-wrap;">' + escHtml(m.notes || '') + '</span>'
    + (m.url ? '<br><span style="color:var(--on-surface-variant);word-break:break-all;">' + escHtml(m.url) + '</span>' : '');
}

async function updatePublish(btn) {
  var code = parseInt($('updCode').value, 10);
  var name = $('updName').value.trim();
  var notes = $('updNotes').value.trim();
  if (!code || code <= 0) { toast('\u8BF7\u586B\u5199\u6709\u6548\u7684 versionCode'); return; }
  if (!name) { toast('\u8BF7\u586B\u5199\u7248\u672C\u540D'); return; }
  var force = (document.querySelector('input[name="updForce"]:checked') || {}).value === 'force';
  var urlMode = (document.querySelector('input[name="updSrc"]:checked') || {}).value === 'url';
  var pr = $('updProgress');
  var old = btn.textContent;
  btn.disabled = true;
  try {
    pr.classList.add('show');
    if (urlMode) {
      // \u2014\u2014 \u5916\u94FE\u6A21\u5F0F\uFF1Abegin \u5E26 url \u2192 \u76F4\u63A5 publish\uFF08\u65E0\u5206\u5757\u4E0A\u4F20\uFF09\u2014\u2014
      var url = $('updUrl').value.trim();
      if (!url || url.toLowerCase().indexOf('https://') !== 0) { toast('\u8BF7\u586B\u5199 https:// \u5F00\u5934\u7684\u76F4\u94FE'); btn.disabled = false; return; }
      var mb = parseFloat($('updUrlSize').value) || 0;
      var size = Math.max(0, Math.round(mb * 1048576));
      pr.textContent = '\u767B\u8BB0\u5916\u94FE\u4E2D\u2026';
      var b = await post('/admin/update/begin', { adminKey: adminKey, code: code, name: name, notes: notes, size: size, url: url, force: force });
      if (!b.ok) throw new Error(b.error || 'begin');
      pr.textContent = '\u53D1\u5E03\u4E2D\u2026';
      var p = await post('/admin/update/publish', { adminKey: adminKey, fileId: String(code) });
      if (!p.ok) throw new Error(p.error || 'publish');
      pr.textContent = '\u2713 \u5B8C\u6210\uFF08\u5916\u94FE\u6A21\u5F0F\uFF09';
      toast('\u63A8\u9001\u6210\u529F\uFF0CAPP \u4E0B\u8F7D\u65F6\u5C06 302 \u8DF3\u8F6C\u5916\u94FE');
      loadUpdate();
      return;
    }
    // \u2014\u2014 \u5206\u5757\u4E0A\u4F20\u6A21\u5F0F \u2014\u2014
    var fileEl = $('updFile');
    var file = fileEl.files && fileEl.files[0];
    if (!file) { toast('\u8BF7\u9009\u62E9 APK \u6587\u4EF6'); btn.disabled = false; return; }
    if (file.size > 200 * 1048576) { toast('\u5B89\u88C5\u5305\u5927\u5C0F\u8D85\u9650\uFF08\u2264 200MB\uFF09'); btn.disabled = false; return; }
    var CHUNK = 5 * 1048576;
    var chunks = Math.ceil(file.size / CHUNK);
    pr.textContent = '\u51C6\u5907\u4E0A\u4F20\uFF08' + chunks + ' \u5757\uFF09\u2026';
    var b2 = await post('/admin/update/begin', { adminKey: adminKey, code: code, name: name, notes: notes, size: file.size, chunks: chunks, chunkSize: CHUNK, force: force });
    if (!b2.ok) throw new Error(b2.error || 'begin');
    for (var i = 0; i < chunks; i++) {
      pr.textContent = '\u4E0A\u4F20\u4E2D ' + (i + 1) + ' / ' + chunks + ' \u5757\u2026';
      var fd = new FormData();
      fd.append('adminKey', adminKey);
      fd.append('idx', i);
      fd.append('fileId', String(code));
      fd.append('data', file.slice(i * CHUNK, (i + 1) * CHUNK), 'chunk.bin');
      var resp = await fetch(API + '/admin/update/chunk', { method: 'POST', body: fd });
      var jc = await resp.json();
      if (!jc.ok) throw new Error(jc.error || ('chunk ' + i));
    }
    pr.textContent = '\u6821\u9A8C\u5E76\u53D1\u5E03\u4E2D\u2026';
    var p2 = await post('/admin/update/publish', { adminKey: adminKey, fileId: String(code) });
    if (!p2.ok) {
      // \u5757\u7F3A\u5931\uFF1A\u660E\u786E\u63D0\u793A\u662F\u54EA\u51E0\u5757\uFF0C\u7A0D\u7B49\u91CD\u4F20\u5373\u53EF
      if (p2.error === 'chunks_missing' && Array.isArray(p2.missing)) {
        throw new Error('\u7B2C ' + p2.missing.join(', ') + ' \u5757\u7F3A\u5931\uFF0C\u8BF7\u7B49 1 \u5206\u949F\u540E\u91CD\u65B0\u63A8\u9001');
      }
      throw new Error(p2.error || 'publish');
    }
    pr.textContent = '\u2713 \u5B8C\u6210';
    toast('\u63A8\u9001\u6210\u529F\uFF0CAPP \u6253\u5F00\u65F6\u63D0\u793A\u66F4\u65B0');
    fileEl.value = '';
    loadUpdate();
  } catch (e) {
    pr.textContent = '\u5931\u8D25\uFF1A' + e.message;
    toast('\u63A8\u9001\u5931\u8D25\uFF0C\u8BF7\u91CD\u8BD5');
  } finally {
    btn.textContent = old;
    btn.disabled = false;
  }
}

async function updateUnpublish() {
  if (!await showConfirm({ title: '\u64A4\u56DE\u66F4\u65B0', body: '\u64A4\u56DE\u5F53\u524D\u63A8\u9001\u7684\u66F4\u65B0\uFF1F\\n\u5B89\u88C5\u5305\u4F1A\u4E00\u5E76\u5220\u9664\u3002', okText: '\u786E\u8BA4\u64A4\u56DE' })) return;
  var j = await post('/admin/update/unpublish', { adminKey: adminKey });
  if (j.ok) { toast('\u5DF2\u64A4\u56DE'); loadUpdate(); }
  else toast('\u5931\u8D25: ' + (j.error || ''));
}

// ===== \u5DE5\u5177\u51FD\u6570 =====
function escHtml(s) {
  return String(s == null ? '' : s).replace(/&/g, '&amp;').replace(/</g, '&lt;')
    .replace(/>/g, '&gt;').replace(/"/g, '&quot;').replace(/'/g, '&#39;');
}
function fmtTime(ms) {
  return ms ? new Date(ms).toLocaleString('zh-CN') : '\u2014';
}
function fmtUntil(until) {
  if (!until) return '\u6C38\u4E45';
  var ms = until - Date.now();
  if (ms <= 0) return '\u5DF2\u8FC7\u671F\uFF08' + new Date(until).toLocaleDateString('zh-CN') + '\uFF09';
  var min = Math.floor(ms / 60000);
  var rest = min < 60 ? (min + ' \u5206\u949F\u540E') : (min < 1440 ? (Math.floor(min / 60) + ' \u5C0F\u65F6\u540E') : (Math.floor(min / 1440) + ' \u5929\u540E'));
  return rest + '\uFF08' + new Date(until).toLocaleString('zh-CN') + '\uFF09';
}

// ===== \u521D\u59CB\u5316 =====
initTheme();
// \u3010fix199\u3011URL \u5E26 key \u81EA\u52A8\u89E3\u9501\uFF1A\u5728\u5730\u5740\u540E\u8FFD\u52A0 #k=KEY \u5373\u53EF\u4E00\u952E\u8FDB\u5165\uFF08\u7ED5\u8FC7 localStorage \u6B8B\u7559/\u7F13\u5B58\uFF09
try {
  var __hk = location.hash.match(/[#&]k=([^&]+)/);
  if (__hk) { adminKey = decodeURIComponent(__hk[1]); localStorage.setItem('rh_admin_key', adminKey); }
} catch (e) {}
$('unlockKey').addEventListener('keydown', function (e) { if (e.key === 'Enter') unlock($('unlockBtn')); });
if (adminKey) {
  $('unlockScreen').style.display = 'none';
  $('mainApp').style.display = 'flex';
  loaded.codes = true;
  loadList();
  switchTab('dash');
}
<\/script>
</body>
</html>
`;
export {
  worker_default as default
};
//# sourceMappingURL=worker.js.map

