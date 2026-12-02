# 后端迁移与兼容性

线上后端已切换为 Spring Boot 3.3.5 / Java 17。当前版本移除了旧 Django 源码和旧生产 Compose，保留 `backend_spring/` 与 `docker-compose.spring.yml`。

## 保留的契约

- `/api/` 前缀、尾斜杠、前端使用的字段和分页响应结构。
- 现有 PostgreSQL 表名、列名、外键与业务数据。
- SimpleJWT 风格的 HS256 token，兼容字符串和数字形式的 `user_id`。
- `DjangoPasswordEncoder` 对既有 PBKDF2 密码哈希的支持。该 Java 类不是旧 Python 后端，不可随旧目录删除。
- 原有媒体目录及已生成的缩略图、压缩图。

生产配置从旧后端目录迁移至 `backend_spring/.env.prod`，保持内容不变，以免数据库连接或现有登录状态失效。该文件不纳入 Git。

## 限制

- `ddl-auto=none`，不会创建、修改或校验表结构。新环境需要导入可信 schema 或备份；后续数据库变更须单独设计和验证迁移。
- Django Admin 不再提供服务；不要继续使用 `manage.py`、Gunicorn 或旧部署命令。
- JVM 不内置 WebP 编码和 HEIC 解码。未配置 `MEDIA_CONVERTER_COMMAND` 时，新上传媒体不自动生成派生图；已有派生图保留。
- 无状态 JWT 登出依赖客户端清理 token，不等同于服务器吊销。

构建、部署和回滚见 `DEPLOYMENT.md`。旧后端可从 Git 历史查阅，但不属于当前运行依赖。
