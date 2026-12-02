# LoveZs

情侣日记与回忆网站，当前采用 Spring Boot + PostgreSQL + Vue 3。

## 功能

- 日记、Markdown、标签、心情、评论、收藏与置顶
- 照片上传、爱心照片墙及媒体预览
- 重要日、纪念日与恋爱天数
- 数字炸弹游戏、通知、用户设置和备份导出

## 技术栈与目录

| 部分 | 技术 | 目录 |
|---|---|---|
| 后端 | Java 17、Spring Boot 3.3.5、Spring Security、JPA、Maven | `backend_spring/` |
| 前端 | Vue 3、TypeScript、Vite 7、Pinia、Tailwind CSS 4 | `frontend_vue/` |
| 数据库 | PostgreSQL 15 | Docker 持久化目录 `data/postgres/` |
| 部署 | Docker Compose、Nginx、HTTPS | `docker-compose.spring.yml`、`deploy/` |
| 媒体 | 原图及派生图 | `data/media/`（不提交到 Git） |

旧 Django 后端及其生产 Compose 文件已移除。保留现有 PostgreSQL 表结构、用户密码格式、JWT 和 API 契约兼容逻辑，不需要重置账号或迁移线上数据。

## 开发与验证

需要 JDK 17+、Maven 3.9+、Node.js 22.12+ 和 Docker Compose。初始化配置与数据库准备见 `QUICKSTART.md`。

```bash
cd backend_spring
mvn -B test
mvn -B package
```

```bash
cd frontend_vue
npm ci
npm run dev
npm run build
```

后端单元测试不需要生产数据库；前端当前没有独立的测试脚本，`npm run build` 包含 TypeScript 检查。

## 数据库与部署注意事项

- `spring.jpa.hibernate.ddl-auto=none`，不会自动创建、修改或校验数据库表。新环境必须先导入可信的 schema 或数据库备份，不能直接使用空库。
- 生产环境采用 `backend_spring/.env.prod`；Compose 顶层配置使用根目录 `.env`，或显式指定 `--env-file .env.prod`。
- 升级时保留现有数据库凭据和 `JWT_SECRET_KEY`。不要用示例文件覆盖已有生产配置。
- 生产机默认用 `Dockerfile.prebuilt`，先在构建机生成 jar，再上传到 `backend_spring/target/`。完整步骤见 `DEPLOYMENT.md`。
- 密钥、TLS 证书、数据库、媒体、备份和构建产物均不提交到 Git。

接口统一位于 `/api/`，使用尾斜杠；健康检查为 `/api/health/`。后端兼容性说明见 `MIGRATION.md`。

项目仓库：https://github.com/Hunesitu/LoveZS
