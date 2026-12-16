<div align="center">

<img src="src/main/resources/static/assets/logo.svg" width="76" alt="失业者公会">

# 失业者公会 · The Waiter

**现实可以失业，想象力永不下岗。**

一个以失业者为主的虚拟岗位论坛。在游戏、影视、小说的世界里发布岗位，也可以创造自己的世界，用金币、星尘，甚至两个完整的周末来发工资。

[![网站演示](https://img.shields.io/badge/网站演示-thewaiter.xyz-3168EF?style=for-the-badge)](https://thewaiter.xyz/)
[![反馈建议](https://img.shields.io/badge/反馈建议-GitHub_Issues-6A5ACD?style=for-the-badge)](https://github.com/Bloss-joker/thewaiter/issues)

![Java](https://img.shields.io/badge/Java-21-E76F00?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-3.5.14-6DB33F?logo=springboot&logoColor=white)
![MySQL](https://img.shields.io/badge/MySQL-8.4-4479A1?logo=mysql&logoColor=white)
![版本](https://img.shields.io/badge/版本-2.1-3168EF)

</div>

![失业者公会首页](docs/desktop.png)

## 🌍 网站演示

**[https://thewaiter.xyz/](https://thewaiter.xyz/)**

后续会继续增加功能，希望有更多的人来玩和提意见。

欢迎来发布一个脑洞岗位，聊聊你想象中的世界，或者说说哪里用起来不顺手。遇到问题、想到新功能，都可以在 [Issues](https://github.com/Bloss-joker/thewaiter/issues) 留言。

## 🎮 你可以在这里做什么

| 模块 | 玩法 |
| --- | --- |
| 虚拟岗位广场 | 自由设定岗位、世界观、地点、报酬和结算周期，支持分类、搜索、排序、收藏和随机逛逛 |
| 招聘详情 | 填写职责、任职要求、加分项和联系人，点击「立即沟通」开启对话 |
| 世界图鉴 | 按作品与原创世界聚合岗位，继续扩展彼此的设定 |
| 伪简历 | 写下自我介绍、对公会的理解、脑补过的世界和理想岗位，实时预览并保存 |
| 站内消息 | 双向私聊、未读提示、快捷招呼，以及发送确认后的伪简历副本 |
| 语音通话 | 已登录成员之间通过 WebRTC 拨打、接听、静音和挂断 |
| 世界频道 | 公告、系统提示、闲聊、吐槽、脑洞和求助，支持发言、回复和点赞 |
| 邮箱账号 | 游客可以浏览岗位和论坛。发布、沟通、收藏及其他个人操作需先通过邮箱验证码登录 |

### 如果工作可以由我们自己定义

| 岗位 | 世界 | 报酬 |
| --- | --- | --- |
| 霍格沃茨夜巡员 | 哈利·波特 | 320 金加隆 / 月 |
| 史莱姆饲养员 | 原神 | 80,000 摩拉 / 月 |
| 汤屋夜班接待员 | 千与千寻 | 3,000 金币 / 晚 |
| 周一取消委员会干事 | 平行星期八 | 4 个周末 / 月 |
| 废话翻译官 | 工位博物馆 | 半天清静 / 句 |

项目自带 **24 个虚拟岗位、76 条岗位回复，以及 16 条频道发言和 19 条频道回复**。示例招聘者会发送虚构邀约，并在收到首次消息后自动回复。

## 🖼️ 界面预览

像素风冒险场景、岗位卡片和公会头像贯穿整个界面，适配桌面与手机。

| 岗位详情 | 消息中心 |
| --- | --- |
| ![岗位详情](docs/position.png) | ![消息中心](docs/chat.png) |

| 伪简历 | 世界频道 |
| --- | --- |
| ![伪简历](docs/resume.png) | ![世界频道](docs/forum.png) |

<details>
<summary><b>展开查看邮箱登录与手机界面</b></summary>

<br>

![邮箱登录](docs/login.png)

| 手机端聊天 | 手机端论坛 | 手机端登录 |
| --- | --- | --- |
| ![手机端聊天](docs/chat-mobile.png) | ![手机端论坛](docs/forum-mobile.png) | ![手机端登录](docs/login-mobile.png) |

</details>

## 🛠️ 技术栈

| 层级 | 技术 |
| --- | --- |
| 后端 | Java 21、Spring Boot 3.5.14、Spring JDBC |
| 数据库 | MySQL 8.4，utf8mb4 字符集 |
| 前端 | 原生 JavaScript 模块、HTML、CSS、SVG |
| 语音与邮件 | WebRTC、Spring Mail、SSL / STARTTLS SMTP |
| 构建与验证 | Maven、JUnit、MockMvc、Playwright |

前端资源由 Spring Boot 同源提供。帖子、互动、简历、会话和账号数据存储在 MySQL。登录会话使用 HttpOnly Cookie，服务端保存令牌摘要。

## 🐳 Docker 部署

安装 Docker Engine 和 Docker Compose v2 后，在项目根目录复制环境变量模板，填写 `DB_PASSWORD` 和 `MYSQL_ROOT_PASSWORD`。

```bash
cp .env.example .env
docker compose up --build
```

启动后可访问 [http://localhost:8186/](http://localhost:8186/)。Linux 公网访问、HTTPS 反向代理、邮箱验证码、MySQL 持久化和可选 Redis 的配置见 [Docker 部署指南](docs/DEPLOYMENT.md)。

## 🚀 本地运行

需要 **JDK 21、MySQL 8.4 和 Maven 3.9**。

### Windows 快速启动

```powershell
git clone https://github.com/Bloss-joker/thewaiter.git
Set-Location thewaiter
.\forum.ps1 start
```

浏览器访问 **http://127.0.0.1:8186/**。

脚本首次运行会构建 JAR，并在项目的 `.local` 目录创建独立的 MySQL 开发实例，端口为 `33864`。默认寻找 `C:\Program Files\MySQL\MySQL Server 8.4`，其他安装位置可以通过 `MYSQL_HOME` 指定。

| 命令 | 用途 |
| --- | --- |
| `.\forum.ps1 start` | 启动论坛 |
| `.\forum.ps1 stop` | 停止论坛与本项目开发数据库 |
| `.\forum.ps1 restart` | 重新构建并启动 |
| `.\forum.ps1 build` | 停机时构建 JAR |
| `.\forum.ps1 test` | 在独立的 `guild_test` 库运行后端测试 |

### 使用自己的数据库

先创建 utf8mb4 数据库和专用账号，通过运行环境注入 `DB_URL`、`DB_USER`、`DB_PASSWORD`，随后构建并启动。

```shell
mvn package -DskipTests
java -jar target/guild-board.jar
```

程序启动时自动创建表。默认监听 `127.0.0.1:8186`，可通过 `SERVER_ADDRESS`、`SERVER_PORT` 调整。示例内容由 `GUILD_SEED` 控制，首次启动前设为 `false` 可从空社区开始。

### 配置邮箱验证码

Windows 下运行以下命令，按提示设置发信邮箱并重启论坛。

```powershell
.\setup-mail.ps1
.\forum.ps1 stop
.\forum.ps1 start
```

支持 QQ、163 和自定义 SMTP。验证码为 6 位数字，5 分钟有效，重发间隔为 60 秒。配置脚本使用 Windows DPAPI 加密保存授权码。其他环境可以通过 SMTP 环境变量配置。[查看邮件配置说明](MAIL.md)

## 📁 项目结构

```text
thewaiter/
├── src/main/java/community/guild/   # 岗位、消息、频道、认证与邮件服务
├── src/main/resources/
│   ├── static/                     # 前端界面与本地素材
│   ├── *.sql                       # 表结构
│   └── *.json                      # 虚构岗位与频道示例
├── src/test/java/                  # 后端测试
├── src/test/ui/                    # 浏览器流程测试
├── docs/                          # 界面截图与开发说明
├── forum.ps1                      # 本机启动、构建与测试
├── database.ps1                   # 独立开发数据库
├── setup-mail.ps1                 # 发信配置
└── pom.xml
```

开发配置、接口清单和测试操作见 [开发说明](docs/DEVELOPMENT.md)。插画制作说明见 [视觉素材](ART.md)。

## 🧪 验证情况

当前版本已有 **28 个后端测试用例**，覆盖账号注册登录、验证码、岗位权限、私信、伪简历和频道互动。

浏览器流程验证覆盖游客登录拦截、双账号发帖与聊天、伪简历发送、模拟音频通话，以及本机 SMTP 收件箱中的验证码注册登录。

验证码功能需要配置发信账号。语音通话需要浏览器授权使用麦克风，跨网络连接取决于网络条件与 WebRTC 中继配置。

## 💬 一起把公会建起来

这个项目会持续迭代。欢迎带着奇怪的工作、想象中的世界和真实的使用感受来玩。

- **试玩与交流** — 来 [网站演示](https://thewaiter.xyz/) 发布岗位，参与世界频道。
- **问题反馈** — 在 [Issues](https://github.com/Bloss-joker/thewaiter/issues) 写下复现步骤、预期表现和实际表现。
- **功能建议** — 告诉我们你想要什么玩法、遇到了什么困扰，或希望进入哪个世界。
- **贡献代码** — 欢迎提交 Pull Request，较大的功能可以先开 Issue 讨论。

所有岗位和示例邀约均为虚构创作。请保护自己与其他成员的隐私。

---

<div align="center">

**欢迎来公会坐坐。你的下一个岗位，也许只差一个脑洞。**

[网站演示](https://thewaiter.xyz/) · [反馈与建议](https://github.com/Bloss-joker/thewaiter/issues)

</div>
