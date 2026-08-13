<script setup>
import { computed, ref } from 'vue'
import { Bot, ChevronLeft, Plus, RefreshCw, Search, ServerOff, X } from 'lucide-vue-next'
import { formatTime } from '../lib/api'

const props = defineProps({
  bots: { type: Array, default: () => [] },
  selectedId: [String, Number],
  loading: Boolean,
  mobileOpen: Boolean,
})
const emit = defineEmits(['select', 'create', 'refresh', 'close-mobile'])
const search = ref('')
const filtered = computed(() => {
  const keyword = search.value.trim().toLowerCase()
  if (!keyword) return props.bots
  return props.bots.filter((bot) => `${bot.name} ${bot.accountId} ${bot.wsUrl}`.toLowerCase().includes(keyword))
})
</script>

<template>
  <aside class="bot-sidebar" :class="{ 'mobile-open': mobileOpen }">
    <header class="sidebar-header">
      <div>
        <span class="panel-kicker">CONNECTIONS</span>
        <strong>Bot 实例</strong>
      </div>
      <div class="header-actions">
        <button class="icon-button" title="刷新列表" :disabled="loading" @click="emit('refresh')">
          <RefreshCw :size="15" :class="{ spin: loading }" />
        </button>
        <button class="icon-button accent" title="新建 Bot" @click="emit('create')"><Plus :size="17" /></button>
        <button class="icon-button mobile-only" title="关闭" @click="emit('close-mobile')"><X :size="17" /></button>
      </div>
    </header>
    <div class="sidebar-search">
      <Search :size="14" />
      <input v-model="search" placeholder="搜索 Bot…" aria-label="搜索 Bot" />
      <span v-if="search" @click="search = ''"><X :size="13" /></span>
    </div>
    <div class="bot-list scroll-area">
      <button
        v-for="bot in filtered"
        :key="bot.id"
        class="bot-list-item"
        :class="{ active: String(bot.id) === String(selectedId) }"
        @click="emit('select', bot)"
      >
        <span class="avatar bot-avatar">
          <img v-if="bot.avatar" :src="bot.avatar" alt="" />
          <Bot v-else :size="19" />
          <i class="presence-dot" :class="bot.online ? 'online' : 'offline'" />
        </span>
        <span class="bot-item-content">
          <span class="bot-item-top"><strong>{{ bot.name }}</strong><time>{{ formatTime(bot.lastMessageAt) }}</time></span>
          <span class="bot-item-bottom">
            <span :class="bot.online ? 'online-text' : ''">{{ bot.online ? '已连接' : '离线' }}</span>
            <span v-if="bot.accountId" class="mono">#{{ bot.accountId }}</span>
            <span v-else class="truncate">{{ bot.wsUrl || '未配置地址' }}</span>
          </span>
        </span>
        <ChevronLeft class="active-chevron" :size="14" />
      </button>

      <div v-if="!loading && !filtered.length" class="empty-compact">
        <ServerOff :size="28" />
        <strong>{{ search ? '没有匹配的 Bot' : '还没有 Bot' }}</strong>
        <p>{{ search ? '请尝试其他关键字' : '创建第一个连接开始使用' }}</p>
        <button v-if="!search" class="button small" @click="emit('create')"><Plus :size="14" /> 新建 Bot</button>
      </div>
      <div v-if="loading && !bots.length" class="list-skeleton">
        <div v-for="i in 4" :key="i" class="skeleton-row"><i /><span><b /><b /></span></div>
      </div>
    </div>
    <footer class="sidebar-footer"><i class="status-dot online" /> {{ bots.filter((bot) => bot.online).length }} 个在线 <span>/ {{ bots.length }} 个实例</span></footer>
  </aside>
</template>
