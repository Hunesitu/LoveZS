# Repository Guidelines

## 项目结构

- `backend_spring/`：Java 17 / Spring Boot 3.3.5，源码位于 `src/main/java/com/lovezs/`，按 controller、service、repository、entity、security 分层。
- `frontend_vue/`：Vue 3 + TypeScript + Vite，`src/api` 封装请求，`views` 为页面，`components` 为组件，`stores` 为 Pinia 状态。
- `docker-compose.spring.yml`：生产部署入口；`docker-compose.dev.yml`：本地开发服务。
- `data/`、`logs/`、`backups/` 为运行数据，禁止提交。

## 构建与测试

后端在 `backend_spring/` 执行 `mvn -B test` 或 `mvn -B package`。
前端在 `frontend_vue/` 执行 `npm ci`、`npm run dev`、`npm run build`。当前没有前端单元测试脚本，构建包含 TypeScript 检查。
开发配置加载、数据库准备见 `QUICKSTART.md`；生产操作见 `DEPLOYMENT.md`。

## 兼容与安全

保持现有 API 路径、尾斜杠、响应结构、JWT 和 PBKDF2 密码兼容。`DjangoPasswordEncoder` 是仍在使用的 Java 兼容代码，不是旧后端。
数据库配置为 `ddl-auto=none`，不自动建表；不要让 Hibernate 修改生产 schema。新环境需先导入可信 schema 或备份。
生产配置位于 `backend_spring/.env.prod`，禁止提交真实环境变量、密钥、证书、媒体、数据库和 jar。
不要在低内存生产机上运行 Maven 构建。未经授权，不重启服务、覆盖已有改动或操作生产数据。

## 风格与提交

Java 使用 4 空格缩进，Vue / TypeScript 使用 2 空格，遵循现有代码风格。提交采用 Conventional Commits，说明变更原因与验证结果。
