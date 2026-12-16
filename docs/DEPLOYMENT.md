# Docker 部署

## 启动论坛

在 Linux 服务器上安装 Docker Engine 和 Docker Compose v2。MySQL 8.4 官方镜像提供 `amd64` 和 `arm64` 版本。首次构建会下载 Docker 镜像和 Maven 依赖。[MySQL 官方镜像支持的架构](https://hub.docker.com/_/mysql)

```bash
git clone https://github.com/Bloss-joker/thewaiter.git
cd thewaiter
cp .env.example .env
chmod 600 .env
```

编辑 `.env`，为 `DB_PASSWORD` 和 `MYSQL_ROOT_PASSWORD` 分别填写独立的强口令，例如用 `openssl rand -hex 32` 分别生成。Compose 自动读取项目根目录的 `.env`。如需邮箱注册和登录，在同一个文件中配置 `SMTP_*`。SSL 一般使用 465 端口，STARTTLS 一般使用 587 端口，具体以邮件服务商为准。[邮件配置说明](../MAIL.md)

```bash
docker compose up --build -d --wait
docker compose ps
curl -fsS http://localhost:8186/actuator/health/readiness
```

访问 [http://localhost:8186/](http://localhost:8186/)。部署在远程服务器时，将 `localhost` 换成服务器公网 IP，在主机防火墙和适用的云安全组放行 `APP_PORT` 对应的 TCP 端口。默认使用 8186，可在 `.env` 修改。MySQL 的 3306 端口供 Compose 内部网络使用。

通过域名提供登录服务时，用 HTTPS 反向代理转发到应用。在同一台服务器的代理配置中将上游设为 `127.0.0.1:8186` 或实际 `APP_PORT`，保留原始 `Host`，清除客户端传入的 `Forwarded` 和 `X-Forwarded-*`，再由代理按实际请求设置 `X-Forwarded-Host` 和 `X-Forwarded-Proto`。在 `.env` 中设置 `APP_BIND_ADDRESS=127.0.0.1` 和 `SERVER_FORWARD_HEADERS_STRATEGY=framework`，让应用识别 HTTPS 请求。此时对外开放代理使用的 80 和 443 端口。[Spring Boot 反向代理配置](https://docs.spring.io/spring-boot/3.5/how-to/webserver.html#howto.webserver.use-behind-a-proxy-server)

## 数据库和健康检查

- MySQL 8.4 首次启动时创建 `DB_NAME` 和专用应用账号。Compose 使用该账号通过 TCP 查询数据库，检查成功后才启动应用。
- Spring Boot 的 `spring.sql.init.mode=always` 在应用启动时依次运行 JAR 内的 `schema.sql`、`positions.sql`、`messages.sql`、`channel.sql`、`auth.sql`。五个脚本使用 `CREATE TABLE IF NOT EXISTS`，首次启动创建表，后续启动可重复执行。[Spring Boot SQL 初始化](https://docs.spring.io/spring-boot/3.5/how-to/data-initialization.html)
- 应用使用 Actuator 的 `/actuator/health/readiness` 检查启动状态和 MySQL 连接。成功时返回 HTTP 200 和 `{"status":"UP"}`。[Spring Boot 健康检查](https://docs.spring.io/spring-boot/3.5/reference/actuator/endpoints.html#actuator.endpoints.health)
- 命名卷 `mysql_data` 挂载到 MySQL 的 `/var/lib/mysql`。重建容器或执行 `docker compose down` 后数据仍保留。请保留该卷，`docker compose down -v` 会连同数据一起删除它。MySQL 初始化变量仅用于空卷，已有账号口令需先在 MySQL 中修改，再同步更新 `.env`。[MySQL 官方镜像](https://hub.docker.com/_/mysql)

## 改动记录

- 添加 Maven 与 Temurin 21 JRE 的多阶段镜像构建，运行容器使用非 root UID。
- 添加 Compose 服务、数据库命名卷、应用端口和健康检查，并提供环境变量模板。
- Docker 构建上下文排除 `.local`、`target`、`.git` 和本地环境配置。Windows 仍使用现有的 `forum.ps1` 启停论坛，本地开发数据库与 Docker 卷各自独立。
