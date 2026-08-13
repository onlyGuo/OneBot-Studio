# OneBot Studio

一个可直接以单个 Spring Boot JAR 部署的 OneBot 11 管理端。界面采用 JetBrains IDE 风格，提供多 Bot 连接管理、会话/联系人/群聊操作，以及基于 GraalJS 的事件自动化脚本。

可以通过 JSAPI 的方式直接在线定制你的机器人，进行灵活的功能扩展。

## 功能预览

### Bot 操作面板

![OneBot Studio Bot 操作面板](docs/1.png)

### 事件处理脚本

![OneBot Studio 事件处理脚本](docs/2.png)

### 脚本开发帮助

![OneBot Studio 脚本开发帮助](docs/3.png)

## Docker Container

```bash
docker run -d \
  --name onebot-studio \
  --restart unless-stopped \
  -p 8081:8081 \
  -v onebot-studio-data:/app/data \
  guoshengkai/onebot-studio:latest
```

访问 `http://localhost:8081`。首次启动且用户表为空时，应用会创建用户名 `admin`，并仅在这一次把随机密码写入启动日志：

```bash
docker logs onebot-studio
```

登录后必须立即修改密码。数据保存在 Docker volume `onebot-studio-data` 中。镜像同时支持 `linux/amd64` 与 `linux/arm64`。

> 请妥善保存首次密码，并避免将包含密码的首次启动日志发送到公共日志平台。系统只保存 BCrypt 哈希，无法从数据库恢复原密码。

## 本地运行

```bash
./mvnw clean package
java -jar target/onebot-studio-0.0.1-SNAPSHOT.jar
```

数据默认保存在当前目录的 `data/` 中；可通过环境变量 `ONEBOT_DATA_DIR` 指向其他持久化目录。

## 开发

后端需要 Java 17 或更新版本，推荐使用标准 OpenJDK 17+ 运行。本项目已将 GraalJS 24.2.1 作为 Maven 依赖嵌入应用，无需另外安装 GraalVM。脚本引擎使用独立的子优先类加载器，避免 Oracle GraalVM 17 等发行版内置的旧 Polyglot/Truffle 模块覆盖应用依赖；检测到这种旧模块布局时，会自动对脚本使用安全的 Truffle 解释执行模式，从而避开不兼容的 libgraal JNI，其他后端功能不受影响。

前端可独立热更新：

```bash
cd webui
npm install
npm run dev
```

Vite 开发服务器会把 `/api` 代理到本地 Spring Boot。生产构建由 Maven 自动完成：它安装固定版本的 Node/npm、执行 `npm ci` 和 `npm run build`，再把 `webui/dist` 复制到 JAR 的 `static/` 目录。服务端资源解析器会为非 API、非静态文件路径回退到 `index.html`，因此 Vue History 路由可直接刷新。

只验证后端编译时，可以跳过前端插件：

```bash
./mvnw -Dfrontend.skip=true -DskipTests compile
```

## 运行时结构

- SmartMybatis 3.0.1 + H2 文件数据库，启动时执行增量表结构同步。
- onebot4j-sdk 1.0.1 管理 OneBot 11 正向 WebSocket、自动重连和动作调用。
- 每个 Bot 使用独立的单线程 GraalJS Context；热更新失败时继续运行上一份有效脚本。
- 脚本不具备文件、原生类、环境变量或创建线程权限；网络与模型访问仅能通过受控的 `http`、`llm` 桥接 API，OneBot 操作通过当前 Bot 的专属 API 完成。
- Bot 状态、消息和脚本日志通过带会话 Cookie 的 SSE 实时推送。

完整的脚本 API、事件模型、示例和安全说明可在登录后的“脚本帮助”中查看；Monaco 编辑器会自动加载同一份 `d.ts` 类型定义。
