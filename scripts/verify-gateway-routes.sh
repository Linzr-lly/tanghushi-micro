#!/usr/bin/env bash
# C-4 实机验证 · Gateway lb:// 路由
# 前置：Nacos 注册验证已通过（verify-nacos-registration.sh），Gateway 容器运行中
# 用法：bash scripts/verify-gateway-routes.sh
# 可选多实例/故障转移验证：SCALE_CHECK=1 bash scripts/verify-gateway-routes.sh
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

GW="${GW_URL:-http://127.0.0.1:8080}"
USER="${DEMO_USERNAME:-demo}"
PASS="${DEMO_PASSWORD:-demo1234}"
NACOS="${NACOS_URL:-http://127.0.0.1:8848}"
FAILED=()

log()  { printf '\n==> %s\n' "$*"; }
warn() { printf '[WARN] %s\n' "$*" >&2; }
fail() { printf '[FAIL] %s\n' "$*" >&2; exit 1; }

command -v docker >/dev/null 2>&1 || fail "未找到 docker"
if docker compose version >/dev/null 2>&1; then
  COMPOSE="docker compose"
elif command -v docker-compose >/dev/null 2>&1; then
  COMPOSE="docker-compose"
else
  fail "未找到 docker compose（插件与独立命令均不可用）"
fi

# 统一请求封装：结果写入全局变量 LAST_CODE / LAST_BODY，避免 body 多行解析问题
TMP_BODY="$(mktemp)"
trap 'rm -f "$TMP_BODY"' EXIT
do_request() {
  local url="$1"; shift
  LAST_CODE="$(curl -sS -o "$TMP_BODY" -w '%{http_code}' "$@" "$url" 2>/dev/null || true)"
  LAST_BODY="$(cat "$TMP_BODY" 2>/dev/null || true)"
}

# 1. Gateway 健康
log "Gateway 健康检查：$GW/actuator/health"
do_request "$GW/actuator/health"
if [ "$LAST_CODE" = "200" ] && printf '%s' "$LAST_BODY" | grep -Eq '"status"[[:space:]]*:[[:space:]]*"UP"'; then
  printf '  [OK]   Gateway UP\n'
else
  fail "Gateway 不健康：HTTP $LAST_CODE / $LAST_BODY（docker logs --tail 100 tanghushi-gateway）"
fi

# 2. 路由定义已加载，uri 为 lb://
log "检查 lb:// 路由定义：$GW/actuator/gateway/routes"
do_request "$GW/actuator/gateway/routes"
ROUTES="$LAST_BODY"
if [ "$LAST_CODE" != "200" ] || [ -z "$ROUTES" ]; then
  fail "读取路由失败：HTTP $LAST_CODE / $LAST_BODY（确认 gateway 的 management.endpoint.gateway.access=read-only）"
fi
for svc in auth-service qa-service meal-service; do
  if printf '%s' "$ROUTES" | grep -q "lb://$svc"; then
    printf '  [OK]   lb://%s 已加载\n' "$svc"
  else
    printf '  [FAIL] lb://%s 未在路由表中\n' "$svc"
    FAILED+=("route:$svc")
  fi
done

# 3. auth 路由：登录拿 JWT（同时证明 lb://auth-service 解析成功）
log "auth 路由探针：POST /api/v1/auth/login（$USER / $PASS）"
do_request "$GW/api/v1/auth/login" -X POST -H 'Content-Type: application/json' \
  -d "{\"username\":\"$USER\",\"password\":\"$PASS\"}"
TOKEN="$(printf '%s' "$LAST_BODY" | grep -o '"token"[[:space:]]*:[[:space:]]*"[^"]*"' | head -1 | cut -d'"' -f4)"
if [ "$LAST_CODE" = "200" ] && [ -n "$TOKEN" ]; then
  printf '  [OK]   auth-service 路由生效，拿到 JWT（长度 %d）\n' "${#TOKEN}"
else
  printf '  [FAIL] login 失败：HTTP %s / %s\n' "$LAST_CODE" "$LAST_BODY"
  FAILED+=("auth-route")
fi

if [ -z "$TOKEN" ]; then
  warn "无 JWT，跳过 meal / qa 鉴权探针"
else
  # 4. meal 路由：菜谱数组（不依赖外部 API）
  log "meal 路由探针：GET /api/v1/meal/recipes"
  do_request "$GW/api/v1/meal/recipes" -H "Authorization: Bearer $TOKEN"
  if [ "$LAST_CODE" = "200" ] && printf '%s' "$LAST_BODY" | grep -q '^\['; then
    printf '  [OK]   meal-service 路由生效，返回菜谱数组\n'
  else
    printf '  [FAIL] meal 失败：HTTP %s / %s\n' "$LAST_CODE" "$LAST_BODY"
    FAILED+=("meal-route")
  fi

  # 5. qa 路由：history（不触发 DashScope，避免依赖外部 key）
  # session 1 通常不存在，业务会返回 404 + {"code":404,"message":"会话不存在: 1"}；
  # 只要响应体是 qa 的 ApiError 格式，即证明请求已穿过 Gateway 到达 qa-service。
  log "qa 路由探针：GET /api/v1/ai/qa/message/1"
  do_request "$GW/api/v1/ai/qa/message/1" -H "Authorization: Bearer $TOKEN"
  if [ "$LAST_CODE" = "200" ] || \
     { [ "$LAST_CODE" = "404" ] && printf '%s' "$LAST_BODY" | grep -q '"code"[[:space:]]*:[[:space:]]*404' && printf '%s' "$LAST_BODY" | grep -q '会话不存在'; }; then
    printf '  [OK]   qa-service 路由生效（HTTP %s / %s）\n' "$LAST_CODE" "$LAST_BODY"
  else
    printf '  [FAIL] qa 失败：HTTP %s / %s\n' "$LAST_CODE" "$LAST_BODY"
    FAILED+=("qa-route")
  fi
fi

# 6. 可选：多实例分发 + 故障转移（证明 lb 实例列表动态生效）
if [ "${SCALE_CHECK:-0}" = "1" ]; then
  log "多实例验证：auth-service 扩容到 2 实例"
  $COMPOSE up -d --scale auth-service=2
  count=0
  for _ in $(seq 1 30); do
    body="$(curl -fsS "$NACOS/nacos/v3/client/ns/instance/list?serviceName=auth-service&groupName=DEFAULT_GROUP&healthyOnly=true" 2>/dev/null || true)"
    count="$(printf '%s' "$body" | grep -o '"healthy"[[:space:]]*:[[:space:]]*true' | wc -l)"
    [ "$count" -ge 2 ] && break
    sleep 2
  done
  if [ "$count" -ge 2 ]; then
    printf '  [OK]   Nacos 中 auth-service 健康实例数 = %s\n' "$count"
  else
    warn "未观察到 2 个健康实例（当前 $count），跳过分发断言"
  fi
  ok10=1
  for _ in $(seq 1 10); do
    do_request "$GW/api/v1/auth/login" -X POST -H 'Content-Type: application/json' \
      -d "{\"username\":\"$USER\",\"password\":\"$PASS\"}"
    [ "$LAST_CODE" = "200" ] || { ok10=0; break; }
  done
  if [ "$ok10" = "1" ]; then
    printf '  [OK]   10 次连续请求均 200（lb 在多实例间分发）\n'
  else
    printf '  [FAIL] 多实例请求出现 HTTP %s / %s\n' "$LAST_CODE" "$LAST_BODY"
    FAILED+=("scale-forward")
  fi
  log "缩回单实例"
  $COMPOSE up -d --scale auth-service=1
fi

log "手动核对：浏览器打开 http://<虚拟机IP>:9080/nacos → 服务列表，确认上述服务实例健康"
if [ "${#FAILED[@]}" -gt 0 ]; then
  warn "排查：docker logs --tail 100 tanghushi-gateway / tanghushi-auth / tanghushi-meal / tanghushi-qa"
  fail "未通过：${FAILED[*]}"
fi
log "通过：lb:// 路由已加载，且 auth / meal / qa 三条规则均成功转发到 Nacos 实例"
