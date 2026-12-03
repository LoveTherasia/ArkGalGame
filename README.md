# ArkGalGame

**论文 → 视觉小说自动生成器**

上传一篇论文（pdf / docx / txt），AI 将其改编为一份《明日方舟》风格的视觉小说脚本，
并写入 WebGAL 引擎的 `start.txt`，可直接在浏览器中游玩。

> 本项目已从 [ArkSpeaking](https://github.com/LoveTherasia/ArkSpeaking) 中拆分，成为**独立项目**，
> 与主项目不再有代码或运行时依赖。

---

## 目录结构

```
ArkGalGame/
├── core/
│   ├── parser/                  # 论文解析（PyPDF2 / python-docx）
│   ├── prompt_generator/        # 用 AI 把角色人设加工成标准格式
│   ├── scripts_generator/       # 解析论文 + AI 生成完整视觉小说脚本
│   └── requirements.txt
├── WebGAL/                      # 视觉小说引擎（独立前端应用，端口 3000）
│   └── packages/webgal/public/
│       ├── galgame.html         # 论文上传 / 生成进度 / 脚本预览页
│       └── game/
│           ├── scene/start.txt  # ← 生成结果写入这里（引擎固定加载）
│           └── figure/          # 角色立绘
├── scripts_generator/           # prompt_generator 读取 nene.txt 的位置
├── backend/                     # Spring Boot + Spring AI 后端（Java 21）
├── adapter/python/gal_api.py    # 旧 Flask 骨架（已被 backend 取代）
├── deploy/
│   ├── nginx.conf               # 生产 Nginx：静态 WebGAL + API/SSE 反代
│   ├── nginx.dev.conf           # 开发 Nginx：Vite + 后端反代
│   ├── Dockerfile.backend       # Spring Boot 多阶段构建
│   └── Dockerfile.nginx         # WebGAL 构建 + Nginx 运行镜像
├── docker-compose.yml           # backend + postgres + redis + nginx
├── .env.example                 # Docker Compose 环境变量模板
├── assets/_aigei_downloads/     # 背景美术素材（外部下载）
└── docs/                        # WebGAL 语法文档（由 extract_docs.py 从 .doc 提取）
```

---

## 当前状态：Spring Boot 后端已补齐

原先由 ArkSpeaking 后端提供的 `/api/galgame/*` 接口已随主项目拆分移除。
现在 `backend/` 提供了一个可独立运行的 Java 后端：

- **Spring Boot 3.5.16 + Java 21 + Spring AI 1.1.8**
- 上传 PDF / DOCX / TXT 论文，解析标题、摘要与正文
- 两阶段 Prompt：角色人设标准化 → WebGAL 脚本生成
- 脚本格式修复、`setVar:score` 与 `end;` 结构兜底
- 写入 WebGAL 的 `scene/start.txt`，并做目录白名单校验，修复路径穿越
- Spring Security `X-API-Key`、JPA 生成历史、可选 Redis 缓存
- 异步生成任务：`POST /api/galgame/generate/async` 返回 `jobId`，`GET /api/galgame/jobs/{id}` 查询状态，`GET /api/galgame/jobs/{id}/events` 通过 SSE 实时推送进度
- WebGAL 内置 `/galgame.html` 生成页：上传论文、选择立绘与题目数量（自动 3–8 道或手动指定）、SSE 实时进度（断线自动回退轮询）、预览并一键进入游戏
- Docker Compose 部署闭环：Spring Boot + PostgreSQL + Redis + Nginx（静态 WebGAL + API/SSE 反代），包含健康检查、Flyway 迁移和生产 profile
- 现成 `start.txt` 已修复：补齐 5 次加分、5 个正确分支的 `jumpLabel:endN`，并把第 2–5 题的 `choose` 目标改为 `A2/B2/C2` … `A5/B5/C5`，好结局可达（这是仓库里的 5 题示例；新生成会按文档篇幅使用 3–8 道题）
- 题量不再固定 5 道：按文档篇幅自动选择 3–8 道，也可在生成页或 API 手动指定；题目标签改为 `A{N}/B{N}/C{N}`，避免 AI 复用 `AN/BN/CN` 跳回第一题
- `validate_webgal_script.mjs` 新增分数可达性、分支落空与 choose 目标检查
- 31 个单元/集成测试；无真实 API Key 时可用 mock OpenAI 服务联调

`adapter/python/gal_api.py` 仍保留为历史 Flask 骨架，但已不是推荐入口。

### 快速启动

```powershell
# 终端 1：后端
cd backend
$env:AI_API_KEY = "你的 API Key"
$env:AI_BASE_URL = "https://api.deepseek.com"
$env:GALGAME_API_KEY = "给前端使用的 Key"
mvn spring-boot:run
```

```powershell
# 终端 2：WebGAL
cd WebGAL
yarn dev
```

后端启动后打开 <http://localhost:3000/galgame.html>，填写 `X-API-Key` 即可上传论文生成；
生成完成点击“进入游戏”，或回到 <http://localhost:3000/> 从标题页开始。

详细接口、环境变量、Redis 与 mock 联调方式见 `backend/README.md`。

### Docker Compose 一键部署

```powershell
copy .env.example .env
# 编辑 .env：至少填写 AI_API_KEY、GALGAME_API_KEY、POSTGRES_PASSWORD、REDIS_PASSWORD
docker compose up -d --build
```

启动后打开 <http://localhost/>（或 `.env` 中的 `HTTP_PORT`）。

- 服务：`backend`（Spring Boot）、`postgres`（生成历史）、`redis`（缓存）、`nginx`（WebGAL 静态站 + API/SSE 反代）
- 生产 profile：`application-prod.yml`，Flyway 管理数据库迁移，H2 仅用于本地开发
- 游戏内容通过 `GAME_DATA_DIR` 绑定挂载到 backend 和 nginx，生成的 `start.txt` 会持久化在宿主机目录
- 首次构建会下载 Maven / Node 依赖，耗时较长
- 当前异步任务保存在 backend 内存中，默认单实例部署；水平扩容需要把 job 状态迁移到 Redis/PostgreSQL

---

## 已知问题

- `adapter/python/gal_api.py` 是旧 Flask 骨架，仍有 import 路径、方法签名和路径校验问题；新功能请使用 `backend/`。
- `scripts_generator/` 在 `core/` 下和顶层各有一份，`prompt_generator.py` 读取的是顶层那份。
- `client/` 目录（vite 脚手架）无任何引用，已删除，备份见 `_backup_20261008/`。
- 异步任务状态保存在 backend 内存中，backend 重启会丢失进行中的任务；多实例部署需要 Redis/PostgreSQL 共享 job 状态。
- Docker Compose 默认使用 HTTP；生产环境应在 Nginx 前增加 TLS 终止（Caddy/Traefik/证书）或扩展 Nginx 的 443 配置。

---

## 待办

1. 合并重复的 `scripts_generator/`
2. 可选：增加 WebSocket 进度通道与多实例任务队列
3. 增加 TLS、监控指标与日志采集
