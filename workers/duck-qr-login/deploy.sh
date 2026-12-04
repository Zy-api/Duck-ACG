#!/usr/bin/env bash
# 扫码登录 Worker 部署脚本（仅新增资源，不改动现有 Worker / KV / 路由）。
#
# 前置：
#   1) 安装 Node / wrangler： npm i -g wrangler
#   2) 登录并拿到具备「Workers 编辑 + KV 编辑 + 区域 DNS/路由」权限的 API Token：
#        export CLOUDFLARE_API_TOKEN="xxxx"
#        wrangler login   # 或 wrangler config
#   3) 确认 CF 账号下有 flym.de5.net 区域（脚本默认挂到该域 /qr/* 路由）。
#
# 用法： bash deploy.sh
set -e

cd "$(dirname "$0")"

echo "==> 1) 创建新的 KV 命名空间（仅新增，不动现有 5 个 KV）"
NS_ID=$(npx wrangler kv namespace create duck-qr-login --binding QR_LOGIN 2>/dev/null \
        | grep -oE 'id = "[a-f0-9]+"' | head -1 | sed 's/id = "//;s/"//')
if [ -z "$NS_ID" ]; then
  echo "未能解析命名空间 id，请手动运行上面的命令并把 id 填入 wrangler.toml 的 kv_namespaces[].id"
  exit 1
fi
echo "    新 KV 命名空间 id = $NS_ID"

echo "==> 2) 把 id 写回 wrangler.toml"
# 替换占位符（仅替换第一行出现的 REPLACE_WITH_NAMESPACE_ID）
sed -i.bak "0,/REPLACE_WITH_NAMESPACE_ID/s//$NS_ID/" wrangler.toml
rm -f wrangler.toml.bak

echo "==> 3) 部署 Worker 并新增 /qr/* 路由"
npx wrangler deploy

echo "==> 完成。App 端已通过 Backend 双后端路由访问 /qr/*，无需改动 App 代码。"
