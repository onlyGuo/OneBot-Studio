<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import {
  ArrowDown,
  ChevronLeft,
  CircleAlert,
  Copy,
  FileUp,
  ImagePlus,
  Info,
  LoaderCircle,
  Menu,
  MessageSquareReply,
  MoreHorizontal,
  RefreshCw,
  Search,
  Send,
  SmilePlus,
  Trash2,
  UserRound,
  UsersRound,
  X,
  Zap,
} from 'lucide-vue-next'
import MessageContent from './MessageContent.vue'
import { api, arrayOf, firstOf, formatTime } from '../lib/api'
import { normalizeMessage } from '../lib/normalizers'
import { notify } from '../lib/state'

const props = defineProps({
  bot: { type: Object, required: true },
  target: { type: Object, required: true },
  liveEvent: { type: Object, default: null },
})
const emit = defineEmits(['open-list'])

const messages = ref([])
const members = ref([])
const loading = ref(false)
const loadingOlder = ref(false)
const sending = ref(false)
const error = ref('')
const composer = ref('')
const replyTo = ref(null)
const showEmoji = ref(false)
const showDetails = ref(false)
const memberSearch = ref('')
const scroller = ref(null)
const input = ref(null)
const imageInput = ref(null)
const fileInput = ref(null)
const isComposing = ref(false)
const atBottom = ref(true)
const hasOlder = ref(true)
const uploading = ref(false)
const messageMenu = ref(null)
const mentions = ref([])
const closeMessageMenu = () => (messageMenu.value = null)

const emojis = ['😊', '😂', '🥹', '🤔', '👍', '🙏', '❤️', '🎉', '👀', '😭', '😡', '🤝', '💡', '✅', '🚀', '👋']
const isGroup = computed(() => props.target.type === 'group')
const filteredMembers = computed(() => {
  const keyword = memberSearch.value.trim().toLowerCase()
  if (!keyword) return members.value
  return members.value.filter((member) => `${member.name} ${member.id} ${member.role}`.toLowerCase().includes(keyword))
})

function normalizeMember(member = {}) {
  const sender = member.sender || member
  const role = firstOf(sender, ['role', 'identity'], 'member')
  return {
    ...sender,
    id: firstOf(sender, ['userId', 'user_id', 'qq', 'id']),
    name: firstOf(sender, ['card', 'displayName', 'nickname', 'name'], '未命名成员'),
    avatar: firstOf(sender, ['avatar', 'avatarUrl'], ''),
    role,
    title: firstOf(sender, ['title', 'specialTitle', 'special_title'], ''),
  }
}

function toDate(value) {
  if (!value) return null
  const numeric = Number(value)
  return new Date(Number.isFinite(numeric) ? numeric * (numeric < 1e12 ? 1000 : 1) : value)
}

function fullMessageTime(value) {
  const date = toDate(value)
  return date ? formatTime(date, false) : ''
}

function showDate(index) {
  const current = toDate(messages.value[index]?.time)
  const previous = toDate(messages.value[index - 1]?.time)
  if (!current) return false
  if (!previous) return true
  return current.toDateString() !== previous.toDateString()
}

function dateLabel(value) {
  const date = toDate(value)
  if (!date) return ''
  const today = new Date()
  const yesterday = new Date(today)
  yesterday.setDate(today.getDate() - 1)
  if (date.toDateString() === today.toDateString()) return '今天'
  if (date.toDateString() === yesterday.toDateString()) return '昨天'
  return new Intl.DateTimeFormat('zh-CN', { month: 'long', day: 'numeric', weekday: 'short' }).format(date)
}

function sameMessage(left, right) {
  if (!left || !right) return false
  const leftProtocolId = left.protocolMessageId ?? left.messageId ?? left.message_id
  const rightProtocolId = right.protocolMessageId ?? right.messageId ?? right.message_id
  if (leftProtocolId != null || rightProtocolId != null) {
    return leftProtocolId != null && rightProtocolId != null && String(leftProtocolId) === String(rightProtocolId)
  }
  return left.id != null && right.id != null && String(left.id) === String(right.id)
}

async function loadMessages(older = false) {
  if ((loading.value && !older) || (loadingOlder.value && older)) return
  if (older) loadingOlder.value = true
  else {
    loading.value = true
    error.value = ''
  }
  try {
    const oldest = messages.value[0]
    const result = await api.data.messages(props.bot.id, props.target, older ? { before: oldest?.id, limit: 30 } : { limit: 50 })
    const list = arrayOf(result).map((item) => normalizeMessage(item, props.bot))
    list.sort((a, b) => (toDate(a.time)?.getTime() || 0) - (toDate(b.time)?.getTime() || 0))
    if (older) {
      const previousHeight = scroller.value?.scrollHeight || 0
      messages.value = [...list.filter((item) => !messages.value.some((existing) => sameMessage(existing, item))), ...messages.value]
      hasOlder.value = list.length >= 30
      await nextTick()
      if (scroller.value) scroller.value.scrollTop += scroller.value.scrollHeight - previousHeight
    } else {
      messages.value = list
      hasOlder.value = list.length >= 50
      await nextTick()
      scrollBottom(false)
      markRead()
    }
  } catch (cause) {
    error.value = cause.message || '加载消息失败'
  } finally {
    loading.value = false
    loadingOlder.value = false
  }
}

async function loadMembers() {
  if (!isGroup.value) {
    members.value = []
    return
  }
  try {
    members.value = arrayOf(await api.data.members(props.bot.id, props.target.id)).map(normalizeMember)
  } catch (cause) {
    console.warn('Failed to load members', cause)
  }
}

function scrollBottom(smooth = true) {
  nextTick(() => {
    scroller.value?.scrollTo({ top: scroller.value.scrollHeight, behavior: smooth ? 'smooth' : 'auto' })
    atBottom.value = true
  })
}

function onScroll() {
  if (!scroller.value) return
  atBottom.value = scroller.value.scrollHeight - scroller.value.scrollTop - scroller.value.clientHeight < 36
}

function relatedEvent(payload = {}) {
  if (payload.conversationId != null && props.target.conversationId != null) {
    return String(payload.conversationId) === String(props.target.conversationId)
  }
  const conversationType = payload.conversationType || payload.message_type
  const targetId = payload.targetId ?? payload.target_id
  if (conversationType && targetId != null) {
    return conversationType === props.target.type && String(targetId) === String(props.target.id)
  }
  const groupId = payload.group_id ?? payload.groupId
  const userId = payload.user_id ?? payload.userId ?? payload.sender?.user_id ?? payload.sender?.userId
  return isGroup.value ? String(groupId) === String(props.target.id) : String(userId) === String(props.target.id)
}

async function markRead() {
  try {
    const result = await api.data.markRead(props.bot.id, {
      conversationId: props.target.conversationId || undefined,
      targetType: props.target.type,
      targetId: props.target.id,
    })
    if (!props.target.conversationId && result?.conversationId) props.target.conversationId = result.conversationId
  } catch {
    // Some OneBot implementations do not provide a mark-read action.
  }
}

watch(
  () => props.liveEvent,
  async (event) => {
    if (!event || !String(event.type).toLowerCase().includes('message')) return
    const payload = event.payload?.event || event.payload || {}
    if (!relatedEvent(payload)) return
    const message = normalizeMessage(payload, props.bot)
    if (!props.target.conversationId && message.conversationId) props.target.conversationId = message.conversationId
    const existingIndex = messages.value.findIndex((item) => sameMessage(item, message))
    if (existingIndex < 0) {
      messages.value.push(message)
    } else if (message.conversationId && !messages.value[existingIndex].conversationId) {
      // Prefer the persisted view when it arrives after a raw OneBot echo: it
      // carries the database id required by history pagination.
      messages.value.splice(existingIndex, 1, { ...messages.value[existingIndex], ...message })
    }
    if (atBottom.value) scrollBottom()
    if (document.visibilityState === 'visible') markRead()
  },
)

async function sendMessage() {
  const content = composer.value.trim()
  if ((!content && !mentions.value.length) || sending.value) return
  sending.value = true
  const currentMentions = mentions.value.slice()
  const currentReply = replyTo.value
  const segments = []
  if (currentReply) {
    segments.push({ type: 'reply', data: { id: currentReply.protocolMessageId || currentReply.id } })
  }
  for (const member of currentMentions) {
    segments.push({ type: 'at', data: { qq: member.id } })
  }
  if (content) {
    segments.push({ type: 'text', data: { text: currentMentions.length ? ` ${content}` : content } })
  }
  const temp = normalizeMessage(
    {
      id: `temp-${Date.now()}`,
      content,
      message: segments,
      time: Date.now(),
      senderId: props.bot.accountId || props.bot.id,
      senderName: props.bot.name,
      own: true,
      pending: true,
      replyTo: replyTo.value?.id,
    },
    props.bot,
  )
  messages.value.push(temp)
  composer.value = ''
  replyTo.value = null
  mentions.value = []
  showEmoji.value = false
  scrollBottom()
  try {
    const result = await api.data.send(props.bot.id, {
      conversationId: props.target.conversationId || undefined,
      conversationType: props.target.type,
      targetId: props.target.id,
      userId: props.target.type === 'private' ? props.target.id : undefined,
      groupId: props.target.type === 'group' ? props.target.id : undefined,
      segments: currentReply || currentMentions.length ? segments : undefined,
      text: currentReply || currentMentions.length ? undefined : content,
    })
    if (!props.target.conversationId && result?.conversationId) props.target.conversationId = result.conversationId
    const normalized = normalizeMessage(result || { ...temp, pending: false }, props.bot)
    const duplicate = messages.value.findIndex((item) => item !== temp && sameMessage(item, normalized))
    if (duplicate >= 0) messages.value.splice(duplicate, 1)
    const tempIndex = messages.value.indexOf(temp)
    if (tempIndex >= 0) messages.value.splice(tempIndex, 1, normalized)
  } catch (cause) {
    temp.pending = false
    temp.failed = true
    temp.error = cause.message
    notify(cause.message || '发送失败', 'error')
  } finally {
    sending.value = false
    await nextTick()
    input.value?.focus()
  }
}

function keydown(event) {
  if (event.key === 'Enter' && !event.shiftKey && !isComposing.value) {
    event.preventDefault()
    sendMessage()
  }
}

function insertEmoji(emoji) {
  const element = input.value
  const start = element?.selectionStart ?? composer.value.length
  const end = element?.selectionEnd ?? composer.value.length
  composer.value = `${composer.value.slice(0, start)}${emoji}${composer.value.slice(end)}`
  nextTick(() => {
    element?.focus()
    element?.setSelectionRange(start + emoji.length, start + emoji.length)
  })
}

async function upload(file, kind) {
  if (!file || uploading.value) return
  if (file.size > 20 * 1024 * 1024) {
    notify('文件不能超过 20 MiB', 'warning')
    if (imageInput.value) imageInput.value.value = ''
    if (fileInput.value) fileInput.value.value = ''
    return
  }
  uploading.value = true
  try {
    const dataUrl = await new Promise((resolve, reject) => {
      const reader = new FileReader()
      reader.onload = () => resolve(reader.result)
      reader.onerror = () => reject(reader.error || new Error('读取文件失败'))
      reader.readAsDataURL(file)
    })
    const base64 = String(dataUrl).split(',', 2)[1]
    const segment = { type: kind, data: { file: `base64://${base64}`, name: file.name } }
    const result = await api.data.send(props.bot.id, {
      conversationId: props.target.conversationId || undefined,
      conversationType: props.target.type,
      targetId: props.target.id,
      userId: props.target.type === 'private' ? props.target.id : undefined,
      groupId: props.target.type === 'group' ? props.target.id : undefined,
      segments: [segment],
    })
    if (!props.target.conversationId && result?.conversationId) props.target.conversationId = result.conversationId
    const normalized = normalizeMessage(result || { message: [segment], own: true, time: Date.now(), senderName: props.bot.name }, props.bot)
    const duplicateIndex = messages.value.findIndex((item) => sameMessage(item, normalized))
    if (duplicateIndex >= 0) messages.value.splice(duplicateIndex, 1, { ...messages.value[duplicateIndex], ...normalized })
    else messages.value.push(normalized)
    scrollBottom()
  } catch (cause) {
    notify(cause.message || '上传发送失败', 'error')
  } finally {
    uploading.value = false
    if (imageInput.value) imageInput.value.value = ''
    if (fileInput.value) fileInput.value.value = ''
  }
}

async function nudge() {
  try {
    await api.data.action(props.bot.id, 'send_poke', {
      user_id: props.target.type === 'private' ? props.target.id : undefined,
      group_id: props.target.type === 'group' ? props.target.id : undefined,
      target_id: props.target.id,
    })
    notify('已发送戳一戳', 'success')
  } catch (cause) {
    notify(cause.message || '发送戳一戳失败', 'error')
  }
}

function setReply(message) {
  replyTo.value = message
  messageMenu.value = null
  input.value?.focus()
}

async function copyMessage(message) {
  try {
    await navigator.clipboard.writeText(message.text || '')
    notify('消息已复制', 'success', 1800)
  } catch {
    notify('复制失败', 'error')
  }
  messageMenu.value = null
}

async function recall(message) {
  try {
    await api.data.action(props.bot.id, 'delete_msg', { message_id: message.protocolMessageId || message.id })
    messages.value = messages.value.filter((item) => item !== message)
    notify('消息已撤回', 'success')
  } catch (cause) {
    notify(cause.message || '撤回失败', 'error')
  }
  messageMenu.value = null
}

function mention(member) {
  if (!mentions.value.some((item) => String(item.id) === String(member.id))) {
    mentions.value.push({ id: member.id, name: member.name })
  }
  showDetails.value = false
  nextTick(() => input.value?.focus())
}

function clearMentions() {
  mentions.value = []
  nextTick(() => input.value?.focus())
}

watch(
  () => `${props.target.type}-${props.target.id}`,
  () => {
    messages.value = []
    composer.value = ''
    replyTo.value = null
    mentions.value = []
    loadMessages()
    loadMembers()
  },
  { immediate: true },
)

onMounted(() => document.addEventListener('click', closeMessageMenu))
onBeforeUnmount(() => document.removeEventListener('click', closeMessageMenu))
</script>

<template>
  <section class="chat-panel">
    <header class="chat-header">
      <button class="icon-button mobile-list-trigger" title="打开列表" @click="emit('open-list')"><Menu :size="18" /></button>
      <span class="avatar chat-title-avatar" :class="{ group: isGroup }"><img v-if="target.avatar" :src="target.avatar" alt="" /><UsersRound v-else-if="isGroup" :size="20" /><span v-else>{{ target.name.slice(0, 1) }}</span></span>
      <div class="chat-title-copy"><strong>{{ target.name }}</strong><span>{{ isGroup ? `${target.memberCount || members.length || '—'} 名成员` : `QQ ${target.id}` }}</span></div>
      <div class="chat-header-actions">
        <button class="icon-button" title="刷新消息" @click="loadMessages()"><RefreshCw :size="16" /></button>
        <button class="icon-button details-trigger" :class="{ active: showDetails }" title="会话详情" @click="showDetails = !showDetails"><Info :size="17" /></button>
      </div>
    </header>

    <div class="chat-main">
      <div class="chat-conversation">
        <div ref="scroller" class="message-list scroll-area" @scroll="onScroll">
          <button v-if="hasOlder && messages.length" class="load-older" :disabled="loadingOlder" @click="loadMessages(true)"><LoaderCircle v-if="loadingOlder" class="spin" :size="13" /><ChevronLeft v-else :size="13" />{{ loadingOlder ? '加载中…' : '查看更早消息' }}</button>
          <div v-if="loading && !messages.length" class="center-state"><LoaderCircle class="spin" :size="22" /><span>正在同步消息…</span></div>
          <div v-else-if="error && !messages.length" class="center-state error"><CircleAlert :size="24" /><strong>消息加载失败</strong><span>{{ error }}</span><button class="button small" @click="loadMessages()">重试</button></div>
          <div v-else-if="!messages.length" class="message-empty"><MessageSquareReply :size="32" /><strong>还没有消息</strong><span>发送一条消息开始这段对话。</span></div>

          <template v-for="(message, index) in messages" :key="message.id">
            <div v-if="showDate(index)" class="message-date"><span>{{ dateLabel(message.time) }}</span></div>
            <article class="message-row" :class="{ own: message.own, failed: message.failed }">
              <span class="avatar message-avatar"><img v-if="message.avatar" :src="message.avatar" alt="" /><span v-else>{{ message.senderName.slice(0, 1) }}</span></span>
              <div class="message-block">
                <div class="message-meta"><span v-if="isGroup && !message.own">{{ message.senderName }}</span><time>{{ fullMessageTime(message.time) }}</time></div>
                <div class="message-bubble">
                  <div v-if="message.replyTo" class="quoted-message">回复 #{{ message.replyTo }}</div>
                  <MessageContent :text="message.text" :segments="message.segments" />
                  <LoaderCircle v-if="message.pending" class="message-pending spin" :size="12" />
                  <CircleAlert v-if="message.failed" class="message-failed" :size="13" />
                </div>
              </div>
              <div class="message-actions" @click.stop>
                <button title="回复" @click="setReply(message)"><MessageSquareReply :size="13" /></button>
                <button title="更多" @click="messageMenu = messageMenu === message.id ? null : message.id"><MoreHorizontal :size="14" /></button>
                <div v-if="messageMenu === message.id" class="message-menu">
                  <button @click="copyMessage(message)"><Copy :size="13" /> 复制</button>
                  <button @click="setReply(message)"><MessageSquareReply :size="13" /> 回复</button>
                  <button v-if="message.own && !String(message.id).startsWith('temp-')" class="danger-text" @click="recall(message)"><Trash2 :size="13" /> 撤回</button>
                </div>
              </div>
            </article>
          </template>
        </div>
        <button v-if="!atBottom" class="jump-bottom" title="回到最新消息" @click="scrollBottom()"><ArrowDown :size="16" /></button>

        <div class="composer">
          <div class="composer-toolbar">
            <div class="emoji-wrap">
              <button :class="{ active: showEmoji }" title="表情" @click="showEmoji = !showEmoji"><SmilePlus :size="18" /></button>
              <div v-if="showEmoji" class="emoji-picker">
                <button v-for="emoji in emojis" :key="emoji" @click="insertEmoji(emoji)">{{ emoji }}</button>
              </div>
            </div>
            <button title="发送图片" :disabled="uploading" @click="imageInput.click()"><ImagePlus :size="18" /></button>
            <button title="发送文件" :disabled="uploading" @click="fileInput.click()"><FileUp :size="17" /></button>
            <button title="戳一戳" @click="nudge"><Zap :size="17" /></button>
            <span class="composer-hint">Enter 发送 · Shift+Enter 换行</span>
          </div>
          <div v-if="replyTo" class="reply-preview"><MessageSquareReply :size="14" /><span>回复 {{ replyTo.senderName }}：{{ replyTo.text }}</span><button @click="replyTo = null"><X :size="13" /></button></div>
          <div v-if="mentions.length" class="reply-preview"><UsersRound :size="14" /><span>将提及 {{ mentions.map((member) => `@${member.name}`).join('、') }}</span><button title="清除提及" @click="clearMentions"><X :size="13" /></button></div>
          <div class="composer-input-row">
            <textarea ref="input" v-model="composer" rows="3" :placeholder="`发送给 ${target.name}`" @keydown="keydown" @compositionstart="isComposing = true" @compositionend="isComposing = false" />
            <button class="send-button" :disabled="(!composer.trim() && !mentions.length) || sending" title="发送消息" @click="sendMessage"><LoaderCircle v-if="sending" class="spin" :size="17" /><Send v-else :size="17" /></button>
          </div>
          <input ref="imageInput" hidden type="file" accept="image/*" @change="upload($event.target.files[0], 'image')" />
          <input ref="fileInput" hidden type="file" @change="upload($event.target.files[0], 'file')" />
        </div>
      </div>

      <aside class="detail-panel" :class="{ 'mobile-open': showDetails }">
        <header class="detail-mobile-header"><strong>会话详情</strong><button class="icon-button" @click="showDetails = false"><X :size="16" /></button></header>
        <template v-if="!isGroup">
          <div class="contact-profile">
            <span class="avatar profile-avatar"><img v-if="target.avatar" :src="target.avatar" alt="" /><UserRound v-else :size="30" /></span>
            <strong>{{ target.name }}</strong><span>{{ target.nickname && target.nickname !== target.name ? target.nickname : `QQ ${target.id}` }}</span>
          </div>
          <dl class="detail-list">
            <div><dt>QQ ID</dt><dd class="mono">{{ target.id }}</dd></div>
            <div v-if="target.remark"><dt>备注</dt><dd>{{ target.remark }}</dd></div>
            <div v-if="target.groupName"><dt>分组</dt><dd>{{ target.groupName }}</dd></div>
            <div v-if="target.sex"><dt>性别</dt><dd>{{ target.sex }}</dd></div>
            <div v-if="target.age"><dt>年龄</dt><dd>{{ target.age }}</dd></div>
          </dl>
          <button class="detail-action" @click="nudge"><Zap :size="15" /> 戳一戳</button>
        </template>
        <template v-else>
          <div class="member-panel-title"><div><strong>群成员</strong><span>{{ members.length }} 人</span></div></div>
          <div class="member-search"><Search :size="13" /><input v-model="memberSearch" placeholder="搜索成员或 ID" /></div>
          <div class="member-list scroll-area">
            <button v-for="member in filteredMembers" :key="member.id" class="member-row" title="点击 @ 该成员" @click="mention(member)">
              <span class="avatar member-avatar"><img v-if="member.avatar" :src="member.avatar" alt="" /><span v-else>{{ member.name.slice(0, 1) }}</span></span>
              <span class="member-copy"><strong>{{ member.name }}</strong><span class="mono">{{ member.id }}</span></span>
              <em :class="member.role">{{ member.role === 'owner' ? '群主' : member.role === 'admin' ? '管理员' : member.title || '成员' }}</em>
            </button>
            <div v-if="!filteredMembers.length" class="empty-mini">没有匹配的成员</div>
          </div>
        </template>
      </aside>
    </div>
  </section>
</template>
