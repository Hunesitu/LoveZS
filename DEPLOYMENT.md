# LoveZs 生产部署

当前生产架构为 Spring Boot + Vue + PostgreSQL 15 + Nginx，编排入口是 `docker-compose.spring.yml`。以下为运维参考，不应在未备份或未确认更新范围时直接执行部署。

## 配置与数据

- 根目录 `.env`：Compose 变量，如 `DB_NAME`、`DB_USER`、`DB_PASSWORD`、`VITE_API_URL`。
- `backend_spring/.env.prod`：后端数据库、JWT、CORS 等配置。
- `deploy/nginx/ssl/`：证书与私钥，名称对应 Nginx 配置。
- `data/postgres/`：PostgreSQL 数据。
- `data/media/`：原图、缩略图及压缩图。
- `frontend_dist`：Compose 命名卷，提供 Nginx 使用的前端构建产物。

仅在新环境且文件不存在时从 `.env.prod.example`、`backend_spring/.env.example` 创建真实配置。两份配置中的数据库变量必须一致；既有环境必须保留 JWT 签名密钥和数据库凭据。配置文件应限制为管理员可读写，且不提交到 Git。

Spring 使用 `ddl-auto=none`，不会初始化空库或自动执行数据库迁移。新环境须先导入可信数据库备份或完整 schema；保留现有数据库和媒体目录，不要删除数据卷。密码编码器继续读取既有 PBKDF2 哈希，无须重置用户密码。

## 构建

生产机内存有限，默认使用 `backend_spring/Dockerfile.prebuilt`。在有 JDK 17+ 和 Maven 的构建机执行：

```bash
cd backend_spring
mvn -B clean package
```

将 `target/lovezs-api-1.0.0.jar` 上传到生产服务器相同目录。jar 不进入 Git。

前端预先验证：

```bash
cd frontend_vue
npm ci
npm run build
```

## 更新

在服务器项目根目录执行配置校验（不会启动或重启容器）：

```bash
docker compose -f docker-compose.spring.yml config --quiet
```

完成数据库、媒体、配置和当前镜像备份后，按批准的更新范围重建：

```bash
docker compose -f docker-compose.spring.yml build backend frontend-build
docker compose -f docker-compose.spring.yml up -d --no-build
```

若 Compose 顶层变量保存在根目录 `.env.prod` 而非 `.env`，以上各条命令均需加入 `--env-file .env.prod`。这与后端服务的 `env_file` 是两个不同配置来源。

构建机资源充足时，可通过 `SPRING_DOCKERFILE=Dockerfile` 选择多阶段源码构建；不要在小内存生产机上运行 Maven 构建。

## 检查

```bash
docker compose -f docker-compose.spring.yml ps
docker compose -f docker-compose.spring.yml logs --tail=100 backend
```

验证首页、`/api/health/`、登录、日记、上传和既有媒体。Nginx 监听 80/443，将 `/api/` 转发到 `backend:8000`；数据库不对公网映射端口。

## 回滚与历史

旧 Django 源码和旧生产 Compose 已从当前版本删除，不再是可直接切换的部署选项。回滚应使用事先保留并验证过的 Spring 镜像、前端产物和配置。历史 Django 代码仍在 Git 历史中，但恢复旧栈属于独立操作，不能仅更换 Compose 文件名。

本次源码清理只移动生产配置路径、删除旧后端并同步源码，不修改数据库、媒体和运行中的容器。
