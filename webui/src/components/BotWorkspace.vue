<script setup>
import { computed, defineAsyncComponent, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { Braces, CircleAlert, LayoutDashboard, LoaderCircle, Plug, PlugZap, Radio, Wifi, WifiOff } from 'lucide-vue-next'
import OperationPanel from './OperationPanel.vue'
import { api } from '../lib/api'
import { notify } from '../lib/state'

const ScriptPanel = defineAsyncComponent(() => import('./ScriptPanel.vue'))

const props = defineProps({ bot: { type: Object, required: true } })
const emit = defineEmits(['updated', 'deleted', 'bot-event'])
const activeTab = ref('operation')
const eventState = ref('connecting')
const lastEvent = ref(null)
const events = ref([])
const connecting = ref(false)
let source = null

const online = computed(() => props.bot.online)

function parseEvent(raw, explicitType = '') {
  try {
    const parsed = JSON.parse(raw)
    return {
      type: parsed.type || explicitType || 'event',
      payload: parsed.payload ?? parsed.data ?? parsed,
      timestamp: parsed.timestamp || new Date().toISOString(),
    }
  } catch {
    return { type: explicitType || 'event', payload: raw, timestamp: new Date().toISOString() }
  }
}

function receive(event, explicitType = '') {
  const parsed = parseEvent(event.data, explicitType)
  lastEvent.value = parsed
  events.value = [...events.value.slice(-1999), parsed]
  emit('bot-event', parsed)
}

function openEvents() {
  closeEvents()
  eventState.value = 'connecting'
  source = new EventSource(`/api/bots/${encodeURIComponent(props.bot.id)}/events`, { withCredentials: true })
  source.onopen = () => (eventState.value = 'open')
  source.onerror = () => (eventState.value = 'error')
  source.onmessage = receive
  ;['log', 'script.log', 'message', 'message.received', 'message.sent', 'notice', 'request', 'meta', 'status', 'connected', 'disconnected'].forEach((type) => {
    source.addEventListener(type, (event) => receive(event, type))
  })
}

function closeEvents() {
  source?.close()
  source = null
}

async function toggleConnection() {
  if (connecting.value) return
  connecting.value = true
  try {
    if (online.value) await api.bots.disconnect(props.bot.id)
    else await api.bots.connect(props.bot.id)
    notify(online.value ? '正在断开连接' : '正在连接 Bot', 'success')
  } catch (cause) {
    notify(cause.message || '连接操作失败', 'error')
  } finally {
    connecting.value = false
  }
}

watch(() => props.bot.id, openEvents)
onMounted(openEvents)
onBeforeUnmount(closeEvents)
</script>

<template>
  <div class="bot-workspace">
    <header class="workspace-tabs-bar">
      <div class="workspace-tabs">
        <button :class="{ active: activeTab === 'operation' }" @click="activeTab = 'operation'">
          <LayoutDashboard :size="15" /> Bot 操作面板
        </button>
        <button :class="{ active: activeTab === 'script' }" @click="activeTab = 'script'">
          <Braces :size="16" /> 事件处理脚本
        </button>
      </div>
      <div class="connection-actions">
        <span class="connection-indicator" :class="online ? 'online' : 'offline'">
          <Wifi v-if="online" :size="13" /><WifiOff v-else :size="13" /> {{ online ? '在线' : '离线' }}
        </span>
        <span v-if="eventState !== 'open'" class="sse-state" :title="eventState === 'error' ? '事件流正在重连' : '连接事件流'">
          <CircleAlert v-if="eventState === 'error'" :size="13" /><Radio v-else :size="13" />
        </span>
        <button class="button compact" :class="{ danger: online }" :disabled="connecting" @click="toggleConnection">
          <LoaderCircle v-if="connecting" class="spin" :size="14" /><Plug v-else-if="online" :size="14" /><PlugZap v-else :size="14" />
          {{ online ? '断开' : '连接' }}
        </button>
      </div>
    </header>
    <div class="workspace-panel">
      <OperationPanel
        v-show="activeTab === 'operation'"
        :bot="bot"
        :live-event="lastEvent"
        @updated="emit('updated', $event)"
        @deleted="emit('deleted', $event)"
      />
      <ScriptPanel v-if="activeTab === 'script'" :bot="bot" :events="events" />
    </div>
  </div>
</template>
