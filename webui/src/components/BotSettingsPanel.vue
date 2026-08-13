<script setup>
import { computed, reactive, ref, watch } from 'vue'
import {
  AlertTriangle,
  Bot,
  CheckCircle2,
  Eye,
  EyeOff,
  LoaderCircle,
  BrainCircuit,
  PlugZap,
  Save,
  Server,
  Shield,
  Trash2,
  Wifi,
  WifiOff,
} from 'lucide-vue-next'
import BaseModal from './BaseModal.vue'
import { api } from '../lib/api'
import { notify } from '../lib/state'

const props = defineProps({ bot: { type: Object, required: true } })
const emit = defineEmits(['updated', 'deleted'])
const form = reactive({
  name: '', wsUrl: '', token: '', autoConnect: true,
  llm: { type: '', baseUrl: '', model: '', apiKey: '', thinkingEnabled: null },
})
const testing = ref(false)
const saving = ref(false)
const deleting = ref(false)
const reveal = ref(false)
const testState = ref(null)
const error = ref('')
const showDelete = ref(false)
const deleteText = ref('')

function reset() {
  Object.assign(form, {
    name: props.bot.name || '',
    wsUrl: props.bot.wsUrl || '',
    token: props.bot.token || '',
    autoConnect: props.bot.autoConnect ?? true,
    llm: {
      type: props.bot.llm?.type || '',
      baseUrl: props.bot.llm?.baseUrl || '',
      model: props.bot.llm?.model || '',
      apiKey: props.bot.llm?.apiKey || '',
      thinkingEnabled: props.bot.llm?.thinkingEnabled ?? null,
    },
  })
  testState.value = null
}
// Runtime status and last-message patches replace the parent bot object. Only a
// real Bot switch should reset this editable draft, otherwise an incoming event
// can silently wipe a partially edited WS URL or token.
watch(() => props.bot.id, reset, { immediate: true })
const valid = computed(() => form.name.trim() && /^wss?:\/\//i.test(form.wsUrl.trim())
  && (!form.llm.type || (/^https?:\/\//i.test(form.llm.baseUrl.trim()) && form.llm.model.trim())))

async function test() {
  if (!valid.value || testing.value) return
  testing.value = true
  testState.value = null
  try {
    const result = await api.bots.test({ ...form })
    testState.value = { ok: true, message: result?.message || '验证通过，OneBot 服务响应正常' }
  } catch (cause) {
    testState.value = { ok: false, message: cause.message || '连接失败' }
  } finally {
    testing.value = false
  }
}

async function save() {
  if (!valid.value || saving.value) return
  saving.value = true
  error.value = ''
  try {
    const updated = await api.bots.update(props.bot.id, { ...form, name: form.name.trim(), wsUrl: form.wsUrl.trim() })
    notify('Bot 配置已保存', 'success')
    emit('updated', updated || { ...props.bot, ...form })
  } catch (cause) {
    error.value = cause.message || '保存失败'
  } finally {
    saving.value = false
  }
}

async function remove() {
  if (deleteText.value !== '删除' || deleting.value) return
  deleting.value = true
  try {
    await api.bots.remove(props.bot.id, deleteText.value)
    notify(`Bot「${props.bot.name}」已删除`, 'success')
    emit('deleted', props.bot.id)
    showDelete.value = false
  } catch (cause) {
    notify(cause.message || '删除失败', 'error')
  } finally {
    deleting.value = false
  }
}
</script>

<template>
  <section class="settings-panel scroll-area">
    <div class="settings-content">
      <header class="settings-title">
        <div class="settings-icon"><Bot :size="24" /></div>
        <div><span class="panel-kicker">BOT PROPERTIES</span><h2>属性配置</h2><p>管理 Bot 显示信息、WebSocket 连接和鉴权。</p></div>
        <span class="large-status" :class="bot.online ? 'online' : 'offline'"><Wifi v-if="bot.online" :size="14" /><WifiOff v-else :size="14" /> {{ bot.online ? '已连接' : '已离线' }}</span>
      </header>

      <div class="settings-card">
        <div class="settings-card-title"><h3>基本信息</h3><p>用于在工作台中识别这个 Bot。</p></div>
        <div class="settings-form-grid">
          <label class="field-label full"><span>Bot 名称</span><span class="field-control with-icon"><Bot :size="16" /><input v-model="form.name" /></span></label>
          <label class="field-label full"><span>WebSocket 地址</span><span class="field-control with-icon"><Server :size="16" /><input v-model="form.wsUrl" class="mono" /></span><small>OneBot 正向 WebSocket 地址，例如 <code>ws://127.0.0.1:3001</code></small></label>
          <label class="field-label full"><span>Access Token</span><span class="field-control with-icon"><Shield :size="16" /><input v-model="form.token" :type="reveal ? 'text' : 'password'" class="mono" placeholder="未设置" /><button class="field-action" type="button" @click="reveal = !reveal"><EyeOff v-if="reveal" :size="16" /><Eye v-else :size="16" /></button></span></label>
          <label class="switch-row full"><span><strong>自动连接</strong><small>服务启动时自动建立 WebSocket 连接</small></span><input v-model="form.autoConnect" type="checkbox" /><i /></label>
        </div>
        <div v-if="testState" class="inline-status" :class="testState.ok ? 'success' : 'error'"><CheckCircle2 v-if="testState.ok" :size="16" /><AlertTriangle v-else :size="16" /><span>{{ testState.message }}</span></div>
        <p v-if="error" class="form-error">{{ error }}</p>
        <footer class="settings-card-actions">
          <button class="button" :disabled="!valid || testing" @click="test"><LoaderCircle v-if="testing" class="spin" :size="15" /><PlugZap v-else :size="15" />{{ testing ? '正在验证…' : '验证连接' }}</button>
          <button class="button primary" :disabled="!valid || saving" @click="save"><LoaderCircle v-if="saving" class="spin" :size="15" /><Save v-else :size="15" />{{ saving ? '正在保存…' : '保存更改' }}</button>
        </footer>
      </div>

      <div class="settings-card">
        <div class="settings-card-title"><h3><BrainCircuit :size="18" /> LLM 配置</h3><p>事件脚本可通过 <code>llm</code> 使用 Agent4j 2.3.5。</p></div>
        <div class="settings-form-grid">
          <label class="field-label"><span>接口类型</span><span class="field-control"><select v-model="form.llm.type"><option value="">不启用</option><option value="OpenAI">OpenAI Chat</option><option value="OpenAIResponse">OpenAI Responses</option><option value="Anthropic">Anthropic</option></select></span></label>
          <label class="field-label"><span>模型名称</span><span class="field-control"><input v-model="form.llm.model" class="mono" placeholder="gpt-4.1-mini" /></span></label>
          <label class="field-label full"><span>Base URL</span><span class="field-control"><input v-model="form.llm.baseUrl" class="mono" placeholder="https://api.openai.com" /></span><small>填写服务根地址，Agent4j 会根据接口类型追加对应路径。</small></label>
          <label class="field-label full"><span>API Key</span><span class="field-control with-icon"><Shield :size="16" /><input v-model="form.llm.apiKey" :type="reveal ? 'text' : 'password'" class="mono" placeholder="未设置" /></span></label>
          <label class="field-label"><span>思考模式</span><span class="field-control"><select v-model="form.llm.thinkingEnabled"><option :value="null">模型默认</option><option :value="true">启用</option><option :value="false">禁用</option></select></span></label>
        </div>
      </div>

      <div class="settings-card danger-zone">
        <div class="settings-card-title"><h3>危险区域</h3><p>删除 Bot 只会移除本地配置与缓存数据，不会影响 QQ 账号。</p></div>
        <button class="button danger" @click="showDelete = true"><Trash2 :size="15" /> 删除 Bot</button>
      </div>
    </div>

    <BaseModal v-if="showDelete" title="删除 Bot" :description="`此操作不可撤销，将删除「${bot.name}」的配置和历史数据。`" @close="showDelete = false">
      <div class="delete-warning"><AlertTriangle :size="19" /><span>如果 Bot 正在连接，连接将被立即断开。</span></div>
      <label class="field-label"><span>请输入「删除」以确认</span><span class="field-control"><input v-model="deleteText" placeholder="删除" autofocus @keyup.enter="remove" /></span></label>
      <template #footer><button class="button ghost" @click="showDelete = false">取消</button><button class="button danger" :disabled="deleteText !== '删除' || deleting" @click="remove"><LoaderCircle v-if="deleting" class="spin" :size="15" /><Trash2 v-else :size="15" />{{ deleting ? '正在删除…' : '永久删除' }}</button></template>
    </BaseModal>
  </section>
</template>
