<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import {
  BookOpenText,
  Check,
  CircleAlert,
  CircleDot,
  Eraser,
  LoaderCircle,
  Play,
  Save,
  ScrollText,
  Terminal,
  WrapText,
} from 'lucide-vue-next'
import * as monaco from 'monaco-editor/esm/vs/editor/editor.api'
import 'monaco-editor/esm/vs/basic-languages/javascript/javascript.contribution'
import 'monaco-editor/esm/vs/editor/contrib/comment/browser/comment'
import 'monaco-editor/esm/vs/editor/contrib/hover/browser/hoverContribution'
import 'monaco-editor/esm/vs/editor/contrib/suggest/browser/suggestController'
import {
  javascriptDefaults,
  ModuleKind,
  ScriptTarget,
} from 'monaco-editor/esm/vs/language/typescript/monaco.contribution'
import EditorWorker from 'monaco-editor/esm/vs/editor/editor.worker?worker'
import TypeScriptWorker from 'monaco-editor/esm/vs/language/typescript/ts.worker?worker'
import { api, firstOf } from '../lib/api'
import { notify, theme } from '../lib/state'

self.MonacoEnvironment = {
  getWorker(_moduleId, label) {
    if (label === 'typescript' || label === 'javascript') return new TypeScriptWorker()
    return new EditorWorker()
  },
}

const props = defineProps({
  bot: { type: Object, required: true },
  events: { type: Array, default: () => [] },
})

const editorHost = ref(null)
const logHost = ref(null)
const panelHost = ref(null)
const loading = ref(true)
const saving = ref(false)
const error = ref('')
const savedAt = ref(null)
const dirty = ref(false)
const logs = ref([])
const autoScroll = ref(true)
const wrapLogs = ref(true)
const logHeight = ref(30)
const dragging = ref(false)
let editor = null
let model = null
let resizeObserver = null
let definitionDisposable = null
let ignoreChanges = false
let logSequence = 0
const logTimeFormatter = new Intl.DateTimeFormat('zh-CN', {
  hour: '2-digit',
  minute: '2-digit',
  second: '2-digit',
  fractionalSecondDigits: 3,
  hour12: false,
})

function formatLogTime(value) {
  const date = value instanceof Date ? value : new Date(value)
  return Number.isNaN(date.getTime()) ? '--:--:--' : logTimeFormatter.format(date)
}

const statusText = computed(() => {
  if (loading.value) return '正在加载…'
  if (saving.value) return '正在保存…'
  if (error.value) return editor ? '未生效，上一版仍在运行' : '加载失败'
  if (dirty.value) return '有未保存更改'
  return savedAt.value ? `已保存 ${savedAt.value}` : '脚本已生效'
})

const defaultScript = `/**
 * OneBot Studio 事件脚本
 * Ctrl+S / Cmd+S 保存并立即生效。
 */

onMessage((event) => {
  console.debug('message', event.message_type, event.user_id, event.raw_message)

  if (event.raw_message === '/ping') {
    sendMessage(event.message_type, event.group_id || event.user_id, 'pong 🏓')
  }
})

onNotice((event) => {
  console.log('notice', event.notice_type)
})

onError(({ source, error }) => {
  console.error('脚本处理器异常', source, error.message)
})
`

const fallbackDefinition = `type OneBotId = number | string;
type MessageSegment = { type: string; data: Record<string, unknown> };
type OneBotMessage = string | MessageSegment[];
interface BaseEvent { time: number; self_id: OneBotId; post_type: string; [key: string]: unknown; }
interface OneBotMessageEvent extends BaseEvent { post_type: 'message' | 'message_sent'; message_type: 'private' | 'group'; message_id: OneBotId; user_id: OneBotId; group_id?: OneBotId; raw_message: string; message: OneBotMessage; sender: { user_id: OneBotId; nickname?: string; card?: string; role?: string }; }
interface NoticeEvent extends BaseEvent { post_type: 'notice'; notice_type: string; sub_type?: string; user_id?: OneBotId; group_id?: OneBotId; }
interface RequestEvent extends BaseEvent { post_type: 'request'; request_type: string; sub_type?: string; user_id: OneBotId; group_id?: OneBotId; flag: string; comment: string; }
interface ScriptErrorEvent { source: string; error: { name: string; message: string; stack?: string }; event: BaseEvent; }
interface OneBotApi {
  readonly id: number;
  call<T = unknown>(action: string, params?: Record<string, unknown>): T;
  emit(type: string, payload?: unknown): void;
  sendPrivateMessage(userId: OneBotId, message: OneBotMessage, autoEscape?: boolean): { message_id: OneBotId };
  sendGroupMessage(groupId: OneBotId, message: OneBotMessage, autoEscape?: boolean): { message_id: OneBotId };
  sendMessage(type: 'private' | 'group', targetId: OneBotId, message: OneBotMessage, autoEscape?: boolean): { message_id: OneBotId };
  deleteMessage(messageId: OneBotId): Record<string, unknown>;
  getLoginInfo(): Record<string, unknown>; getFriendList(): unknown[]; getGroupList(): unknown[];
}
declare const bot: OneBotApi;
declare function sendPrivateMessage(userId: OneBotId, message: OneBotMessage, autoEscape?: boolean): { message_id: OneBotId };
declare function sendGroupMessage(groupId: OneBotId, message: OneBotMessage, autoEscape?: boolean): { message_id: OneBotId };
declare function sendMessage(type: 'private' | 'group', targetId: OneBotId, message: OneBotMessage, autoEscape?: boolean): { message_id: OneBotId };
declare function deleteMessage(messageId: OneBotId): Record<string, unknown>;
declare function approveFriendRequest(flag: string, approve?: boolean, remark?: string): Record<string, unknown>;
declare function approveGroupRequest(flag: string, subType: string, approve?: boolean, reason?: string): Record<string, unknown>;
declare function on(type: string, handler: (event: BaseEvent) => void | Promise<void>): () => void;
declare function onMessage(handler: (event: OneBotMessageEvent) => void | Promise<void>): () => void;
declare function onPrivateMessage(handler: (event: OneBotMessageEvent) => void | Promise<void>): () => void;
declare function onGroupMessage(handler: (event: OneBotMessageEvent) => void | Promise<void>): () => void;
declare function onNotice(handler: (event: NoticeEvent) => void | Promise<void>): () => void;
declare function onRequest(handler: (event: RequestEvent) => void | Promise<void>): () => void;
declare function onFriendRequest(handler: (event: RequestEvent) => void | Promise<void>): () => void;
declare function onGroupRequest(handler: (event: RequestEvent) => void | Promise<void>): () => void;
declare function onMetaEvent(handler: (event: BaseEvent) => void | Promise<void>): () => void;
declare function onEvent(handler: (event: BaseEvent) => void | Promise<void>): () => void;
declare function onError(handler: (event: ScriptErrorEvent) => void | Promise<void>): () => void;
`

function sourceFrom(result) {
  if (typeof result === 'string') return result
  if (result && Object.prototype.hasOwnProperty.call(result, 'draftCode')) return result.draftCode ?? ''
  return firstOf(result, ['content', 'source', 'script'], defaultScript)
}

async function initialize() {
  loading.value = true
  error.value = ''
  try {
    const [scriptResult, definitionResult, logResult] = await Promise.allSettled([
      api.script.get(props.bot.id),
      api.script.definition(),
      api.script.logs(props.bot.id, 0, 1000),
    ])
    if (scriptResult.status === 'rejected' && scriptResult.reason?.status !== 404) throw scriptResult.reason
    const source = scriptResult.status === 'fulfilled' ? sourceFrom(scriptResult.value) : defaultScript
    const definition = definitionResult.status === 'fulfilled' ? sourceFrom(definitionResult.value) : fallbackDefinition
    javascriptDefaults.setCompilerOptions({
      allowNonTsExtensions: true,
      allowJs: true,
      checkJs: true,
      noEmit: true,
      target: ScriptTarget.ESNext,
      module: ModuleKind.ESNext,
    })
    javascriptDefaults.setDiagnosticsOptions({
      noSemanticValidation: false,
      noSyntaxValidation: false,
    })
    javascriptDefaults.setEagerModelSync(true)
    definitionDisposable?.dispose()
    definitionDisposable = javascriptDefaults.addExtraLib(
      definition || fallbackDefinition,
      'file:///onebot-runtime.d.ts',
    )
    createEditor(source)
    if (logResult.status === 'fulfilled') {
      logs.value = (logResult.value?.items || []).map((entry) => ({
        id: entry.sequence,
        sequence: entry.sequence,
        level: String(entry.level || 'log').toLowerCase(),
        message: stringify(entry.message),
        timestamp: new Date(entry.timestamp || Date.now()),
      }))
      logSequence = Math.max(0, ...logs.value.map((entry) => Number(entry.sequence) || 0))
      nextTick(scrollLogsBottom)
    }
    if (definitionResult.status === 'rejected') addLocalLog('warn', '未能加载服务端 d.ts，已使用内置定义')
  } catch (cause) {
    error.value = cause.message || '加载脚本失败'
  } finally {
    loading.value = false
  }
}

function createEditor(source) {
  editor?.dispose()
  model?.dispose()
  if (!editorHost.value) return
  model = monaco.editor.createModel(source, 'javascript', monaco.Uri.parse(`file:///bots/${props.bot.id}/handler.js`))
  editor = monaco.editor.create(editorHost.value, {
    model,
    theme: theme.value === 'dark' ? 'vs-dark' : 'vs',
    automaticLayout: false,
    fontFamily: "'JetBrains Mono', 'SFMono-Regular', Consolas, monospace",
    fontSize: 13,
    lineHeight: 21,
    fontLigatures: true,
    minimap: { enabled: true, maxColumn: 80, renderCharacters: false, scale: 0.8 },
    padding: { top: 12, bottom: 18 },
    smoothScrolling: true,
    cursorSmoothCaretAnimation: 'on',
    renderLineHighlight: 'all',
    scrollBeyondLastLine: false,
    tabSize: 2,
    insertSpaces: true,
    suggest: { showMethods: true, showFunctions: true, showWords: true },
    suggestOnTriggerCharacters: true,
    tabCompletion: 'on',
    wordBasedSuggestions: 'off',
    quickSuggestions: { other: true, comments: false, strings: true },
    bracketPairColorization: { enabled: true },
    guides: { bracketPairs: true, indentation: true },
  })
  ignoreChanges = true
  model.setValue(source)
  ignoreChanges = false
  dirty.value = false
  editor.onDidChangeModelContent(() => {
    if (!ignoreChanges) {
      dirty.value = true
      if (error.value) error.value = ''
    }
  })
  editor.addCommand(monaco.KeyMod.CtrlCmd | monaco.KeyCode.KeyS, save)
  editor.focus()
  resizeObserver?.disconnect()
  resizeObserver = new ResizeObserver(() => editor?.layout())
  resizeObserver.observe(editorHost.value)
}

async function save() {
  if (!editor || saving.value) return
  saving.value = true
  error.value = ''
  try {
    const result = await api.script.save(props.bot.id, editor.getValue())
    if (result?.valid === false || (result && result.activated === false)) {
      error.value = result.error || result.script?.lastError || '脚本校验失败，上一个有效版本仍在运行'
      dirty.value = true
      addLocalLog('error', error.value)
      notify('脚本未生效：请修复语法错误', 'error')
      return
    }
    dirty.value = false
    savedAt.value = new Intl.DateTimeFormat('zh-CN', { hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: false }).format(new Date())
    addLocalLog('info', `脚本已保存并生效 (${savedAt.value})`)
    notify('脚本已保存并重载', 'success')
  } catch (cause) {
    error.value = cause.message || '脚本保存失败'
    addLocalLog('error', error.value)
    notify(error.value, 'error')
  } finally {
    saving.value = false
  }
}

function stringify(value) {
  if (typeof value === 'string') return value
  if (value instanceof Error) return value.stack || value.message
  try {
    return JSON.stringify(value, null, 2)
  } catch {
    return String(value)
  }
}

function addLocalLog(level, message, timestamp = new Date()) {
  const id = ++logSequence
  logs.value.push({ id, level: level || 'log', message: stringify(message), timestamp })
  if (logs.value.length > 3000) logs.value.splice(0, logs.value.length - 3000)
  if (autoScroll.value) nextTick(scrollLogsBottom)
  return id
}

function handleEvent(event) {
  if (!event) return
  const type = String(event.type || '').toLowerCase()
  const payload = event.payload ?? {}
  if (!(type.includes('log') || type.includes('console') || payload.channel === 'script-log')) return
  const level = String(payload.level || payload.type || (type.includes('error') ? 'error' : type.includes('warn') ? 'warn' : 'log')).toLowerCase()
  const args = payload.args || payload.arguments
  const message = args ? args.map(stringify).join(' ') : payload.message ?? payload.text ?? payload.output ?? payload
  if (payload.sequence != null && logs.value.some((entry) => String(entry.sequence) === String(payload.sequence))) return
  const id = addLocalLog(level, message, payload.timestamp ? new Date(payload.timestamp) : new Date(event.timestamp || Date.now()))
  const entry = logs.value.find((item) => item.id === id)
  if (entry && payload.sequence != null) entry.sequence = payload.sequence
}

async function clearLogs() {
  try {
    await api.script.clearLogs(props.bot.id)
    logs.value = []
    logSequence = 0
  } catch (cause) {
    notify(cause.message || '清空日志失败', 'error')
  }
}

function scrollLogsBottom() {
  if (logHost.value) logHost.value.scrollTop = logHost.value.scrollHeight
}

function onLogScroll() {
  if (!logHost.value) return
  const bottom = logHost.value.scrollHeight - logHost.value.scrollTop - logHost.value.clientHeight <= 8
  autoScroll.value = bottom
}

function toggleAutoScroll() {
  autoScroll.value = !autoScroll.value
  if (autoScroll.value) scrollLogsBottom()
}

function startResize(event) {
  event.preventDefault()
  dragging.value = true
  const move = (moveEvent) => {
    if (!panelHost.value) return
    const box = panelHost.value.getBoundingClientRect()
    const height = Math.min(Math.max(box.bottom - moveEvent.clientY, 110), box.height - 150)
    logHeight.value = (height / box.height) * 100
  }
  const up = () => {
    dragging.value = false
    window.removeEventListener('pointermove', move)
    window.removeEventListener('pointerup', up)
    editor?.layout()
  }
  window.addEventListener('pointermove', move)
  window.addEventListener('pointerup', up)
}

watch(() => props.events.at(-1), handleEvent)
watch(
  () => theme.value,
  (value) => monaco.editor.setTheme(value === 'dark' ? 'vs-dark' : 'vs'),
)

onMounted(initialize)
onBeforeUnmount(() => {
  resizeObserver?.disconnect()
  definitionDisposable?.dispose()
  editor?.dispose()
  model?.dispose()
})
</script>

<template>
  <section ref="panelHost" class="script-panel" :class="{ resizing: dragging }">
    <div class="editor-pane" :style="{ height: `${100 - logHeight}%` }">
      <header class="script-toolbar">
        <div class="file-tab"><span class="js-file-icon">JS</span><strong>handler.js</strong><i v-if="dirty" title="有未保存更改" /></div>
        <div class="script-status" :class="{ error, dirty }"><CircleAlert v-if="error" :size="13" /><CircleDot v-else-if="dirty" :size="12" /><Check v-else :size="13" />{{ statusText }}</div>
        <div class="script-actions">
          <RouterLink class="button compact" to="/help"><BookOpenText :size="14" /> 开发帮助</RouterLink>
          <button class="button compact primary" :disabled="loading || saving || !dirty" @click="save"><LoaderCircle v-if="saving" class="spin" :size="14" /><Save v-else :size="14" />{{ saving ? '保存中…' : '保存并生效' }} <kbd>⌘S</kbd></button>
        </div>
      </header>
      <div class="editor-breadcrumb"><span>bots</span><b>/</b><span>{{ bot.name }}</span><b>/</b><strong>handler.js</strong></div>
      <div ref="editorHost" class="monaco-host" />
      <div v-if="loading" class="editor-loading"><LoaderCircle class="spin" :size="24" /><span>正在启动编辑器与类型服务…</span></div>
      <div v-if="error && !editor" class="editor-error"><CircleAlert :size="26" /><strong>无法打开脚本</strong><span>{{ error }}</span><button class="button small" @click="initialize">重试</button></div>
    </div>

    <div class="panel-resizer" role="separator" aria-label="调整日志区大小" @pointerdown="startResize"><i /></div>

    <div class="log-pane" :style="{ height: `${logHeight}%` }">
      <header class="log-toolbar">
        <div class="log-title"><Terminal :size="15" /><strong>脚本日志</strong><span>{{ logs.length }}</span></div>
        <div class="log-actions">
          <button :class="{ active: wrapLogs }" title="自动换行" @click="wrapLogs = !wrapLogs"><WrapText :size="15" /></button>
          <button :class="{ active: autoScroll }" :title="autoScroll ? '已开启自动滚动' : '已暂停自动滚动'" @click="toggleAutoScroll"><ScrollText :size="15" /><span>自动滚动</span><i class="tiny-switch" /></button>
          <button title="清空日志" @click="clearLogs"><Eraser :size="15" /></button>
        </div>
      </header>
      <div ref="logHost" class="log-output scroll-area" :class="{ nowrap: !wrapLogs }" @scroll="onLogScroll">
        <div v-for="entry in logs" :key="entry.id" class="log-entry" :class="entry.level">
          <time>{{ formatLogTime(entry.timestamp) }}</time>
          <span class="log-level">{{ entry.level.toUpperCase() }}</span>
          <pre>{{ entry.message }}</pre>
        </div>
        <div v-if="!logs.length" class="log-empty"><Play :size="20" /><span>保存脚本后，<code>console.log</code> 输出会实时显示在这里。</span></div>
      </div>
    </div>
  </section>
</template>
