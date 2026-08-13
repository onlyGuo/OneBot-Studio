<script setup>
import { computed, reactive, ref } from 'vue'
import { Bot, BrainCircuit, CheckCircle2, Eye, EyeOff, LoaderCircle, PlugZap, RadioTower, Server, Shield } from 'lucide-vue-next'
import BaseModal from './BaseModal.vue'
import { api } from '../lib/api'
import { notify } from '../lib/state'

const emit = defineEmits(['close', 'created'])
const form = reactive({
  name: '', wsUrl: 'ws://127.0.0.1:3001', token: '', autoConnect: true,
  llm: { type: '', baseUrl: '', model: '', apiKey: '', thinkingEnabled: null },
})
const testing = ref(false)
const saving = ref(false)
const testState = ref(null)
const error = ref('')
const reveal = ref(false)
const valid = computed(() => form.name.trim() && /^wss?:\/\//i.test(form.wsUrl.trim())
  && (!form.llm.type || (/^https?:\/\//i.test(form.llm.baseUrl.trim()) && form.llm.model.trim())))

async function test() {
  if (!valid.value || testing.value) return
  testing.value = true
  testState.value = null
  error.value = ''
  try {
    const result = await api.bots.test({ name: form.name.trim(), wsUrl: form.wsUrl.trim(), token: form.token })
    testState.value = { ok: true, message: result?.message || '连接成功，OneBot 响应正常' }
  } catch (cause) {
    testState.value = { ok: false, message: cause.message || '无法连接到 OneBot' }
  } finally {
    testing.value = false
  }
}

async function submit() {
  if (!valid.value || saving.value) return
  saving.value = true
  error.value = ''
  try {
    const bot = await api.bots.create({
      name: form.name.trim(),
      wsUrl: form.wsUrl.trim(),
      token: form.token,
      autoConnect: form.autoConnect,
      llm: { ...form.llm, baseUrl: form.llm.baseUrl.trim(), model: form.llm.model.trim() },
    })
    notify('Bot 已创建', 'success')
    emit('created', bot)
    emit('close')
  } catch (cause) {
    error.value = cause.message || '创建 Bot 失败'
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <BaseModal title="新建 Bot 连接" description="配置 OneBot 正向 WebSocket 服务地址。" @close="emit('close')">
    <form class="form-stack" @submit.prevent="submit">
      <label class="field-label">
        <span>Bot 名称 <em>必填</em></span>
        <span class="field-control with-icon"><Bot :size="16" /><input v-model="form.name" placeholder="例如：运营群助手" autofocus /></span>
      </label>
      <label class="field-label">
        <span>WebSocket 地址 <em>必填</em></span>
        <span class="field-control with-icon"><Server :size="16" /><input v-model="form.wsUrl" class="mono" placeholder="ws://127.0.0.1:3001" /></span>
        <small>支持 <code>ws://</code> 与 <code>wss://</code>，应填写 OneBot 正向 WS 地址。</small>
      </label>
      <label class="field-label">
        <span>Access Token <em>可选</em></span>
        <span class="field-control with-icon">
          <Shield :size="16" /><input v-model="form.token" :type="reveal ? 'text' : 'password'" class="mono" placeholder="OneBot 访问令牌" />
          <button type="button" class="field-action" @click="reveal = !reveal"><EyeOff v-if="reveal" :size="16" /><Eye v-else :size="16" /></button>
        </span>
      </label>
      <label class="switch-row">
        <span><strong>创建后自动连接</strong><small>启动时也会尝试恢复连接</small></span>
        <input v-model="form.autoConnect" type="checkbox" /><i />
      </label>
      <div class="form-divider"><BrainCircuit :size="15" /> LLM / Agent4j（可选）</div>
      <label class="field-label"><span>接口类型</span><span class="field-control"><select v-model="form.llm.type"><option value="">不启用</option><option value="OpenAI">OpenAI Chat</option><option value="OpenAIResponse">OpenAI Responses</option><option value="Anthropic">Anthropic</option></select></span></label>
      <label v-if="form.llm.type" class="field-label"><span>Base URL</span><span class="field-control"><input v-model="form.llm.baseUrl" class="mono" placeholder="https://api.openai.com" /></span></label>
      <label v-if="form.llm.type" class="field-label"><span>模型名称</span><span class="field-control"><input v-model="form.llm.model" class="mono" placeholder="gpt-4.1-mini" /></span></label>
      <label v-if="form.llm.type" class="field-label"><span>API Key</span><span class="field-control"><input v-model="form.llm.apiKey" type="password" class="mono" /></span></label>
      <div v-if="testState" class="inline-status" :class="testState.ok ? 'success' : 'error'">
        <CheckCircle2 v-if="testState.ok" :size="16" /><RadioTower v-else :size="16" />
        <span>{{ testState.message }}</span>
      </div>
      <p v-if="error" class="form-error">{{ error }}</p>
    </form>
    <template #footer>
      <button class="button ghost" @click="emit('close')">取消</button>
      <button class="button" :disabled="!valid || testing" @click="test">
        <LoaderCircle v-if="testing" class="spin" :size="15" /><PlugZap v-else :size="15" />
        {{ testing ? '正在验证…' : '测试连接' }}
      </button>
      <button class="button primary" :disabled="!valid || saving" @click="submit">
        <LoaderCircle v-if="saving" class="spin" :size="15" />{{ saving ? '正在创建…' : '创建 Bot' }}
      </button>
    </template>
  </BaseModal>
</template>
