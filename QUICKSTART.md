# LoveZs 本地开发

## 1. 准备环境

安装 JDK 17+、Maven 3.9+、Node.js 22.12+ 和 Docker Compose。在仓库根目录执行：

```bash
cp .env.example .env
docker compose -f docker-compose.dev.yml up -d postgres
```

`.env.example` 的数据库配置与开发 Compose 中的 PostgreSQL 一致，仅用于本机开发。

## 2. 准备数据库

后端复用现有表结构，`ddl-auto=none` 不会创建表。必须先向开发数据库 `lovezs_dev` 导入可信的 schema 或脱敏备份；不要连接生产库进行开发。当前仓库不提供空库初始化脚本，也不再提供 Django 管理命令。

## 3. 启动后端

Spring 不会自动加载 `.env`，通过启动参数显式导入根目录的本地配置：

```bash
cd backend_spring
mvn spring-boot:run -Dspring-boot.run.arguments="--spring.config.import=optional:file:../.env[.properties]"
```

后端监听 8000，健康检查为 `/api/health/`。上传目录默认由示例中的 `MEDIA_ROOT=../data/media` 指定。`.env` 请保持 `KEY=value` 格式，不要使用 shell 的 `export` 语句。

## 4. 启动前端

在另一个终端执行：

```bash
cd frontend_vue
npm ci
npm run dev
```

前端默认监听 5173，Vite 将 `/api` 和 `/media` 代理到本机 8000。完成数据库准备及依赖安装后，Windows 用户也可运行根目录 `start-dev.bat`。

## 5. 验证

```bash
cd backend_spring
mvn -B test
```

```bash
cd frontend_vue
npm run build
```

单元测试通过不代表数据库已初始化；运行功能前还需验证登录、日记及媒体读取。
