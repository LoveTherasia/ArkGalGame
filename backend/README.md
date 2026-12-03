# ArkGalGame Spring Boot + Spring AI 后端

这是 `ArkGalGame` 的 Java 后端，用来替代原来的 Flask 骨架，并解决 README 中列出的路径穿越和缺少可用 API 的问题。

## 技术栈

| 能力 | 实现 |
|---|---|
| 运行时 | Java 21 / Spring Boot 3.5.16 |
| 大模型接入 | Spring AI 1.1.8 + OpenAI 兼容接口（默认 DeepSeek） |
| Web API | Spring MVC + Multipart 上传 + 异步任务 + SSE |
| 鉴权 | Spring Security + `X-API-Key`（生成/读取/历史/任务接口） |
| 持久化 | Spring Data JPA；本地 H2，生产 PostgreSQL + Flyway |
| 缓存 | Spring Cache；默认本地缓存，生产/`redis` profile 使用 Redis |
| 异步任务 | 有界线程池 + 内存 job store + SSE 进度流 |
| 文档解析 | Apache PDFBox（PDF）+ Apache POI（DOCX）+ UTF-8 TXT |
| 游戏引擎 | 写入 WebGAL 的 `scene/start.txt` |

## 目录

```
backend/
├── pom.xml
├── src/main/java/com/arkgalgame/
│   ├── ai/                 # Spring AI 客户端、Prompt、脚本校验
│   ├── api/                # REST 接口
│   ├── common/             # 统一响应与异常处理
│   ├── config/             # WebGAL / Security / API Key 配置
│   ├── generation/         # 同步/异步生成、job store、SSE、JPA 历史
│   ├── paper/              # PDF / DOCX / TXT 解析
│   └── webgal/             # 素材清单、start.txt 安全写入
├── src/main/resources/db/migration/  # Flyway：生产数据库迁移
├── scripts/mock_openai_server.py
└── src/test/               # 31 个单元/集成测试
```

## 启动

在 `backend/` 目录下：

```powershell
$env:AI_API_KEY = "你的 DeepSeek/OpenAI 兼容 Key"
$env:AI_BASE_URL = "https://api.deepseek.com"
$env:AI_MODEL = "deepseek-chat"
$env:GALGAME_API_KEY = "给前端使用的 X-API-Key"
mvn spring-boot:run
```

未设置 `GALGAME_API_KEY` 时默认使用 `dev-key-change-me`，仅用于本地开发，部署前必须修改。

默认端口是 `5000`，默认读取：

- `../WebGAL/packages/webgal/public/game`
- `../WebGAL/packages/webgal/public/game/scene/start.txt`
- `../scripts_generator/nene.txt`

默认路径是相对路径，但不会直接绑定为 `java.nio.file.Path`。`WebGalProperties` 先按 `String` 接收，再以 `WEBGAL_BASE_DIR`（默认当前工作目录）为基准解析。这样在 Windows 下即使路径以 `../` 开头，也不会被 Spring 的 Path 转换器归一化成 `null`；从 `backend/` 或项目根目录启动都能找到 WebGAL。

也可以直接用环境变量覆盖：

```powershell
$env:WEBGAL_BASE_DIR = "E:\ArkGalGame"
$env:WEBGAL_GAME_ROOT = "WebGAL/packages/webgal/public/game"
$env:WEBGAL_START_FILE = "WebGAL/packages/webgal/public/game/scene/start.txt"
$env:CHARACTER_PROMPT_FILE = "E:\ArkGalGame\scripts_generator\nene.txt"
$env:SERVER_PORT = "5000"
mvn spring-boot:run
```

`WEBGAL_START_FILE` 留空时会自动使用 `game-root/scene/start.txt`。

打包运行：

```powershell
mvn -DskipTests package
java -jar target/arkgalgame-backend-0.1.0.jar
```

## API

除健康检查和素材清单外，其余接口都需要请求头 `X-API-Key`。

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/galgame/health` | 健康检查、当前模型、`start.txt` 路径 |
| GET | `/api/galgame/assets` | 读取 WebGAL 素材清单 |
| POST | `/api/galgame/parse` | 上传 `file`，解析 PDF / DOCX / TXT |
| POST | `/api/galgame/generate` | 同步生成（兼容旧客户端），可选 `characterPrompt`、`figureFile`、`questionCount`、`requestId` |
| POST | `/api/galgame/generate/async` | 提交异步生成任务，返回 202 和 `data.jobId` |
| GET | `/api/galgame/jobs/{jobId}` | 查询异步任务状态、进度和结果 |
| GET | `/api/galgame/jobs/{jobId}/events` | SSE 进度流（`text/event-stream`） |
| GET | `/api/galgame/progress/{requestId}` | 旧版生成进度查询（同步路径/兼容） |
| GET | `/api/galgame/script` | 读取当前 `start.txt` |
| GET | `/api/galgame/history` | 最近 20 条生成记录 |

生成示例：

```powershell
curl.exe -X POST http://localhost:5000/api/galgame/generate `
  -H "X-API-Key: 你的前端 Key" `
  -F "file=@paper.txt" `
  -F "figureFile=character.jpg"
```

返回内容中的 `data.script` 是最终脚本，`data.outputPath` 是写入的 `start.txt` 路径。

### 异步任务与 SSE

前端默认使用异步接口，避免长时间占用 HTTP 请求：

```powershell
# 提交任务，返回 202 + data.jobId
curl.exe -X POST http://localhost:5000/api/galgame/generate/async `
  -H "X-API-Key: 你的前端 Key" `
  -F "file=@paper.txt" `
  -F "questionCount=6"

# 查询任务状态/结果
curl.exe http://localhost:5000/api/galgame/jobs/<jobId> `
  -H "X-API-Key: 你的前端 Key"

# 订阅 SSE（-N 关闭 curl 缓冲）
curl.exe -N http://localhost:5000/api/galgame/jobs/<jobId>/events `
  -H "X-API-Key: 你的前端 Key"
```

- 事件：`snapshot`（连接时的当前状态）、`progress`（阶段/百分比/消息）、`done`（成功，包含 `result`）、`error`（失败）。
- 每 15 秒发送一次 SSE 心跳注释，防止代理断开。
- `X-API-Key` 通过请求头传递。浏览器原生 `EventSource` 不能设置自定义头，生成页使用 `fetch` 流式读取 SSE；也可以改用带鉴权的 WebSocket（当前未实现）。
- 任务提交使用有界线程池；队列满时返回 429。任务状态保存在 backend 内存，默认保留 30 分钟。
- 同步 `/api/galgame/generate` 和旧 `/api/galgame/progress/{requestId}` 保留，方便旧客户端迁移。
- 多实例部署需要把 job 状态迁移到 Redis/PostgreSQL；当前 Compose 按单 backend 实例设计。

### 题量与计分

题量不再固定为 5 道：

- 自动模式根据 `PaperDocument.characterCount` 选择 3–8 道：少于 1500 字为 3 道，之后每 1500 字增加 1 道，上限 8 道。
- 生成页的“题目数量”下拉框或 API 的 `questionCount` 可以手动指定 3–8 道；超出范围返回 400。
- 每题答对 `setVar:score=score+20`；好结局阈值 = `ceil(题量 × 0.6) × 20`。
- 例如 3 道题阈值 40（需对 2 题），5 道题阈值 60（需对 3 题），8 道题阈值 100（需对 5 题）。

### 前端生成页

`WebGAL/packages/webgal/public/galgame.html` 是 WebGAL 内置的论文生成页，无需额外构建：

- 地址：<http://localhost:3000/galgame.html>；标题页也增加了“论文生成”入口。
- 上传 PDF / DOCX / TXT，可选自定义角色提示词、素材清单中的立绘和题目数量（自动 3–8 道或手动指定）。
- 生成时提交 `/api/galgame/generate/async`，通过 `fetch` 读取 `/api/galgame/jobs/{jobId}/events` 的 SSE，展示解析、素材、AI、写入四个阶段；SSE 不可用时自动回退到任务轮询。
- 完成后可直接预览 `data.script`、复制脚本或点击“进入游戏”。
- API 地址默认在 3000 端口下指向 `http://localhost:5000`；Nginx 同源部署时可留空。
- `X-API-Key` 只保存在浏览器 localStorage，不会写入后端。

## 与 Python 版本的差异

Java 后端不是简单地把 Python 包一层，而是把核心链路重写并补上了后端能力：

1. **路径安全**：`start.txt` 必须位于 `app.webgal.game-root` 内，写入前做规范化与目录白名单校验，修复原 Flask 骨架的路径穿越风险。
2. **格式修复更稳**：能清理 ```webgal 这类带语言标记的代码围栏；原 Python 只替换 ```，会留下 `webgal` 一行导致脚本非法。
3. **重复台词**：只去掉连续重复行，不做全局去重；当前 `core/` 的 Python 参考实现也已同步这一行为。
4. **PDF / DOCX 解析**：使用 PDFBox 3 与 POI，按页/段落统计而不是依赖文件扩展名。
5. **后端能力**：增加 Spring Security API Key、生成历史 JPA、素材清单缓存、统一异常响应和上传大小限制。
6. **Spring AI**：使用 `ChatClient` 统一调用 OpenAI 兼容服务，可通过 `AI_BASE_URL` 切换 DeepSeek 等服务商，不再绑定 Python OpenAI SDK。
7. **动态题量与标签**：题量按文档篇幅在 3–8 道之间自适应，也支持 `questionCount` 手动覆盖；Prompt 模板使用 `A{N}/B{N}/C{N}`，避免复用 `AN/BN/CN` 导致选择后跳回第一题；`validate_webgal_script.mjs` 会检查 choose 目标和题量/加分/阈值是否一致。

原 Python 实现仍保留在 `core/` 下，作为算法/提示词参考；两边共用同一套 WebGAL 素材和 `nene.txt` 人设。

### 同 Prompt 实测差异

用 mock OpenAI 服务分别跑 Python 生成器和 Java 后端，输入同一份论文、同一份 `nene.txt`：

> 以下对比基于旧 Python 实现；当前 `core/` 已同步动态题量与连续去重，仍建议以 Java 后端为主。

- Python 输出第 1 行是 `webgal;`（只替换了 ```，没有清理代码围栏的语言标记），Java 输出从 `intro:` 开始，脚本可直接运行。
- Python 的全局去重删掉了 B 分支后的第二个 `jumpLabel:end1;`，导致 B 分支无法跳到 `end1`；Java 只去连续重复行，保留了这个跳转。
- 除上述两处外，两边其余 29 行完全一致。

说明 Java 后端不是简单换语言，而是修正了原实现中会影响 WebGAL 运行的格式问题。

### E2E 实测

用 `mock_openai_server.py` 启动 OpenAI 兼容服务后，实际调用 Java 后端：

```text
GET  /api/galgame/health           200
GET  /api/galgame/assets           200
POST /api/galgame/parse            200
POST /api/galgame/generate         200
POST /api/galgame/generate/async   202
GET  /api/galgame/jobs/{id}        200
GET  /api/galgame/progress/{id}    200
GET  /api/galgame/script           200
GET  /api/galgame/history          200
POST /api/galgame/generate（无 Key）401
```

生成的 `start.txt` 为 30 行有效 WebGAL 脚本，`history` 中记录 1 条生成记录。

再用 WebGAL 官方 parser 校验两份脚本：

```text
Java 输出：30 条指令，5 个 jumpLabel，全部 label 可解析，无缺失
Python 输出：30 条指令，但第 1 条被解析成名为 "webgal" 的对话，且只有 4 个 jumpLabel
```

这证明了 Java 校验器修复了 Python 版本中两个会实际影响游戏运行的问题。

也可以单独用 WebGAL parser 校验任意脚本：

```powershell
node backend/scripts/validate_webgal_script.mjs "路径\start.txt"
```

输出会列出指令数量、label、jumpLabel、choose 目标、分数上限，以及是否存在跳转目标缺失、分支落空或好结局不可达。

## 无真实 Key 的联调

仓库提供了一个 OpenAI 兼容 mock 服务：

```powershell
python backend/scripts/mock_openai_server.py --port 18080
```

另开终端启动后端：

```powershell
$env:AI_API_KEY = "test-key"
$env:AI_BASE_URL = "http://127.0.0.1:18080"
$env:GALGAME_API_KEY = "test-key"
$env:WEBGAL_GAME_ROOT = "C:\temp\arkgalgame-e2e\game"
$env:WEBGAL_START_FILE = "C:\temp\arkgalgame-e2e\game\scene\start.txt"
$env:CHARACTER_PROMPT_FILE = "E:\ArkGalGame\scripts_generator\nene.txt"
mvn spring-boot:run
```

mock 服务第一次返回角色设定，第二次返回一段可运行的 WebGAL 脚本，用于验证 Spring AI HTTP 调用、脚本校验和 `start.txt` 写入。

## 测试

```powershell
mvn test
```

当前测试覆盖：

- TXT / DOCX / PDF 解析
- WebGAL `start.txt` 写入、读取与路径越界拒绝
- 立绘白名单校验
- 脚本格式修复、分数变量与 `end;` 兜底
- 角色提示词解析与 Prompt 构建
- 动态题量（3–8 道）与好结局阈值计算
- 好结局阈值按实际题量自动对齐
- 非法 `questionCount` 返回 400
- Spring Security 无 Key 返回 401
- 生成进度状态机（更新/完成/失败/未知任务）
- 异步任务提交、状态查询与完成结果
- 异步 job 状态机（运行/成功/失败/终态不可覆盖）
- 完整生成 API、脚本写入、历史记录、进度查询
- 从 `backend/` / 项目根目录解析相对 WebGAL 路径
- 无 Redis 时 `/actuator/health` 返回 200 `UP`

## Redis

默认使用进程内缓存，不依赖外部服务。需要 Redis 时：

```powershell
$env:SPRING_PROFILES_ACTIVE = "redis"
$env:REDIS_HOST = "127.0.0.1"
$env:REDIS_PORT = "6379"
mvn spring-boot:run
```

`AssetManifestService` 的 `@Cacheable("assetManifest")` 会自动使用 RedisCacheManager。

默认 profile 不依赖 Redis，因此 `/actuator/health` 会返回：

```json
{"status":"UP"}
```

`application.yml` 里默认关闭了 Redis health indicator，避免本机没有 Redis 时健康检查被误判为 `DOWN`（503）。启用 `redis` profile 后会重新开启 Redis 健康检查，Redis 不可用时健康状态才会变为 `DOWN`。

## Nginx

- `deploy/nginx.conf`：生产配置。Nginx 直接服务 WebGAL 构建产物，`/api/` 反代到 `backend:5000`，SSE 关闭 buffering；`start.txt` 由 Nginx 代理到 backend 的 `/api/galgame/script/raw` 并设置 `no-store`，避免容器间 bind mount 文件权限问题。
- `deploy/nginx.dev.conf`：开发配置。`/api/` → 5000，`/` → WebGAL Vite 3000。
- 上传限制 25MB，生成接口有独立限流，SSE 读取超时 1 小时。

## Docker Compose 部署

前置：Docker 29+ / Docker Compose v2。

```powershell
copy .env.example .env
# 编辑 .env，至少填写：
# AI_API_KEY、GALGAME_API_KEY、POSTGRES_PASSWORD、REDIS_PASSWORD
docker compose up -d --build
```

访问 `http://localhost/`（或 `.env` 中的 `HTTP_PORT`）；如果 80 端口被占用，设置 `HTTP_PORT=8080`。Docker 部署时 API 通过 Nginx 暴露为 `http://localhost/api/galgame/...`，backend 的 5000 端口不直接映射到宿主机。

服务组成：

| 服务 | 作用 |
|---|---|
| `backend` | Spring Boot API、异步任务、SSE |
| `postgres` | 生产生成历史数据库（Flyway `V1` 建表） |
| `redis` | Spring Cache 与 Redis health |
| `nginx` | WebGAL 静态站 + `/api/` 反代 + SSE 无缓冲转发 |

关键点：

- `SPRING_PROFILES_ACTIVE=prod` 启用 `application-prod.yml`；H2 只用于本地开发。
- `GAME_DATA_DIR` 绑定挂载到 backend 的 `/app/webgal/game` 和 nginx 的 `/usr/share/nginx/html/game`，生成的 `start.txt` 持久化在宿主机。该目录必须包含 WebGAL 的 `game` 内容（`assets_manifest.json`、`scene/start.txt`、`figure/`、`background/` 等）；默认使用仓库内路径。
- backend 有 `/actuator/health` healthcheck；postgres/redis 使用各自健康检查；nginx 通过 `/healthz` 检查。
- 生成任务目前保存在 backend 内存，默认单实例。水平扩容需要把 job 状态/事件迁移到 Redis 或 PostgreSQL。
- Compose 默认 HTTP。生产环境建议在前面增加 TLS 终止（Caddy/Traefik/云负载均衡）或扩展 Nginx 443 配置。
- Linux 下若 backend 无法写入 `GAME_DATA_DIR`，把 `.env` 的 `APP_UID`/`APP_GID` 设为宿主机用户，或提前 `chown` 该目录。

常用命令：

```powershell
docker compose ps
docker compose logs -f backend
docker compose down
docker compose up -d --build   # 修改代码后重建
```

  