#!/usr/bin/env bash
# C-4 实机验证 · Nacos 注册
# 用法：在微服务仓库根目录执行
#   bash scripts/verify-nacos-registration.sh
# 只检查已运行容器、不执行 up：
#   SKIP_START=1 bash scripts/verify-nacos-registration.sh
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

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

JARS=(
  "tanghushi-auth/target/tanghushi-auth-1.0.0.jar"
  "tanghushi-knowledge/target/tanghushi-knowledge-1.0.0.jar"
  "tanghushi-qa/target/tanghushi-qa-1.0.0.jar"
  "tanghushi-meal/target/tanghushi-meal-1.0.0.jar"
  "tanghushi-gateway/target/tanghushi-gateway-1.0.0.jar"
)
for jar in "${JARS[@]}"; do
  [ -s "$jar" ] || fail "缺少或空文件：$jar（先在 Windows 执行 mvn package，再把整个仓库拷到虚拟机）"
done

nacos_ready() {
  curl -fsS "http://127.0.0.1:8848/nacos/v3/console/health/readiness" 2>/dev/null | grep -qi "true" && return 0
  curl -fsS "http://127.0.0.1:8848/nacos/v1/console/health/readiness" 2>/dev/null | grep -qi "true" && return 0
  curl -fsS -o /dev/null "http://127.0.0.1:8848/nacos/" 2>/dev/null && return 0
  return 1
}

# Nacos 3.x 客户端 API；3.x 已移除部分 v1 admin API，因此 v1 仅作兼容回退
query_instances() {
  local svc="$1" ns="$2" body=""
  body="$(curl -fsS "http://127.0.0.1:8848/nacos/v3/client/ns/instance/list?serviceName=${svc}&groupName=DEFAULT_GROUP&namespaceId=${ns}&healthyOnly=true" 2>/dev/null || true)"
  if [ -z "$body" ]; then
    body="$(curl -fsS "http://127.0.0.1:8848/nacos/v1/ns/instance/list?serviceName=${svc}&groupName=DEFAULT_GROUP&namespaceId=${ns}&healthyOnly=true" 2>/dev/null || true)"
  fi
  printf '%s' "$body"
}

healthy_response() {
  printf '%s' "$1" | grep -Eq '"healthy"[[:space:]]*:[[:space:]]*true|"healthyInstanceCount"[[:space:]]*:[[:space:]]*[1-9]'
}

if [ "${SKIP_START:-0}" != "1" ]; then
  log "启动 Nacos + 五个服务（gateway profile）"
  $COMPOSE --profile gateway up -d
else
  log "SKIP_START=1：跳过启动，仅做注册检查"
fi

log "等待 Nacos 就绪（最多 120s）"
for _ in $(seq 1 60); do
  nacos_ready && break
  sleep 2
done
nacos_ready || fail "Nacos 未就绪；执行 docker logs --tail 100 tanghushi-nacos 查看原因"

log "检查服务注册（最多 120s；namespace 同时尝试 <empty> 与 public）"
SERVICES=(auth-service knowledge-service qa-service meal-service gateway-service)
for svc in "${SERVICES[@]}"; do
  registered=0
  hit_ns=""
  for _ in $(seq 1 60); do
    for ns in "" "public"; do
      body="$(query_instances "$svc" "$ns")"
      if [ -n "$body" ] && healthy_response "$body"; then
        registered=1
        hit_ns="${ns:-<empty>}"
        break 2
      fi
    done
    sleep 2
  done
  if [ "$registered" = "1" ]; then
    printf '  [OK]   %-20s namespaceId=%s\n' "$svc" "$hit_ns"
  else
    printf '  [FAIL] %-20s 未发现健康实例\n' "$svc"
    FAILED+=("$svc")
  fi
done

log "Nacos 控制台：http://<虚拟机IP>:9080/nacos  ->  服务管理 / 服务列表（DEFAULT_GROUP）"
if [ "${#FAILED[@]}" -gt 0 ]; then
  warn "排查命令：docker ps --format '{{.Names}}'  然后 docker logs --tail 100 <容器名>"
  fail "未通过：${FAILED[*]}"
fi

log "通过：5 个服务均已在 Nacos 注册且实例健康"
