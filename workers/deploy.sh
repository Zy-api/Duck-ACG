#!/usr/bin/env bash
# 扫码登录 Worker 部署脚本（仅新增资源，不改动现有 Worker / KV / 路由）。
#
# 前置：
#   1) 安装 Node / wrangler： npm i -g wrangler
#   2) 登录并拿到具备「Workers 编辑 + KV 编辑」权限的 API Token：
#        export CLOUDFLARE_API_TOKEN="xxxx"
#   3) 确认 CF 账号下已存在：
#        · Worker: duck-qr-login（KV 绑定 QR_LOGIN）
#        · Worker: rh-member（承载 flym.de5.net，含 3 个 KV + service 绑定 QR_SERVICE）
#
# 用法： bash deploy.sh
set -e

cd "$(dirname "$0")"

: "${CLOUDFLARE_API_TOKEN:?请先设置 CLOUDFLARE_API_TOKEN}"
: "${CF_ACCOUNT:?请先设置 CF_ACCOUNT（CF 账号 id）}"

BASE="https://api.cloudflare.com/client/v4/accounts/${CF_ACCOUNT}/workers/scripts"

echo "==> 1) 部署 duck-qr-login（新增 /qr/request、/qr/approve、/qr/reject 端点）"
curl -s --max-time 60 -X PUT -H "Authorization: Bearer ${CLOUDFLARE_API_TOKEN}" \
  -F 'metadata={"main_module":"index.js","compatibility_date":"2024-09-23","bindings":[{"type":"kv_namespace","name":"QR_LOGIN","namespace_id":"a4eec58d1bdb4581ba6ea297ec43aecd"}]}' \
  -F "index.js=@duck-qr-login/src/index.js;type=application/javascript+module" \
  "${BASE}/duck-qr-login" | head -c 400
echo

echo "==> 2) 部署 rh-member（仅新增 3 条 KNOWN_PATHS 白名单，绑定保持不变）"
# 绑定：3 个 KV（ABUSE_KV / MEMBER_ACCOUNTS / MEMBER_CODES）+ service 绑定 QR_SERVICE
curl -s --max-time 90 -X PUT -H "Authorization: Bearer ${CLOUDFLARE_API_TOKEN}" \
  -F 'metadata={"main_module":"worker.js","compatibility_date":"2024-09-23","bindings":[{"type":"kv_namespace","name":"ABUSE_KV","namespace_id":"0615479b37ef4c42a6645e46eb5bd295"},{"type":"kv_namespace","name":"MEMBER_ACCOUNTS","namespace_id":"6f55834799354e01b5f6e125450a0d77"},{"type":"kv_namespace","name":"MEMBER_CODES","namespace_id":"cfaf2b3a5ab84cfeb831dc000383adaf"},{"type":"service","name":"QR_SERVICE","service":"duck-qr-login","environment":"production"}]}' \
  -F "worker.js=@rh-member/worker.js;type=application/javascript+module" \
  "${BASE}/rh-member" | head -c 400
echo

echo "==> 完成。App 端通过 Backend 双后端路由访问 /qr/*，无需改动 App 配置。"
