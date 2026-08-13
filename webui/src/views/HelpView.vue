<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { marked } from 'marked'
import { ArrowLeft, BookOpenText, Braces, CircleAlert, Moon, RefreshCw, Sun } from 'lucide-vue-next'
import BrandMark from '../components/BrandMark.vue'
import { api } from '../lib/api'
import { theme, toggleTheme } from '../lib/state'

const router = useRouter()
const content = ref('')
const loading = ref(true)
const error = ref('')

const fallback = `# OneBot 事件脚本开发

OneBot Studio 使用 GraalVM JavaScript 运行每个 Bot 的独立脚本。在脚本编辑器中按 **Ctrl+S**（macOS 上为 **Cmd+S**）即可保存、校验并热重载。

> 脚本接收 OneBot 11 原始 snake_case 事件，API 方法是同步的；调用失败会抛出异常。不同 OneBot 实现对扩展 action 的支持可能不同。

## 快速开始

\`\`\`js
onMessage((event) => {
  if (event.raw_message === '/ping') {
    sendMessage(event.message_type, event.group_id || event.user_id, 'pong')
  }
})
\`\`\`

## 事件监听

| 全局方法 | 用途 | 事件关键字段 |
| --- | --- | --- |
| \`onMessage(handler)\` | 全部消息 | \`message_type\`, \`raw_message\` |
| \`onPrivateMessage(handler)\` | 私聊消息 | \`user_id\`, \`message\` |
| \`onGroupMessage(handler)\` | 群消息 | \`group_id\`, \`sender\` |
| \`onNotice(handler)\` | 通知事件 | \`notice_type\`, \`sub_type\` |
| \`onRequest(handler)\` | 所有请求 | \`request_type\`, \`flag\` |
| \`onFriendRequest(handler)\` | 好友请求 | \`user_id\`, \`comment\` |
| \`onGroupRequest(handler)\` | 加群/邀请 | \`group_id\`, \`sub_type\` |
| \`onMetaEvent(handler)\` | 心跳与生命周期 | \`meta_event_type\` |
| \`onEvent(handler)\` | 所有 OneBot 事件 | \`post_type\` |
| \`on(type, handler)\` | 按路由名监听 | 例如 \`message.group\` |
| \`onError(handler)\` | 处理器异常 | \`source\`, \`error\`, \`event\` |

注册函数返回一个取消监听函数。脚本重载时，所有旧监听器会自动清理。

\`\`\`js
const unsubscribe = on('message.group', (event) => {
  console.info(event.group_id, event.raw_message)
})
// unsubscribe()
\`\`\`

## 消息事件

消息事件保留 OneBot 11 字段：\`post_type\`、\`message_type\`、\`message_id\`、\`user_id\`、\`group_id\`、\`sender\`、\`message\` 和 \`raw_message\`。事件本身没有 \`reply\` 或 \`delete\` 方法，请使用全局发送函数或 \`bot\` API。

\`\`\`js
onGroupMessage((event) => {
  if (event.raw_message.startsWith('/echo ')) {
    sendGroupMessage(event.group_id, [
      { type: 'at', data: { qq: event.user_id } },
      { type: 'text', data: { text: event.raw_message.slice(6) } },
    ])
  }
})
\`\`\`

## 发送与 OneBot Actions

可使用全局便捷函数 \`sendPrivateMessage\`、\`sendGroupMessage\`、\`sendMessage\`、\`deleteMessage\`、\`getMessage\`、\`sendLike\`、\`kickGroupMember\`、\`banGroupMember\` 等。同样的方法也位于全局 \`bot\` 对象上。

\`\`\`js
sendPrivateMessage(10001, '你好')
bot.sendGroupMessage(20001, [
  { type: 'text', data: { text: '查看图片：' } },
  { type: 'image', data: { file: 'https://example.com/a.png' } },
])

const groups = bot.getGroupList()
bot.banGroupMember(20001, 10001, 60)
\`\`\`

使用 \`bot.call(action, params)\` 调用任意 OneBot 或实现方扩展 action：

\`\`\`js
try {
  const status = bot.call('get_status')
  console.log('online:', status.online)
} catch (error) {
  console.error('get_status failed', error)
}
\`\`\`

## 请求处理

\`\`\`js
onFriendRequest((event) => {
  approveFriendRequest(event.flag, true, '新好友')
})

onGroupRequest((event) => {
  approveGroupRequest(event.flag, event.sub_type, true)
})
\`\`\`

## 日志与错误

\`console.log/info/warn/error/debug\` 会实时出现在编辑器下方的日志区。日志会保留一定数量的最新记录，重新打开页面时也会加载。

\`\`\`js
onError(({ source, error, event }) => {
  console.error('脚本异常', source, error.message, event.post_type)
})
\`\`\`

## 运行时安全

每个 Bot 脚本在隔离的 GraalVM Context 和单线程中运行。脚本不具有主机文件、进程或 Java 类访问权限。新脚本只有在语法校验与启动成功后才会替换当前版本；失败时上一版会继续运行。
`

function plainHeading(tokens) {
  return tokens.map((token) => token.text || token.raw || '').join('').replace(/[`*_~]/g, '').trim()
}

function headingId(value) {
  return value.toLowerCase()
    .replace(/[^\p{Letter}\p{Number}]+/gu, '-')
    .replace(/^-+|-+$/g, '')
}

const renderer = new marked.Renderer()
renderer.heading = function ({ tokens, depth }) {
  const label = plainHeading(tokens)
  return `<h${depth} id="${headingId(label)}">${this.parser.parseInline(tokens)}</h${depth}>\n`
}

const source = computed(() => content.value || fallback)
const html = computed(() => marked.parse(source.value, { gfm: true, breaks: false, renderer }))
const toc = computed(() => Array.from(source.value.matchAll(/^##\s+(.+)$/gm), ([, heading]) => {
  const label = heading.replace(/[`*_~]/g, '').trim()
  return { label, id: headingId(label) }
}))

async function load() {
  loading.value = true
  error.value = ''
  try {
    content.value = await api.script.help()
  } catch (cause) {
    error.value = cause.message || '服务端帮助文档暂时无法访问'
    content.value = fallback
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<template>
  <main class="help-page">
    <header class="help-titlebar">
      <div class="help-brand"><button class="icon-button" title="返回工作台" @click="router.push('/app')"><ArrowLeft :size="18" /></button><BrandMark :size="25" /><strong>OneBot Studio</strong><span>/</span><BookOpenText :size="15" /><em>脚本开发帮助</em></div>
      <button class="icon-button" @click="toggleTheme"><Sun v-if="theme.value === 'dark'" :size="17" /><Moon v-else :size="17" /></button>
    </header>
    <div class="help-layout">
      <aside class="help-aside">
        <div class="help-aside-title"><Braces :size="20" /><div><strong>事件脚本</strong><span>GraalVM JavaScript</span></div></div>
        <nav>
          <a v-for="item in toc" :key="item.id" :href="`#${item.id}`">{{ item.label }}</a>
        </nav>
        <button class="button small" :disabled="loading" @click="load"><RefreshCw :class="{ spin: loading }" :size="14" /> 重新加载</button>
      </aside>
      <article class="help-content">
        <div v-if="error" class="help-fallback-notice"><CircleAlert :size="15" /><span>{{ error }}，当前显示内置文档。</span></div>
        <div v-if="loading && !content" class="help-loading"><RefreshCw class="spin" :size="22" />正在加载文档…</div>
        <div v-else class="markdown-body" v-html="html" />
      </article>
    </div>
  </main>
</template>
