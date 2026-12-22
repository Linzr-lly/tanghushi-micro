#!/usr/bin/env bash
# C-4c 实机验证 · Nacos Config 热更新（DynamicQaProperties）
# 前置：服务栈已用 gateway profile 启动，qa 容器已映射 8082:8080 且暴露 configprops/refresh
# 用法：bash scripts/verify-nacos-config-refresh.sh
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

QA="${QA_URL:-http://127.0.0.1:8082}"
NACOS_CONSOLE="${NACOS_CONSOLE_URL:-http://127.0.0.1:9080}"
# Nacos 3.x console 独立部署（context path 为 /），发布配置 API 不带 /nacos 前缀
NACOS_PUBLISH="${NACOS_PUBLISH_URL:-$NACOS_CONSOLE/v3/console/cs/config}"
NACOS_CLIENT="${NACOS_CLIENT_URL:-http://127.0.0.1:8848}"
DATA_ID="tanghushi-common.yaml"
GROUP="DEFAULT_GROUP"
NS="public"
FAILED=()

log()  { printf '\n==> %s\n' "$*"; }
warn() { printf '[WARN] %s\n' "$*" >&2; }
fail() { printf '[FAIL] %s\n' "$*" >&2; exit 1; }

command -v curl >/dev/null 2>&1 || fail "未找到 curl"

# 发布配置到 Nacos（v3 console API，参数全在 query/body）
# 成功 {"code":0,...}，失败 {"code":10001,"message":"access denied",...}，直接判 body 即可
# 注意：不要试图在函数里回写全局变量 —— 命令替换 $(publish ...) 在子 shell 执行，改不回父 shell
publish() {
  local threshold="$1" strict="$2"
  # 必须用单行 flow YAML：bash 双引号里的 \n 是字面两字符，curl 编码后 Nacos 会存成非法 YAML
  # （snakeyaml 报 "mapping values are not allowed here"），导致 refresh keys changed: []
  local content="tangnurse: {ai: {qa: {dynamic: {confidence-threshold: ${threshold}, citation-strict: ${strict}}}}}"
  curl -sS -X POST "$NACOS_PUBLISH" \
    --data-urlencode "dataId=$DATA_ID" \
    --data-urlencode "groupName=$GROUP" \
    --data-urlencode "namespaceId=$NS" \
    --data-urlencode "type=yaml" \
    --data-urlencode "content=$content" 2>/dev/null || true
}

# 读 configprops 里的 confidenceThreshold
# 前提：management.endpoint.configprops.show-values=always，否则值被脱敏成 "******"
# 兼容数字 0.88 与字符串 "0.88"、camelCase 与 kebab-case
read_threshold() {
  local props val
  props="$(curl -sS "$QA/actuator/configprops" 2>/dev/null || true)"
  val="$(printf '%s' "$props" | grep -oE '"confidence[-]?[Tt]hreshold"[[:space:]]*:[[:space:]]*"?[0-9][0-9.]*' \
    | head -1 | grep -oE '[0-9][0-9.]*' || true)"
  printf '%s' "$val"
}

# 1. 前置检查（Nacos 用 8848 的客户端 API 探活，路径与注册验证脚本一致）
log "前置检查：qa actuator 与 Nacos 客户端 API"
c1="$(curl -s -o /dev/null -w '%{http_code}' --max-time 5 "$QA/actuator/health" 2>/dev/null || true)"
c2="$(curl -s -o /dev/null -w '%{http_code}' --max-time 5 \
  "$NACOS_CLIENT/nacos/v3/client/ns/instance/list?serviceName=qa-service" 2>/dev/null || true)"
[ "$c1" = "200" ] || fail "qa actuator 不可达（HTTP $c1），确认 8082 映射与 configprops exposure"
[ "$c2" = "200" ] || fail "Nacos 客户端 API 不可达（HTTP $c2），确认 8848 映射"

# 2. 发布 V1 配置
log "发布配置 V1：confidence-threshold=0.88, citation-strict=false"
r1="$(publish 0.88 false)"
printf '  Nacos 返回：%s\n' "$r1"
printf '%s' "$r1" | grep -q '"code"[[:space:]]*:[[:space:]]*0' \
  || fail "发布 V1 失败：$r1（若返回 access denied，确认 compose 已设 NACOS_AUTH_ADMIN_ENABLE/NACOS_AUTH_CONSOLE_ENABLE=false 并重建 nacos）"

# 3. 等待 Nacos 长连接推送（SCA refresh-enabled 默认开，通常 1-2s）
log "等待配置推送到 qa（最多 30s）"
T1=""
for _ in $(seq 1 15); do
  T1="$(read_threshold)"
  [ "$T1" = "0.88" ] && break
  sleep 2
done
if [ "$T1" = "0.88" ]; then
  printf '  [OK]   qa 已自动感知 V1：confidence-threshold=%s\n' "$T1"
else
  printf '  [WARN] 自动推送未见 V1（当前 %s），改用手动 refresh\n' "${T1:-<empty>}"
  curl -sS -X POST "$QA/actuator/refresh" 2>/dev/null || true
  sleep 2
  T1="$(read_threshold)"
fi

# 4. 发布 V2 配置
log "发布配置 V2：confidence-threshold=0.66, citation-strict=true"
r2="$(publish 0.66 true)"
printf '  Nacos 返回：%s\n' "$r2"
printf '%s' "$r2" | grep -q '"code"[[:space:]]*:[[:space:]]*0' || fail "发布 V2 失败：$r2"

# 5. 手动 refresh 并观察
log "POST /actuator/refresh 触发刷新"
ref="$(curl -sS -X POST "$QA/actuator/refresh" 2>/dev/null || true)"
printf '  refresh 返回的变更 key：%s\n' "$ref"
sleep 2
T2="$(read_threshold)"
printf '  刷新后 confidence-threshold=%s\n' "$T2"

# 6. 断言
if [ "$T1" = "0.88" ] && [ "$T2" = "0.66" ]; then
  log "通过：DynamicQaProperties 从 0.88 热更新到 0.66（无需重启）"
else
  printf '  [FAIL] 期望 V1=0.88 / V2=0.66，实际 V1=%s V2=%s\n' "${T1:-<empty>}" "${T2:-<empty>}"
  warn "configprops 里 DynamicQaProperties 的值（若是 ****** 说明 show-values 未设 always）："
  curl -sS "$QA/actuator/configprops" 2>/dev/null \
    | grep -oE '"(confidenceThreshold|citationStrict)"[[:space:]]*:[[:space:]]*("[^"]*"|[^,}]*)' | head -8 || true
  fail "热更新未生效"
fi

# 7. 还原配置，避免污染后续验证
log "还原配置为默认值 0.45 / true"
publish 0.45 true >/dev/null
curl -sS -X POST "$QA/actuator/refresh" >/dev/null 2>&1 || true
