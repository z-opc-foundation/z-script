# z-script

> L3 中间件 · 多 DSL 脚本平台 + Mock 平台 · Spring Boot Starter 一行内嵌 · 自带 Web 控制台

一件事：**把「脚本」和「Mock」当成平台能力对外提供**。脚本侧负责沙箱执行（ZLANG / Groovy / Lua / SQL）、
版本与灰度、标签、配额、调用审计；Mock 侧负责端点、环境、场景状态机、用例、录制回放、curl / OpenAPI 导入与故障注入。
脚本上线后可直接暴露为 HTTP 端点，也能注册成 MCP Tool。对外一律 `app + AK`（`X-Api-Key`），不挂 4A / SSO，
控制台与被调用方走同一套凭证、同一个端口。

---

## 📋 基本信息

| 字段 | 值 |
|------|-----|
| **仓库** | `z-script`（聚合 pom，`<packaging>pom</packaging>`） |
| **Maven 坐标** | `io.github.yuku123:z-script:${revision}`；库件 `z-script-core` / `-engine` / `-web` / `-scene` / `-scene-http` |
| **当前版本** | `1.0.3`（根 POM `<revision>`，CI-friendly versions + flatten-maven-plugin `flattenMode=oss`） |
| **父项目** | `io.github.yuku123:z-boot-parent:1.2.6`（`<relativePath/>` 留空，parent 在 repo1 不在磁盘）；父链自带第三方地板与兄弟仓权威表（其中 `z-script.version=1.0.3`、`z-util.version=1.0.14`） |
| **Maven Central** | **已发布**：上述 6 个库坐标的 `1.0.0` 与 `1.0.1` 从 repo1 回读全部 200（`io.github.yuku123/<artifactId>/<version>/…-<version>.pom`）。唯一例外是应用包：`z-script-admin:1.0.0` = 200（历史漏发，`central-publishing` 插件不认 `maven.deploy.skip`），`1.0.1` = 404 —— 已在 `central` profile 用 `excludeArtifacts` 挡住 |
| **默认端口** | `8086`（`SERVER_PORT` 可覆盖）· `server.servlet.context-path: /script` |
| **运行口径** | Java 17（父链 `maven.compiler.source/target=17`，class major 61）· Spring Boot 3.3.13 |
| **最近更新** | 2026-09-30 |

> 孵化初期这批库确实还没上 Central；现在的实测结论是「已发布」，且 admin 的漏发已收口。
> 编译建议 JDK 17、运行 JDK 8（见 [`_doc/002_deploy/01-deploy-runbook.md`](_doc/002_deploy/01-deploy-runbook.md)）；
> CI [`publish-central.yml`](.github/workflows/publish-central.yml) 走 temurin 8：先校验标签版本形状、探一次
> repo1 占位，再 `mvn -B test -Drevision=<tag>` 跑测试（本仓没有 ci.yml，这份 publish 是唯一 CI —— 实测 43 项：
> engine 22 + scene-http 21），最后 `mvn -B -ntp deploy -Pcentral -DskipTests -Drevision=<tag>`。
> 签名口令不进命令行 argv（走 setup-java 写的 `gpg.passphraseEnvName`）。

---

## 🎯 能力清单

每一条都对应到仓里真实的类或端点（`z-script-web` 下实测 22 个 Controller，`z-script-scene-http` 再加 1 个，共 23 个）：

| 能力 | 入口 | 说明 |
|------|------|------|
| 脚本 CRUD / 执行 / 上下线 | `ScriptController` `/api/script` | `list` `byCode` `run` `publish` `unpublish` `import-curl` `import-openapi` `import` `export` `copy` |
| 版本与灰度 | `ScriptVersionController` `/api/script/version` | `publish` `list/{scriptId}` `canary` `promote` `offline` |
| 标签 | `ScriptTagController` `/api/script/tag` | `create` `bind` `unbind` `of-script/{scriptId}` |
| 已上线脚本对外调用 | `ScriptHttpDispatchController` `/api/script-run/{scriptCode}/**`（推荐）、`ScriptRunController` `/run/{scriptCode}`（历史入口） | 按 `exposeAs ∈ {HTTP, BOTH}` 放行，路由键是 `scriptCode`，`http_path` 只作展示 |
| 多文件工程工作台 | `ProjectEngine` + `ProjectController` | 消费 z-util `ZProjectLoader`（类 classloader）加载多文件 `.zs`/`.zlang` 工程：`import`/`export` 模块语义、`path#function` 多入口、目录树/函数/依赖图分析、`SandboxExecutor` 墙钟超时 + 步数预算、日志脚本行号归属、结构化诊断；前端 `z-script-suit` 提供 IDEA 风格工程 IDE（`/z-script/ide`，工程树/标签页/高亮编辑器/运行入口/输出与问题面板） |
| 多 DSL 沙箱执行 | `ScriptEngine` + `engine/sandbox/` | 只认 `ZLANG \| GROOVY \| LUA \| SQL \| MOCK \| API_BRIDGE` 六种，其它抛 `Unsupported DSL type`；`ZLangSandbox` 为薄适配层，沙箱/能力门禁/诊断/manifest 统一由 z-util-expr-zlang 公共库提供（`ZLangSandbox`/`ZLangManifest`/`ZLangDiagnostics`）；`GroovySandbox`（`SandboxPolicy` 白名单 + 超时） |
| 脚本 → MCP Tool | `ScriptMcpAdapter` | `publish` 时发事件注册；开关 `z.script.mcp-bridge.enabled`（默认 true）；宿主没有 `McpRegistry` 时打日志跳过、不监听端口 |
| Mock 管理面 | `MockPlatformController` `/api/mock-platform` | 端点 / 环境 / 场景 / 用例 CRUD + `/stats` + `scenarios/reset`、`scenarios/instances` |
| Mock 分发 | `MockDispatchController` `/api/mock/**`、`/api/mock/{envCode}/**` | 按 path 命中，`X-Mock-Env` 选环境；`MockEndpointController` 提供端点增删改查 |
| 场景状态机 / 断言 / 故障注入 | `ScenarioStateMachine`、`AssertionEngine`、`FaultInjectionEngine`、`RequestMatcherEngine`、`MockTemplateEngine` | `@pick` / `@datetime` 之类模板渲染 + 命中匹配 + 注入 |
| 录制与回放 | `MockRecordingController` `/api/mock-platform/recordings` | `start` `stop` `list` `byCode` `requests` `export` `import` `playback` `compare` `mocks` |
| 请求日志 / 用例批跑 | `MockRequestLogController`、`MockTestCaseRunnerController`（`/run`、`/run-batch`） | `RecorderEngine` / `PlaybackEngine` 落引擎层 |
| curl / OpenAPI 导入 | `MockCurlController`（`parse` `run` `import-as-case` `import-as-endpoint` `export`）、`MockOpenApiController`（`parse` `import-batch` `sample`） | 转成 `API_BRIDGE` 定义后由 `DynamicApiExecutor` + `ApiBridgeDefinition` 执行 |
| 应用与 API Key | `AppController` `/api/script/app`、`ApiKeyController` `/api/script/api-key` | 权限模型以**应用**为中心，见下一节 |
| 配额 / 重试熔断 | `QuotaController`、`RetryPolicyController` | 默认 60/分、10000/天（`QuotaServiceImpl` 初始化值），超限 429 带 `Retry-After` |
| 调用审计 | `InvokeLogController` + `InvokeLogCleanController` + `InvokeLogCleanupJob` | 异步落 `z_script_invoke_log`；清理保留 `zscript.invoke-log.retention-days`（默认 90 天），cron 默认 `0 0 3 * * ?` |
| HTTP 多步链路编排 | `HttpChainController` `/api/scene-http/chain/execute`、`/chain/preview` | `HttpChainExecutor` + `VariableReplacer`，支持 mock 响应注入与 `stopOnFail` |

---

## 🔐 鉴权模型：app + AK，且以「应用」为中心

`ZScriptWebMvcConfig` 是**默认拒绝**：`addPathPatterns("/api/**", "/run/**")`，唯一 exclude 是
`/api/script/api-key`（POST，签发第一把 Key 的引导端点 —— 此刻调用方手上还没有 Key）。
`/run/**` 必须点名，因为 `ScriptRunController` 不在 `/api` 前缀下，漏点名等于开一条免鉴权的脚本执行门。

权限挂在**应用**上，Key 只是应用的凭证：

- `z_script_api_key.app_id → z_script_app`；一个应用可签发多把 Key，随时 `/{id}/reset-secret` 重置；
  签 Key 时应用不存在会引导创建（`AppService.findOrCreate`），scope 取请求里的值。
- 应用带 `scope`（`ALL` / `SPECIFIC` / `READ_ONLY`）与 `allowed_scripts`（scriptCode 的 JSON 数组），
  经 `POST /api/script/app/scripts?appCode=` 配置；`Key` 自身的 `scope` / `allowed_scripts` 两列只作存量库回退。
- `ApiKeyAuthInterceptor` 校验链（任一步失败立即返回并写 errorCode）：
  Key 存在 → 启用 → 未过期 → IP 白名单（支持 CIDR）→ **应用状态 + 应用 scope** → 配额 → 可选 HMAC 签名 → 上下文注入 → 异步审计。
  错误码：`MISSING_API_KEY` / `INVALID_API_KEY` / `API_KEY_DISABLED` / `API_KEY_EXPIRED`（401）、
  `IP_NOT_ALLOWED` / `APP_DISABLED` / `SCOPE_NOT_ALLOWED`（403）、`QUOTA_EXCEEDED`（429）、`INVALID_SIGNATURE`（401）。
- apiKey 前缀实测 `zsk_live_`；`secret` 明文只在创建/重置时返回一次，库里存哈希。
- **禁用应用 = 名下所有 Key 一并 403 `APP_DISABLED`**；删应用时名下还有 Key 会被拒绝。
- 已知边界（如实记录）：scriptCode 从 URI 解析，管理面端点解析不出 → `SPECIFIC` 的应用调不到 `list`/`publish`，
  控制台用的应用应保持 `ALL`；`READ_ONLY` 目前是空实现（与 `ALL` 等价）；
  HMAC 签名只对 GET / 无体请求可靠（`ApiKeyAuthInterceptor.readBody()` 直读 input stream，
  javadoc 引用的 `ContentCachingRequestWrapperFilter` 实测**类不存在**，见 [`_doc/006_release/01-audit-incubation-1.0.0.md`](_doc/006_release/01-audit-incubation-1.0.0.md) WARN-004）。
- 整体关掉鉴权只留了一个开关，且是 **JVM system property**：`-Dz.script.api-key.enabled=false`（仅本机排障，生产禁用）。

---

## 🏗️ 项目结构

```
z-script/
├── pom.xml                     # 聚合 POM：parent z-boot-parent:1.2.6，<revision>=1.0.3 统一版本
├── z-script-core/              # 领域层：18 张表的实体 + MyBatis-Plus Mapper + Service（App/ApiKey/Script/Version/Tag/Quota/InvokeLog/Mock*/Project）
├── z-script-engine/            # 引擎层：ScriptEngine + sandbox/{El,Groovy}Sandbox、MockEngine、Assertion、Recorder/Playback、FaultInjection、ScriptMcpAdapter
├── z-script-web/               # Starter 层：22 个 Controller + ApiKeyAuthInterceptor + 自动装配（spring.factories）
├── z-script-scene/             # 聚合 pom
│   └── z-script-scene-http/    # HTTP 链路编排：HttpChainExecutor + /api/scene-http
├── z-script-admin/             # 可执行单体（内嵌 SPA，exec classifier）；留 reactor 但 maven.deploy.skip=true
├── _frontend/                  # 两层 npm 工程：SPA + 纯 props 组件库（不进 Maven reactor）
├── deploy/                     # 三种部署模式 + k8s + Makefile
└── _doc/                       # 文档，见文末「文档目录」
```

依赖方向只允许向下：`admin → web → engine → core`，`scene-http → engine`。
`z-script-admin` 享受统一构建但不发布（架构规范原则 15：可运行应用不上中央仓库），
产物只作 Docker 镜像来源或本地 `java -jar` 演示。

---

## 🔧 技术栈（全部取自实测 POM / 产物 jar）

| 层级 | 技术 |
|------|------|
| 语言 / 运行时 | Java 17（父链 `java.version=17`，产物 class major 61） |
| 框架 | Spring Boot 2.7.18（由父链 `z-boot-parent:1.2.6` 自带的第三方地板供给） |
| 兄弟仓权威 | `z-boot-parent` 的兄弟仓权威表（本仓 `z-script-web` 直接引 `z-boot-web-starter` / `z-boot-datasource-starter`） |
| 工具 | `z-util-core` / `z-util-http` / `z-util-parser-json` / `z-util-expr-{zlang,sql,js}`（另含 `z-util-dsl-kernel`）— 实测解析到 `1.2.23` |
| 持久层 | MyBatis-Plus 3.5.7 + mybatis 3.5.16 + Druid 1.2.23（均由地板传递，本仓不钉版本） |
| 数据库 | MySQL 8（`mysql-connector-j` 8.4.0） |
| 脚本引擎 | Groovy 3.0.9、luaj-jse 3.0.1、ZLang（z-util-expr-zlang，自研表达式/脚本引擎）；`API_BRIDGE` 走 `DynamicApiExecutor` |
| 接口文档 | 由 z-meta 自研 OpenAPI 提供（`@Biz*` 注解 + `z-meta-openapi`，端点 `/api/meta/openapi.json` 与 `/api/meta/openapi-ui/`），不再依赖 swagger-annotations/Knife4j/springdoc |
| 测试 | JUnit 5.11.4 + platform 1.11.4 + surefire 3.5.4 —— 本仓刻意钉死（父链供 5.9.3 / 2.22.2，混旧 platform 会让 surefire 在 forked JVM 抛 `NoSuchMethodError`） |
| 前端 | React 18 + antd 5 + Vite 5（`_frontend/`，独立 npm 工程）；构建期 `frontend-maven-plugin` 1.15.0 自装 node `v18.17.0` / npm `9.6.7` |
| 构建 / 发布 | Maven（flatten `oss` 模式 + `central` profile：source/javadoc/GPG/central-publishing 0.7.0）· Docker / k8s |

---

## 🚀 快速开始

### 编译 + 打包（含控制台前端）

```bash
# 有 node 环境时由 frontend-maven-plugin 自己装 node，无需本机预装
mvn -pl z-script-admin -am package              # 产物 z-script-admin/target/z-script-admin-1.0.3-exec.jar
mvn -pl z-script-admin -am package -Dfrontend.skip=true   # 只发库/CI：跳过前端，jar 能出但 /script/ 404
```

第三方版本一律由 `z-boot-parent:1.2.6` 供给（第三方地板与兄弟仓权威表均已并入 parent 自身），
模块 POM 里不应再出现字面版本钉；报找不到版本时先确认能解析到 `io.github.yuku123:z-boot-parent:1.2.6`。

### 建库

```bash
mysql -h127.0.0.1 -P3306 -uroot -e "CREATE DATABASE IF NOT EXISTS z_script CHARACTER SET utf8mb4"
mysql -h127.0.0.1 -P3306 -uroot z_script < _doc/002_deploy/init.sql   # 幂等：18 张表 + 3 条演示 seed（hello_world 脚本 / default Mock 环境 / 一个 Mock 端点）+ 由存量 Key 回填 z_script_app；不预置任何 Key
```

### 起服务

```bash
java -jar z-script-admin/target/z-script-admin-1.0.3-exec.jar \
    --z.base.db.script.host=127.0.0.1 --z.base.db.script.username=root
# 控制台 http://localhost:8086/script/ · 自研 OpenAPI UI /script/api/meta/openapi-ui/ · /script/api/meta/openapi.json
```

没有 MySQL 时先用 compose 起个试用库：`cd deploy && docker compose --profile with-db up -d`（库落在 `127.0.0.1:13306`，自动跑 init.sql），
再用 `Z_BASE_DB_SCRIPT_PORT=13306` 指过去。profile 只有 `dev`：把 `com.zifang.z.script` 日志开到 DEBUG，**鉴权不放宽**。

### 数据源配置（键名容易踩坑）

走 z-boot-datasource-starter 的 **module 键**，即 `z.base.db.script.*`，由 `ScriptMyBatisConfig#buildDataSource` 装配
（`dataSourceScript` + `sqlSessionFactoryScript`，并 exclude 掉 `MybatisPlusAutoConfiguration`）。
**写成 `spring.datasource.script.*` 不报错，会静默回落到 `localhost/root/空密码/z_script`**，是孵化期最难查的一类故障。

| 环境变量 | 对应配置键 | 默认 |
|----------|-----------|------|
| `Z_BASE_DB_SCRIPT_HOST` | `z.base.db.script.host` | `localhost` |
| `Z_BASE_DB_SCRIPT_PORT` | `z.base.db.script.port` | `3306` |
| `Z_BASE_DB_SCRIPT_DATABASE` | `z.base.db.script.database` | `z_script` |
| `Z_BASE_DB_SCRIPT_USERNAME` | `z.base.db.script.username` | `root` |
| `Z_BASE_DB_SCRIPT_PASSWORD` | `z.base.db.script.password` | 空 —— **生产必须经环境变量 / K8s Secret 注入，禁止写进 yml、jar、镜像层** |

```yaml
z:
  base:
    db:
      script:
        host: ${Z_BASE_DB_SCRIPT_HOST}
        port: ${Z_BASE_DB_SCRIPT_PORT:3306}
        database: ${Z_BASE_DB_SCRIPT_DATABASE:z_script}
        username: ${Z_BASE_DB_SCRIPT_USERNAME}
        password: ${Z_BASE_DB_SCRIPT_PASSWORD}
```

### 作为 Starter 内嵌进业务应用

```xml
<dependency>
    <groupId>io.github.yuku123</groupId>
    <artifactId>z-script-web</artifactId>
    <version>1.0.3</version>
</dependency>
```

版本交给 `z-boot-parent` 的兄弟仓权威表锁也可以（其 `z-script.version` 正是 `1.0.3`）。引入即自动装配：
`META-INF/spring.factories` → `ZScriptWebAutoConfiguration`（`@ComponentScan("com.zifang.z.script")` + 6 个引擎 Bean）；
要用链路编排再单独引 `z-script-scene-http`（其 `SceneHttpAutoConfiguration` 的 `spring.factories` 键已在孵化时补齐）。
z-boot 侧另有聚合 starter `z-boot-script-starter`（依赖 `z-script-web`），进程内跑整套脚本/Mock 能力，无需独立部署 admin。

### 调一个脚本

```bash
# 1. 引导：唯一免鉴权端点，应用不存在会自动创建；secret 只在这一次返回
curl -X POST http://localhost:8086/script/api/script/api-key \
     -H 'Content-Type: application/json' \
     -d '{"appName":"z-qa","scope":"ALL","description":"QA 平台调用"}'

# 2. 之后一律带 AK
curl -H "X-Api-Key: zsk_live_xxx" http://localhost:8086/script/api/script/list

# 3. 治理：给应用配脚本列表（scope=SPECIFIC + scriptCode 数组）
curl -X POST 'http://localhost:8086/script/api/script/app/scripts?appCode=z-qa' \
     -H "X-Api-Key: zsk_live_xxx" -H 'Content-Type: application/json' \
     -d '{"scope":"SPECIFIC","scripts":["hello_world"]}'

# 4. 执行：Ad-hoc 与已上线的 HTTP 暴露路径
curl -X POST 'http://localhost:8086/script/api/script/run?scriptCode=hello_world' \
     -H "X-Api-Key: zsk_live_xxx" -H 'Content-Type: application/json' -d '{"name":"zifang"}'
curl 'http://localhost:8086/script/api/script-run/hello_world?name=zifang' -H "X-Api-Key: zsk_live_xxx"
curl http://localhost:8086/script/api/mock/hello -H "X-Api-Key: zsk_live_xxx"   # Mock 按 path 命中
```

`ZLANG` 是自研 ZLang 表达式引擎（z-util-expr-zlang），跑在公共库表达式模式沙箱里，入参以 `#name` 或裸名引用；类型 / 构造器 / bean 反射被拒即抛 `ScriptSecurityException`。程序清单走 `ScriptEngine.manifestOfZlang`（委托 `ZLangManifest`），诊断走 `ZLangDiagnostics`。

---

## 🔌 API 一览

统一前缀 `/script`（context-path）+ `/api/**` 受 AK 拦截。除 `/api/script/api-key`（POST 引导）外全部要带 `X-Api-Key`。

| 路径 | Controller | 用途 |
|------|------------|------|
| `/api/script` | `ScriptController` | 脚本 CRUD / `run` / `publish` / `unpublish` / `import-curl` / `import-openapi` / `copy` / `export` / `preview-mapping` |
| `/api/script/project` | `ProjectController` | ZLang 多文件工程工作台：工程 CRUD（`list`/`detail`/`create`/`update`/`delete`）、单文件 upsert/delete、`analyze`（目录树/入口候选/依赖图/编译诊断）、`/{projectCode}/run`（入口函数参数、日志归属、结构化诊断），后端委托 `ProjectEngine` + z-util `ZProjectLoader` |
| `/api/script-run/{scriptCode}/**` | `ScriptHttpDispatchController` | 已发布为 HTTP 的脚本（推荐入口，任意方法） |
| `/run/{scriptCode}` | `ScriptRunController` | 同一能力的历史入口（GET/POST，`Result` 包装） |
| `/api/script/version` | `ScriptVersionController` | 版本发布 / 灰度 / 转正 / 下线 |
| `/api/script/tag` | `ScriptTagController` | 标签与绑定 |
| `/api/script/app` | `AppController` | 应用列表 / 创建 / 更新 / `scripts`（配可访问脚本）/ `enable`\|`disable` / 删除 |
| `/api/script/api-key` | `ApiKeyController` | 签发（唯一免鉴权）/ `page` / `list-enabled` / `reset-secret` / `enable` / `disable` |
| `/api/script/quota` | `QuotaController` | 按 Key 查改配额、`reset-daily` |
| `/api/script/retry` | `RetryPolicyController` | 重试策略与熔断状态 / `reset` |
| `/api/script/invoke-log`、`/invoke-log/clean` | `InvokeLogController`、`InvokeLogCleanController` | 分页 + `stats/*` 汇总、手动清理 + 配置查询 |
| `/api/mock`、`/api/mock/{envCode}/**` | `MockEndpointController`、`MockDispatchController` | Mock 端点管理 + 按 path 命中分发（`X-Mock-Env`） |
| `/api/mock-platform` | `MockPlatformController` | 端点 / 环境 / 场景 / 用例管理 + `/stats` |
| `/api/mock-platform/curl`、`/openapi` | `MockCurlController`、`MockOpenApiController` | curl / OpenAPI 解析、导入、导出 |
| `/api/mock-platform/recordings`、`/request-logs`、`/cases` | `MockRecordingController`、`MockRequestLogController`、`MockTestCaseRunnerController` | 录制启停、回放对比、请求日志、用例单跑/批跑 |
| `/api/scene-http/chain/{execute,preview}` | `HttpChainController` | HTTP 多步链路编排 |
| `/actuator/health`、`/actuator/info` | Spring Boot Actuator | 只暴露这两个，`show-details: never`；`probes.enabled=true` 后才有 `health/{liveness,readiness}` |

---

## 🧪 测试

```bash
mvn test
```

仓内的测试类全是纯单元测试，**不连数据库、不起网络**：
`z-script-engine` 的 `ScriptSandboxTest`（沙箱放行普通算术，拦下 `System.exit`、`Runtime.exec`、
全限定 Runtime、`String.execute` RCE、`Class.forName` 反射、`getClass` 逃逸），
`z-script-scene-http` 的 `HttpChainExecutorTest`（空链路 / 变量替换 / 断言失败 / `stopOnFail` /
mock 端点响应注入 / JSON round-trip）与 `VariableReplacerTest`，
以及 `z-script-core` 的 `ReadmeClaimsTest`（本 README 定量主张与源码重算值的对账守卫）。

已知口径：本仓刻意把 JUnit 钉在 5.11.4 / platform 1.11.4 并要求 surefire 3.5.4（写成 import BOM 顶不过
父链继承来的直接 DM），跟着父链降回 2.22.2 会同时换掉执行器与用例计数口径。`z-script-web`
目前没有测试类 —— 鉴权链与 Controller 的行为靠 [`_doc/002_deploy/01-deploy-runbook.md`](_doc/002_deploy/01-deploy-runbook.md)
里的 curl 清单人工回归，改拦截器请照着 `_doc/006_release/01-audit-incubation-1.0.0.md` 的复核命令走一遍。

---

## 🐳 部署

```bash
cd deploy
make help                                     # dev / split / cluster / build / push / k8s-apply / ps / logs / down / clean
make dev WITH_DB=1                            # Mode 1 合体：单容器，jar 内嵌前端
make split                                    # Mode 2 分体：nginx 静态 + 后端 jar
make cluster N=3                              # Mode 3 集群：1 前端 + N 后端
DB_HOST=... INGRESS_DOMAIN=example.com bash bin/k8s-apply.sh   # 另需 DB_PASSWORD，Secret 由脚本现场创建
```

镜像：[`deploy/Dockerfile.backend`](deploy/Dockerfile.backend)（来自 `z-script-admin` exec jar，JRE 8）+
[`deploy/Dockerfile.frontend`](deploy/Dockerfile.frontend)（直拷 `dist`，容器内不再跑 vite build，nginx 模板见
[`deploy/nginx.conf.template`](deploy/nginx.conf.template)）；compose 三件套
[`docker-compose.yml`](deploy/docker-compose.yml) / [`docker-compose.split.yml`](deploy/docker-compose.split.yml) /
[`docker-compose.cluster.yml`](deploy/docker-compose.cluster.yml)；k8s 清单
[`deploy/k8s/`](deploy/k8s/) 按 `00-namespace` → `06-configmap` 顺序 apply；
变量名清单见 [`deploy/env/.env.example`](deploy/env/.env.example)（`IMAGE_VERSION` / `JAVA_OPTS` / `OCI_REGISTRY` /
`Z_BASE_DB_SCRIPT_*`）。探针：`/script/actuator/health/liveness`（initialDelay 60s）与 `readiness`（30s）。
三种模式的取舍与验证清单在 [`deploy/README.md`](deploy/README.md)。

### 发布到 Maven Central

```bash
mvn -B deploy -Pcentral            # 在仓库根执行：flatten(oss) + source/javadoc + GPG + central-publishing
```

`central` profile 只发 `z-script` / `-core` / `-engine` / `-web` / `-scene` / `-scene-http`，
并用 `excludeArtifacts` 显式挡住 `z-script-admin`（该插件**不认** `maven.deploy.skip`，1.0.0 就是因此漏上去的）。
CI 走 tag：推 `v1.0.x` 触发 [`publish-central.yml`](.github/workflows/publish-central.yml)，由 tag 反解 `revision`
（先校验 `x.y.z[-后缀]` 形状，再探 repo1 —— 已占位的版本当场拒，别等 409 才知道撤不回来）。

⚠️ 实测 [`_doc/003_script/build.sh`](_doc/003_script/build.sh) 与 [`package.sh`](_doc/003_script/package.sh) 是模板残留：
二者 `SCRIPT_DIR` 落在 [`_doc/003_script/`](_doc/003_script/)，却要求该目录有 `pom.xml` 与 `Dockerfile`（都没有），
`build.sh` 还 `-pl z-script-server` —— 本仓没有这个模块，**原位直接跑必挂**。
[`deploy_maven_center.sh`](_doc/003_script/deploy_maven_center.sh) 同理（`cd "$(dirname "$0")"` 后校验 pom.xml），
要用就得先拷到仓库根；正常发布以上面根目录的 `mvn -B deploy -Pcentral` 或 CI 为准。

---

## 🔒 凭证与安全

**本仓库不含任何明文凭证**：本地 profile 文件（`application-{local,dev,prod}.yml`）已在 `.gitignore` 内，
仓内只有 [`z-script-admin/src/main/resources/application.yml`](z-script-admin/src/main/resources/application.yml)，
其中所有连接信息都是 `${ENV:默认}` 占位；`init.sql` **刻意不预置任何 API Key**（Key 由引导端点或控制台现场签发，
`secret` 明文只返回一次、库内只存哈希）；K8s 的 DB Secret 由 `bin/k8s-apply.sh` 现场创建，仓里只留 ConfigMap。
参考规范：[z-opc-foundation-lead/008_组织规范/001_凭证管理规范.md](https://github.com/z-opc-foundation/z-opc-foundation-lead/blob/main/008_%E7%BB%84%E7%BB%87%E8%A7%84%E8%8C%83/001_%E5%87%AD%E8%AF%81%E7%AE%A1%E7%90%86%E8%A7%84%E8%8C%83.md)

---

## 📄 License

MIT License — 详见根 [`LICENSE`](LICENSE)（版权方 z-opc-foundation）；根 POM `<licenses>` 同样声明 MIT。

_Maintained by the z-opc-foundation organization._

---

## 文档目录

- [`_doc/008_troubleshooting/`](_doc/008_troubleshooting/) — 踩坑与失败要点（测试必须跑在 JDK 17 或更低）
本项目文档统一收口在 `_doc/` 下：

- [`_doc/001_arch/`](_doc/001_arch/) — 架构文档：
  - [`00-overview.md`](_doc/001_arch/00-overview.md) — 模块边界、鉴权链与 scope 语义、18 表数据模型、
    引擎与沙箱、HTTP 面、孵化期间 17 条整改及理由、已知不一致（§9）。
    *注：文中模块图写的 `${revision} = 1.0.0` 已过期，当前是 1.0.1。*

- [`_doc/002_deploy/`](_doc/002_deploy/) — 部署与运行：
  - [`init.sql`](_doc/002_deploy/init.sql) — 建库建表 + 幂等 seed（18 张表 + 3 条），可反复执行，含 `information_schema` 自检
  - [`01-deploy-runbook.md`](_doc/002_deploy/01-deploy-runbook.md) — 运行手册：端口与路径、启动与打包、配置项、
    鉴权错误码表、API 速查、接口文档入口、表结构、控制台、部署形态、故障排查

- [`_doc/003_script/`](_doc/003_script/) — 构建与发布脚本：
  - [`deploy_maven_center.sh`](_doc/003_script/deploy_maven_center.sh) — Central 发布封装（`publish` / `verify` / `gpg-init` / `readme`；须在仓库根运行，见上文 ⚠️）
  - [`install-settings.sh`](_doc/003_script/install-settings.sh) — 往 `~/.m2/settings.xml` 注入 `<server id="central">`，用环境变量占位不落明文
  - [`build.sh`](_doc/003_script/build.sh) · [`package.sh`](_doc/003_script/package.sh) — **模板残留，本仓不可用**（引用不存在的 `pom.xml` / `Dockerfile` / `z-script-server` 模块）

- `_doc/004_skill/` — AI skill 与审计记录：
  - [`01-audit-incubation-1.0.0.md`](_doc/006_release/01-audit-incubation-1.0.0.md) — 1.0.0 孵化入库审计：WARN-001（`/run/**` 免鉴权）、WARN-002（SPECIFIC 恒 403）、WARN-003（K8s 探针路径）已修；WARN-004（带 body 的 HMAC 验签）已记录未修；WARN-005 为文档型；附复核命令

配套文档（不在 `_doc/` 下，链接同样实测有效）：
[`_frontend/README.md`](_frontend/README.md) — 两层 npm 工程与 vite `base` 必须等于 `/script/` 的约定；
[`deploy/README.md`](deploy/README.md) — 三种部署模式 + K8s 细节。

## 关联

- 父组织：[z-opc-foundation](https://github.com/z-opc-foundation)
- L2 封装：[z-boot](https://github.com/z-opc-foundation/z-boot)（`z-boot-parent` / `z-boot-web-starter` / `z-boot-datasource-starter` / `z-boot-script-starter`）
- L1 工具：[z-util](https://github.com/z-opc-foundation/z-util)（`z-util-core/http/parser-json/expr-*`）

<!-- icon: minimax image-01 placeholder -->

---

<!-- z-opc-foundation-sibling-registry:v1 -->
## 🔗 兄弟仓全景（z-opc-foundation 组织）

本仓隶属于 [z-opc-foundation](https://github.com/orgs/z-opc-foundation/repositories) 组织——一人公司基座的全部自研件（现存 93 仓，含私有仓；口径 2026-12-30 实读 lead 兄弟仓清单）。
> 产品成线后迁出本组织的仓（z-biz-erp / z-biz-rpa 迁入 [z-biz](https://github.com/orgs/z-biz) 组织）不在本清单内；已退役仓（z-agent-proxy / z-kb / z-ontology）迁至 [z-trash](https://github.com/z-trash) 组织 archived 只读。总清单权威持有处在 [z-opc-foundation-lead](https://github.com/z-opc-foundation/z-opc-foundation-lead) `008_组织规范/005_兄弟仓清单.md`。

| 仓 | 一句话说明 |
|---|---|
| [z-agent](https://github.com/z-opc-foundation/z-agent) | 云端 Agent 平台的库与 starter——ReAct/Plan 实现 + 注册中心 + REST 网关 + 只读控制面 |
| [z-agent-kernel](https://github.com/z-opc-foundation/z-agent-kernel) | Agent 框架基座——消息/工具/记忆/provider/会话 SPI + 轻量默认实现（纯 POJO 无 Spring） |
| [z-arthas](https://github.com/z-opc-foundation/z-arthas) | 纯 z-util 生态的 Java 在线诊断工具（对标 Arthas；原名 arthas，2026-12-24 正名）——attach 运行中 JVM，watch/trace/stack/monitor/tt/jad/dump/redefine/mc/ext；1.5.0 纯反射接入 z-jvm guest VM |
| [z-asset](https://github.com/z-opc-foundation/z-asset) | 企业资产台账——实物设备全生命周期 + 域名/证书/许可到期提醒 |
| [z-beat](https://github.com/z-opc-foundation/z-beat) | 轻量服务端日志采集代理（Z-BEAT）——按 z-observer 帧协议采集上报，配 z-observer / z-olap 消费 |
| [z-biz](https://github.com/z-opc-foundation/z-biz) | 商务外壳域——客户/合同/票据/对账四聚合 |
| [z-boot](https://github.com/z-opc-foundation/z-boot) | Spring Boot Starter 聚合仓 + 版本权威（火车制）——唯一消费入口 z-boot-parent |
| [z-bot](https://github.com/z-opc-foundation/z-bot) | 本地 agent 应用——终端 CLI + HTTP/SSE web 控制台 + 多通道 gateway（飞书/钉钉/webhook） |
| [z-cache](https://github.com/z-opc-foundation/z-cache) | RESP2 协议兼容的分布式内存缓存——Java 8 + Netty，Redis 客户端零修改直连 |
| [z-camuda](https://github.com/z-opc-foundation/z-camuda) | 【已退役·归档】基于 Camunda 的工作流封装层（原 z-wf 改名，与现行 z-wf 无共同历史） |
| [z-chaos](https://github.com/z-opc-foundation/z-chaos) | 纯 z-util 生态的 Java 混沌工程/故障注入工具（对标 ChaosBlade 的 JVM 方法级注入面）——attach 运行中 JVM，不改代码不重启，对指定类/方法注入延迟/异常/返回空值/比例抽样故障，destroy/reset 秒级回滚字节码 |
| [z-cognition](https://github.com/z-opc-foundation/z-cognition) | 业务认知域/认知舱——术语/概念/证据链 + memory/kb/ontology 渐进式模块 |
| [z-community](https://github.com/z-opc-foundation/z-community) | 社区线——技术社区/学习专栏/市场资源（自 z-team-org-community 独立成仓） |
| [z-config](https://github.com/z-opc-foundation/z-config) | 分布式配置中心 + 服务注册中心（类 Nacos）——Netty 长连接推送 + React 控制台 |
| [z-coord](https://github.com/z-opc-foundation/z-coord) | 分布式协调基础层（Raft 共识 + MVCC KV + Lease + Watch + Txn + 选主/锁/服务注册 recipe）——对标 etcd/ZooKeeper 内核，z-opcs/z-rpc 已依赖 |
| [z-crm](https://github.com/z-opc-foundation/z-crm) | 客户关系管理（CRM）——客户/联系人/商机/跟进/线索/合同/回款/任务/工单 9 表 + 总览统计，一个依赖拿到全套 `/api/crm/**` 与 `/z-crm/*` 前端面 |
| [z-ctc](https://github.com/z-opc-foundation/z-ctc) | 4A 中心——认证/授权/账户/审计，多租户 JWT + SSO 跨子域 |
| [z-db](https://github.com/z-opc-foundation/z-db) | 自研 Java 17 嵌入式关系型数据库——SQL/索引/事务/WAL+快照持久化 + JDBC 驱动 |
| [z-depot](https://github.com/z-opc-foundation/z-depot) | 自研制品仓库——Maven/npm/OCI 镜像与通用制品托管，替代外部 Nexus（2026-12-30 建仓并推送骨架） |
| [z-dms](https://github.com/z-opc-foundation/z-dms) | 数据源管控底座——统一登记、统一建池、统一探活、变更统一推送 |
| [z-docdb](https://github.com/z-opc-foundation/z-docdb) | 轻量嵌入式文档数据库（JSON 文档 + 过滤器 + 更新算子 + 二级索引 + 聚合）——存储引擎复用 z-util-kv，零第三方运行时依赖 |
| [z-env](https://github.com/z-opc-foundation/z-env) | 本地中间件与基础设施环境——31 个 docker-compose 场景 + make 一键运维 |
| [z-erp](https://github.com/z-opc-foundation/z-erp) | 进销存（ERP）全栈独立仓——物料/供应商/仓库/库存/采购/销售/退货/调拨/盘点 17 表 + 总览，出入库校验库存走事务回滚（⚠ 2026-11-18 旧 z-erp 迁入 z-biz 更名 z-biz-erp；本仓为 2026-12-19 同名重建新仓，与旧仓无共同历史） |
| [z-etl](https://github.com/z-opc-foundation/z-etl) | ETL 引擎——DataX 式线性作业 + Flink 式 DAG 流管道（键控状态/水位/窗口） |
| [z-ext](https://github.com/z-opc-foundation/z-ext) | Java 扩展点框架——@ExtPoint/@ExtImpl 运行期选实现，五档侵入方式 |
| [z-fms](https://github.com/z-opc-foundation/z-fms) | 新制造财务管理系统（FMS）——总账/凭证/科目/账簿/结账/应收应付/往来/资金/费用/成本/固定资产/工资/预算/发票税务/报表/分析/驾驶舱 16 域 + z-meta 元数据仓，`/api/fms/**` 与 `/z-fms/*` |
| [z-frontend-chart](https://github.com/z-opc-foundation/z-frontend-chart) | 平台共享图表包 @yuku123/z-frontend-chart——自研零依赖 Canvas 2D 引擎（16 类图型）+ ECharts 适配层 + ChartOption 契约（2026-12-19 自 z-frontend-render 隔离；0.3.0 图型大扩展） |
| [z-frontend-common](https://github.com/z-opc-foundation/z-frontend-common) | 全仓共享前端基座——AppLayout/LoginPage 等前端规范的唯一承载 |
| [z-frontend-markdown](https://github.com/z-opc-foundation/z-frontend-markdown) | Markdown 通用共享组件包（npm）——MarkdownLiveEditor/NoteMarkdown/MermaidBlock 单一真源 |
| [z-frontend-render](https://github.com/z-opc-foundation/z-frontend-render) | 平台共享前端渲染引擎——后端 schema 是唯一事实源，报表与低代码共用 |
| [z-graph](https://github.com/z-opc-foundation/z-graph) | 独立图数据库——MVCC 版本链存储 + OpenCypher 子集 + Bolt 风格协议 + React 控制台 |
| [z-gw](https://github.com/z-opc-foundation/z-gw) | 自研高性能 API 网关——Netty 手写运行时，Route/Predicate/Filter 模型可嵌 Spring Boot |
| [z-indexer](https://github.com/z-opc-foundation/z-indexer) | 【已抛弃·不克隆】代码索引服务——仓库注册表 + 定时重建索引 + 符号/调用链查询（CEO 2026-12-16 口径已抛弃，能力归 z-cognition 承接） |
| [z-introduce](https://github.com/z-opc-foundation/z-introduce) | 组织仓库展示站——全仓实测元数据汇总成可搜索静态站点 |
| [z-jvm](https://github.com/z-opc-foundation/z-jvm) | 用 Java 写的迷你 JVM——自研类加载 + 字节码解释器 + 宿主互操作；1.1.0 带 guest 诊断桥（可被 z-arthas attach 观测与热替换） |
| [z-kv](https://github.com/z-opc-foundation/z-kv) | 自研 Java 17 嵌入式有序 KV 引擎——LSM-Tree/WAL/SSTable/Bloom 过滤/快照/写批/分级压缩，零第三方运行时依赖（2026-12-30 建仓并推送；此前本地无 .git） |
| [z-laya](https://github.com/z-opc-foundation/z-laya) | 本地决策模型服务与语料/训练管理台——Jev 兼容的结构化判定（choice/score/noul 带概率），自养语料与模型（2026-12-30 建仓并推送；此前本地无 .git） |
| [z-lc](https://github.com/z-opc-foundation/z-lc) | 低代码平台——DB 驱动通用 CRUD 引擎 + 报表/模型设计框架 |
| [z-llm-agent](https://github.com/z-opc-foundation/z-llm-agent) | CLI Agent 服务化——把本机 CLI agent（CC/Hermes/Qoder 等）暴露成 OpenAI 兼容对话 API |
| [z-llm-gateway](https://github.com/z-opc-foundation/z-llm-gateway) | LLM 网关——OpenAI/Anthropic 双协议面 + 多 vendor 凭据池、限流与 token 记账 |
| [z-llm-msghub](https://github.com/z-opc-foundation/z-llm-msghub) | msgHub 中心消息路由——WebSocket 中心枢纽 + Agent 侧客户端 SDK |
| [z-mcp](https://github.com/z-opc-foundation/z-mcp) | MCP 服务端 + 上游聚合网关——Java 8 手写协议层，Spring Boot 自动装配 |
| [z-meta](https://github.com/z-opc-foundation/z-meta) | 元数据管理平台——租户/应用/接口清单登记 + @BizModel 业务模型采集 |
| [z-mill](https://github.com/z-opc-foundation/z-mill) | 资料磨坊——全格式文档转 Markdown/JSON/纯文本/HTML（对标 MinerU） |
| [z-mist](https://github.com/z-opc-foundation/z-mist) | KMS 分布式密钥/秘密管理平台——集中加密存储 + Netty 协议 + starter 嵌入 |
| [z-mq](https://github.com/z-opc-foundation/z-mq) | 自研分布式消息队列——NameServer+Broker+Store，形状对标 RocketMQ、自有 Netty 协议 |
| [z-msg](https://github.com/z-opc-foundation/z-msg) | 多通道消息 + WebSocket 实时下发基础设施——短信/邮件/站内信/Webhook/IM 平台 |
| [z-observer](https://github.com/z-opc-foundation/z-observer) | 可观测性域——指标/日志/链路 + 告警引擎 |
| [z-olap](https://github.com/z-opc-foundation/z-olap) | 自研 Java 17 嵌入式列式分析与日志数仓——时间分区/WAL/列式压缩段 + SQL 分析查询 + 保留与压缩 |
| [z-opc](https://github.com/z-opc-foundation/z-opc) | 一人公司统一后端+统一前端——单 JVM all-in-one 承载协作/Agent/RPA/交易/资产等业务域与自研中间件 |
| [z-opc-foundation-lead](https://github.com/z-opc-foundation/z-opc-foundation-lead) | 组织治理大脑——事实表、强制规范、跨仓工具集、新机器恢复钥匙（本清单权威持有处） |
| [z-opcs](https://github.com/z-opc-foundation/z-opcs) | 任务撮合/服务市场——用户付费发布诉求，持有者接单完成，金额自动瓜分 |
| [z-ops](https://github.com/z-opc-foundation/z-ops) | 个人公司运维平台——部署单元/镜像构建/WebShell/K8s 巡检 + Ops Agent 执行器 |
| [z-oss](https://github.com/z-opc-foundation/z-oss) | 对象存储服务——自持 local 后端 + aliyun/s3 对接层，starter 注入 OssTemplate |
| [z-product](https://github.com/z-opc-foundation/z-product) | 产品设计信息汇总仓（开发域 PM 工件） |
| [z-qa](https://github.com/z-opc-foundation/z-qa) | 步骤式 API 链路测试平台——用例/计划/执行/报告/质量看板（对标 TestRail·MeterSphere） |
| [z-rpc](https://github.com/z-opc-foundation/z-rpc) | Java 8 + Netty RPC 框架——微内核 + SPI 插件化，形状参照 Dubbo/gRPC |
| [z-rtc](https://github.com/z-opc-foundation/z-rtc) | 生产级实时音视频基础层（WebRTC 信令 + SDP/ICE 协商 + SFU 房间转发 + 媒体轨道模型）——对标 LiveKit/Janus 传输面，JDK 17 + Netty，与 z-voice-demo（ASR/TTS 对话）分工不重叠 |
| [z-schedule](https://github.com/z-opc-foundation/z-schedule) | 分布式任务调度中枢（对标 XXL-Job）——选主 + 时间环排期，starter 嵌入宿主 |
| [z-script](https://github.com/z-opc-foundation/z-script) | 多 DSL 脚本平台 + Mock 平台——沙箱执行/版本灰度/可注册 MCP Tool，starter 内嵌 **（本仓）** |
| [z-search](https://github.com/z-opc-foundation/z-search) | 自研 Java 17 全文检索与分析引擎——ES 风格 REST API + 控制台 |
| [z-security](https://github.com/z-opc-foundation/z-security) | 安全线缝合层（原名 z-biz-security，2026-12-15 正名）——场景化策略注册 + 四段流水线缝合与拦截判定 |
| [z-security-audit](https://github.com/z-opc-foundation/z-security-audit) | 审计与合规留痕（数据安全线留痕段）——事件模型 + 哈希链 + 事件出口 SPI + 留存期策略（原 z-audit，2026-12-21 核实 org 内已更名） |
| [z-security-baseline](https://github.com/z-opc-foundation/z-security-baseline) | 终端基线合规引擎（终端安全线预防面）——规则库 + 只读探针 + 判定 + 评分 + 报告 + CLI |
| [z-security-cloud](https://github.com/z-opc-foundation/z-security-cloud) | 云安全态势与权限治理工作台（安全线云原生面）——CSPM 配置检查 + CIEM 权限治理 + 暴露路径 |
| [z-security-compliance](https://github.com/z-opc-foundation/z-security-compliance) | 安全合规与治理工作台（安全线编排系统）——等保2.0/ISO27001 控制项 → 跨仓证据 → 四态评估 + 差距分析 |
| [z-security-detect](https://github.com/z-opc-foundation/z-security-detect) | 端点检测引擎（终端安全线判别面）——规则库 + 条件求值 + 窗口阈值 + 告警抑制 |
| [z-security-forensics](https://github.com/z-opc-foundation/z-security-forensics) | 终端取证引擎（终端安全线复盘面）——证据链 + 时间线 + 可核验取证包 |
| [z-security-llm](https://github.com/z-opc-foundation/z-security-llm) | LLM 应用安全守卫与评测工作台（安全线 AI 攻击面）——四点位护栏 + 工具分级策略 + 红队评测 |
| [z-security-mask](https://github.com/z-opc-foundation/z-security-mask) | 脱敏与遮蔽引擎（数据安全线脱敏段）——按敏感命中位置遮蔽，策略即数据（原 z-mask，2026-12-21 核实已更名） |
| [z-security-network](https://github.com/z-opc-foundation/z-security-network) | 网络安全策略审计台（安全线网络面）——规则表审计 + 遮蔽/冗余 + 推断暴露面 + 分段合规 |
| [z-security-redteam](https://github.com/z-opc-foundation/z-security-redteam) | 紫队与检测覆盖度工作台（安全线红队侧）——威胁画像 + 假设 + 覆盖度 + 检测工程待办 |
| [z-security-response](https://github.com/z-opc-foundation/z-security-response) | 响应处置引擎（终端安全线动手面）——剧本 + 审批闸 + 执行器 + 回滚 |
| [z-security-secret](https://github.com/z-opc-foundation/z-security-secret) | 凭据泄露检测台（安全线 secret 扫描面）——规则 + 掩码指纹 + 白名单 + 准入闸（不存原文不验活） |
| [z-security-sense](https://github.com/z-opc-foundation/z-security-sense) | 敏感识别与分类分级引擎（数据安全线底座）——规则目录 + 可插拔识别器 + 分类分级（原 z-sense，2026-12-21 核实已更名） |
| [z-security-supplychain](https://github.com/z-opc-foundation/z-security-supplychain) | 软件供应链安全与准入工作台（安全线供应链面）——SBOM + 依赖漏洞 + 许可证 + 制品验签 + 准入闸 |
| [z-security-telemetry](https://github.com/z-opc-foundation/z-security-telemetry) | 终端采集与遥测引擎（终端安全线事实来源）——事件模型 + 5 类探测器 + 编排 + 去重 + NDJSON 导出 |
| [z-security-threatintel](https://github.com/z-opc-foundation/z-security-threatintel) | 威胁情报与狩猎工作台（终端安全线情报面）——IOC 库 + 导入校验 + 指标比对 + 狩猎 |
| [z-security-threatmodel](https://github.com/z-opc-foundation/z-security-threatmodel) | 威胁建模与风险评估工作台（安全线设计期）——DFD + STRIDE + 攻击树 + DREAD + 覆盖矩阵 |
| [z-security-vuln](https://github.com/z-opc-foundation/z-security-vuln) | 脆弱性管理工作台（安全线处置闭环）——漏洞/资产目录 + 状态机 + SLA + 例外到期 + 逾期复测 |
| [z-security-watermark](https://github.com/z-opc-foundation/z-security-watermark) | 水印引擎（数据安全线水印段）——显式文字/图片隐写/盲水印，三种技术成对「打+验」（原 z-watermark，2026-12-21 核实已更名） |
| [z-skill](https://github.com/z-opc-foundation/z-skill) | Skill 平台聚合器——归一化各家 Skill 形状，再按各家 API 形状发回 |
| [z-surl](https://github.com/z-opc-foundation/z-surl) | 短网址服务——短码生成/解析/命中统计，starter 一行集成 |
| [z-task](https://github.com/z-opc-foundation/z-task) | 任务协作平台——项目空间/看板/任务卡片（看板范式，对标 Trello·Teambition） |
| [z-team](https://github.com/z-opc-foundation/z-team) | 数字员工协同域——全栈独立仓，自 z-opc 毕业 |
| [z-trade](https://github.com/z-opc-foundation/z-trade) | 交易域独立仓——自 z-opc reactor 迁出 |
| [z-training](https://github.com/z-opc-foundation/z-training) | 培训线——课程/路径/考试/素材/视频/积分（自 z-team-org-learning 独立成仓并更名 training） |
| [z-tsdb](https://github.com/z-opc-foundation/z-tsdb) | 自研 Java 17 嵌入式时序数据库——标签索引/时间分区/WAL/列式压缩段 + 降采样聚合 |
| [z-util](https://github.com/z-opc-foundation/z-util) | 底层 Java 工具库——89 个模块 POM，Java 8/17 口径，按需引用按需升级 |
| [z-vector](https://github.com/z-opc-foundation/z-vector) | 自研 Java 向量数据库——嵌入式+可独立部署，ANN+Payload 过滤，兼容 Qdrant REST |
| [z-voice-demo](https://github.com/z-opc-foundation/z-voice-demo) | 语音链路 demo——流式识别→kernel LLM→流式 TTS→可打断 的契约验证实现 |
| [z-webide](https://github.com/z-opc-foundation/z-webide) | 企业级 WebIDE 后端——Git 仓/共享目录秒变 code-server 实例，全生命周期管理 |
| [z-wf](https://github.com/z-opc-foundation/z-wf) | 自研流程引擎——不依赖 Camunda/Flowable，定义层与运行时全自研 |
