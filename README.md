# 糖护士 · 微服务拆分工程（C-1 → C-6 + D 产品化交付）

![Java 17](https://img.shields.io/badge/Java-17-ED8B00?logo=openjdk&logoColor=white) ![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1.3-6DB33F?logo=springboot&logoColor=white) ![Spring Cloud](https://img.shields.io/badge/Spring%20Cloud-2025.1.6-6DB33F) ![Nacos](https://img.shields.io/badge/Nacos-3.3.1-4B9FD5) ![Gateway](https://img.shields.io/badge/Gateway-5.0.6-6DB33F) ![Resilience4j](https://img.shields.io/badge/Resilience4j-2.4.0-16A085) ![RabbitMQ](https://img.shields.io/badge/RabbitMQ-FF6600?logo=rabbitmq&logoColor=white) ![Tests](https://img.shields.io/badge/tests-120%2F120-brightgreen) ![Scripts](https://img.shields.io/badge/e2e%20scripts-8%2B1-brightgreen) ![Personal](https://img.shields.io/badge/personal%20project-blue)

**个人独立开发** · 糖尿病健康管理平台 · 基于 Spring Boot 4 + Spring AI Alibaba 的 RAG 智能问答，从单体渐进式演进为 Nacos 注册发现 + Spring Cloud Gateway + OpenFeign + RabbitMQ 微服务架构；**全链路已在 Linux 虚拟机用 Docker Compose 实机跑通并验证**。

![糖护士微服务总体架构](docs/architecture.svg)

| 7 Maven 模块 | 5 可执行服务 | 120 单元测试 | 8 实机验证 + 1 演示脚本 | 5 Nacos 实例 | 3 `lb://` 路由 |
|:---:|:---:|:---:|:---:|:---:|:---:|
| 契约共享 + 5 服务 + 网关 | 8 容器 Compose 编排 | 全绿 | 全绿 | 注册发现 + 配置热更新 | SSE 300s |

> 单体基线（Spring Boot 单体 + 前端）位于兄弟仓库 [tanghushi](https://github.com/Linzr-lly/tanghushi)，两者互不依赖、可分别运行。设计依据见 [微服务改造可行性评估与拆分方案](docs/微服务改造可行性评估与拆分方案.md)。

<details>
<summary><b>目录导航</b></summary>

- [阶段演进 C-1 → D](#阶段演进)
- [模块与端口](#模块)
- [鉴权模型](#鉴权模型b2-1)
- [构建与本地启动](#构建与测试)
- [Docker Compose 部署](#docker-compose含网关)
- [C-4 / C-5 实机验证](#实机验证linux-虚拟机2026-12-22)
- [C-6 压测与限流熔断](#c-6压测与限流熔断)
- [D 产品化交付与演示（含文档索引）](#d产品化交付与演示)

</details>

## 阶段演进

- **C-1**：抽 `common` + 拆 `knowledge-service`，跨服务检索 + 超时降级
- **C-2**：拆 `auth-service` + Nginx 网关，统一入口与鉴权
- **C-3**：新建 `meal-service`，餐食数据从 localStorage 迁到后端
- **C-4a**：Nacos 注册发现 + OpenFeign 替换 `RestClient`，保留 `rest` 双栈回退
- **C-4b**：Spring Cloud Gateway 替换 Nginx 作默认网关，`lb://` 服务名路由 + SSE 300s，Nginx 保留为 profile 一键回退
- **C-4c**：Nacos Config 配置热更新（`@RefreshScope` + `optional:` import）+ RabbitMQ 反馈异步消费端（幂等落库）
- **C-5**：可观测性与稳定性加固——全链路 TraceId 贯穿、actuator metrics、优雅停机
- **C-6**：Resilience4j 限流 + 熔断与实机压测（`CLOSED → OPEN → HALF_OPEN → CLOSED` 闭环）
- **D**：产品化交付——架构图、3 分钟全流程演示脚本、坑与解决、面试话术与简历亮点

> 免责声明：本项目为个人独立开发的技术实践，知识内容仅作学习参考，不构成医疗建议；不作任何诊疗、用药或健康决策依据。

## 模块

| 模块 | 端口 | Nacos 服务名 | 对外 | 职责 |
|---|---|---|---|---|
| `tanghushi-common` | — | — | — | 共享契约：DTO / 异常 / 模型 / `KnowledgeRetriever` / `RrfFusion` / **JWT 校验链** / CORS |
| `tanghushi-auth` | 8081 | `auth-service` | 仅经网关 | 认证：独占 `tb_app_user`、BCrypt 校验、JWT 签发、`/me` |
| `tanghushi-knowledge` | 8083 | `knowledge-service` | 仅经内网 | ES 混合检索（BM25 + kNN + RRF）、embedding、索引灌库；`POST /internal/v1/retrieve` |
| `tanghushi-qa` | 8082 | `qa-service` | 仅经网关 | 闸门编排、回答生成、SSE、会话/反馈；检索走 `RemoteKnowledgeRetriever` |
| `tanghushi-meal` | 8084 | `meal-service` | 仅经网关 | 菜谱目录 + 用户维度的计划/采购/库存整存整取；首次访问播种 |
| `tanghushi-gateway` | 8080 | `gateway-service` | ✅ | C-4b 默认网关：Spring Cloud Gateway 5.x，`lb://` 服务名路由，SSE 300s |
| Nacos | 8848 / 9848 / 9080 | — | 控制台 | 注册中心；dev 用 standalone，`NACOS_DISCOVERY_ENABLED=false` 时可不开 |
| Nginx（备选） | 8080 | — | 回退 | `docker compose --profile nginx` 启用，静态 upstream 路由；与 Gateway 互斥 |

## 鉴权模型（B2-1）

**网关不验 JWT**（Nginx 开源版没有内置校验；Gateway 这版也刻意不加 JWT filter，保持行为一致），JWT 由各服务本地用**共享密钥 `JWT_SECRET`** 校验；auth / qa / meal 必须配同一个值。knowledge 是内网检索服务，`tangnurse.security.enabled=false` 关掉安全链，不对外暴露。

- 登录在 auth（`:8081`），签发 HS256 token；qa 用同一密钥本地验签，无需回调 auth
- 用户身份来自令牌 `uid`，前端自报 `X-User-Id` 一律不信任 → 跨用户读会话 403
- 网关只做路由转发（Gateway 的 `lb://` / Nginx 的 `proxy_pass`），CORS 预检透传给下游 Spring Security 的 `CorsFilter` 处理

## 构建与测试

```bash
mvn test                      # 120 个测试（common 3 + auth 7 + knowledge 19 + qa 79 + meal 5 + gateway 7）
mvn package -DskipTests
```

产出五个可执行 jar：`tanghushi-auth-1.0.0.jar`(53M) / `tanghushi-knowledge-1.0.0.jar`(46M) / `tanghushi-qa-1.0.0.jar`(107M) / `tanghushi-meal-1.0.0.jar`(53M) / `tanghushi-gateway-1.0.0.jar`(70M)。C-4a 引入 Nacos client / OpenFeign / LoadBalancer、C-4b 引入 Gateway + Reactor Netty 后体积增大属正常。

## 本地启动（无 ES / 无 Docker，内存检索）

```bash
# 终端 1：认证
set JWT_SECRET=dev-only-insecure-secret-change-me-please-32bytes
set SERVER_PORT=8081
java -jar tanghushi-auth/target/tanghushi-auth-1.0.0.jar
# 终端 2：检索
set QA_RETRIEVAL_MODE=memory
set SERVER_PORT=8083
java -jar tanghushi-knowledge/target/tanghushi-knowledge-1.0.0.jar
# 终端 3：问答（与 auth 同一 JWT_SECRET）
set JWT_SECRET=dev-only-insecure-secret-change-me-please-32bytes
set KNOWLEDGE_MODE=remote
set KNOWLEDGE_URL=http://127.0.0.1:8083
set SERVER_PORT=8082
java -jar tanghushi-qa/target/tanghushi-qa-1.0.0.jar
# 终端 4：餐食（与 auth 同一 JWT_SECRET）
set JWT_SECRET=dev-only-insecure-secret-change-me-please-32bytes
set SERVER_PORT=8084
java -jar tanghushi-meal/target/tanghushi-meal-1.0.0.jar
```

（Linux/macOS 用 `export VAR=value`。没有 Nginx CLI 时可直接用 8081/8082 验证，网关配置见 `nginx.conf`。）

## 验证（直连，无网关）

```bash
# 1) 三服务健康
curl -s http://127.0.0.1:8081/actuator/health
curl -s http://127.0.0.1:8082/actuator/health
curl -s http://127.0.0.1:8083/actuator/health
curl -s http://127.0.0.1:8084/actuator/health

# 2) 无 token / 篡改 token 都是 401
curl -s -o /dev/null -w "%{http_code}\n" -X POST http://127.0.0.1:8082/api/v1/ai/qa/ask \
  -H 'Content-Type: application/json' -d '{"question":"血糖"}'

# 3) 在 auth 登录，用其 token 访问 qa（关键：验证共享密钥跨服务有效）
TOKEN=$(curl -s -X POST http://127.0.0.1:8081/api/v1/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"demo","password":"demo1234"}' | python3 -c "import sys,json;print(json.load(sys.stdin)['token'])")
curl -s http://127.0.0.1:8081/api/v1/auth/me -H "Authorization: Bearer $TOKEN"
curl -s -X POST http://127.0.0.1:8082/api/v1/ai/qa/ask -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"question":"早上血糖高能吃粥吗"}'

# 4) 餐食：首次访问播种 6 菜谱 / 21 计划 / 39 采购 / 7 库存
curl -s http://127.0.0.1:8084/api/v1/meal/state -H "Authorization: Bearer $TOKEN" \
  | python3 -c "import sys,json;d=json.load(sys.stdin);print(len(d['recipes']),len(d['plan']),len(d['groceries']),len(d['pantry']))"
# 5) 整存整取覆盖（幂等）
curl -s -X PUT http://127.0.0.1:8084/api/v1/meal/plan -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '[{"day":"mon","meal":"breakfast","recipeId":"oats"}]'
```

**降级验证**：停掉 knowledge-service 后再问同一问题，qa 日志出现 `远程检索失败，降级为本地内存检索`，问答仍返回引用与 `answerMode=extractive`，不是 500。

## Docker Compose（含网关）

```bash
mvn package -DskipTests
# 默认网关 = Spring Cloud Gateway（C-4b）
docker compose --profile gateway up -d
# 回退网关 = Nginx（路线 B）：先 down 再起，两者互斥都占 8080
# docker compose --profile nginx up -d
# 唯一入口 http://localhost:8080；ES: 9200；Nacos: 8848/9848/控制台 9080
# auth/qa/knowledge/meal 不映射宿主机端口
curl -s http://localhost:8080/health
# Gateway 专属：查看已加载的 3 条路由
curl -s http://localhost:8080/actuator/gateway/routes
curl -s -X POST http://localhost:8080/api/v1/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"demo","password":"demo1234"}'
```

jar 通过卷挂载进容器，改代码后重新 `mvn package` 再 `docker compose restart`。`JWT_SECRET` 用环境变量注入，compose 给 auth/qa/meal 同一个默认值，生产必须覆盖。

前端在兄弟仓库 `tanghushi` 的 `tangnurse/`：已新增 `src/api/meal.ts`，登录态下首屏从 `/api/v1/meal/state` 拉全量，写操作同步 PUT，失败/未登录保留 localStorage（离线可用）。微服务模式把 `VITE_QA_API_BASE` 配成 `http://localhost:8080`（本仓库网关）；单体基线模式改回 `http://localhost:8081`（无 meal 接口，自动降级本地）。

## C-4a：Nacos 注册 + OpenFeign 检索

**双栈开关**：`KNOWLEDGE_CLIENT_MODE=rest|feign`。

- `rest`（默认，路线 B 基线）：`RestKnowledgeTransport` 用 `RestClient` 直连 `KNOWLEDGE_URL`，不依赖 Nacos。
- `feign`（C-4a）：`FeignKnowledgeTransport` 调 `KnowledgeRetrieverClient`，通过 `knowledge-service` 服务名由 Nacos 解析；connect=2s / read=3s。
- 两种模式共用 `RemoteKnowledgeRetriever` 与同一个 `POST /internal/v1/retrieve` 契约，`QaGuardService` / `QaService` / `RetrievedChunk` 零改动；失败都走本地内存检索 fallback。
- Feign 失败时 `KnowledgeFallbackFactory` 打 warn 日志并委托本地检索，不是 500。
- OpenFeign 5 不再传递 loadbalancer，qa 显式依赖 `spring-cloud-starter-loadbalancer`。

**Nacos 配置**（四个服务共用，`application.yml` 均有默认值）：

| 环境变量 | 默认 | 说明 |
|---|---|---|
| `NACOS_SERVER_ADDR` | `127.0.0.1:8848` | compose 内为 `nacos:8848` |
| `NACOS_DISCOVERY_ENABLED` | `false` | 本地直连不注册；compose 内为 `true` |
| `NACOS_NAMESPACE` | `public` | 自定义命名空间需先在控制台创建 |
| `NACOS_GROUP` | `DEFAULT_GROUP` | 分组 |
| `NACOS_USERNAME` / `NACOS_PASSWORD` | 空 | 生产开启鉴权时填业务账号 |

**compose 实机验证**（本机需有 Docker）：

```bash
mvn package -DskipTests
docker compose up -d
# Nacos 控制台 http://localhost:9080 ，应看到 4 个实例：
# auth-service / qa-service / knowledge-service / meal-service
curl -s 'http://localhost:8848/nacos/v3/client/ns/instance/list?serviceName=knowledge-service'

# 经网关登录并问答，qa 日志应出现“知识检索走远程服务 Feign: knowledge-service”
TOKEN=$(curl -s -X POST http://localhost:8080/api/v1/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"demo","password":"demo1234"}' | python3 -c "import sys,json;print(json.load(sys.stdin)['token'])")
curl -s -X POST http://localhost:8080/api/v1/ai/qa/ask -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"question":"早上血糖高能吃粥吗"}'

# 回退验证：把 qa-service 的 KNOWLEDGE_CLIENT_MODE 改成 rest 后 restart，问答仍正常
```

**B0 兼容门禁已通过**：独立探测工程 `compatibility-probe/`（`mvn -f compatibility-probe/pom.xml test`，4/4 绿）验证了 Boot 4.1.3 + Cloud 2025.1.6 + SCA 2025.1.0.0 + Nacos client 3.1.1 + Spring AI Alibaba 2.0.3.0 可共存。官方矩阵与实测差异见 [C-4 兼容矩阵验证报告](docs/C-4_兼容矩阵验证报告.md)。

## C-4b：Spring Cloud Gateway 替换 Nginx

**新增 `tanghushi-gateway` 模块**（Boot 4.1.3 + Cloud Gateway 5.0.6 WebFlux），作为默认网关；Nginx 保留为 `nginx` profile 一键回退。

- **路由**：`lb://auth-service` / `lb://qa-service` / `lb://meal-service`，服务名由 Nacos 解析；`Path=/api/v1/{auth,ai/qa,meal}/**` 与 Nginx 的 3 条 location 一一对应。
- **保留前缀**：下游 controller 自带 `/api/v1/**`，网关**不加 StripPrefix**（3 条路由 filters 为空），契约零改动。
- **SSE 关键**：`spring.cloud.gateway.server.webflux.httpclient.response-timeout=300s`（对齐 Nginx 的 `proxy_read_timeout 300s`）。WebFlux 天然流式，无需 `proxy_buffering off`。
- **网关不验 JWT**：与 C-2 行为一致，鉴权仍在 auth/qa/meal 本地用 `JWT_SECRET` 校验。
- **自检端点**：`GET /health` 返回 `{"status":"UP","gateway":"spring-cloud-gateway"}`，验证脚本零改动；`/actuator/gateway/routes` 列出已加载路由（需 `management.endpoint.gateway.access: read-only`）。

**Gateway 5.x 与旧版配置差异（踩坑点）**：

| 项 | 旧版（3.x/4.x） | Gateway 5.x（本项目） |
|---|---|---|
| starter | `spring-cloud-starter-gateway` | `spring-cloud-starter-gateway-server-webflux` |
| 配置前缀 | `spring.cloud.gateway.*` | `spring.cloud.gateway.server.webflux.*` |
| WebFlux | starter 自带 | 需显式引 `spring-boot-starter-webflux` |
| LoadBalancer | starter 传递 | 需显式引 `spring-cloud-starter-loadbalancer` |
| actuator endpoint | 默认开 | `defaultAccess=NONE`，需 `management.endpoint.gateway.access: read-only` |
| 测试客户端注入 | `@AutoConfigureWebTestClient` | Boot 4 移除，用 `WebTestClient.bindToServer()` |

**网关切换（互斥，都占 8080）**：

```bash
# 默认：Gateway
docker compose --profile gateway up -d
# 回退：先停再起 Nginx
docker compose --profile gateway down
docker compose --profile nginx up -d
```

**验证（本机无 Docker 时，直接跑 jar）**：

```bash
SERVER_PORT=18080 NACOS_DISCOVERY_ENABLED=false \
  java -jar tanghushi-gateway/target/tanghushi-gateway-1.0.0.jar
curl -s http://127.0.0.1:18080/health
# {"status":"UP","gateway":"spring-cloud-gateway"}
curl -s http://127.0.0.1:18080/actuator/gateway/routes
# 3 条：auth-service / qa-service / meal-service，uri=lb://xxx
```

## C-4c：配置热更新 + 反馈消费端

**Nacos Config（默认关闭，可插拔）**

- `qa` 引入 `spring-cloud-starter-alibaba-nacos-config`；主 `application.yml` 设 `spring.cloud.nacos.config.import-check.enabled=false`，保证无 Nacos 时 101 基础测试零影响
- 仅 `nacos` profile（`application-nacos.yml`）用 `spring.config.import=optional:nacos:...` 加载 `tanghushi-common.yaml` + `qa-service-{profile}.yaml`；`optional:` 保证配置中心不可达不阻断启动
- `@RefreshScope` 的 `DynamicQaProperties`（置信度阈值、引用强校验开关）随 `POST /actuator/refresh` 热更新；敏感值（`JWT_SECRET` / `DASHSCOPE_API_KEY`）仍走环境变量，不进 Nacos 明文
- 启动方式：`SPRING_PROFILES_ACTIVE=dev,nacos java -jar ...`（需先有 Nacos）

```bash
# 修改 Nacos 配置后，无需重启：
curl -X POST http://localhost:8082/actuator/refresh    # 直连 qa
# 或经网关：curl -X POST http://localhost:8080/api/v1/ai/qa/actuator/refresh（需网关放行该路径）
```

**RabbitMQ 反馈消费端（默认关闭，可插拔）**

- 发布端沿用 C-1 的 `RabbitFeedbackPublisher`（`feedback.mode=rabbitmq`），topic 交换机 `qa.exchange` / 路由键 `qa.feedback.{userId}`
- 新增消费端 `FeedbackConsumer`：`@RabbitListener` 监听 `qa.feedback.stat.queue`（`qa.feedback.#`），解析 JSON → `FeedbackEvent` → 幂等落 `tb_feedback_stat`
- 幂等键 `(message_id, user_id)`：唯一索引 + `INSERT ... WHERE NOT EXISTS`，H2/MySQL 兼容；重复投递不产生重复记录
- `feedback.consumer-enabled=${FEEDBACK_CONSUMER_ENABLED:false}` 默认关闭；发布与消费独立开关，便于把统计端单独部署
- 拓扑声明与消费者均 `@ConditionalOnProperty`，关闭时连队列都不声明，不连 RabbitMQ 也能启动

```bash
# 同时开启发布 + 消费（需 RabbitMQ）：
FEEDBACK_CONSUMER_ENABLED=true \
  -Dspring...feedback.mode=rabbitmq \
  java -jar tanghushi-qa/target/tanghushi-qa-1.0.0.jar
# 验证：管理后台 http://localhost:15672 看 qa.exchange 消息轨迹；重复投递同一 messageId+userId，tb_feedback_stat 仍只有一条
```

**C-4c 踩坑记录**

- SCA 2025.1.0.0 的 config 模块改名为 `spring-alibaba-nacos-config`（starter 仍是 `spring-cloud-starter-alibaba-nacos-config`），旧的 `spring-cloud-alibaba-nacos-config` 坐标不存在
- Spring Cloud Commons 5.x 的 `ConfigDataMissingEnvironmentPostProcessor` 强制要求 `spring.config.import`；引了 nacos-config starter 却不配 import 会直接启动失败 → 必须设 `spring.cloud.nacos.config.import-check.enabled=false`
- `RefreshScope` 5.x 的 `refresh(String)` 对 `@ConfigurationProperties` bean 的 `scopedTarget` 名不命中；测试改用 `contextRefresher.refresh()` / `refreshAll()` 验证链路

## 实机验证（Linux 虚拟机，2026-12-22）

在装有 Docker / docker-compose v1 的 Linux 虚拟机上完成 C-4 全链路实机验证。`scripts/` 下 6 个脚本全部通过（探针地址默认 `127.0.0.1`，需在虚拟机本机执行）：

| 脚本 | 验证内容 | 结果 |
|---|---|---|
| `verify-nacos-registration.sh` | 5 个服务注册到 Nacos 3.x 且有健康实例 | ✅ |
| `verify-gateway-routes.sh` | `lb://` 路由加载 + auth/meal/qa 三条转发 | ✅ |
| `verify-nacos-config-refresh.sh` | 发布配置 → 自动推送 / `refresh` → `DynamicQaProperties` 0.88 → 0.66 | ✅ |
| `verify-rabbitmq-feedback.sh` | MQ 拓扑、投递消费、重复投递幂等 | ✅ |
| `verify-feedback-e2e.sh` | Gateway SSE → `/ask` → `/feedback` → RabbitMQ → 幂等落库 | ✅ |
| `verify-feign-fallback.sh` | 停 knowledge-service 后 OpenFeign 降级，服务仍可用 | ✅ |

```bash
docker-compose --profile gateway --profile rabbitmq up -d
bash scripts/verify-nacos-registration.sh
bash scripts/verify-gateway-routes.sh
# ... 其余脚本按需执行，验证用的环境变量见脚本头部注释
```

**实机结论**：Nacos 注册 5/5；Gateway 三条 `lb://` 路由均转发到 Nacos 实例；配置热更新自动感知 0.88、`refresh` 后 0.66，无需重启；SSE 返回 36 个 delta + 1 个完整 done 对象；反馈全链路 `publish/ack` 同步增长、队列无堆积、日志命中「反馈事件重复投递已忽略」；停实例后 `answerMode=fallback`、HTTP 200，未把 500 抛给前端。qa 未配 DashScope key 时自动走抽取式降级，因此整条链路不依赖任何外部 API key。

**实机踩坑（Boot 4 / Nacos 3.x / compose v1）**

- Nacos 3.x 三套独立鉴权：`NACOS_AUTH_ENABLE`（Client）、`NACOS_AUTH_ADMIN_ENABLE`（Admin）、`NACOS_AUTH_CONSOLE_ENABLE`（Console）默认均为 true；只关第一个会让 console API 报 `access denied`
- Console 独立部署、context path 为 `/`，发布配置是 `POST /v3/console/cs/config`（不带 `/nacos`）；8848 的客户端 API 在 3.X 不再兼容 v1/v2，且**不提供**配置发布接口，发布必须走 Console/Admin API
- docker-compose v1 只认 `${VAR:-default}`，不认 `${VAR:default}`
- Boot 4 `Access` 枚举为 `none/read-only/unrestricted`，`refresh` 是写操作必须 `unrestricted`；`Show` 枚举 `never/when-authorized/always`，`configprops` 默认脱敏成 `******`
- bash 双引号里的 `\n` 是字面两字符，Nacos 会存成非法 YAML（snakeyaml 报 `mapping values are not allowed here`），配置内容改用单行 flow YAML
- Boot 4 `RabbitProperties` 只有 `host/port/addresses`，没有 `hosts`；`SPRING_RABBITMQ_HOSTS` 会静默回退到 `localhost:5672`
- `tangnurse.security.enabled=false` 不会关闭 Boot 默认 `SecurityAutoConfiguration`，会生成随机 Basic 密码把 `/internal/**` 挡成 401；改用项目 `SecurityConfiguration`（`/internal/**` permitAll）后 Feign 远程检索才真正生效
- `QA_FEEDBACK_MODE` 是 application.yml 的占位符名，不是标准属性名；发布端开关要用 `TANGNURSE_AI_QA_FEEDBACK_MODE` 才能绑定成功

## C-5：可观测性与稳定性加固

**全链路 TraceId（轻量 header 方案，不引 Tracing 中间件）**

- Gateway 入口过滤器 `TraceIdGlobalFilter`（WebFlux `WebFilter`，`Ordered.HIGHEST_PRECEDENCE`）：请求无 `X-Trace-Id` 则生成 32 位无横线 UUID，有则原样透传；同时写入下游请求头与响应头，调用方可拿同一 ID 检索日志。**必须用 `WebFilter` 而非 Gateway `GlobalFilter`**：后者只在匹配 `lb://` 路由的请求上执行，网关自身的 `/health`、`/actuator/**` 会漏掉 traceId；且 Spring 7 中 `WebFilter`/`WebFilterChain` 在 `org.springframework.web.server.*`（不在 `org.springframework.web.filter.*`）。
- 下游 Servlet 服务在 common 模块共享 `TraceIdFilter`：读取 `X-Trace-Id`（无则自建）写入 SLF4J MDC，`finally` 清理避免线程池串号；日志 pattern 配 `level: "%5p [traceId=%X{traceId:-}]"`。
- qa 侧 `TraceIdFeignInterceptor` 把 MDC 中的 traceId 写回 Feign 请求头，使 `qa → knowledge-service` 的远程检索共享同一 ID。
- WebFlux 网关不写 MDC（Reactor 上下文切换易丢），MDC 只落在 Servlet 服务；`tangnurse.observability.trace-enabled=false` 可一键关闭整条链。
- 链路：`调用方 → Gateway 生成/透传 → qa MDC → Feign 头 → knowledge MDC`，四个服务的日志用同一 traceId 串起。

**指标与健康检查**

- 各服务 actuator exposure 加 `metrics`（`GET /actuator/metrics`、`/actuator/metrics/{name}`），Gateway 另保留 `gateway` 端点。

**稳定性：优雅停机**

- 所有服务 `server.shutdown=graceful` + `spring.lifecycle.timeout-per-shutdown-phase=${SHUTDOWN_TIMEOUT:30s}`；compose 对五个 Java 服务设 `stop_grace_period: 40s`（Docker 默认 10s 会早于 Spring 30s 强杀）；停止时先摘流量、等在途请求（含 SSE 长流）排空再关容器，配合 RabbitMQ 消费端避免「处理到一半被 kill」。

```bash
# 实机验证（Linux 虚拟机，服务栈按 C-4 起好后；等 Nacos 5 服务注册完成再跑）
bash scripts/verify-trace-and-metrics.sh
# 覆盖：Gateway 生成 32 位 traceId / 调用方 header 透传 / qa 收到同一 ID /
#       qa + knowledge 业务日志命中同一 traceId / Gateway 与 qa metrics 端点 / 日志 pattern
```

**实机结论（2026-12-23，Linux 虚拟机）**：脚本全绿。Gateway `/health` 生成 32 位 traceId；调用方自定义 header 原样透传；问答响应头回写同一 ID；qa 业务日志 `问答完成 traceId=...` 与 knowledge 业务日志 `远程检索完成 traceId=...` 命中同一 ID，证明 Feign 跨服务透传真实生效；`/actuator/metrics` 在 Gateway 与 qa 均返回 JVM/HTTP 指标；`StopTimeout=40` 生效。回跑 C-4 六个脚本无回归。

**测试**：`mvn test` 120/120（common 3 + auth 7 + knowledge 19 + qa 79 + meal 5 + gateway 7）。

## C-6：压测与限流熔断

基于 **Resilience4j 2.4.0（`resilience4j-spring-boot4`）** 在 `RemoteKnowledgeRetriever` 外层叠加限流 + 熔断；`KnowledgeFallbackFactory` 改为抛不可用信号，由熔断状态机统计真实失败，最终统一降级到本地内存检索（业务侧仍 HTTP 200）。

- 熔断实例 `knowledgeretrieval`：滑动窗口 10 / 最小调用 5 / 失败率 50% / OPEN 15s / 半开探针 3；限流 40 次/1s（不阻塞，超限直接降级）。
- 可观测：`/actuator/circuitbreakers`、`/actuator/ratelimiters` 与 `resilience4j.*` 指标；总开关 `TANGNURSE_OBSERVABILITY_RESILIENCE_ENABLED=false` 一键回退 C-5 行为。

```bash
bash scripts/verify-resilience-load.sh
# 实机结果：基线 40/40 HTTP 200（P50=0.251s / P95=4.149s / ~1.6 req/s），
# 限流 2/s 并发 10 → 8 次 RequestNotPermitted 全部降级 200，
# 停 knowledge → OPEN（notPermittedCalls=3）→ 恢复后 HALF_OPEN → CLOSED
```

详见 [压测与限流熔断报告](docs/压测与限流熔断报告.md)。

## D：产品化交付与演示

> 总体架构图见文首；另有 [演进路线](docs/evolution.svg) 与 [问答全链路时序](docs/ask-flow.svg)。

```bash
# 3 分钟全流程演示（Linux 虚拟机，服务栈起好后；自动自检并自愈 ES 灌库）
bash scripts/demo-full-flow.sh
# DEMO_PAUSE=1 bash scripts/demo-full-flow.sh   # 每段停 2s，便于录屏讲解
```

实机跑通（2026-12-23）：5 服务注册 → 登录 JWT 160 → 网关生成 32 位 traceId → RAG SSE 34 delta + 1 done（ES 15 条片段、检索 chunks=4、无 DashScope Key 走抽取式降级）→ 同一 traceId 命中 qa 与 knowledge 业务日志 → 反馈 200 → Gateway/qa metrics 200 → `StopTimeout=40`。

| 交付物 | 用途 |
|---|---|
| [架构设计说明](docs/架构设计说明.md) + [总体架构](docs/architecture.svg) / [演进路线](docs/evolution.svg) / [问答时序](docs/ask-flow.svg) | 答辩与开发同步的系统全景 |
| [全流程演示脚本](docs/全流程演示脚本.md) + `scripts/demo-full-flow.sh` | 3 分钟录屏分镜、讲解词与一键演示 |
| [坑与解决](docs/坑与解决.md) | 5 个真实分布式问题：现象 / 定位 / 根因 / 修复 / 方法论 |
| [面试话术稿](docs/面试话术稿.md) | 3 段核心话术 + 3 条 STAR 项目描述 + 高频追问速答 |
| [简历技术亮点](docs/简历技术亮点.md) | 可直接粘贴的简历条目与量化数据 |
| [C-5 实机验证变更说明](docs/C-5_实机验证变更说明.md) | 同步给开发的修复清单、升级步骤与回滚指引 |
| [压测与限流熔断报告](docs/压测与限流熔断报告.md) | C-6 Resilience4j 改造、实机量化数据与踩坑记录 |
| [分阶段操作手册](docs/分阶段操作手册.md) | C-1 → C-6 → D 逐步实操：每阶段目标、命令、验收标准与回退 |
| [从零复刻命令清单](docs/从零复刻命令清单.md) | 环境准备、镜像拉取、启动顺序、各阶段开关与 9 个验证脚本一键清单 |
| [从零复刻指南](reproduce/README.md) | 独立复刻目录入口，配套 `reproduce/docker-compose.yml` 可直接运行 |
