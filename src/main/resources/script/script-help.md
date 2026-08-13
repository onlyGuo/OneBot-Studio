# OneBot 事件脚本指南

每个 Bot 都有一份独立脚本，并运行在该 Bot 专属的 GraalJS 单线程环境中。编辑器按
`Ctrl+S`（macOS 为 `Cmd+S`）后，服务端先在新的隔离环境中加载候选脚本；只有语法和顶层
代码都执行成功才会替换当前活动版本。候选脚本失败、超时或抛错时，旧版本继续工作，错误会
显示在编辑器和日志区。

## 最小示例

```js
onPrivateMessage((event) => {
  if (event.raw_message === '/ping') {
    sendPrivateMessage(event.user_id, 'pong');
  }
});

onGroupMessage((event) => {
  if (event.raw_message === '/id') {
    sendGroupMessage(event.group_id, `你的 QQ ID 是 ${event.user_id}`);
  }
});

onError(({ source, error }) => {
  console.error('处理器执行失败', source, error.message);
});
```

编辑器会从 `/api/script/definition` 加载完整的 `script-api.d.ts`，因此事件字段、消息段和
所有 `bot` 方法都有自动补全。本文档可从 `/api/script/help` 获取。

## 生命周期与保存行为

脚本记录同时保存两个版本：

- **草稿**：编辑器最近一次提交的文本，即使内容有错误也会保留，刷新页面不会丢失。
- **活动版本**：最近一次成功加载的文本，只有验证成功才会更新。

保存默认会验证并热替换。脚本禁用时不会接收事件；重新启用或点击重载会创建新的 Context。
服务进程重启后，所有处于启用状态的活动版本都会自动恢复。每次重载都会清除旧 Context 中的
变量、闭包和监听器，因此不要依赖跨重载的内存状态；需要长期保存的数据应交给外部服务或通过
OneBot 实现自身提供的 API 管理。

## 安全边界

脚本环境默认拒绝：

- 文件和其他直接 IO（网络仅能经 `http`/`llm` 桥接访问）；
- 创建线程、进程或加载原生代码；
- 读取环境变量；
- `Java.type`、宿主类查找和任意 Java 反射；
- 跨语言 Polyglot 访问和 `System.exit`。

脚本只能使用页面声明的 JavaScript 标准能力、`console`、事件注册函数以及受控的 `bot`、`http`、`llm` API。
单个 OneBot action、脚本加载和事件处理都有超时。事件处理超时会强制销毁 Context，并用最后
活动版本自动重建。为避免阻塞同一个 Bot 后续事件，不要执行无限循环或长时间 CPU 计算。

## 事件监听

### 推荐：注册式监听

```js
const unsubscribe = onMessage((event) => {
  console.log(event.message_type, event.raw_message);
});

// 不再需要时可注销
// unsubscribe();
```

可用的具名监听器：

| 监听器 | 触发条件 |
| --- | --- |
| `onMessage` | 私聊和群聊消息（包括实现上报的 `message_sent`） |
| `onPrivateMessage` | `message_type === 'private'` |
| `onGroupMessage` | `message_type === 'group'` |
| `onNotice` | 所有通知事件，例如群成员变化、撤回、禁言、文件上传 |
| `onRequest` | 所有好友/群请求 |
| `onFriendRequest` | 好友添加请求 |
| `onGroupRequest` | 加群申请或邀请 |
| `onMetaEvent` | 生命周期和心跳元事件 |
| `onLifecycle` | 连接生命周期变化 |
| `onHeartbeat` | 心跳事件 |
| `onEvent` | 每个事件最后都会触发一次，可用于审计或兜底 |
| `onError` | 任一处理器同步抛错或 Promise rejection |

也兼容传统的全局函数写法：

```js
function onNotice(event) {
  console.info('notice:', event.notice_type);
}
```

同一名字不要同时作为“注册函数”和“传统全局函数”使用，以免全局函数覆盖注册入口。多个处理器
时建议统一使用注册式写法。

### 按类型监听 `on(type, handler)`

```js
on('message.private', (event) => console.log('私聊', event.user_id));
on('notice.group_increase', (event) => console.log('新成员', event.user_id));
on('*', (event) => console.debug('原始事件', event));
```

运行时会生成以下别名：

- `*`、`event`；
- 原始 `post_type`，如 `message`、`notice`、`request`、`meta_event`；
- 详细类型，如 `private`、`group_increase`、`heartbeat`；
- `post_type.detail`、`post_type:detail` 和 `detail_post_type`；
- 有 `sub_type` 时还会生成 `post_type.detail.sub_type`。

因此可直接监听厂商新增的通知类型，无需等待管理端升级。

### 异步处理器

允许声明 `async` 处理器，Promise rejection 会自动进入 `onError`：

```js
onMessage(async (event) => {
  // bot.call 当前是同步 API；await 同样可以使用，便于以后组合异步逻辑。
  const status = await bot.getStatus();
  console.log(status);
});
```

脚本没有计时器或直接网络 IO；需要联网时使用受控的同步 `http`/`llm` API。不要创建永不结束的 Promise；事件总执行时间仍受服务端超时限制。

## HTTP 与流式传输

```js
const response = http.get('https://example.com/api/status');
console.log(response.status, response.body);

http.sse('https://example.com/events', (event) => {
  console.log(event.event, event.data);
});

// 非标准流：lines、json-lines/ndjson 或 raw
http.stream({ url: 'https://example.com/stream', mode: 'json-lines' }, (event) => {
  console.log(event.data);
});
```

HTTP 调用在服务端执行，支持请求方法、Headers、文本/JSON Body 和超时。普通响应与单条流事件均有
体积/数量上限；流式回调仍在当前 Bot 的脚本线程中同步执行，并受事件总超时约束（默认 5 分钟）。

## Agent4j LLM

Bot 属性页配置模型后可直接使用 Agent4j 2.3.5：

```js
const answer = llm.ask('用一句话概括这条消息：' + event.raw_message);
const session = llm.createSession({ name: '群聊助手', description: '回答简洁、准确' });
const first = llm.chat(session, '记住用户偏好简洁回答');
const second = llm.chat(session, '现在介绍一下 OneBot');
llm.closeSession(session);
```

支持 OpenAI Chat Completions、OpenAI Responses 和 Anthropic Messages。为保持脚本沙箱边界，
Agent4j 的文件、命令、计划和子 Agent 等内置宿主工具已关闭；脚本仅能使用配置好的模型问答与会话。

## 消息 API

最常用的全局快捷方法：

```js
sendPrivateMessage(userId, '文本');
sendGroupMessage(groupId, [
  { type: 'at', data: { qq: userId } },
  { type: 'text', data: { text: ' 你好' } },
]);
sendMessage('group', groupId, '统一发送入口');

deleteMessage(messageId);
const stored = getMessage(messageId);
sendLike(userId, 10);
```

这些方法也可通过 `bot.sendPrivateMessage`、`bot.sendGroupMessage` 等调用。需要 OneBot 原始参数时，
使用对象式方法：

```js
bot.sendGroupMsg({
  group_id: 123456,
  message: [{ type: 'image', data: { file: 'https://example/image.png' } }],
  auto_escape: false,
});
```

### 常用消息段

| 类型 | 关键字段 | 示例 |
| --- | --- | --- |
| `text` | `text` | `{type:'text', data:{text:'hello'}}` |
| `at` | `qq`，可为 `all` | `{type:'at', data:{qq:event.user_id}}` |
| `image` | `file`，可选 `url/type` | `{type:'image', data:{file:'base64://...'}}` |
| `record` | `file` | `{type:'record', data:{file:'https://...'}}` |
| `video` | `file` | `{type:'video', data:{file:'https://...'}}` |
| `reply` | `id` | `{type:'reply', data:{id:event.message_id}}` |
| `face` | `id` | `{type:'face', data:{id:'14'}}` |
| `share` | `url/title/content/image` | 网页分享 |
| `music` | `type/id` 或自定义字段 | QQ/网易云/虾米/自定义音乐 |
| `node` | `id` 或 `user_id/nickname/content` | 合并转发节点 |
| `json` / `xml` | `data` | 富文本卡片（谨慎处理不可信内容） |

不同 OneBot 实现对 URL、本地文件、Base64 和扩展消息段的支持不同，请以实现端文档为准。

## 请求处理

```js
onFriendRequest((event) => {
  const allowed = event.comment.includes('验证码');
  approveFriendRequest(event.flag, allowed, allowed ? '自动审核' : '');
});

onGroupRequest((event) => {
  if (event.sub_type === 'add') {
    approveGroupRequest(event.flag, event.sub_type, true);
  }
});
```

原始对象式方法分别是 `bot.setFriendAddRequest({...})` 和
`bot.setGroupAddRequest({...})`。

## 群管理

```js
kickGroupMember(groupId, userId, false);
banGroupMember(groupId, userId, 10 * 60);
bot.setGroupMuteAll(groupId, true);
bot.setGroupAdministrator(groupId, userId, true);
bot.setGroupMemberCard(groupId, userId, '新群名片');

bot.setGroupName({ group_id: groupId, group_name: '新群名' });
bot.setGroupLeave({ group_id: groupId, is_dismiss: false });
bot.setGroupSpecialTitle({
  group_id: groupId,
  user_id: userId,
  special_title: '贡献者',
  duration: -1,
});
```

踢人、禁言、设置管理员、退群/解散等操作不可逆或影响较大，建议校验操作者身份、群号以及事件
来源，并把决策记录到日志。

## 查询与账号状态

```js
const me = bot.getLoginInfo();
const friends = bot.getFriendList();
const groups = bot.getGroupList();
const group = bot.getGroupInfo({ group_id: 123456, no_cache: false });
const members = bot.getGroupMemberList({ group_id: 123456, no_cache: false });
const status = bot.getStatus();
const version = bot.getVersionInfo();
```

标准查询包括登录信息、陌生人、好友、群、群成员、群荣誉、Cookie/CSRF、媒体转换能力、状态和
实现版本。完整参数与返回类型请查看编辑器自动补全。

## 消息管理、文件和扩展能力

脚本封装了常见实现提供的扩展动作：

- 已读标记、群历史、合并转发、精华消息；
- 单向好友、好友备注、在线客户端、群 `@全体成员` 剩余次数；
- 群文件系统查询、上传、下载、创建/删除文件夹，私聊文件上传；
- QQ 资料、机型展示、OCR、URL 安全检查、VIP 信息；
- Guild/频道资料、成员、角色和频道消息。

示例：

```js
const history = bot.getGroupMsgHistory({ group_id: 123456, count: 20 });
bot.sendGroupForwardMsg({
  group_id: 123456,
  messages: [
    { type: 'node', data: { user_id: bot.id, nickname: 'Bot', content: '第一条' } },
    { type: 'node', data: { user_id: bot.id, nickname: 'Bot', content: '第二条' } },
  ],
});
```

扩展动作不是 OneBot 11 核心标准的一部分。若实现端不支持，会抛出 action 错误；请通过
`try/catch` 做兼容处理。

## 任意 OneBot Action

厂商扩展可以立即通过通用入口调用：

```js
try {
  const data = bot.call('vendor_custom_action', {
    foo: 'bar',
    nested: { enabled: true },
  });
  console.log('result', data);
} catch (error) {
  console.error('action failed', error.message);
}
```

参数只允许普通值、对象和数组；返回的 SDK Jackson `JsonNode` 会在服务端转换为普通
JavaScript/JSON 结构，不会把 Java 对象暴露到脚本或 Web 层。

## 日志

支持 `console.debug`、`console.log`、`console.info`、`console.warn` 和 `console.error`。
对象和数组会安全 JSON 化，循环引用显示为 `[Circular]`，BigInt 会以字符串形式输出。每条日志
包含严格递增的 `sequence`、UTC 时间戳和级别。

```js
console.info('bot', bot.id, { online: true });
```

日志保存于每 Bot 的有界内存环形缓冲区，同时通过实时事件 `script.log` 推送到页面。日志查询：

```text
GET /api/bots/{botId}/script/logs?after=123&limit=500
```

客户端应把响应的 `nextSequence` 用作下一次 `after`。若 `truncated` 为 `true`，说明客户端落后
太久，部分较旧日志已经被环形缓冲区淘汰。页面在自动滚动打开时跟随末尾；用户向上滚动会关闭
自动滚动，重新滚动到底部会恢复。

## 错误处理建议

```js
onGroupMessage((event) => {
  try {
    if (!event.group_id) return;
    const info = bot.getGroupInfo({ group_id: event.group_id });
    console.debug('群成员数量', info.member_count);
  } catch (error) {
    console.warn('无法查询群信息', error.message);
  }
});

onError(({ source, error, event }) => {
  console.error('未捕获脚本错误', { source, error, post_type: event.post_type });
});
```

- 对厂商扩展动作使用 `try/catch`；
- 在自动批准请求、踢人或禁言前校验全部 ID 与权限；
- 不要把 Token、Cookie、验证码或私人消息完整写入日志；
- 处理事件时先判断字段是否存在，因为 OneBot 实现可能增加或省略扩展字段；
- 大批量操作应限量，避免事件线程长时间被占用或触发实现端风控。

## REST 接口摘要

| 接口 | 说明 |
| --- | --- |
| `GET /api/bots/{id}/script` | 读取草稿、活动版本、启用/运行状态和最近错误 |
| `PUT /api/bots/{id}/script` | 保存 `{code, enabled?, activate?}`；`activate` 默认 `true` |
| `POST /api/bots/{id}/script/reload` | 重新验证当前草稿并按启用状态重建 Context |
| `GET /api/bots/{id}/script/logs` | 按 sequence 增量读取日志 |
| `DELETE /api/bots/{id}/script/logs` | 清空该 Bot 的内存日志 |
| `GET /api/script/definition` | Monaco 使用的完整 TypeScript 声明 |
| `GET /api/script/help` | 本文档 |

无效脚本属于正常编辑结果，保存接口仍返回 HTTP 成功响应，但 `valid=false`、`activated=false`，
并在 `error` 与脚本记录的 `lastError` 中给出位置。网络、鉴权或数据库故障才应按 HTTP 错误处理。
