<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import {
  Bot,
  BookOpenText,
  ChevronDown,
  KeyRound,
  LogOut,
  Menu,
  Moon,
  Plus,
  Settings2,
  Sun,
} from 'lucide-vue-next'
import BrandMark from '../components/BrandMark.vue'
import BotSidebar from '../components/BotSidebar.vue'
import BotWorkspace from '../components/BotWorkspace.vue'
import NewBotModal from '../components/NewBotModal.vue'
import PasswordChangeModal from '../components/PasswordChangeModal.vue'
import { api, arrayOf } from '../lib/api'
import { normalizeBot } from '../lib/normalizers'
import { auth, notify, theme, toggleTheme } from '../lib/state'

const router = useRouter()
const bots = ref([])
const selectedId = ref(null)
const loading = ref(false)
const error = ref('')
const showNewBot = ref(false)
const showPassword = ref(false)
const userMenu = ref(false)
const mobileSidebar = ref(false)
let botRefreshTimer = 0

const selectedBot = computed(() => bots.value.find((bot) => String(bot.id) === String(selectedId.value)) || null)
const username = computed(() => auth.state.user?.username || auth.state.user?.name || '管理员')

async function loadBots({ silent = false } = {}) {
  if (!silent) loading.value = true
  error.value = ''
  try {
    const result = await api.bots.list()
    bots.value = arrayOf(result).map(normalizeBot)
    if (selectedId.value && !bots.value.some((bot) => String(bot.id) === String(selectedId.value))) {
      selectedId.value = null
    }
    if (!selectedId.value && bots.value.length) {
      const remembered = localStorage.getItem('onebot-selected-bot')
      selectedId.value = bots.value.find((bot) => String(bot.id) === remembered)?.id ?? bots.value[0].id
    }
  } catch (cause) {
    error.value = cause.message || '加载 Bot 列表失败'
    if (!silent) notify(error.value, 'error')
  } finally {
    loading.value = false
  }
}

function selectBot(bot) {
  selectedId.value = bot.id
  localStorage.setItem('onebot-selected-bot', String(bot.id))
  mobileSidebar.value = false
}

async function handleCreated(created) {
  await loadBots({ silent: true })
  const id = created?.id || created?.botId || bots.value.at(-1)?.id
  if (id != null) selectBot(bots.value.find((bot) => String(bot.id) === String(id)) || { id })
}

async function handleBotUpdated(updated) {
  const normalized = normalizeBot(updated)
  const index = bots.value.findIndex((bot) => String(bot.id) === String(normalized.id))
  if (index >= 0) bots.value.splice(index, 1, { ...bots.value[index], ...normalized })
  else await loadBots({ silent: true })
}

function handleBotDeleted(id) {
  bots.value = bots.value.filter((bot) => String(bot.id) !== String(id))
  selectedId.value = bots.value[0]?.id ?? null
}

function handleBotEvent(event) {
  const index = bots.value.findIndex((bot) => String(bot.id) === String(selectedId.value))
  if (index < 0) return
  const type = String(event?.type || '').toLowerCase()
  const payload = event?.payload || {}
  const patch = {}
  if (['bot.connected', 'connection.open', 'online'].includes(type)) patch.online = true
  if (['disconnected', 'bot.disconnected', 'connection.closed', 'offline'].includes(type)) patch.online = false
  if (type === 'status' && payload.online != null) patch.online = Boolean(payload.online)
  if (type.includes('message')) {
    patch.lastMessageAt = messageTimeMillis(payload)
  }
  if (Object.keys(patch).length) bots.value.splice(index, 1, { ...bots.value[index], ...patch })
}

function messageTimeMillis(payload = {}) {
  const value = payload.sentAt ?? payload.sent_at ?? payload.createdAt ?? payload.created_at ?? payload.timestamp ?? payload.time
  if (value == null || value === '') return Date.now()
  const numeric = Number(value)
  if (Number.isFinite(numeric)) return numeric < 1e12 ? numeric * 1000 : numeric
  const parsed = Date.parse(value)
  return Number.isNaN(parsed) ? Date.now() : parsed
}

async function logout() {
  await auth.logout()
  await router.replace('/login')
}

onMounted(() => {
  if (!auth.state.mustChangePassword) loadBots()
  botRefreshTimer = window.setInterval(() => {
    if (!auth.state.mustChangePassword && document.visibilityState === 'visible' && !loading.value) {
      loadBots({ silent: true })
    }
  }, 30_000)
})

onBeforeUnmount(() => window.clearInterval(botRefreshTimer))
</script>

<template>
  <main class="app-shell">
    <header class="app-titlebar">
      <div class="titlebar-left">
        <button class="icon-button mobile-menu" aria-label="打开 Bot 列表" @click="mobileSidebar = true"><Menu :size="18" /></button>
        <BrandMark :size="25" />
        <strong>OneBot Studio</strong>
        <span class="title-separator" />
        <span class="workspace-name"><Bot :size="14" /> {{ selectedBot?.name || '工作台' }}</span>
      </div>
      <nav class="titlebar-actions">
        <button class="icon-button" :title="theme.value === 'dark' ? '切换到亮色' : '切换到暗色'" @click="toggleTheme">
          <Sun v-if="theme.value === 'dark'" :size="16" /><Moon v-else :size="16" />
        </button>
        <RouterLink class="icon-button" to="/help" title="脚本开发帮助"><BookOpenText :size="16" /></RouterLink>
        <div class="user-menu-wrap">
          <button class="user-button" @click="userMenu = !userMenu">
            <span class="user-avatar">{{ username.slice(0, 1).toUpperCase() }}</span>
            <span>{{ username }}</span><ChevronDown :size="13" />
          </button>
          <div v-if="userMenu" class="dropdown-menu" @mouseleave="userMenu = false">
            <div class="dropdown-user"><strong>{{ username }}</strong><span>管理员账号</span></div>
            <button @click="showPassword = true; userMenu = false"><KeyRound :size="15" /> 修改密码</button>
            <RouterLink to="/help"><BookOpenText :size="15" /> 脚本帮助</RouterLink>
            <hr />
            <button class="danger-text" @click="logout"><LogOut :size="15" /> 退出登录</button>
          </div>
        </div>
      </nav>
    </header>

    <div class="app-body">
      <div v-if="mobileSidebar" class="mobile-sidebar-backdrop" @click="mobileSidebar = false" />
      <BotSidebar
        :bots="bots"
        :selected-id="selectedId"
        :loading="loading"
        :mobile-open="mobileSidebar"
        @select="selectBot"
        @create="showNewBot = true"
        @refresh="loadBots"
        @close-mobile="mobileSidebar = false"
      />

      <section class="workspace">
        <BotWorkspace
          v-if="selectedBot"
          :key="selectedBot.id"
          :bot="selectedBot"
          @updated="handleBotUpdated"
          @deleted="handleBotDeleted"
          @bot-event="handleBotEvent"
        />
        <div v-else class="workspace-empty">
          <div class="empty-orbit"><Bot :size="42" /><i /><i /></div>
          <h1>{{ error ? '无法加载 Bot' : '将你的第一个 Bot 接入工作台' }}</h1>
          <p>{{ error || '配置 WebSocket 和 Token，便可像正常聊天客户端一样管理 OneBot。' }}</p>
          <button class="button primary" @click="error ? loadBots() : (showNewBot = true)">
            <Settings2 v-if="error" :size="16" /><Plus v-else :size="17" />{{ error ? '重试' : '新建 Bot 连接' }}
          </button>
        </div>
      </section>
    </div>

    <NewBotModal v-if="showNewBot" @close="showNewBot = false" @created="handleCreated" />
    <PasswordChangeModal v-if="showPassword || auth.state.mustChangePassword" :forced="auth.state.mustChangePassword" @changed="loadBots" @close="showPassword = false" />
  </main>
</template>
