#!/usr/bin/env bash
# C-4a 实机验证 · OpenFeign 停实例降级（KnowledgeFallbackFactory → 本地内存检索）
# 前置：docker-compose --profile gateway up -d，qa 的 KNOWLEDGE_CLIENT_MODE=feign
# 用法：bash scripts/verify-feign-fallback.sh
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

GW="${GATEWAY_URL:-http://127.0.0.1:8080}"
QA_CONTAINER="${QA_CONTAINER:-tanghushi-qa}"
KNOWLEDGE_CONTAINER="${KNOWLEDGE_CONTAINER:-tanghushi-knowledge}"
DEMO_USER="${DEMO_USER:-demo}"
DEMO_PASS="${DEMO_PASS:-demo1234}"
QUESTION="${TEST_QUESTION:-糖尿病患者能吃水果吗}"

log()  { printf '\n==> %s\n' "$*"; }
ok()   { printf '  [OK]   %s\n' "$*"; }
fail() { printf '[FAIL] %s\n' "$*" >&2; exit 1; }

command -v curl >/dev/null 2>&1 || fail "未找到 curl"
command -v docker >/dev/null 2>&1 || fail "未找到 docker"

# 无论成功失败都把 knowledge-service 拉回来并等 Nacos 重新注册，避免污染后续验证
restore() {
  docker start "$KNOWLEDGE_CONTAINER" >/dev/null 2>&1 || true
  for i in $(seq 1 30); do
    n="$(curl -s "http://127.0.0.1:8848/nacos/v3/client/ns/instance/list?serviceName=knowledge-service&groupName=DEFAULT_GROUP&namespaceId=public&healthyOnly=true" 2>/dev/null | grep -c '"healthy"[[:space:]]*:[[:space:]]*true' || true)"
    [ "${n:-0}" -ge 1 ] && break
    sleep 2
  done
}
trap restore EXIT

login="$(curl -sS -X POST "$GW/api/v1/auth/login" -H 'Content-Type: application/json' \
  -d "{\"username\":\"$DEMO_USER\",\"password\":\"$DEMO_PASS\"}" 2>/dev/null || true)"
TOKEN="$(printf '%s' "$login" | grep -o '"token"[[:space:]]*:[[:space:]]*"[^"]*"' | head -1 | cut -d'"' -f4 || true)"
[ -n "$TOKEN" ] || fail "登录失败：$login"

ask() {
  local q="$1"
  curl -sS -w '\n%{http_code}' --max-time 90 -X POST "$GW/api/v1/ai/qa/ask" \
    -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
    -d "{\"question\":\"$q\",\"stream\":false}" 2>/dev/null || true
}

# 1. 基线：实例在线
log "基线：knowledge-service 在线时提问"
r0="$(ask "$QUESTION")"
c0="${r0##*$'\n'}"
b0="${r0%$'\n'*}"
[ "$c0" = "200" ] || fail "基线请求失败：HTTP $c0 / $b0"
ok "HTTP 200，正常返回答案"

# 2. 停实例，触发 Feign fallback
log "停止 $KNOWLEDGE_CONTAINER，模拟下游实例不可用"
docker stop "$KNOWLEDGE_CONTAINER" >/dev/null
sleep 5
# 换一个问题，避免命中热点答案缓存（answerMode=cache 会绕过远程检索，看不到降级日志）
r1="$(ask "${QUESTION}，停实例降级验证")"
c1="${r1##*$'\n'}"
b1="${r1%$'\n'*}"
printf '  HTTP %s，answerMode=%s，degraded=%s\n' "$c1" \
  "$(printf '%s' "$b1" | grep -o '"answerMode":"[^"]*"' | cut -d'"' -f4 || true)" \
  "$(printf '%s' "$b1" | grep -o '"degraded":[a-z]*' | cut -d: -f2 || true)"
[ "$c1" = "200" ] || fail "停实例后请求失败（HTTP $c1 / $b1），fallback 未生效"
printf '%s' "$b1" | grep -q '"answer":"' || fail "停实例后无 answer 内容：$b1"
ok "停实例后仍返回 200 且有 answer（未把 500 抛给前端）"

# 实际生效的兜底是 RemoteKnowledgeRetriever 的 catch：FeignException/RetryableException 都在此降级
# （KnowledgeFallbackFactory 是第二层保险，OpenFeign 对 HTTP 错误异常通常先抛给调用方）
# grep -q 会提前关闭管道，在 pipefail 下使 docker logs 收到 SIGPIPE(141)，故不加 -q
docker logs --since 2m "$QA_CONTAINER" 2>&1 \
  | grep -E '远程检索(受限或)?失败，降级为本地内存检索|CallNotPermittedException' >/dev/null \
  || fail "未见降级日志，贴 docker logs --tail 100 $QA_CONTAINER"
ok "qa 日志命中远程检索降级分支（RemoteKnowledgeRetriever）"

# 3. 恢复实例
log "恢复 $KNOWLEDGE_CONTAINER"
restore
for i in $(seq 1 15); do
  st="$(docker inspect -f '{{.State.Running}}' "$KNOWLEDGE_CONTAINER" 2>/dev/null || true)"
  [ "$st" = "true" ] && break
  sleep 2
done
[ "$st" = "true" ] || fail "knowledge-service 未能恢复"
ok "实例已恢复运行"

log "通过：knowledge-service 停实例时 OpenFeign 降级为本地内存检索，服务保持可用"
