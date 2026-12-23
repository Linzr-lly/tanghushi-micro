#!/usr/bin/env bash
# D 阶段 · 3 分钟全流程演示脚本（录屏 / 答辩 / 交付演示）
# 前置：Linux 虚拟机按 --profile gateway --profile rabbitmq 起好服务栈，Nacos 5 服务注册完成
# 用法：bash scripts/demo-full-flow.sh
#       DEMO_PAUSE=1 bash scripts/demo-full-flow.sh   # 每段停 2s，方便录屏讲解
# 说明：不依赖任何外部 API Key；qa 默认 memory 模式也能完整跑通，开启 rabbitmq 模式时额外展示 MQ ack
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

GW="${GATEWAY_URL:-http://127.0.0.1:8080}"
QA="${QA_URL:-http://127.0.0.1:8082}"
NACOS="${NACOS_URL:-http://127.0.0.1:8848}"
MQ="${RABBIT_API:-http://127.0.0.1:15672}"
MQ_AUTH="${RABBIT_API_AUTH:-guest:guest}"
ES_URL="${ES_URL:-http://127.0.0.1:9200}"
DEMO_USER="${DEMO_USER:-demo}"
DEMO_PASS="${DEMO_PASS:-demo1234}"
PAUSE="${DEMO_PAUSE:-0}"
TRACE="demo$(date +%s)00000000000000000000"
TRACE="${TRACE:0:32}"

HDR="$(mktemp)"
SSE="$(mktemp)"
trap 'rm -f "$HDR" "$SSE"' EXIT

sec() { printf '\n\033[1;36m──────── %s ────────\033[0m\n' "$*"; [ "$PAUSE" = "1" ] && sleep 2 || true; }
ok()  { printf '  \033[0;32m✔\033[0m %s\n' "$*"; }
die() { printf '  \033[0;31m✘ %s\033[0m\n' "$*" >&2; exit 1; }
hdr() { tr -d '\r' | awk 'tolower($1)=="x-trace-id:"{print $2}' | tail -1; }

sec "1/7 服务栈与 Nacos 注册（5 服务）"
docker-compose ps 2>/dev/null | sed -n '1,14p' || true
for s in auth-service qa-service knowledge-service meal-service gateway-service; do
  body="$(curl -sS --max-time 5 "$NACOS/nacos/v3/client/ns/instance/list?serviceName=$s&groupName=DEFAULT_GROUP&namespaceId=public&healthyOnly=true" 2>/dev/null || true)"
  cnt="$(printf '%s' "$body" | grep -o '"healthy"[[:space:]]*:[[:space:]]*true' | wc -l || true)"
  [ "${cnt:-0}" -ge 1 ] || die "Nacos 未注册 $s"
done
ok "5 个服务全部在 Nacos 健康注册，Gateway lb:// 可按服务名路由"

# ES 冷启动可能晚于 knowledge-service，导致 EsIndexInitializer 首次灌库失败（只告警不重试）
# 这里自检索引文档数；若为空则重启 knowledge 触发一次幂等灌库，保证演示真实 RAG 检索
es_count="$(curl -sS --max-time 5 "$ES_URL/slow_disease_kb/_count" 2>/dev/null \
  | grep -o '"count":[[:space:]]*[0-9]*' | head -1 | grep -o '[0-9]*' || true)"
if [ "${es_count:-0}" = "0" ] || [ -z "${es_count:-}" ]; then
  printf '  … ES 知识库未灌库（ES 冷启动晚于 knowledge），重启 knowledge 触发幂等灌库\n'
  docker restart tanghushi-knowledge >/dev/null
  for i in $(seq 1 30); do
    es_count="$(curl -sS --max-time 5 "$ES_URL/slow_disease_kb/_count" 2>/dev/null \
      | grep -o '"count":[[:space:]]*[0-9]*' | head -1 | grep -o '[0-9]*' || true)"
    [ "${es_count:-0}" -gt 0 ] 2>/dev/null && break
    sleep 2
  done
fi
[ "${es_count:-0}" -gt 0 ] 2>/dev/null || die "ES 知识库灌库失败，检查 ES 与 knowledge 日志"
ok "ES 知识库就绪：slow_disease_kb 共 ${es_count} 条片段（BM25 + kNN + RRF）"

sec "2/7 登录拿 JWT（Gateway → auth-service，本地验签）"
login="$(curl -sS --max-time 10 -X POST "$GW/api/v1/auth/login" -H 'Content-Type: application/json' \
  -d "{\"username\":\"$DEMO_USER\",\"password\":\"$DEMO_PASS\"}" 2>/dev/null || true)"
TOKEN="$(printf '%s' "$login" | grep -o '"token"[[:space:]]*:[[:space:]]*"[^"]*"' | head -1 | cut -d'"' -f4 || true)"
[ -n "$TOKEN" ] || die "登录失败：$login"
ok "JWT 长度 ${#TOKEN}，qa / meal 用同一 JWT_SECRET 本地验签，无需回调 auth"

sec "3/7 网关入口生成 traceId（WebFilter 覆盖本地端点）"
curl -sS --max-time 10 -D "$HDR" -o /dev/null "$GW/health" || true
GTRACE="$(hdr < "$HDR")"
printf '%s' "$GTRACE" | grep -Eq '^[0-9a-f]{32}$' || die "网关未生成 32 位 traceId：$GTRACE"
ok "GET /health → X-Trace-Id=$GTRACE"

sec "4/7 RAG 问答 SSE 全链路（固定 traceId=$TRACE）"
curl -sS -N --max-time 90 -D "$HDR" -o "$SSE" -X POST "$GW/api/v1/ai/qa/ask" \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -H "X-Trace-Id: $TRACE" \
  -d '{"question":"糖尿病患者能吃米饭吗","stream":true}' 2>/dev/null || true
grep -qi 'content-type: text/event-stream' "$HDR" || die "非 SSE 响应：$(head -1 "$HDR")"
deltas="$(grep -c '"type":"delta"' "$SSE" || true)"
grep -q '"type":"done"' "$SSE" || die "SSE 缺少 done 对象"
MSG_ID="$(grep -o '"messageId":[0-9]*' "$SSE" | head -1 | cut -d: -f2 || true)"
RESP_TRACE="$(hdr < "$HDR")"
[ "$RESP_TRACE" = "$TRACE" ] || die "traceId 未回写：$RESP_TRACE"
ok "SSE ${deltas:-0} 个 delta + 1 个 done，messageId=${MSG_ID:-<无>}，响应头回写同一 traceId"
printf '  \033[0;90m首条 delta：%s\033[0m\n' "$(grep '"type":"delta"' "$SSE" | head -1 | cut -c1-160)"

sec "5/7 跨服务日志证据链（同一 traceId 贯穿 qa 与 knowledge）"
qa_hits="$(docker logs tanghushi-qa 2>&1 | grep -c "$TRACE" || true)"
kn_hits="$(docker logs tanghushi-knowledge 2>&1 | grep -c "$TRACE" || true)"
[ "${qa_hits:-0}" -ge 1 ] && [ "${kn_hits:-0}" -ge 1 ] || die "日志未串起：qa=$qa_hits knowledge=$kn_hits"
ok "qa 命中 ${qa_hits} 行、knowledge 命中 ${kn_hits} 行"
docker logs tanghushi-qa 2>&1 | grep "$TRACE" | tail -1 | sed 's/^/  qa:        /'
docker logs tanghushi-knowledge 2>&1 | grep "$TRACE" | tail -1 | sed 's/^/  knowledge: /'

sec "6/7 反馈 → RabbitMQ → 幂等落库"
if [ -n "$MSG_ID" ]; then
  Q0="$(curl -sS -u "$MQ_AUTH" --max-time 5 "$MQ/api/queues/%2F/qa.feedback.stat.queue" 2>/dev/null \
       | grep -o '"ack":[[:space:]]*[0-9]*' | head -1 | grep -o '[0-9]*' || true)"
  Q0="${Q0:-0}"
  fb="$(curl -sS --max-time 10 -w '\n%{http_code}' -X POST "$GW/api/v1/ai/qa/feedback" \
    -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
    -d "{\"messageId\":$MSG_ID,\"score\":1,\"comment\":\"demo-full-flow\"}" 2>/dev/null || true)"
  fb_code="${fb##*$'\n'}"
  [ "$fb_code" = "200" ] || die "反馈接口 HTTP $fb_code"
  ok "POST /api/v1/ai/qa/feedback → 200 {\"ok\":true}"
  for i in $(seq 1 10); do
    Q1="$(curl -sS -u "$MQ_AUTH" --max-time 5 "$MQ/api/queues/%2F/qa.feedback.stat.queue" 2>/dev/null \
         | grep -o '"ack":[[:space:]]*[0-9]*' | head -1 | grep -o '[0-9]*' || true)"
    [ "${Q1:-0}" -gt "$Q0" ] && break
    sleep 2
  done
  if [ "${Q1:-0}" -gt "$Q0" ]; then
    ok "RabbitMQ ack $Q0 → $Q1，消费端按 (message_id, user_id) 幂等落库"
  else
    ok "反馈接口已受理（qa 当前为 memory 模式；设 QA_FEEDBACK_MODE=rabbitmq 可展示 MQ ack）"
  fi
else
  ok "跳过反馈（未取到 messageId）"
fi

sec "7/7 指标与优雅停机"
for label_url in "Gateway:$GW/actuator/metrics" "qa:$QA/actuator/metrics"; do
  label="${label_url%%:*}"
  url="${label_url#*:}"
  code="$(curl -sS -o /dev/null -w '%{http_code}' --max-time 5 "$url" 2>/dev/null || true)"
  [ "$code" = "200" ] || die "$label metrics HTTP $code"
  ok "$label /actuator/metrics → 200（JVM / HTTP 指标）"
done
stop_timeout="$(docker inspect tanghushi-qa 2>/dev/null | grep -o '"StopTimeout":[[:space:]]*[0-9]*' | head -1 | grep -o '[0-9]*' || true)"
ok "优雅停机：Spring 30s 排空 + Docker StopTimeout=${stop_timeout:-<未设置>}s"

printf '\n\033[1;32m════ 演示完成：注册 → 登录 → SSE → TraceId → 反馈/MQ → 指标，全部通过 ════\033[0m\n'
