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

## 启用 Redis

默认部署只运行应用和 MySQL。需要 Redis 时，在 `.env` 中设置 `GUILD_REDIS_ENABLED=true`，然后运行以下命令。

```bash
docker compose --profile redis up --build -d --wait
```

Compose 内置的 Redis 仅通过容器网络访问，默认地址为 `redis:6379`。使用已有 Redis 时，设置 `REDIS_HOST`、`REDIS_PORT` 和服务所需的 `REDIS_PASSWORD`，再按普通 Compose 流程启动即可。在 Windows 使用 `forum.ps1` 时，可在启动前通过 PowerShell 环境变量设置同样的配置。本地 Redis 的默认地址为 `127.0.0.1:6379`。

- 游客的岗位列表（含「最多点赞」所用的数据）缓存 30 秒。新增、修改、删除岗位及变更点赞、讨论和作者资料时，事务提交后会清除缓存。已登录用户的收藏、点赞和作者标记按当前账号从 MySQL 查询。
- 按客户端 IP 和接口分别计数，窗口从首次请求起持续 60 秒。发布岗位每 IP 允许 30 次，申请验证码允许 12 次。超过阈值返回 HTTP 429，包含中文提示和 `Retry-After` 响应头。反向代理应按上文设置可信转发头，以便应用识别客户端 IP。
- 邮箱验证码、单邮箱重发冷却、失败次数与一次性校验保持原有逻辑。Redis 不可用时，岗位列表回源 MySQL，发信仍受原有内存配额和 MySQL 冷却约束，应用就绪状态仍取决于 MySQL。

## 改动记录

- 添加 Maven 与 Temurin 21 JRE 的多阶段镜像构建，运行容器使用非 root UID。
- 添加 Compose 服务、数据库命名卷、应用端口和健康检查，并提供环境变量模板。
- 添加可选 Redis、公共岗位缓存和发布岗位及验证码接口的限流。
- Docker 构建上下文排除 `.local`、`target`、`.git` 和本地环境配置。Windows 仍使用现有的 `forum.ps1` 启停论坛，本地开发数据库与 Docker 卷各自独立。
