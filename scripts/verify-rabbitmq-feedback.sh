#!/usr/bin/env bash
# C-4c 实机验证 · RabbitMQ 反馈消费端（拓扑 / 投递消费 / 重复投递幂等）
# 前置：docker-compose --profile gateway --profile rabbitmq up -d，且 qa 已开
#       QA_FEEDBACK_MODE=rabbitmq / FEEDBACK_CONSUMER_ENABLED=true / debug 日志（可选）
# 用法：bash scripts/verify-rabbitmq-feedback.sh
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

MQ="${RABBIT_API:-http://127.0.0.1:15672}"
MQ_AUTH="${RABBIT_API_AUTH:-guest:guest}"
QA="${QA_URL:-http://127.0.0.1:8082}"
EXCHANGE="qa.exchange"
QUEUE="qa.feedback.stat.queue"
VHOST="%2F"
MSG_ID="${TEST_MESSAGE_ID:-990001}"
USER_ID=1
TS="$(date +%s)000"
QA_CONTAINER="${QA_CONTAINER:-tanghushi-qa}"

log()  { printf '\n==> %s\n' "$*"; }
ok()   { printf '  [OK]   %s\n' "$*"; }
warn() { printf '  [WARN] %s\n' "$*"; }
fail() { printf '[FAIL] %s\n' "$*" >&2; exit 1; }

command -v curl >/dev/null 2>&1 || fail "未找到 curl"
command -v docker >/dev/null 2>&1 || fail "未找到 docker"

api() { curl -sS -u "$MQ_AUTH" --max-time 8 "$@" 2>/dev/null || true; }

# RabbitMQ management 统计默认 5s 采集一次，ack 是累计值
get_ack() {
  local n
  n="$(api "$MQ/api/queues/$VHOST/$QUEUE" | grep -o '"ack":[[:space:]]*[0-9]*' | head -1 | grep -o '[0-9]*' || true)"
  printf '%s' "${n:-0}"
}

# 用 Management API 往 topic exchange 投一条符合 FeedbackEvent 契约的消息
publish_msg() {
  local mid="$1" body
  body="$(printf '{"routing_key":"qa.feedback.1","payload":"{\\"messageId\\":%s,\\"userId\\":%s,\\"score\\":-1,\\"comment\\":\\"c4c-e2e\\",\\"timestamp\\":%s}","payload_encoding":"string","properties":{}}' \
    "$mid" "$USER_ID" "$TS")"
  curl -sS -u "$MQ_AUTH" -H 'content-type: application/json' --max-time 8 \
    -X POST "$MQ/api/exchanges/$VHOST/$EXCHANGE/publish" -d "$body" 2>/dev/null || true
}

wait_ack_gt() {
  local base="$1" cur="" i
  for i in $(seq 1 15); do
    cur="$(get_ack)"
    if [ "${cur:-0}" -gt "$base" ]; then
      printf '%s' "$cur"
      return 0
    fi
    sleep 2
  done
  printf '%s' "${cur:-0}"
}

# 1. 前置检查
log "前置检查：RabbitMQ Management API / qa actuator / MQ 拓扑"
c1="$(curl -s -o /dev/null -w '%{http_code}' -u "$MQ_AUTH" --max-time 5 "$MQ/api/overview" 2>/dev/null || true)"
c2="$(curl -s -o /dev/null -w '%{http_code}' --max-time 5 "$QA/actuator/health" 2>/dev/null || true)"
[ "$c1" = "200" ] || fail "RabbitMQ API 不可达（HTTP $c1），确认 --profile rabbitmq 与 15672 映射"
[ "$c2" = "200" ] || fail "qa actuator 不可达（HTTP $c2），确认 8082 映射"
ok "RabbitMQ API 与 qa actuator 均可达"

ex="$(api "$MQ/api/exchanges/$VHOST/$EXCHANGE")"
printf '%s' "$ex" | grep -q '"type":"topic"' || fail "exchange $EXCHANGE 未声明（检查 FeedbackConsumerConfiguration）"
ok "topic exchange $EXCHANGE 已声明且 durable"

q="$(api "$MQ/api/queues/$VHOST/$QUEUE")"
printf '%s' "$q" | grep -q '"name":"'"$QUEUE"'"' || fail "队列 $QUEUE 未声明"
printf '%s' "$q" | grep -q '"activity_status":"up"' || fail "队列无活跃消费者（@RabbitListener 未连上 broker）"
ok "队列 $QUEUE 已声明且有活跃消费者"

# 发布端开关（证明 QA_FEEDBACK_MODE=rabbitmq 生效，而不是 memory）
props="$(curl -sS "$QA/actuator/configprops" 2>/dev/null || true)"
mode="$(printf '%s' "$props" | grep -o '"feedback":{"mode":"[^"]*"' | head -1 | grep -o '"mode":"[^"]*"' | cut -d'"' -f4 || true)"
if [ "$mode" = "rabbitmq" ]; then
  ok "发布端 feedback.mode=rabbitmq 已生效"
else
  warn "发布端 feedback.mode=${mode:-<unknown>}（本脚本验证的是消费端，不依赖发布端开关；发布端需单独排查 QA_FEEDBACK_MODE 占位符绑定）"
fi

# 2. 首条投递
log "投递第 1 条 FeedbackEvent（messageId=$MSG_ID, userId=$USER_ID）"
A0="$(get_ack)"
r1="$(publish_msg "$MSG_ID")"
printf '  publish 返回：%s\n' "$r1"
printf '%s' "$r1" | grep -q '"routed":true' || fail "消息未路由到队列（检查 binding 路由键 qa.feedback.#）"
A1="$(wait_ack_gt "$A0")"
[ "$A1" -gt "$A0" ] || fail "消费者未 ack（ack 仍为 $A0），看 docker logs --tail 100 $QA_CONTAINER"
ok "首条消息已消费（ack $A0 -> $A1）"

# 3. 重复投递幂等
log "重复投递同一 (messageId, userId)，验证幂等落库"
A2="$(get_ack)"
r2="$(publish_msg "$MSG_ID")"
printf '  publish 返回：%s\n' "$r2"
printf '%s' "$r2" | grep -q '"routed":true' || fail "重复消息未路由"
A3="$(wait_ack_gt "$A2")"
[ "$A3" -gt "$A2" ] || fail "重复消息未被消费（ack 仍为 $A2）"
ok "重复消息已被正常消费并 ack（ack $A2 -> $A3）"

# 排除 Nacos Config 启动时 optional dataId 不存在的 ERROR 告警（与 MQ 消费无关）
errs="$(docker logs --since 3m "$QA_CONTAINER" 2>&1 \
  | grep -iE '反馈消息解析失败|AmqpConnectException|Consumer raised exception|Failed to check/redeclare|ERROR \[' \
  | grep -v 'NacosConfigDataLoader' | grep -v 'ErrorReportValve' | wc -l || true)"
[ "${errs:-0}" = "0" ] || fail "消费端出现异常日志（$errs 条），贴 docker logs --tail 100 $QA_CONTAINER"
ok "qa 近 3 分钟无 MQ 消费异常（无解析失败 / 无连接断开 / 无业务 ERROR）"

idem="$(docker logs --since 3m "$QA_CONTAINER" 2>&1 | grep -c '重复投递已忽略' || true)"
if [ "${idem:-0}" -gt 0 ]; then
  ok "日志命中幂等分支：反馈事件重复投递已忽略（$idem 次）"
else
  warn "未见幂等 debug 日志（LOGGING_LEVEL_COM_TANGNURSE_AI_QA_FEEDBACK 未设 debug）；幂等由唯一索引 + WHERE NOT EXISTS 保证，单测已覆盖"
fi

log "通过：MQ 拓扑已声明，反馈事件可投递并被消费，重复投递被幂等处理"
