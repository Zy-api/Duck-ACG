/**
 * duck-qr-login —— 扫码登录后端（新增，不改动任何现有 Worker / KV）。
 *
 * 端点（全部挂在 flym.de5.net/qr/* 路由下，仅新增该路由）：
 *   POST /qr/create    创建一次性票据 t（KV TTL 300s，状态 pending）
 *   POST /qr/seen      扫码端标记「已扫描」（可选，仅用于出码方显示提示）
 *   POST /qr/confirm   扫码端（已登录那台）确认放行，状态 pending → confirmed
 *   POST /qr/request   旧版：扫码端提交登录请求（出码方确认模式）
 *   POST /qr/approve   旧版：出码方确认放行
 *   POST /qr/reject    拒绝本次登录请求
 *   POST /qr/status    查询票据状态
 *   POST /qr/cancel    取消 / 关闭抽屉时清理票据
 *
 * 交互流程（微信模式 —— 确认发生在**已登录**的那台设备上）：
 *   [出码方 B：登录页显示二维码]              [扫码方 A：已登录的设备]
 *         │ create（上报 B 的设备+地点）              │
 *         │◄────────────────────────────── 扫码        │
 *         │                                             │ status 查 B 的设备/地点
 *         │                                             │ → 本机弹「确认登录」弹窗
 *         │ status 轮询                                   │ 用户点「确认登录」
 *         │                                             │ → confirm（带 A 的 token）
 *         └── status 看到 confirmed → 接管 token 登录 ◄──┘
 *
 * 为什么确认放在扫码端（微信就是这样）：
 *   持有账号的人在**自己已经登录的设备上**做决定，最符合直觉；
 *   出码方可能是一台刚拿到手的设备，让它确认等于把授权权交给陌生人。
 *
 * ─────────────────────────── 设计要点 ───────────────────────────
 *
 * 1) 为什么每个状态用**独立的 key**（而不是覆盖同一个 key）
 *
 *    Cloudflare KV 的读有边缘缓存（get 默认缓存 60s；最小可设 30s），
 *    覆盖写同一个 key 时，其它边缘节点可能在缓存过期前一直吐旧值
 *    （实测出现过 requested → 又回退成 pending 的「旧值回填」）。
 *
 *    所以这里改成**追加式**存储 —— 每个状态写一个独立 key：
 *        <t>:req   扫码请求（设备信息 + 地点）
 *        <t>:ok    出码方已放行（含 auth token）
 *        <t>:no    出码方已拒绝
 *    读取时按「状态越靠后优先级越高」的顺序依次 get，
 *    命中最靠前的即当前状态。这样：
 *      · 每个 key 只写一次、永不覆盖 → 不存在旧值回填；
 *      · 读到的旧 key 最多让状态「晚一步」推进，不会倒退；
 *      · 代价是每次 status 最多 3 次 KV 读（可接受：单次扫码登录约 360 次读）。
 *
 * 2) 安全性
 *    · t 仅是短时效一次性票据，泄露也无法登录；
 *    · 真正能登录的是 request 时由已登录设备下发的 auth token
 *      （App 端沿用 AuthApi 的 HMAC 令牌，30 天有效、无设备绑定），
 *      必须经过「扫码端上报」+「出码方确认」双重授权；
 *    · request 时用 HMAC 验签扫码方的 auth token，
 *      邮箱取自**签名载荷**，不信任客户端传入的 email → 杜绝冒充。
 *
 * 3) 额度
 *    · 轮询间隔 2.5s、TTL 300s，单次会话约 120 次轮询 × ≤3 次读；
 *    · 票据存在**独立**的 KV 命名空间 duck_qr_login，不占用现有额度。
 */

const TTL_SECONDS = 300;

// 与 rh-member 相同的 HMAC 密钥（auth token 的签名密钥）。
// 用于在 /qr/request 时校验「扫码方」带来的 auth token 确实是本系统签发的，
// 防止有人伪造任意 token 把别人的二维码票据改成自己的账号。
const HMAC_SECRET = "rh_hmac_2b9f7e1c4a8d";

// 设备信息上报的字段长度上限（防止超大 body 撑爆 KV）
const MAX_FIELD_LEN = 120;

// KV 读缓存：KV 允许的最小值是 30 秒。
// 这里只用它来「缩短」缓存窗口（默认 60s），不用来绕开覆盖写问题
// —— 覆盖写的问题已通过「分键存储」彻底解决。
const KV_CACHE_TTL = 30;

async function hmacHex(message, secret) {
  const key = await crypto.subtle.importKey(
    "raw",
    new TextEncoder().encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const sig = await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(message));
  return Array.from(new Uint8Array(sig))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

/**
 * 校验 auth token（格式：base64url(email|exp|hmac)）。
 * 返回 { ok, email } —— email 来自**签名后的载荷**，不信任客户端传入的 email。
 */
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
  return { ok: true, email };
}

function json(obj, status = 200) {
  return new Response(JSON.stringify(obj), {
    status,
    headers: {
      "content-type": "application/json; charset=utf-8",
      "cache-control": "no-store",
      "access-control-allow-origin": "*",
    },
  });
}

// 生成随机票据（URL-safe）
function genToken() {
  const bytes = crypto.getRandomValues(new Uint8Array(18));
  let s = "";
  for (const b of bytes) s += b.toString(16).padStart(2, "0");
  return s;
}

/** 截断并清洗客户端上报的字符串字段 */
function clean(v, max = MAX_FIELD_LEN) {
  if (v === undefined || v === null) return "";
  return String(v).replace(/[\u0000-\u001f]/g, "").slice(0, max);
}

/** 取真实客户端 IP（经 Cloudflare 边缘时才有这个头） */
function clientIp(request) {
  return (
    request.headers.get("CF-Connecting-IP") ||
    request.headers.get("X-Real-IP") ||
    request.headers.get("X-Forwarded-For") ||
    "unknown"
  );
}

/**
 * 取登录地点。
 *
 * 用 Cloudflare 自带的 [request.cf] 地理信息（由边缘节点按客户端 IP 判定），
 * 不依赖任何第三方 IP 库 API：
 *   · 零外部请求、零延迟、不耗额度；
 *   · 第三方 API（如 ipwho.is）会限流（实测 429），查不到就变成「未知位置」。
 *
 * request.cf 在 Service Binding 转发后依然可用（边缘节点信息随请求传递）。
 */
function lookupGeo(request) {
  let cf = null;
  try {
    cf = request.cf;
  } catch (e) {
    cf = null;
  }
  if (!cf) return null;
  const city = clean(cf.city, 40);
  const region = clean(cf.region, 40);
  const country = clean(cf.country, 40);
  // country 是 ISO 代码（CN / US），转成中文更友好；映射不到就显示原文
  const countryName = COUNTRY_CN[country] || country;
  const parts = [];
  if (city) parts.push(city);
  if (region && region !== city) parts.push(region);
  if (countryName) parts.push(countryName);
  if (!parts.length) return null;
  return {
    city,
    region,
    country: countryName,
    label: parts.join(" · "),
  };
}

// 常见国家/地区代码 → 中文名（够用即可，不做全量 ISO 表）
const COUNTRY_CN = {
  CN: "中国", US: "美国", JP: "日本", KR: "韩国", SG: "新加坡",
  HK: "中国香港", TW: "中国台湾", MO: "中国澳门", GB: "英国", DE: "德国",
  FR: "法国", CA: "加拿大", AU: "澳大利亚", RU: "俄罗斯", IN: "印度",
  TH: "泰国", VN: "越南", MY: "马来西亚", ID: "印尼", PH: "菲律宾",
  NL: "荷兰", IT: "意大利", ES: "西班牙", BR: "巴西", MX: "墨西哥",
};

/**
 * 根据 UA 判断设备类型（兜底）。
 * App 端会主动上报 device 字段（phone / tablet / desktop），
 * 这里只在旧版 App 没上报时按 UA 猜。
 */
function guessDeviceType(ua, reported) {
  if (reported) return reported;
  const s = (ua || "").toLowerCase();
  if (s.includes("tablet")) return "tablet";
  if (s.includes("android") || s.includes("iphone")) return "phone";
  if (s.includes("windows") || s.includes("mac os") || s.includes("linux")) return "desktop";
  return "unknown";
}

/** 读一个状态 key（追加式存储，每个 key 只写一次） */
async function readState(env, key) {
  try {
    const raw = await env.QR_LOGIN.get(key, { cacheTtl: KV_CACHE_TTL });
    if (!raw) return null;
    return JSON.parse(raw);
  } catch (e) {
    return null;
  }
}

/**
 * 汇总票据当前状态。
 *
 * 读取顺序即优先级（越靠后越优先）：
 *   :no（拒绝） → :ok（放行） → :req（扫码请求） → :seen（已扫描） → 主 key（pending）
 */
async function loadState(env, t) {
  const rejected = await readState(env, `${t}:no`);
  if (rejected) return { status: "rejected", rejected };

  const ok = await readState(env, `${t}:ok`);
  if (ok) return { status: "confirmed", confirmed: ok };

  const req = await readState(env, `${t}:req`);
  if (req) return { status: "requested", requested: req };

  const seen = await readState(env, `${t}:seen`);
  if (seen) return { status: "seen", seen };

  const base = await readState(env, t);
  if (!base) return { status: "expired" };
  return { status: "pending", base };
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const path = url.pathname;

    try {
      // ---------- 创建票据 ----------
      //
      // 【微信模式】出码方（显示二维码那台）此时还没有账号，它的设备信息与
      // 登录地点就在这一刻上报 —— 因为扫码端弹确认框时需要显示
      // 「是哪台设备、在什么地方要登录我的账号」。
      if (request.method === "POST" && path === "/qr/create") {
        const body = await readJson(request);
        const t = genToken();
        const ip = clientIp(request);
        const ua = clean(body && body.ua, 200) || request.headers.get("user-agent") || "";
        const deviceType = guessDeviceType(ua, clean(body && body.device, 20));
        const deviceName = clean(body && body.deviceName, 60);
        const geo = lookupGeo(request);
        await env.QR_LOGIN.put(
          t,
          JSON.stringify({
            status: "pending",
            createdAt: Date.now(),
            // 出码方（要登录的那台）的设备与地点
            device: { type: deviceType, name: deviceName, ua, ip },
            geo,
          }),
          { expirationTtl: TTL_SECONDS }
        );
        return json({ ok: true, t, expiresAt: Date.now() + TTL_SECONDS * 1000 });
      }

      // ---------- 扫码端提交登录请求（上报设备信息 + 地点） ----------
      if (request.method === "POST" && path === "/qr/request") {
        const body = await readJson(request);
        const t = body && body.t;
        const at = body && body.at;
        if (!t || !at) {
          return json({ ok: false, error: "bad_params" }, 400);
        }
        // 校验扫码方的 auth token：必须是本系统签发且未过期的。
        // 邮箱取自 token 的签名载荷，不信任客户端传入的 email。
        const v = await verifyToken(at);
        if (!v.ok) {
          return json({ ok: false, error: "invalid_token" }, 403);
        }
        const email = v.email;
        const nickname = clean(body.nickname, 60);

        // 幂等：同一张码重复上报（用户手抖扫两次）直接回当前状态
        const existing = await readState(env, `${t}:req`);
        if (existing) {
          return json({ ok: true, status: "requested", device: existing.device || null, geo: existing.geo || null });
        }
        // 已放行/已拒绝的票据不再接受新请求
        if (await readState(env, `${t}:ok`)) {
          return json({ ok: false, error: "already_done" }, 409);
        }
        if (await readState(env, `${t}:no`)) {
          return json({ ok: false, error: "already_done" }, 409);
        }
        const base = await readState(env, t);
        if (!base) return json({ ok: false, error: "expired" }, 409);

        // 采集请求方信息
        const ip = clientIp(request);
        const ua = clean(body.ua, 200) || request.headers.get("user-agent") || "";
        const deviceType = guessDeviceType(ua, clean(body.device, 20));
        const deviceName = clean(body.deviceName, 60);
        const geo = lookupGeo(request);

        // 写入独立的 :req key（永不覆盖 → 不会有旧值回填）
        await env.QR_LOGIN.put(
          `${t}:req`,
          JSON.stringify({
            status: "requested",
            at: String(at),
            email,
            nickname,
            device: { type: deviceType, name: deviceName, ua, ip },
            geo,
            requestedAt: Date.now(),
          }),
          { expirationTtl: 180 }
        );
        return json({ ok: true, status: "requested" });
      }

      // ---------- 扫码端标记「已扫描」（可选，仅用于出码方提示文案） ----------
      if (request.method === "POST" && path === "/qr/seen") {
        const body = await readJson(request);
        const t = body && body.t;
        if (!t) return json({ ok: false, error: "missing_t" }, 400);
        const base = await readState(env, t);
        if (!base) return json({ ok: false, error: "expired" }, 409);
        // 已放行/已拒绝的不再改状态
        if (await readState(env, `${t}:ok`)) return json({ ok: true, status: "confirmed" });
        if (await readState(env, `${t}:no`)) return json({ ok: true, status: "rejected" });
        await env.QR_LOGIN.put(
          `${t}:seen`,
          JSON.stringify({ status: "seen", seenAt: Date.now() }),
          { expirationTtl: 240 }
        );
        return json({ ok: true, status: "seen" });
      }

      // ---------- 扫码端确认放行（微信模式：确认发生在已登录的那台设备） ----------
      //
      // 扫码方在弹窗里点「确认登录」后调用本端点。
      // 鉴权：必须带有效的 auth token（HMAC 验签），邮箱取自**签名载荷**，
      //      不信任客户端传入的 email → 杜绝冒充。
      if (request.method === "POST" && path === "/qr/confirm") {
        const body = await readJson(request);
        const t = body && body.t;
        const at = body && body.at;
        if (!t || !at) return json({ ok: false, error: "bad_params" }, 400);
        // 幂等：已放行过就当成功
        if (await readState(env, `${t}:ok`)) return json({ ok: true, status: "confirmed" });
        if (await readState(env, `${t}:no`)) return json({ ok: false, error: "already_done" }, 409);
        const base = await readState(env, t);
        if (!base) return json({ ok: false, error: "expired" }, 409);

        const v = await verifyToken(at);
        if (!v.ok) return json({ ok: false, error: "invalid_token" }, 403);
        const email = v.email;
        const nickname = clean(body.nickname, 60);

        const ip = clientIp(request);
        const ua = clean(body.ua, 200) || request.headers.get("user-agent") || "";
        const deviceType = guessDeviceType(ua, clean(body.device, 20));
        const deviceName = clean(body.deviceName, 60);
        const geo = lookupGeo(request);

        // 写入独立的 :ok key（永不覆盖 → 不存在旧值回填）
        await env.QR_LOGIN.put(
          `${t}:ok`,
          JSON.stringify({
            status: "confirmed",
            at: String(at),
            email,
            nickname,
            device: { type: deviceType, name: deviceName, ua, ip },
            geo,
            confirmedAt: Date.now(),
          }),
          { expirationTtl: 150 }
        );
        return json({ ok: true, status: "confirmed" });
      }

      // ---------- 出码方确认放行（旧版双向确认流程，保留兼容） ----------
      if (request.method === "POST" && path === "/qr/approve") {
        const body = await readJson(request);
        const t = body && body.t;
        if (!t) return json({ ok: false, error: "missing_t" }, 400);
        // 幂等：已放行过就当成功
        if (await readState(env, `${t}:ok`)) {
          return json({ ok: true, status: "confirmed" });
        }
        const req = await readState(env, `${t}:req`);
        if (!req) return json({ ok: false, error: "no_request" }, 409);
        // 写入独立的 :ok key
        await env.QR_LOGIN.put(
          `${t}:ok`,
          JSON.stringify({
            status: "confirmed",
            at: req.at,
            email: req.email,
            nickname: req.nickname,
            device: req.device || null,
            geo: req.geo || null,
            approvedAt: Date.now(),
          }),
          { expirationTtl: 150 }
        );
        return json({ ok: true, status: "confirmed" });
      }

      // ---------- 出码方拒绝 ----------
      if (request.method === "POST" && path === "/qr/reject") {
        const body = await readJson(request);
        const t = body && body.t;
        if (!t) return json({ ok: false, error: "missing_t" }, 400);
        if (await readState(env, `${t}:ok`)) {
          return json({ ok: false, error: "already_done" }, 409);
        }
        await env.QR_LOGIN.put(
          `${t}:no`,
          JSON.stringify({ status: "rejected", rejectedAt: Date.now() }),
          { expirationTtl: 60 }
        );
        return json({ ok: true, status: "rejected" });
      }

      // ---------- 查询状态 ----------
      if (request.method === "POST" && path === "/qr/status") {
        const body = await readJson(request);
        const t = (body && body.t) || url.searchParams.get("t") || "";
        if (!t) return json({ ok: false, error: "missing_t" }, 400);
        const st = await loadState(env, t);
        if (st.status === "confirmed") {
          const d = st.confirmed;
          return json({
            ok: true,
            status: "confirmed",
            at: d.at,
            email: d.email,
            nickname: d.nickname,
            device: d.device || null,
            geo: d.geo || null,
          });
        }
        if (st.status === "requested") {
          // 出码方轮询到这个状态 → 弹确认页（带请求方的设备与地点）
          const d = st.requested;
          return json({
            ok: true,
            status: "requested",
            email: d.email,
            nickname: d.nickname,
            device: d.device || null,
            geo: d.geo || null,
          });
        }
        if (st.status === "rejected") {
          return json({ ok: true, status: "rejected" });
        }
        if (st.status === "expired") {
          return json({ ok: true, status: "expired" });
        }
        if (st.status === "seen") {
          return json({ ok: true, status: "seen" });
        }
        // pending：返回**出码方**（显示二维码那台）的设备与地点 ——
        // 扫码端就是靠这个来渲染「XX 设备在 XX 地点 请求登录你的账号」。
        const b = st.base || {};
        return json({
          ok: true,
          status: "pending",
          device: b.device || null,
          geo: b.geo || null,
        });
      }

      // ---------- 取消 / 清理 ----------
      if (request.method === "POST" && path === "/qr/cancel") {
        const body = await readJson(request);
        const t = body && body.t;
        if (t) {
          // 删掉全部状态 key
          await env.QR_LOGIN.delete(t);
          await env.QR_LOGIN.delete(`${t}:req`);
          await env.QR_LOGIN.delete(`${t}:ok`);
          await env.QR_LOGIN.delete(`${t}:no`);
          await env.QR_LOGIN.delete(`${t}:seen`);
        }
        return json({ ok: true });
      }

      return json({ ok: false, error: "unknown_path" }, 404);
    } catch (e) {
      return json({ ok: false, error: "server_error", msg: String(e) }, 500);
    }
  },
};

async function readJson(request) {
  try {
    const text = await request.clone().text();
    if (!text) return null;
    return JSON.parse(text);
  } catch {
    return null;
  }
}
