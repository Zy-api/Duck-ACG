# 扫码登录（QR Login）部署说明

扫码登录 = 用**已登录**的手机/平板扫另一台设备登录页上的二维码，
把登录态（auth token）安全地"移交"过去。

**双向确认**：扫码方扫到码后只是**发起请求**并上报自己是谁（设备 + 地点）；
真正的授权发生在**出码方**（显示二维码那台）—— 它看到「XX 设备在 XX 地点请求登录」
后点「允许」，登录态才会交出去。

## 组成

| 位置 | 作用 |
|---|---|
| `duck-qr-login/src/index.js` | 独立 Worker。二维码票据的创建 / 请求 / 放行 / 拒绝 / 查询 / 取消。数据存独立 KV 命名空间 `duck_qr_login` |
| `rh-member/worker.js` | 承载 `flym.de5.net` 的既有 Worker。**仅新增**一个 `/qr/*` 转发分支 + 8 条白名单，其余一行未改 |
| App 端 `data/AuthQrApi.kt` | 客户端：创建票据、生成二维码位图、轮询、请求/放行/拒绝、解析扫码结果 |
| App 端 `data/DeviceInfo.kt` | 采集本机设备类型（手机 / 平板 / 电脑）与型号，扫码时上报 |
| App 端 `ui/screens/QrLoginConfirmCard.kt` | 确认登录卡片：账号 / 登录地点 / 设备类型 + 允许·拒绝 |
| App 端 `ui/screens/QrLoginSheet.kt` | 登录页底部抽屉：出码 → 等待 → 确认 → 登录 |
| App 端 `ui/screens/QrScanScreen.kt` | 扫码端全屏页：相机 / 相册扫码 → 提交请求 → 等对方确认 |

## 为什么用 Service Binding 而不是新增路由

账号里的 API Token 只授予了「Workers 脚本读写 / KV 读写」权限，
**没有** Zone 路由和 DNS 记录权限，因此无法在 `flym.de5.net` 上
新建一条 `/qr/*` 路由；而 `workers.dev` 默认域名在国内被污染，不适合直连。

于是走 Service Binding：`rh-member` 内部调用 `duck-qr-login`，
对外仍然是 `https://flym.de5.net/qr/*`，App 端无需任何特殊配置
（复用现有的 `Backend.postFirstValid` 双后端路由）。

## 接口

| 端点 | 方法 | 说明 |
|---|---|---|
| `/qr/create` | POST | 创建一次性票据 `t`（KV TTL 300s，状态 `pending`）。**出码方**同时上报自己的 `device`/`deviceName`/`ua`，服务端记录其 IP 归属地 → 返回 `{ok, t, expiresAt}` |
| `/qr/seen` | POST | **扫码方**扫到码后标记「已扫描」，状态 → `seen`。仅用于出码方把提示改成「对方已扫码」，非必需 |
| `/qr/confirm` | POST | **扫码方**在确认弹窗点「确认登录」：传 `t` + `at`(本机 auth token) + `nickname` + `device`/`deviceName`/`ua`。服务端 HMAC 验签后放行，状态 → `confirmed` |
| `/qr/status` | POST | 传 `t`，返回 `{ok, status}`，`status` ∈ `pending` / `seen` / `confirmed` / `rejected` / `expired`。`pending`/`seen` 时附带**出码方**的 `device`、`geo`；`confirmed` 时附带 `at`、`email`、`nickname` 及扫码方 `device`、`geo` |
| `/qr/cancel` | POST | 传 `t`，删除票据（关闭抽屉 / 用户取消时调用） |
| `/qr/request` | POST | 旧版兼容：扫码方提交请求，状态 → `requested` |
| `/qr/approve` | POST | 旧版兼容：出码方放行，状态 → `confirmed` |
| `/qr/reject` | POST | 旧版兼容：拒绝本次登录请求 |

### 交互流程（微信模式：确认发生在**已登录**的那台设备）

```
[出码方 B：登录页显示二维码]              [扫码方 A：已登录的设备]
      │ create（上报 B 的设备+地点）              │
      │◄────────────────────────────────  扫码      │
      │                                             │ status → 拿到 B 的设备/地点
      │                                             │ 本机弹「确认登录」弹窗
      │ status 轮询                                  │ 用户点「确认登录」
      │  seen → 提示「对方已扫码」                    │ → confirm（带 A 的 token）
      │                                             │
      └── status 看到 confirmed → 接管 token 登录 ◄─┘
```

确认动作放在扫码端（微信同款）：持有账号的人在**自己已登录的设备上**做决定。

### 状态机

```
[出码方 B]  create ──────────────► pending
                                      │
[扫码方 A]  request（上报设备+地点）──┴──► requested
                                             │
[B]  approve ───────────────────────────────► confirmed  → A/B 任一端接管 token 登录
[B]  reject  ───────────────────────────────► rejected
```

## 安全性设计

1. **票据 `t` 本身不能登录**。它只是一次性短时效（300s）票据，泄露也换不到账号。
2. **必须经过已登录设备扫码授权**。`/qr/request` 会校验扫码方带来的 auth token：
   - 用与 `rh-member` 相同的 HMAC 密钥验签，签名不对 / 过期 → `403 invalid_token`
   - **邮箱取自 token 的签名载荷**，不信任客户端传入的 email → 杜绝冒充
3. **双重授权**。扫码方提交请求 ≠ 授权成功；必须出码方在确认页点「允许」。
   二维码被旁人拍照流传时，对方扫码会暴露其设备与地点，本机用户能一眼看出并拒绝。
4. **票据一次性**。`confirmed` 之后再次 `approve` 幂等返回成功；`request` 会拒绝已处理的票据。
5. **登录地点来自 Cloudflare 边缘地理信息**（`request.cf`），不依赖第三方 IP 库
   （实测 ipwho.is 会限流返回 429）。
6. **地点中文还原在客户端做**。`request.cf` 返回的 `city` / `region` 是拼音
   （如 `"Shenzhen"` / `"Guangdong"`），服务端原样透传，App 端用内置的
   「拼音 → 中文」对照表（`data/GeoCn.kt`，省/地级市/区县 6000+ 条，gzip 内嵌）
   还原成「中国 · 广东省 · 深圳市」。
   这样**服务端零改动**，也不用为此新增任何外部接口调用或额度消耗。

## KV 存储设计（重要）

Cloudflare KV 的读有**边缘缓存**（默认 60s，最小可设 30s），覆盖写同一个 key 时，
其它边缘节点可能在缓存过期前一直吐旧值 —— 实测出现过 `requested` 又**回退**成 `pending`
的「旧值回填」，导致确认页不弹。

因此改成**追加式存储** —— 每个状态写一个独立 key，永不覆盖：

| key | 内容 | TTL |
|---|---|---|
| `<t>` | 票据本身（pending） | 300s |
| `<t>:req` | 扫码请求（设备信息 + 地点 + auth token） | 180s |
| `<t>:ok` | 已放行（含 auth token） | 150s |
| `<t>:no` | 已拒绝 | 60s |

读取时按「状态越靠后优先级越高」的顺序依次 `get`，命中最靠前的即当前状态。
这样每个 key 只写一次 → 不存在旧值回填；读到旧 key 最多让状态"晚一步"推进，不会倒退。
实测各状态传播延迟：pending ≈2s → requested ≈3.7s → confirmed ≈2.3s。

## 额度

- 每次扫码登录：3~4 次 KV 写 + 约 120 次轮询 × 最多 3 次 KV 读
- 票据存在**独立**的 KV 命名空间 `duck_qr_login`，不占用现有 `MEMBER_ACCOUNTS` / `MEMBER_CODES` 的额度
- 轮询间隔 2.5s 是为了压住免费版 1000 次/天的 KV 读额度

## 重新部署

用 `deploy.sh`（推荐，绑定写死避免漏配）：

```bash
export CLOUDFLARE_API_TOKEN="xxxx"
export CF_ACCOUNT=<CF 账号 id>
bash deploy.sh
```

或手动：

```bash
export CLOUDFLARE_API_TOKEN="xxxx"

# 1) 部署独立 Worker（duck-qr-login）
cd duck-qr-login && npx wrangler deploy

# 2) 部署转发分支（rh-member）
#    注意：rh-member 的 metadata 必须保留全部 4 个绑定：
#      kv_namespace ABUSE_KV        0615479b37ef4c42a6645e46eb5bd295
#      kv_namespace MEMBER_ACCOUNTS 6f55834799354e01b5f6e125450a0d77
#      kv_namespace MEMBER_CODES    cfaf2b3a5ab84cfeb831dc000383adaf
#      service      QR_SERVICE      → duck-qr-login (production)
#    用 wrangler deploy 时，rh-member/wrangler.toml 需声明上述绑定。
```

> **注意**：Service Binding 转发到新版本 Worker 后，边缘节点会有**几十秒的版本传播延迟**，
> 期间请求会打到旧版本（表现为新端点返回 `unknown_path`）。改完代码后请等待约 1 分钟再验证。

## 回滚

把 `rh-member/worker.js.orig` 覆盖回 `rh-member/worker.js` 再部署即可，
删掉 `/qr/*` 分支后 App 端的扫码登录入口会提示服务端不可用，其它功能不受影响。
