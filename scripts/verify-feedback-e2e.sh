#!/usr/bin/env bash
# C-4c 实机验证 · 反馈全链路（Gateway SSE → /ask → /feedback → RabbitMQ → 消费端幂等落库）
# 前置：docker-compose --profile gateway --profile rabbitmq up -d，qa 已开
#       QA_FEEDBACK_MODE=rabbitmq / FEEDBACK_CONSUMER_ENABLED=true / debug 日志
#       qa 未配 DashScope key 时自动走抽取式降级，本脚本不依赖任何外部 API key
# 用法：bash scripts/verify-feedback-e2e.sh
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

GW="${GATEWAY_URL:-http://127.0.0.1:8080}"
MQ="${RABBIT_API:-http://127.0.0.1:15672}"
MQ_AUTH="${RABBIT_API_AUTH:-guest:guest}"
QUEUE="qa.feedback.stat.queue"
VHOST="%2F"
QA_CONTAINER="${QA_CONTAINER:-tanghushi-qa}"
DEMO_USER="${DEMO_USER:-demo}"
DEMO_PASS="${DEMO_PASS:-demo1234}"
QUESTION="${TEST_QUESTION:-糖尿病患者能吃米饭吗}"

log()  { printf '\n==> %s\n' "$*"; }
ok()   { printf '  [OK]   %s\n' "$*"; }
warn() { printf '  [WARN] %s\n' "$*"; }
fail() { printf '[FAIL] %s\n' "$*" >&2; exit 1; }

command -v curl >/dev/null 2>&1 || fail "未找到 curl"
command -v docker >/dev/null 2>&1 || fail "未找到 docker"

# management 统计默认 5s 采集一次，ack/publish 均为累计值
get_stat() {
  local v
  v="$(curl -sS -u "$MQ_AUTH" --max-time 8 "$MQ/api/queues/$VHOST/$QUEUE" 2>/dev/null \
    | grep -o "\"$1\":[[:space:]]*[0-9]*" | head -1 | grep -o '[0-9]*' || true)"
  printf '%s' "${v:-0}"
}

wait_ack_gt() {
  local base="$1" cur="" i
  for i in $(seq 1 15); do
    cur="$(get_stat ack)"
    if [ "${cur:-0}" -gt "$base" ]; then
      printf '%s' "$cur"
      return 0
    fi
    sleep 2
  done
  printf '%s' "${cur:-0}"
}

HDR="$(mktemp)"
SSE="$(mktemp)"
trap 'rm -f "$HDR" "$SSE"' EXIT

# 1. 登录拿 JWT（穿过 Gateway → auth-service）
log "登录拿 JWT（Gateway lb://auth-service）"
login="$(curl -sS -X POST "$GW/api/v1/auth/login" -H 'Content-Type: application/json' \
  -d "{\"username\":\"$DEMO_USER\",\"password\":\"$DEMO_PASS\"}" 2>/dev/null || true)"
TOKEN="$(printf '%s' "$login" | grep -o '"token"[[:space:]]*:[[:space:]]*"[^"]*"' | head -1 | cut -d'"' -f4 || true)"
[ -n "$TOKEN" ] || fail "登录失败：$login"
ok "拿到 JWT（长度 ${#TOKEN}）"

# 2. Gateway SSE e2e：/ask stream=true，验证 delta 分片与 done 完整对象
log "Gateway SSE e2e：POST /api/v1/ai/qa/ask（stream=true）"
curl -sS -N --max-time 90 -D "$HDR" -o "$SSE" -X POST "$GW/api/v1/ai/qa/ask" \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d "{\"question\":\"$QUESTION\",\"stream\":true}" 2>/dev/null || true
grep -qi 'content-type: text/event-stream' "$HDR" || fail "响应不是 SSE，检查 Gateway 是否缓冲/截断：$(head -1 "$HDR")"
deltas="$(grep -c '"type":"delta"' "$SSE" || true)"
[ "${deltas:-0}" -gt 0 ] || fail "SSE 无 delta 分片"
grep -q '"type":"done"' "$SSE" || fail "SSE 缺少 done 完整对象"
MSG_ID="$(grep -o '"messageId":[0-9]*' "$SSE" | head -1 | cut -d: -f2 || true)"
[ -n "$MSG_ID" ] || fail "done payload 里未取到 messageId"
ok "text/event-stream，${deltas} 个 delta + 1 个 done，messageId=$MSG_ID"

# 3. 提交业务反馈（发布端 QA_FEEDBACK_MODE=rabbitmq）
log "提交业务反馈：POST /api/v1/ai/qa/feedback（score=-1）"
A0="$(get_stat ack)"
P0="$(get_stat publish)"
resp="$(curl -sS -w '\n%{http_code}' -X POST "$GW/api/v1/ai/qa/feedback" \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d "{\"messageId\":$MSG_ID,\"score\":-1,\"comment\":\"c4c-e2e\"}" 2>/dev/null || true)"
code="${resp##*$'\n'}"
body="${resp%$'\n'*}"
[ "$code" = "200" ] || fail "反馈接口 HTTP $code / $body"
printf '%s' "$body" | grep -q '"ok":true' || fail "反馈接口返回异常：$body"
ok "反馈接口返回 {\"ok\":true}"

A1="$(wait_ack_gt "$A0")"
[ "$A1" -gt "$A0" ] || fail "消息未被消费（ack 仍为 $A0），检查 QA_FEEDBACK_MODE 与 @RabbitListener"
P1="$(get_stat publish)"
ok "消息已投递并消费（ack $A0 -> $A1，publish $P0 -> $P1）"
docker logs --since 3m "$QA_CONTAINER" 2>&1 | grep -q "反馈事件已落库: messageId=$MSG_ID" \
  || fail "未见落库日志，贴 docker logs --tail 100 $QA_CONTAINER"
ok "消费端日志确认落库：messageId=$MSG_ID"

# 4. 重复提交同一反馈，验证 (messageId, userId) 幂等
log "重复提交同一反馈，验证幂等落库"
A2="$(get_stat ack)"
curl -sS -o /dev/null -X POST "$GW/api/v1/ai/qa/feedback" \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d "{\"messageId\":$MSG_ID,\"score\":-1,\"comment\":\"c4c-e2e-repeat\"}" 2>/dev/null || true
A3="$(wait_ack_gt "$A2")"
[ "$A3" -gt "$A2" ] || fail "重复消息未被消费（ack 仍为 $A2）"
ok "重复消息已正常消费（ack $A2 -> $A3）"
if docker logs --since 3m "$QA_CONTAINER" 2>&1 | grep -q "反馈事件重复投递已忽略: messageId=$MSG_ID"; then
  ok "日志命中幂等分支：反馈事件重复投递已忽略"
else
  warn "未见幂等 debug 日志（需 LOGGING_LEVEL_COM_TANGNURSE_AI_QA_FEEDBACK=debug）；幂等由唯一索引 + WHERE NOT EXISTS 保证"
fi

log "通过：Gateway SSE e2e + 反馈发布端 + RabbitMQ 消费端 + 幂等全链路"
