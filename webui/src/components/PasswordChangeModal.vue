<script setup>
import { computed, reactive, ref } from 'vue'
import { Eye, EyeOff, KeyRound, LoaderCircle, LockKeyhole } from 'lucide-vue-next'
import BaseModal from './BaseModal.vue'
import { api } from '../lib/api'
import { auth, notify } from '../lib/state'

const props = defineProps({ forced: Boolean })
const emit = defineEmits(['close', 'changed'])
const form = reactive({ currentPassword: '', newPassword: '', confirmPassword: '' })
const saving = ref(false)
const error = ref('')
const reveal = ref(false)
const passwordClasses = computed(() => {
  const value = form.newPassword
  return [/[a-z]/.test(value), /[A-Z]/.test(value), /\d/.test(value), /[^\p{L}\p{N}]/u.test(value)].filter(Boolean).length
})

const passwordHint = computed(() => {
  if (!form.newPassword) return '12–256 位，大小写字母、数字、特殊字符中至少包含三类'
  if (form.newPassword.length < 12) return `还需 ${12 - form.newPassword.length} 个字符`
  if (form.newPassword.length > 256) return '密码不能超过 256 个字符'
  if (passwordClasses.value < 3) return '请在大小写字母、数字、特殊字符中至少包含三类'
  if (form.newPassword === form.currentPassword) return '新密码不能与当前密码相同'
  if (form.confirmPassword && form.confirmPassword !== form.newPassword) return '两次输入的密码不一致'
  return '密码可用'
})

const valid = computed(
  () =>
    form.currentPassword &&
    form.newPassword.length >= 12 &&
    form.newPassword.length <= 256 &&
    passwordClasses.value >= 3 &&
    form.newPassword !== form.currentPassword &&
    form.confirmPassword === form.newPassword,
)

async function submit() {
  if (!valid.value || saving.value) return
  saving.value = true
  error.value = ''
  try {
    await api.auth.changePassword({
      currentPassword: form.currentPassword,
      oldPassword: form.currentPassword,
      newPassword: form.newPassword,
      confirmPassword: form.confirmPassword,
    })
    auth.passwordChanged()
    notify('密码已更新', 'success')
    emit('changed')
    emit('close')
  } catch (cause) {
    error.value = cause.message || '修改密码失败'
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <BaseModal
    :title="forced ? '首次登录，请设置新密码' : '修改密码'"
    :description="forced ? '为保护管理端，更换初始密码后才能继续。' : '更新用于登录管理端的密码。'"
    :persistent="forced"
    @close="emit('close')"
  >
    <form class="form-stack" @submit.prevent="submit">
      <label class="field-label">
        <span>当前密码</span>
        <span class="field-control with-icon">
          <LockKeyhole :size="16" />
          <input v-model="form.currentPassword" :type="reveal ? 'text' : 'password'" autocomplete="current-password" autofocus />
        </span>
      </label>
      <label class="field-label">
        <span>新密码</span>
        <span class="field-control with-icon">
          <KeyRound :size="16" />
          <input v-model="form.newPassword" :type="reveal ? 'text' : 'password'" autocomplete="new-password" />
          <button type="button" class="field-action" :aria-label="reveal ? '隐藏密码' : '显示密码'" @click="reveal = !reveal">
            <EyeOff v-if="reveal" :size="16" /><Eye v-else :size="16" />
          </button>
        </span>
      </label>
      <label class="field-label">
        <span>确认新密码</span>
        <span class="field-control with-icon">
          <KeyRound :size="16" />
          <input v-model="form.confirmPassword" :type="reveal ? 'text' : 'password'" autocomplete="new-password" />
        </span>
      </label>
      <p class="field-hint" :class="{ valid: valid }">{{ passwordHint }}</p>
      <p v-if="error" class="form-error">{{ error }}</p>
    </form>
    <template #footer>
      <button v-if="!forced" class="button ghost" @click="emit('close')">取消</button>
      <button class="button primary" :disabled="!valid || saving" @click="submit">
        <LoaderCircle v-if="saving" class="spin" :size="15" />
        {{ saving ? '正在保存…' : '更新密码' }}
      </button>
    </template>
  </BaseModal>
</template>
