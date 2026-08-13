<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import {
  ChevronDown,
  ChevronRight,
  ContactRound,
  LoaderCircle,
  MessageCircleMore,
  RefreshCw,
  Search,
  Settings2,
  UsersRound,
  WifiOff,
  X,
} from 'lucide-vue-next'
import BotSettingsPanel from './BotSettingsPanel.vue'
import ChatPanel from './ChatPanel.vue'
import { api, arrayOf, formatTime } from '../lib/api'
import { normalizeConversation, normalizeFriend, normalizeGroup } from '../lib/normalizers'

const props = defineProps({
  bot: { type: Object, required: true },
  liveEvent: { type: Object, default: null },
})
const emit = defineEmits(['updated', 'deleted'])

const mode = ref('conversations')
const search = ref('')
const loading = ref(false)
const error = ref('')
const data = reactive({ conversations: [], friends: [], groups: [] })
const loaded = reactive({ conversations: false, friends: false, groups: false })
const selected = ref(null)
const collapsedGroups = reactive(new Set())
const mobileListOpen = ref(false)
let refreshTimer = 0

const modes = [
  { id: 'conversations', label: '会话', icon: MessageCircleMore },
  { id: 'friends', label: '联系人', icon: ContactRound },
  { id: 'groups', label: '群组', icon: UsersRound },
  { id: 'settings', label: '属性', icon: Settings2 },
]

const title = computed(() => modes.find((item) => item.id === mode.value)?.label || '')
const currentList = computed(() => data[mode.value] || [])
const filtered = computed(() => {
  const keyword = search.value.trim().toLowerCase()
  if (!keyword) return currentList.value
  return currentList.value.filter((item) => `${item.name} ${item.id} ${item.summary}`.toLowerCase().includes(keyword))
})
const groupedFriends = computed(() => {
  const groups = new Map()
  filtered.value.forEach((friend) => {
    const name = friend.groupName || '我的好友'
    if (!groups.has(name)) groups.set(name, [])
    groups.get(name).push(friend)
  })
  return [...groups.entries()].map(([name, items]) => ({ name, items }))
})

function mergeConversationState(conversations) {
  for (const conversation of conversations) {
    for (const kind of ['friends', 'groups']) {
      const item = data[kind].find((entry) => String(entry.id) === String(conversation.id) && entry.type === conversation.type)
      if (item) Object.assign(item, {
        conversationId: conversation.conversationId,
        summary: conversation.summary || item.summary,
        lastMessageAt: conversation.lastMessageAt || item.lastMessageAt,
        unread: conversation.unread,
      })
    }
    if (selected.value && String(selected.value.id) === String(conversation.id) && selected.value.type === conversation.type) {
      Object.assign(selected.value, {
        conversationId: conversation.conversationId,
        summary: conversation.summary || selected.value.summary,
        lastMessageAt: conversation.lastMessageAt || selected.value.lastMessageAt,
      })
    }
  }
}

async function load(kind = mode.value, force = false) {
  if (kind === 'settings' || (loaded[kind] && !force)) return
  loading.value = true
  error.value = ''
  try {
    const result = await api.data[kind](props.bot.id)
    const normalizer = kind === 'conversations' ? normalizeConversation : kind === 'friends' ? normalizeFriend : normalizeGroup
    data[kind] = arrayOf(result).map(normalizer)
    if (kind === 'conversations') mergeConversationState(data[kind])
    loaded[kind] = true
    if (kind === 'conversations' && !selected.value && data[kind].length) selected.value = data[kind][0]
  } catch (cause) {
    error.value = cause.message || `加载${title.value}失败`
  } finally {
    loading.value = false
  }
}

function setMode(next) {
  mode.value = next
  search.value = ''
  mobileListOpen.value = true
  load(next)
}

function openTarget(item) {
  selected.value = item
  item.unread = 0
  mobileListOpen.value = false
}

function unread(value) {
  return value > 99 ? '99+' : value
}

function toggleGroup(name) {
  if (collapsedGroups.has(name)) collapsedGroups.delete(name)
  else collapsedGroups.add(name)
}

function scheduleConversationRefresh() {
  window.clearTimeout(refreshTimer)
  refreshTimer = window.setTimeout(() => load('conversations', true), 120)
}

function eventTarget(payload = {}) {
  const type = payload.conversationType || payload.message_type || payload.detail_type || payload.targetType || payload.type
  const id = payload.targetId ?? payload.target_id ?? (type === 'group' || payload.group_id || payload.groupId
    ? payload.group_id || payload.groupId
    : payload.user_id || payload.userId || payload.sender?.user_id)
  return { id, type: type === 'group' || payload.group_id || payload.groupId ? 'group' : 'private' }
}

watch(
  () => props.liveEvent,
  (event) => {
    if (!event || !String(event.type).toLowerCase().includes('message')) return
    const payload = event.payload?.message ? event.payload : event.payload?.event || event.payload || {}
    const target = eventTarget(payload)
    const time = payload.time ? new Date(Number(payload.time) * (Number(payload.time) < 1e12 ? 1000 : 1)).toISOString() : new Date().toISOString()
    for (const kind of ['conversations', 'friends', 'groups']) {
      const item = data[kind].find((entry) => String(entry.id) === String(target.id) && (kind !== 'conversations' || entry.type === target.type))
      if (item) {
        item.summary = payload.rawMessage || payload.raw_message || payload.message?.find?.((part) => part.type === 'text')?.data?.text || '[新消息]'
        item.lastMessageAt = payload.sentAt || time
        if (!item.conversationId && payload.conversationId) item.conversationId = payload.conversationId
        if (String(selected.value?.id) !== String(item.id) || selected.value?.type !== item.type) item.unread = (item.unread || 0) + 1
      }
    }
    scheduleConversationRefresh()
  },
)

onMounted(() => load('conversations'))
onBeforeUnmount(() => window.clearTimeout(refreshTimer))
</script>

<template>
  <div class="operation-layout">
    <nav class="operation-rail" aria-label="Bot 操作导航">
      <button
        v-for="item in modes"
        :key="item.id"
        :class="{ active: mode === item.id }"
        :title="item.label"
        @click="setMode(item.id)"
      >
        <component :is="item.icon" :size="20" /><span>{{ item.label }}</span>
      </button>
      <div class="rail-spacer" />
      <span class="rail-connection" :title="bot.online ? 'Bot 已连接' : 'Bot 已离线'">
        <i :class="bot.online ? 'online' : 'offline'" />
      </span>
    </nav>

    <template v-if="mode !== 'settings'">
      <section class="resource-panel" :class="{ 'mobile-open': mobileListOpen }">
        <header class="resource-header">
          <div><span class="panel-kicker">{{ mode === 'conversations' ? 'MESSAGES' : mode === 'friends' ? 'PEOPLE' : 'GROUPS' }}</span><strong>{{ title }}</strong></div>
          <button class="icon-button" title="刷新" :disabled="loading" @click="load(mode, true)"><RefreshCw :size="14" :class="{ spin: loading }" /></button>
        </header>
        <div class="resource-search"><Search :size="14" /><input v-model="search" :placeholder="`搜索${title}…`" /><button v-if="search" @click="search = ''"><X :size="12" /></button></div>
        <div class="resource-list scroll-area">
          <template v-if="mode === 'friends'">
            <section v-for="group in groupedFriends" :key="group.name" class="friend-group">
              <button class="friend-group-title" @click="toggleGroup(group.name)">
                <ChevronRight v-if="collapsedGroups.has(group.name)" :size="13" /><ChevronDown v-else :size="13" />
                <span>{{ group.name }}</span><em>{{ group.items.length }}</em>
              </button>
              <template v-if="!collapsedGroups.has(group.name)">
                <button
                  v-for="item in group.items"
                  :key="item.id"
                  class="resource-item"
                  :class="{ active: String(selected?.id) === String(item.id) && selected?.type === item.type }"
                  @click="openTarget(item)"
                >
                  <span class="avatar"><img v-if="item.avatar" :src="item.avatar" alt="" /><span v-else>{{ item.name.slice(0, 1) }}</span></span>
                  <span class="resource-item-copy">
                    <span class="resource-item-title"><strong>{{ item.name }}</strong><time>{{ formatTime(item.lastMessageAt) }}</time></span>
                    <span class="resource-item-sub"><span>{{ item.summary || item.nickname || `QQ ${item.id}` }}</span><b v-if="item.unread">{{ unread(item.unread) }}</b></span>
                  </span>
                </button>
              </template>
            </section>
          </template>
          <template v-else>
            <button
              v-for="item in filtered"
              :key="`${item.type}-${item.id}`"
              class="resource-item"
              :class="{ active: String(selected?.id) === String(item.id) && selected?.type === item.type }"
              @click="openTarget(item)"
            >
              <span class="avatar" :class="{ group: item.type === 'group' }"><img v-if="item.avatar" :src="item.avatar" alt="" /><span v-else>{{ item.name.slice(0, 1) }}</span></span>
              <span class="resource-item-copy">
                <span class="resource-item-title"><strong>{{ item.name }}</strong><time>{{ formatTime(item.lastMessageAt) }}</time></span>
                <span class="resource-item-sub"><span>{{ item.summary || (item.type === 'group' ? `${item.memberCount || ''} 群成员` : `QQ ${item.id}`) }}</span><b v-if="item.unread">{{ unread(item.unread) }}</b></span>
              </span>
            </button>
          </template>

          <div v-if="loading && !currentList.length" class="center-state"><LoaderCircle class="spin" :size="22" /><span>正在加载…</span></div>
          <div v-else-if="error" class="center-state error"><WifiOff :size="24" /><strong>加载失败</strong><span>{{ error }}</span><button class="button small" @click="load(mode, true)">重试</button></div>
          <div v-else-if="!filtered.length" class="center-state"><component :is="modes.find((item) => item.id === mode)?.icon" :size="25" /><strong>{{ search ? '没有搜索结果' : `${title}为空` }}</strong><span>{{ search ? '换个关键字试试' : 'Bot 连接后将自动同步' }}</span></div>
        </div>
      </section>

      <ChatPanel
        v-if="selected"
        :bot="bot"
        :target="selected"
        :live-event="liveEvent"
        @open-list="mobileListOpen = true"
      />
      <section v-else class="chat-empty">
        <MessageCircleMore :size="42" />
        <h2>选择一个会话</h2>
        <p>从左侧会话、联系人或群组中选择，开始发送消息。</p>
      </section>
    </template>

    <BotSettingsPanel v-else :bot="bot" @updated="emit('updated', $event)" @deleted="emit('deleted', $event)" />
  </div>
</template>
