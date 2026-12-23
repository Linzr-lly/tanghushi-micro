#!/usr/bin/env bash
# C-6 实机压测 + 限流/熔断验证（Resilience4j 2.4.0）
# 前置：docker-compose --profile gateway --profile rabbitmq up -d，qa 已加载 C-6 jar
# 用法：bash scripts/verify-resilience-load.sh
#       LOAD_TOTAL=60 LOAD_CONCURRENCY=12 bash scripts/verify-resilience-load.sh
# 说明：每次请求使用不同问题绕过热点答案缓存，确保真实打到 knowledge-service
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

GW="${GATEWAY_URL:-http://127.0.0.1:8080}"
QA="${QA_URL:-http://127.0.0.1:8082}"
TOTAL="${LOAD_TOTAL:-40}"
CONCURRENCY="${LOAD_CONCURRENCY:-4}"
QA_CONTAINER="${QA_CONTAINER:-tanghushi-qa}"
KN_CONTAINER="${KN_CONTAINER:-tanghushi-knowledge}"
DEMO_USER="${DEMO_USER:-demo}"
DEMO_PASS="${DEMO_PASS:-demo1234}"

RESULTS="$(mktemp)"
trap 'rm -f "$RESULTS"' EXIT

sec()  { printf '\n==> %s\n' "$*"; }
ok()   { printf '  [OK]   %s\n' "$*"; }
fail() { printf '  [FAIL] %s\n' "$*" >&2; exit 1; }
jget() { curl -sS --max-time 5 "$1" 2>/dev/null | grep -o "\"$2\":[[:space:]]*\"\?[^\",}]*" | head -1 | sed 's/.*://; s/[[:space:]]//g; s/"//g' || true; }

# ---------- 0. 恢复默认配置并登录 ----------
sec "恢复 qa 默认配置并登录"
cd /opt/tanghushi-micro 2>/dev/null || cd "$ROOT_DIR"
docker-compose --profile gateway --profile rabbitmq up -d --force-recreate qa-service >/dev/null 2>&1 || true
for i in $(seq 1 40); do
  [ "$(curl -s -o /dev/null -w '%{http_code}' "$QA/actuator/health" 2>/dev/null || true)" = "200" ] && break
  sleep 2
done
login="$(curl -sS --max-time 10 -X POST "$GW/api/v1/auth/login" -H 'Content-Type: application/json' \
  -d "{\"username\":\"$DEMO_USER\",\"password\":\"$DEMO_PASS\"}" 2>/dev/null || true)"
TOKEN="$(printf '%s' "$login" | grep -o '"token"[[:space:]]*:[[:space:]]*"[^"]*"' | head -1 | cut -d'"' -f4 || true)"
[ -n "$TOKEN" ] || fail "登录失败：$login"
ok "JWT 长度 ${#TOKEN}"

# ---------- 1. 基线压测 ----------
sec "基线压测：$TOTAL 请求 / 并发 $CONCURRENCY（stream=false，绕过热点缓存）"
CB_BEFORE="$(jget "$QA/actuator/circuitbreakers" bufferedCalls)"
[ -n "$CB_BEFORE" ] || fail "未暴露 /actuator/circuitbreakers"
seq 1 "$TOTAL" | xargs -P "$CONCURRENCY" -I{} bash -c '
  code_time=$(curl -sS -o /dev/null -w "%{http_code} %{time_total}" --max-time 20 \
    -X POST "'"$GW"'/api/v1/ai/qa/ask" \
    -H "Authorization: Bearer '"$TOKEN"'" -H "Content-Type: application/json" \
    -d "{\"question\":\"压测基线 #{}：糖尿病患者能吃米饭吗\",\"stream\":false}" 2>/dev/null || echo "000 20")
  printf "%s\n" "$code_time" >> "'"$RESULTS"'"
'
ok200="$(awk '$1==200{n++} END{print n+0}' "$RESULTS")"
[ "$ok200" -eq "$TOTAL" ] || fail "HTTP 200 仅 $ok200 / $TOTAL，采样：$(head -3 "$RESULTS")"
awk '
  { t[NR]=$2; sum+=$2 }
  END {
    n=asort(t); p50=t[int(n*0.50)+1]; p95=t[int(n*0.95)+1];
    printf "  [OK]   HTTP 200 %d/%d · P50=%.3fs · P95=%.3fs · 平均=%.3fs · 估算吞吐=%.1f req/s\n",
      n, n, p50, p95, sum/n, n/sum
  }
' "$RESULTS"
CB_STATE="$(jget "$QA/actuator/circuitbreakers" state)"
ok "熔断状态=$CB_STATE，bufferedCalls=$CB_BEFORE -> $(jget "$QA/actuator/circuitbreakers" bufferedCalls)"

# ---------- 2. 限流验证：低配额重建 qa ----------
sec "限流验证：RL_LIMIT_FOR_PERIOD=2 / 1s，并发 10 请求"
cd /opt/tanghushi-micro 2>/dev/null || cd "$ROOT_DIR"
RL_LIMIT_FOR_PERIOD=2 docker-compose --profile gateway --profile rabbitmq up -d --force-recreate qa-service >/dev/null 2>&1 \
  || fail "无法用低限流配额重建 qa"
for i in $(seq 1 40); do
  [ "$(curl -s -o /dev/null -w '%{http_code}' "$QA/actuator/health" 2>/dev/null || true)" = "200" ] && break
  sleep 2
done
seq 1 10 | xargs -P 10 -I{} bash -c '
  curl -sS -o /dev/null -w "%{http_code}\n" --max-time 20 \
    -X POST "'"$GW"'/api/v1/ai/qa/ask" \
    -H "Authorization: Bearer '"$TOKEN"'" -H "Content-Type: application/json" \
    -d "{\"question\":\"限流压测 #{}：血糖偏高时晚餐如何搭配主食\",\"stream\":false}" 2>/dev/null || echo "000"
' > "$RESULTS"
rl200="$(awk '$1==200{n++} END{print n+0}' "$RESULTS")"
rejects="$(docker logs --since 2m "$QA_CONTAINER" 2>&1 | grep -c 'RequestNotPermitted' || true)"
[ "$rl200" -eq 10 ] && [ "${rejects:-0}" -gt 0 ] \
  || fail "限流验证异常：HTTP 200=$rl200/10, RequestNotPermitted 日志=$rejects"
ok "限流拒绝 ${rejects} 次（RequestNotPermitted），全部降级返回 HTTP 200，无 429/500 外泄"

# ---------- 3. 熔断验证：先恢复默认限流，再停 knowledge ----------
sec "熔断验证：恢复默认限流配额后停止 knowledge-service"
docker-compose --profile gateway --profile rabbitmq up -d --force-recreate qa-service >/dev/null 2>&1 \
  || fail "无法恢复 qa 默认配置"
for i in $(seq 1 40); do
  [ "$(curl -s -o /dev/null -w '%{http_code}' "$QA/actuator/health" 2>/dev/null || true)" = "200" ] && break
  sleep 2
done
docker-compose stop knowledge-service >/dev/null 2>&1 || docker stop "$KN_CONTAINER" >/dev/null 2>&1
sleep 5   # 等待 Nacos 摘除实例，避免请求打到已停止节点
seq 1 8 | xargs -P 4 -I{} bash -c '
  curl -sS -o /dev/null -w "%{http_code}\n" --max-time 20 \
    -X POST "'"$GW"'/api/v1/ai/qa/ask" \
    -H "Authorization: Bearer '"$TOKEN"'" -H "Content-Type: application/json" \
    -d "{\"question\":\"熔断压测 #{}：运动后出现头晕怎么办\",\"stream\":false}" 2>/dev/null || echo "000"
' > "$RESULTS"
cb200="$(awk '$1==200{n++} END{print n+0}' "$RESULTS")"
[ "$cb200" -eq 8 ] || fail "熔断期间 HTTP 200 仅 $cb200/8"
state="$(jget "$QA/actuator/circuitbreakers" state)"
[ "$state" = "OPEN" ] || fail "熔断未进入 OPEN（state=$state）"
seq 1 3 | xargs -P 3 -I{} bash -c '
  curl -sS -o /dev/null -w "%{http_code}\n" --max-time 20 \
    -X POST "'"$GW"'/api/v1/ai/qa/ask" \
    -H "Authorization: Bearer '"$TOKEN"'" -H "Content-Type: application/json" \
    -d "{\"question\":\"熔断OPEN快速拒绝 #{}：低血糖怎么办\",\"stream\":false}" 2>/dev/null || echo "000"
' > "$RESULTS"
[ "$(awk '$1==200{n++} END{print n+0}' "$RESULTS")" -eq 3 ] || fail "OPEN 后降级未返回 200"
notperm="$(jget "$QA/actuator/circuitbreakers" notPermittedCalls)"
[ "${notperm:-0}" -ge 1 ] || fail "OPEN 后未出现快速拒绝（notPermittedCalls=$notperm）"
ok "熔断状态 OPEN，notPermittedCalls=${notperm}，11 个请求全部降级 HTTP 200"

# ---------- 4. 恢复 knowledge 并验证半开闭环 ----------
sec "恢复 knowledge-service，验证 HALF_OPEN → CLOSED"
docker-compose start knowledge-service >/dev/null 2>&1 || docker start "$KN_CONTAINER" >/dev/null 2>&1
for i in $(seq 1 30); do
  kn="$(curl -s "http://127.0.0.1:8848/nacos/v3/client/ns/instance/list?serviceName=knowledge-service&groupName=DEFAULT_GROUP&namespaceId=public&healthyOnly=true" 2>/dev/null | grep -c '"healthy"[[:space:]]*:[[:space:]]*true' || true)"
  [ "${kn:-0}" -ge 1 ] && break
  sleep 2
done
sleep 16   # 等待 CB_WAIT_OPEN=15s 到期进入 HALF_OPEN
seq 1 4 | xargs -P 2 -I{} bash -c '
  curl -sS -o /dev/null -w "%{http_code}\n" --max-time 20 \
    -X POST "'"$GW"'/api/v1/ai/qa/ask" \
    -H "Authorization: Bearer '"$TOKEN"'" -H "Content-Type: application/json" \
    -d "{\"question\":\"半开恢复 #{}：糖尿病患者能吃米饭吗\",\"stream\":false}" 2>/dev/null || echo "000"
' > "$RESULTS"
[ "$(awk '$1==200{n++} END{print n+0}' "$RESULTS")" -eq 4 ] || fail "半开恢复期请求异常"
final_state="$(jget "$QA/actuator/circuitbreakers" state)"
[ "$final_state" = "CLOSED" ] || fail "半开未恢复到 CLOSED（state=$final_state）"
ok "状态机闭环：CLOSED → OPEN → HALF_OPEN → CLOSED，服务栈恢复默认配置"

sec "通过：基线压测 + 限流降级 + 熔断 OPEN 全部验证完成"
