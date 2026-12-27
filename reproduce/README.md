# 糖护士微服务 · 从零复刻指南

本目录是「从零复刻」的独立入口，包含一份可直接运行的 [`docker-compose.yml`](docker-compose.yml) 与本指南。它复刻的是 **C-1 → C-6 + D** 全路线完成后的最终形态，不改动仓库根目录的编排文件。

- 代码来源：`Linzr-lly/tanghushi-micro`
- 最终形态：8 个容器（Nacos 3.3.1 / Elasticsearch 8.15 / RabbitMQ 3.13 / Gateway 5 + auth / knowledge / qa / meal）
- 质量基线：`mvn test` **120/120**，9 个脚本（8 验证 + 1 演示）实机全绿
- 完整版命令清单：[docs/从零复刻命令清单.md](../docs/从零复刻命令清单.md)
- 按阶段一步步实操：[docs/分阶段操作手册.md](../docs/分阶段操作手册.md)（C-1 → C-6 → D，每阶段含命令、验收标准与回退）

---

## 目录

1. [环境准备](#1-环境准备)
2. [构建 jar](#2-构建-jar)
3. [启动服务栈](#3-启动服务栈)
4. [按阶段切换](#4-按阶段切换)
5. [验证清单](#5-验证清单)
6. [运维与回退](#6-运维与回退)
7. [踩坑速查](#7-踩坑速查)

---

## 1. 环境准备

Linux 虚拟机（Ubuntu / CentOS），预装 JDK 17、Maven 3.9+、Docker 与 `docker-compose`（v1 / v2 均可）。

```bash
git clone https://github.com/Linzr-lly/tanghushi-micro.git
cd tanghushi-micro

java -version && mvn -v && docker --version
docker-compose --version || docker compose version
```

国内网络先预热镜像并 tag 回 compose 使用的名称，避免 `up` 时拉镜像失败或业务容器抢跑：

```bash
docker pull docker.m.daocloud.io/eclipse-temurin:17-jre
docker tag docker.m.daocloud.io/eclipse-temurin:17-jre eclipse-temurin:17-jre

docker pull docker.m.daocloud.io/rabbitmq:3.13-management
docker tag docker.m.daocloud.io/rabbitmq:3.13-management rabbitmq:3.13-management

docker pull docker.m.daocloud.io/nginx:1.27-alpine
docker tag docker.m.daocloud.io/nginx:1.27-alpine nginx:1.27-alpine

docker pull nacos/nacos-server:v3.3.1
docker pull docker.elastic.co/elasticsearch/elasticsearch:8.15.0
```

---

## 2. 构建 jar

```bash
mvn test                      # 120/120 通过
mvn package -DskipTests
ls -lh tanghushi-*/target/*.jar
```

产出五个可执行 jar：`auth` / `knowledge` / `qa` / `meal` / `gateway`（均为 `1.0.0.jar`）。若在本机构建，需把整个仓库（含 `reproduce/`、`scripts/`、`nginx.conf` 与五个 `target/*.jar`）传到 Linux 虚拟机；后续命令均在虚拟机仓库根目录执行。

---

## 3. 启动服务栈

**顺序不能反：Nacos 3.3.1 冷启动约 60 秒，业务容器抢跑会注册失败且 `fail-fast=false` 不重试。**

```bash
# 3.1 先起基础设施
docker-compose -f reproduce/docker-compose.yml up -d nacos elasticsearch rabbitmq

for i in $(seq 1 40); do
  code=$(curl -s -o /dev/null -w "%{http_code}" http://127.0.0.1:8848/nacos/v3/console/health/readiness 2>/dev/null || true)
  [ "$code" = "200" ] && { echo "NACOS_READY after ${i}x2s"; break; }
  sleep 2
done

for i in $(seq 1 30); do
  code=$(curl -s -o /dev/null -w "%{http_code}" http://127.0.0.1:9200/_cluster/health 2>/dev/null || true)
  [ "$code" = "200" ] && { echo "ES_READY after ${i}x2s"; break; }
  sleep 2
done

# 3.2 再起业务服务 + Gateway（8 容器）
docker-compose -f reproduce/docker-compose.yml --profile gateway --profile rabbitmq up -d

# 3.3 确认 5 个服务注册；若 ES 冷启动晚于 knowledge，重启它触发幂等灌库
bash scripts/verify-nacos-registration.sh
docker restart tanghushi-knowledge
curl -s http://127.0.0.1:9200/slow_disease_kb/_count
```

**访问入口**

| 地址 | 说明 |
|---|---|
| `http://<主机IP>:8080` | 统一入口（Gateway） |
| `http://<主机IP>:9080` | Nacos 控制台 |
| `http://<主机IP>:8848` | Nacos 客户端 API |
| `http://<主机IP>:15672` | RabbitMQ 控制台（guest / guest） |
| `http://<主机IP>:9200` | Elasticsearch |
| `http://<主机IP>:8082` | qa 直连（actuator 排障用） |

体验账号：`demo` / `demo1234`。

---

## 4. 按阶段切换

| 阶段 | 形态 / 开关 | 关键变化 |
|---|---|---|
| **C-1 / C-2** 路线 B | `KNOWLEDGE_CLIENT_MODE: rest`、`NACOS_DISCOVERY_ENABLED: "false"`、`--profile nginx` | RestClient 直连 + Nginx 网关，无 Nacos 依赖 |
| **C-3** | 默认已含 `meal-service` | 菜谱 / 计划 / 采购 / 库存四表，按 `uid` 隔离 |
| **C-4a** | `KNOWLEDGE_CLIENT_MODE: feign` + Nacos | OpenFeign 按服务名调用 + 降级 |
| **C-4b** | `--profile gateway` | Gateway 5 `lb://` 3 路由、SSE 300s |
| **C-4c** | 见下方 4.2 | Nacos Config 热更新 + RabbitMQ 反馈幂等消费 |
| **C-5 / C-6 / D** | 默认全栈 | TraceId、metrics、优雅停机、限流熔断、全流程演示 |

### 4.1 网关切换（Gateway 与 Nginx 都占 8080，互斥）

```bash
# Gateway → Nginx
docker-compose -f reproduce/docker-compose.yml --profile gateway down
docker-compose -f reproduce/docker-compose.yml --profile nginx up -d

# Nginx → Gateway
docker-compose -f reproduce/docker-compose.yml --profile nginx down
docker-compose -f reproduce/docker-compose.yml --profile gateway --profile rabbitmq up -d
```

### 4.2 路线 B 回退（关掉 Nacos 发现 + Feign）

`NACOS_DISCOVERY_ENABLED: "true"` 与 `KNOWLEDGE_CLIENT_MODE: feign` 在 compose 中是硬编码，环境变量覆盖不了，需改文件：

```bash
cp reproduce/docker-compose.yml reproduce/docker-compose.yml.bak
sed -i 's/NACOS_DISCOVERY_ENABLED: "true"/NACOS_DISCOVERY_ENABLED: "false"/g' reproduce/docker-compose.yml
sed -i 's/KNOWLEDGE_CLIENT_MODE: feign/KNOWLEDGE_CLIENT_MODE: rest/' reproduce/docker-compose.yml
docker-compose -f reproduce/docker-compose.yml --profile nginx up -d --force-recreate

# 恢复最终形态
mv reproduce/docker-compose.yml.bak reproduce/docker-compose.yml
docker-compose -f reproduce/docker-compose.yml --profile nginx down
docker-compose -f reproduce/docker-compose.yml --profile gateway --profile rabbitmq up -d --force-recreate
```

### 4.3 C-4c 验证专用：重建 qa 打开热更新与 MQ 消费端

```bash
QA_SPRING_PROFILES=dev,nacos \
FEEDBACK_CONSUMER_ENABLED=true \
QA_FEEDBACK_MODE=rabbitmq \
MANAGEMENT_ENDPOINTS_WEB_EXPOSURE_INCLUDE=health,info,refresh,metrics,configprops \
MANAGEMENT_ENDPOINT_CONFIGPROPS_ACCESS=read-only \
MANAGEMENT_ENDPOINT_CONFIGPROPS_SHOWVALUES=always \
MANAGEMENT_ENDPOINT_REFRESH_ACCESS=unrestricted \
LOGGING_LEVEL_COM_TANGNURSE_AI_QA_FEEDBACK=debug \
docker-compose -f reproduce/docker-compose.yml --profile gateway --profile rabbitmq up -d --force-recreate qa-service

for i in $(seq 1 40); do
  [ "$(curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1:8082/actuator/health 2>/dev/null || true)" = "200" ] && { echo QA_READY; break; }
  sleep 2
done
```

验证完恢复默认：`docker-compose -f reproduce/docker-compose.yml --profile gateway --profile rabbitmq up -d --force-recreate qa-service`。

---

## 5. 验证清单

在仓库根目录执行，脚本均不依赖任何外部 API Key（未配 DashScope key 时自动走抽取式降级）：

| 脚本 | 阶段 | 前置 | 预期结果 |
|---|---|---|---|
| `verify-nacos-registration.sh` | C-4 | 默认全栈 | 5 服务健康注册 |
| `verify-gateway-routes.sh` | C-4 | 默认全栈 | 3 条 `lb://` 路由转发 |
| `verify-nacos-config-refresh.sh` | C-4c | **需 4.3** | 0.88 → 0.66 零重启 |
| `verify-rabbitmq-feedback.sh` | C-4c | **需 4.3** | 拓扑、投递消费、重复幂等 |
| `verify-feedback-e2e.sh` | C-4c | **需 4.3** | SSE 34~36 delta + done，反馈落库 |
| `verify-feign-fallback.sh` | C-4a | 默认全栈 | 停 knowledge 后降级 HTTP 200 |
| `verify-trace-and-metrics.sh` | C-5 | 默认全栈 | 同一 traceId 命中 qa/knowledge 日志，metrics 200 |
| `verify-resilience-load.sh` | C-6 | 默认全栈 | 40/40 200；限流 `RequestNotPermitted`；熔断闭环 |
| `demo-full-flow.sh` | D | 默认全栈 | 3 分钟全流程演示 |

```bash
bash scripts/verify-nacos-registration.sh
bash scripts/verify-gateway-routes.sh
# C-4c 三项需先执行 4.3，再依次运行
bash scripts/verify-feign-fallback.sh
bash scripts/verify-trace-and-metrics.sh
bash scripts/verify-resilience-load.sh
bash scripts/demo-full-flow.sh                 # 录屏：DEMO_PAUSE=1 bash scripts/demo-full-flow.sh
```

实机基线参考：P50 `0.251s` / P95 `4.149s`、`StopTimeout=40`、JWT 长度 160、SSE 34 delta + done、`CLOSED → OPEN → HALF_OPEN → CLOSED`。详见 [压测与限流熔断报告](../docs/压测与限流熔断报告.md) 与 [C-4 兼容矩阵验证报告](../docs/C-4_兼容矩阵验证报告.md)。

---

## 6. 运维与回退

```bash
# 手工冒烟：登录 → 问答
TOKEN=$(curl -s -X POST http://127.0.0.1:8080/api/v1/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"demo","password":"demo1234"}' | python3 -c "import sys,json;print(json.load(sys.stdin)['token'])")
curl -s -X POST http://127.0.0.1:8080/api/v1/ai/qa/ask -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"question":"早上血糖高能吃粥吗"}'

# 查看状态 / 日志
docker-compose -f reproduce/docker-compose.yml --profile gateway --profile rabbitmq ps
docker logs --tail 100 tanghushi-qa
docker logs --tail 100 tanghushi-gateway

# 单服务重启 / 停止 / 彻底清理
docker-compose -f reproduce/docker-compose.yml restart qa-service
docker-compose -f reproduce/docker-compose.yml --profile gateway --profile rabbitmq down
docker-compose -f reproduce/docker-compose.yml --profile gateway --profile rabbitmq down -v
```

**一键回退开关**
- 网关：`--profile nginx`（静态 upstream 替代 `lb://`）
- 检索客户端：`KNOWLEDGE_CLIENT_MODE=rest`（绕开 OpenFeign / Nacos 服务发现）
- 韧性：`TANGNURSE_OBSERVABILITY_RESILIENCE_ENABLED=false`（关闭限流熔断）
- 配置中心：`optional:nacos:` import + 默认 `dev` profile（无 Nacos 也能启动）

---

## 7. 踩坑速查

1. **Nacos 3.3.1 启动约 60s**：业务抢跑导致注册失败且 `fail-fast=false` 不重试 → 按第 3 节等 readiness；必要时 `docker-compose -f reproduce/docker-compose.yml --profile gateway --profile rabbitmq restart auth-service knowledge-service qa-service meal-service gateway`。
2. **Nacos 3.x 三套鉴权**：`NACOS_AUTH_ENABLE` / `NACOS_AUTH_ADMIN_ENABLE` / `NACOS_AUTH_CONSOLE_ENABLE` 需同时关闭；配置发布走 console API `http://127.0.0.1:9080/v3/console/cs/config`（不带 `/nacos`）。
3. **compose v1 插值**：只认 `${VAR:-default}`，不认 `${VAR:default}`。
4. **默认 Security 401**：`tangnurse.security.enabled=false` 不会关闭 Boot 默认 `SecurityAutoConfiguration`，会把 `/internal/v1/retrieve` 挡成 401 让 Feign 静默降级；项目 compose 已改为 `TANGNURSE_SECURITY_ENABLED=true` 用自身 `SecurityConfiguration` 放行 `/internal/**`。
5. **Boot 4 属性名**：`SPRING_RABBITMQ_HOST`（不是 `hosts`）；发布端开关 `TANGNURSE_AI_QA_FEEDBACK_MODE`（不是 `QA_FEEDBACK_MODE`）；`refresh` 写端点需 `Access=unrestricted`，`configprops` 看值需 `Show=always`。
6. **优雅停机**：`stop_grace_period: 40s` 必须大于 Spring 30s 排空超时，否则 Docker 默认 10s 强杀截断 SSE 与 MQ 消费。
7. **ES 灌库时序**：ES 晚于 knowledge 就绪时 `EsIndexInitializer` 只跑一次且失败仅告警 → `docker restart tanghushi-knowledge` 幂等灌库；`demo-full-flow.sh` 已内置自检自愈。

更多背景与答辩素材见 [架构设计说明](../docs/架构设计说明.md)、[坑与解决](../docs/坑与解决.md)、[面试话术稿](../docs/面试话术稿.md)。
