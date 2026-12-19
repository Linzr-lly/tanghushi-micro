# 糖护士 · 微服务拆分工程（路线 B，C-1 → C-3）

个人独立开发项目。本仓库是微服务端，单体基线（Spring Boot 单体 + 前端）在兄弟仓库 [tanghushi](https://github.com/Linzr-lly/tanghushi)，两者互不依赖、可分别运行。设计依据见 [微服务改造可行性评估与拆分方案](docs/微服务改造可行性评估与拆分方案.md)。

- **C-1**：抽 `common` + 拆 `knowledge-service`，跨服务检索 + 超时降级
- **C-2**：拆 `auth-service` + Nginx 网关，统一入口与鉴权
- **C-3**：新建 `meal-service`，餐食数据从 localStorage 迁到后端（当前阶段）

> 免责声明：本项目为个人独立开发的技术实践，知识内容仅作学习参考，不构成医疗建议；不作任何诊疗、用药或健康决策依据。

## 模块

| 模块 | 端口 | 对外 | 职责 |
|---|---|---|---|
| `tanghushi-common` | — | — | 共享契约：DTO / 异常 / 模型 / `KnowledgeRetriever` / `RrfFusion` / **JWT 校验链** / CORS |
| `tanghushi-auth` | 8081 | 仅经网关 | 认证：独占 `tb_app_user`、BCrypt 校验、JWT 签发、`/me` |
| `tanghushi-knowledge` | 8083 | 仅经内网 | ES 混合检索（BM25 + kNN + RRF）、embedding、索引灌库；`POST /internal/v1/retrieve` |
| `tanghushi-qa` | 8082 | 仅经网关 | 闸门编排、回答生成、SSE、会话/反馈；检索走 `RemoteKnowledgeRetriever` |
| `tanghushi-meal` | 8084 | 仅经网关 | 菜谱目录 + 用户维度的计划/采购/库存整存整取；首次访问播种 |
| Nginx | 8080 | ✅ | 唯一入口：`/api/v1/auth/**` → auth，`/api/v1/ai/qa/**` → qa，`/api/v1/meal/**` → meal |

## 鉴权模型（B2-1）

**Nginx 开源版没有内置 JWT 校验**，所以这里网关只做路由，JWT 由各服务本地用**共享密钥 `JWT_SECRET`** 校验；auth / qa / meal 必须配同一个值。knowledge 是内网检索服务，`tangnurse.security.enabled=false` 关掉安全链，不对外暴露。

- 登录在 auth（`:8081`），签发 HS256 token；qa 用同一密钥本地验签，无需回调 auth
- 用户身份来自令牌 `uid`，前端自报 `X-User-Id` 一律不信任 → 跨用户读会话 403
- Nginx 只 `proxy_pass`，CORS 预检透传给下游 Spring Security 的 `CorsFilter` 处理

## 构建与测试

```bash
mvn test                      # 95 个测试（auth 7 + knowledge 19 + qa 64 + meal 5）
mvn package -DskipTests
```

产出四个可执行 jar：`tanghushi-auth-1.0.0.jar`(34M) / `tanghushi-knowledge-1.0.0.jar`(27M) / `tanghushi-qa-1.0.0.jar`(76M) / `tanghushi-meal-1.0.0.jar`(34M)。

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
docker compose up -d
# 唯一入口 http://localhost:8080；ES: 9200；auth/qa/knowledge/meal 不映射宿主机端口
curl -s http://localhost:8080/health
curl -s -X POST http://localhost:8080/api/v1/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"demo","password":"demo1234"}'
```

jar 通过卷挂载进容器，改代码后重新 `mvn package` 再 `docker compose restart`。`JWT_SECRET` 用环境变量注入，compose 给 auth/qa/meal 同一个默认值，生产必须覆盖。

前端在兄弟仓库 `tanghushi` 的 `tangnurse/`：已新增 `src/api/meal.ts`，登录态下首屏从 `/api/v1/meal/state` 拉全量，写操作同步 PUT，失败/未登录保留 localStorage（离线可用）。微服务模式把 `VITE_QA_API_BASE` 配成 `http://localhost:8080`（本仓库网关）；单体基线模式改回 `http://localhost:8081`（无 meal 接口，自动降级本地）。

## 与 C-4 的关系

C-1/C-2/C-3 只用 `RestClient` 直连（`KNOWLEDGE_URL`），**不引入 Nacos/Feign**。C-4 会把 `RemoteKnowledgeRetriever` 的实现换成 OpenFeign 客户端，服务端契约 `/internal/v1/retrieve` 与 DTO 不变，`QaGuardService` / `QaService` 无需改动；网关从 Nginx 换成 Spring Cloud Gateway 时，路由与 SSE 超时参数需平移。
