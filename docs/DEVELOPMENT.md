# 失业者公会

一座虚拟岗位论坛。可以去霍格沃茨值夜班，也可以在自己创造的世界领两天完整的周末。所有岗位都是虚构创作。

[本机入口](http://127.0.0.1:8186/) · [桌面预览](desktop.png) · [手机预览](mobile.png) · [职位详情](position.png) · [消息](chat.png) · [伪简历](resume.png) · [世界频道](forum.png)

## 2.1 版 · 邮箱验证码

[邮箱登录](http://127.0.0.1:8186/#login) · [注册账号](http://127.0.0.1:8186/#register) · [发信配置说明](../MAIL.md) · [登录预览](login.png) · [注册预览](register.png)

**站点管理员只需配置一次发信邮箱。** 在项目目录运行 `.\setup-mail.ps1`，按提示输入服务商的 SMTP 授权码。运行 `.\forum.ps1 stop` 和 `.\forum.ps1 start` 加载设置。支持 QQ 邮箱、163 邮箱和自定义 SSL / STARTTLS。脚本在当前 Windows 账户下加密保存授权码。游客可以浏览岗位与频道。登录、注册需要邮件服务。不要将授权码发到聊天里。

- 注册后，当前访客的岗位、收藏、私信、频道记录和伪简历跟随邮箱账号。旧访客令牌立即失效。
- 已有账号使用六位邮箱验证码免密码登录。登录时保留此浏览器原有的独立访客资料，退出账号后回到游客浏览模式。注册和登录均不会把两个不同成员的数据合并。
- 验证码有效期 5 分钟，注册和登录不能混用。相同邮箱的未使用验证码需间隔 60 秒才能重发。输错 5 次后需重新获取。验证码成功使用后失效，服务重启后未使用的验证码也会失效。
- 每个设备登录状态独立，有效期 30 天。退出只撤销本设备当前会话。重新登录需要能接收邮件。
- 示例界面使用隔离的测试发件服务。正式投递请遵循 [MAIL.md](../MAIL.md)，普通用户无需接触发信配置。

## 公会功能

- **岗位详情**展示联系人、经验、学历、岗位职责、任职要求和加分项。发布时每行填写一项，空白的拓展段落不会显示。没有指定联系人的岗位使用作者昵称。旧版数据升级时只增加新表，并为原有示例岗位补全资料。
- **[伪简历](http://127.0.0.1:8186/#resume)** 支持实时预览。保存的内容只向本人展示，发送前会再次展示将发送的版本。收件人保留当时的副本。请避免填写现实中的敏感资料。
- **[消息](http://127.0.0.1:8186/#messages)** 按求职者和岗位区分会话。点击别人的岗位后选「立即沟通」，在私聊里打招呼、发文字或发送伪简历。招聘者可在「我发布的」里查看收到的消息。删除岗位会保留双方已有的私信和简历副本。启用示例数据时，虚拟联系人提供两条示例邀约及首次自动回复。
- **语音通话**仅在两位已登录成员之间开放。用两个独立的登录账号分别发布岗位和发起沟通，可以在本机测试。双方需要保持页面打开，在拨打和接听时允许使用麦克风。接通后可以静音或挂断。请每位成员使用一个标签页接听。
- **[世界频道](http://127.0.0.1:8186/#forum)** 提供公告、系统提示、闲聊、吐槽、脑洞和求助。成员能发言、回复、点赞和删除自己的内容。公告和系统提示由示例数据提供，普通访客不能伪造官方类型。频道有更新时点击提示加载。

消息和未读数每隔数秒刷新。通话使用 WebRTC 在浏览器之间直接传送音频，服务器只在内存中短暂保留信令，最长 40 秒，不录音。当前未配置公网穿透或中继服务。若跨网络使用，语音可能无法接通。

## 本机使用

Windows 上使用 Java 21、MySQL 8.4 和 PowerShell。压缩包里包含编译好的 `target/guild-board.jar`。解压后在含有 `forum.ps1` 的目录里打开 PowerShell，运行以下命令。

```powershell
.\forum.ps1 start
```

浏览器打开 **http://127.0.0.1:8186/**。固定使用同一个地址和浏览器，地址切换为 localhost 后浏览器会分配另一份 Cookie。

| 命令 | 作用 |
| --- | --- |
| `.\forum.ps1 start` | 启动本机数据库和网页，已有 JAR 就直接使用 |
| `.\forum.ps1 stop` | 关闭论坛和专用 MySQL 实例，保留帖子和身份数据 |
| `.\forum.ps1 restart` | 重新编译打包并启动，适合改动源码后使用 |
| `.\forum.ps1 build` | 论坛停机时仅打包 |
| `.\forum.ps1 test` | 在独立的 guild_test 库中运行集成测试 |

默认使用 `C:\Program Files\MySQL\MySQL Server 8.4` 下的程序。其他安装位置请先设定 `$env:MYSQL_HOME` 为含 bin 文件夹的 MySQL 安装目录。脚本只监听本机，另建端口 33864 的独立 MySQL 实例，不改动 Windows 的 MySQL84 服务。首次启动会生成随机数据库口令并初始化表结构。

**请保留并妥善保护 `.local` 目录**。这个文件夹包含 MySQL 数据文件、凭据和日志，不能上传到代码仓库或随项目分享。排查问题可看 `.local/server.log`、`.local/errors.log` 与 `.local/mysql/mysql.log`。更换机器请对 guild_board 库做数据库备份和还原。分发包只含示例帖子，不含本机数据。

## 逛公会

- 免注册即可参与。点击右上角头像编辑昵称、从 8 个像素头像里选一个，或查看自己发布的岗位。
- 在岗位广场按类型、热度、讨论数、时间筛选排序。按 `/` 搜索岗位、地点、世界、作者或正文。点「随机逛逛」会随机打开一个岗位。
- 在世界图鉴中进入某个世界，再点发布会自动填入这个世界。也可输入全新的世界、地点、报酬、货币和结算周期。金额支持文字。
- 「来点灵感」会从 5 个原创模板中填入一份可以改写的草稿，再点击可换一份。点击发布后其他访客刷新就能看到。
- 岗位详情可以讨论、点赞、收藏、复制链接。作者可以修改和删除自己的帖子，删除岗位时会一并删除讨论。登录成员可删除自己的回复。
- 匿名访客 Cookie 有效期为一年。服务端只保存随机身份令牌的摘要。未注册前请保留 Cookie，清除后无法恢复原访客身份。昵称可以重复。

## 开发

后端使用 Java 21、Spring Boot 3.5.14、Spring JDBC 和 MySQL，前端使用原生 JavaScript 模块、CSS 和 SVG，由同一进程提供。不需要额外的前端开发服务器。项目图片和图标均在本地，[横幅的生成提示词](../ART.md)已保存。

- `src/main/java/community/guild` 存放 REST 控制器、访客身份、校验逻辑、SQL 存取和示例数据初始化。
- `src/main/resources/schema.sql` 创建原有四张表。`positions.sql`、`messages.sql` 和 `channel.sql` 增加岗位详情、伪简历、会话、消息和频道相关表。`positions.json` 与 `channel.json` 提供示例岗位扩展信息和 16 条频道发言。
- `src/main/resources/seed.json` 含 24 个虚构岗位和 76 条示例回复，发布者、时间和初始点赞量均为演示数据。只有首次启动且成员表为空时才导入。若想从空库开始，在首次启动前设置 `$env:GUILD_SEED = "false"`。
- `src/main/resources/static` 包含界面和本地素材。
- `auth.sql` 会在原数据库上增加账号、登录会话及验证码三张表。邮箱标准化后保存，验证码存储为带密钥摘要。
- `src/test/java` 包含 27 个测试用例。数据库测试要求库名以 `_test` 结尾，未提供 `GUILD_TEST_URL` 时跳过相关测试。
- `src/test/ui/auth.cjs` 在本机临时 SMTP 收件箱和单独的 8187 端口上验证验证码流程。需要先构建 JAR，给测试进程设置仅用于本次测试的回环 MySQL `DB_URL`、`DB_USER`、`DB_PASSWORD`。请使用独立的临时测试库，脚本会在该库创建示例和注册记录。
- 准备好打包的 JAR 与专用测试数据库环境变量（`DB_URL` 指向本机的 `_test` 库，另设 `DB_USER` 和 `DB_PASSWORD`），用已安装 Playwright 和 Chrome 的 Node.js 环境依次运行 `node src/test/ui/forum.cjs` 和 `node src/test/ui/community.cjs`。脚本通过本地测试邮箱注册账号。第二套验证双账号私聊、简历、模拟音频通话和频道互动。测试会创建并移除临时岗位和发言，测试访客及其会话会留在库中。

从源码构建需 Maven 3.9 和 JDK 21。Windows 脚本先尝试使用本机 Maven 离线缓存，若依赖不足则按 Maven 的常规配置重试。其他平台可执行 `mvn package` 后单独运行 JAR。

## 接入已有的 MySQL

先准备独立的 UTF-8 数据库和对该库有建表、读写权限的专用账号。以下为 PowerShell 示例。通过环境注入口令。直接运行 JAR 时不会启动附带的开发数据库。

```powershell
$env:DB_URL = "jdbc:mysql://127.0.0.1:3306/guild_board?serverTimezone=UTC&characterEncoding=utf8"
$env:DB_USER = "guild"
$env:DB_PASSWORD = (Get-Credential -UserName guild -Message "MySQL").GetNetworkCredential().Password
java -jar target/guild-board.jar
```

服务默认绑定 127.0.0.1 和 8186 端口。直接运行 JAR 可用 `SERVER_ADDRESS` 与 `SERVER_PORT` 配置。公开接口供游客浏览。登录后可访问私信、伪简历以及个人收藏、点赞和所有权状态，写操作需同源，POST、PUT 使用 JSON。

| 接口 | 操作 |
| --- | --- |
| `/api/auth/status` | GET 当前身份、脱敏邮箱和发信配置状态 |
| `/api/auth/code` | POST 传入 email 和 purpose（login 或 register）获取验证码 |
| `/api/auth/register`、`/api/auth/login` | POST 传入 email、code，注册还可填写 nickname |
| `/api/auth/logout` | POST 退出当前设备 |
| `/api/me` | GET 建立或读取访客资料，PUT 更新昵称和头像 |
| `/api/jobs` | GET 返回按时间排序的岗位，POST 创建 |
| `/api/jobs/{id}` | GET 返回岗位与讨论，PUT 编辑，DELETE 删除 |
| `/api/jobs/{id}/like`、`/api/jobs/{id}/save` | PUT 传入布尔字段 active 设置点赞或收藏状态 |
| `/api/jobs/{id}/comments`、`/api/comments/{id}` | 前者 POST 传入 body 回复，后者 DELETE 删除回复 |
| `/api/resume` | GET、PUT 读取和保存本人伪简历 |
| `/api/chats` | GET 会话列表，POST 传入 jobId 打开会话 |
| `/api/chats/{id}/messages` | GET 会话记录，POST 发送文本或伪简历 |
| `/api/chats/{id}/read` | PUT 标记已读至 lastId |
| `/api/inbox`、`/api/chats/{id}/signals` | GET 未读数与来电信令，POST 传送通话信令 |
| `/api/channel` | GET 频道及回复，POST 发表话题 |
| `/api/channel/{id}/like`、`/api/channel/{id}/replies` | PUT 点赞或取消，POST 回复 |
| `/api/channel/{id}`、`/api/channel/replies/{id}` | DELETE 移除自己的发言或回复 |

## 开放范围

当前为本机试用版。复制的本机链接只能在同一台机器上打开。数据存在 MySQL 中，列表一次读取后由前端完成搜索和分批显示。邮箱登录依赖收件箱访问权。计划公开运营时应完善账号恢复、内容审核、举报、全站限流和服务器端分页，配置域名、HTTPS、备份与隐私管理，并决定是否保留示例数据。
