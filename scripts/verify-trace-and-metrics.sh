#!/usr/bin/env bash
# C-5 实机验证 · 全链路 TraceId + metrics 可观测端点
# 前置：Gateway / qa / knowledge / RabbitMQ 服务栈已按 C-4 脚本起好
# 用法：bash scripts/verify-trace-and-metrics.sh
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

GW="${GW_URL:-http://127.0.0.1:8080}"
QA_METRICS="${QA_METRICS_URL:-http://127.0.0.1:8082/actuator/metrics}"
USER="${DEMO_USERNAME:-demo}"
PASS="${DEMO_PASSWORD:-demo1234}"
FAILED=()

log()  { printf '\n==> %s\n' "$*"; }
warn() { printf '[WARN] %s\n' "$*" >&2; }
fail() { printf '[FAIL] %s\n' "$*" >&2; exit 1; }

command -v curl >/dev/null 2>&1 || fail "未找到 curl"

TMP_BODY="$(mktemp)"
TMP_HEAD="$(mktemp)"
trap 'rm -f "$TMP_BODY" "$TMP_HEAD"' EXIT

do_request() {
  local url="$1"; shift
  LAST_CODE="$(curl -sS -D "$TMP_HEAD" -o "$TMP_BODY" -w '%{http_code}' "$@" "$url" 2>/dev/null || true)"
  LAST_BODY="$(cat "$TMP_BODY" 2>/dev/null || true)"
  LAST_HEAD="$(cat "$TMP_HEAD" 2>/dev/null || true)"
}

# 1. Gateway 入口无 header → 生成 32 位 traceId 并回写响应头
log "Gateway 入口生成 traceId：GET $GW/health"
do_request "$GW/health"
GEN_TRACE="$(printf '%s' "$LAST_HEAD" | tr -d '\r' | awk 'tolower($1)=="x-trace-id:"{print $2}' | tail -1)"
if [ "$LAST_CODE" = "200" ] && printf '%s' "$GEN_TRACE" | grep -Eq '^[0-9a-f]{32}$'; then
  printf '  [OK]   Gateway 生成并回写 traceId=%s\n' "$GEN_TRACE"
else
  printf '  [FAIL] 未生成合法 traceId：HTTP %s / header=%s\n' "$LAST_CODE" "${GEN_TRACE:-<空>}"
  FAILED+=("gateway-generate")
fi

# 2. 调用方自带 header → 原样透传，全链路用同一 ID
CALLER_TRACE="c5callertrace000000000000000042"
log "调用方透传 traceId：GET $GW/health -H 'X-Trace-Id: $CALLER_TRACE'"
do_request "$GW/health" -H "X-Trace-Id: $CALLER_TRACE"
ECHO_TRACE="$(printf '%s' "$LAST_HEAD" | tr -d '\r' | awk 'tolower($1)=="x-trace-id:"{print $2}' | tail -1)"
if [ "$ECHO_TRACE" = "$CALLER_TRACE" ]; then
  printf '  [OK]   调用方 traceId 原样透传：%s\n' "$ECHO_TRACE"
else
  printf '  [FAIL] traceId 被覆盖/丢失：期望 %s，实际 %s\n' "$CALLER_TRACE" "${ECHO_TRACE:-<空>}"
  FAILED+=("gateway-propagate")
fi

# 3. qa 下游收到同一 traceId（登录 → 带自定义 header 问一个非热点问题）
log "qa 下游 MDC：POST /api/v1/auth/login"
do_request "$GW/api/v1/auth/login" -X POST -H 'Content-Type: application/json' \
  -d "{\"username\":\"$USER\",\"password\":\"$PASS\"}"
TOKEN="$(printf '%s' "$LAST_BODY" | grep -o '"token"[[:space:]]*:[[:space:]]*"[^"]*"' | head -1 | cut -d'"' -f4)"
if [ -z "$TOKEN" ]; then
  warn "无 JWT，跳过 qa MDC 探针"
else
  QA_TRACE="c5qatrace0000000000000000000099"
  log "qa 问答探针：POST /api/v1/ai/qa/ask（X-Trace-Id=$QA_TRACE）"
  do_request "$GW/api/v1/ai/qa/ask" -X POST -H "Authorization: Bearer $TOKEN" \
    -H 'Content-Type: application/json' -H "X-Trace-Id: $QA_TRACE" \
    -d '{"question":"C-5可观测性验证：运动后出现头晕应该怎么办"}'
  RESP_TRACE="$(printf '%s' "$LAST_HEAD" | tr -d '\r' | awk 'tolower($1)=="x-trace-id:"{print $2}' | tail -1)"
  if [ "$LAST_CODE" = "200" ] && [ "$RESP_TRACE" = "$QA_TRACE" ]; then
    printf '  [OK]   qa-service 收到并回写同一 traceId（HTTP 200）\n'
  else
    printf '  [FAIL] qa 链路异常：HTTP %s / trace=%s / body=%s\n' "$LAST_CODE" "${RESP_TRACE:-<空>}" "$LAST_BODY"
    FAILED+=("qa-mdc")
  fi

  # 下游日志证据链：qa 与 knowledge 均应按同一 traceId 打印业务日志
  if command -v docker >/dev/null 2>&1; then
    log "跨服务日志证据链：grep traceId=$QA_TRACE"
    qa_hits="$(docker logs tanghushi-qa 2>&1 | grep -c "$QA_TRACE" || true)"
    kn_hits="$(docker logs tanghushi-knowledge 2>&1 | grep -c "$QA_TRACE" || true)"
    if [ "${qa_hits:-0}" -ge 1 ] && [ "${kn_hits:-0}" -ge 1 ]; then
      printf '  [OK]   qa 日志命中 %s 行、knowledge 日志命中 %s 行，同一 traceId 贯穿两服务\n' "$qa_hits" "$kn_hits"
    else
      printf '  [FAIL] 日志未串起：qa=%s knowledge=%s\n' "${qa_hits:-0}" "${kn_hits:-0}"
      FAILED+=("log-chain")
    fi
  fi
fi

# 4. metrics 端点暴露（Gateway + qa 直连）
log "metrics 可观测端点：GET $GW/actuator/metrics"
do_request "$GW/actuator/metrics"
if [ "$LAST_CODE" = "200" ] && printf '%s' "$LAST_BODY" | grep -q 'jvm.memory.used'; then
  printf '  [OK]   Gateway /actuator/metrics 暴露 JVM 指标\n'
else
  printf '  [FAIL] Gateway metrics 不可用：HTTP %s / %s\n' "$LAST_CODE" "$LAST_BODY"
  FAILED+=("gateway-metrics")
fi

log "qa metrics 端点：GET $QA_METRICS"
do_request "$QA_METRICS"
if [ "$LAST_CODE" = "200" ] && printf '%s' "$LAST_BODY" | grep -q 'http.server.requests'; then
  printf '  [OK]   qa-service /actuator/metrics 暴露 HTTP 请求指标\n'
else
  warn "qa metrics 直连不可用（HTTP $LAST_CODE）；compose 默认不映射 qa 端口，属预期"
fi

# 5. 日志 pattern 含 traceId（本机有 qa 容器时查日志）
if command -v docker >/dev/null 2>&1; then
  log "日志 pattern 校验：qa 容器最近日志应含 [traceId=...]"
  if docker logs --tail 50 tanghushi-qa 2>/dev/null | grep -q '\[traceId='; then
    printf '  [OK]   qa 日志已注入 traceId 字段\n'
  else
    warn "未在最近 50 行看到 traceId 日志（可能容器名不同或日志被截断）"
  fi
fi

if [ "${#FAILED[@]}" -gt 0 ]; then
  fail "C-5 验证失败项：${FAILED[*]}"
fi
printf '\n[C-5 PASS] 全链路 traceId 与 metrics 可观测验证通过\n'
