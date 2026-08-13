<script setup>
import { computed, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Bot, Eye, EyeOff, LoaderCircle, LockKeyhole, Moon, ShieldCheck, Sun, UserRound } from 'lucide-vue-next'
import BrandMark from '../components/BrandMark.vue'
import PasswordChangeModal from '../components/PasswordChangeModal.vue'
import { auth, theme, toggleTheme } from '../lib/state'

const router = useRouter()
const route = useRoute()
const form = reactive({ username: '', password: '' })
const reveal = ref(false)
const loading = ref(false)
const error = ref('')
const showForcedChange = ref(false)
const canSubmit = computed(() => form.username.trim() && form.password)

async function submit() {
  if (!canSubmit.value || loading.value) return
  loading.value = true
  error.value = ''
  try {
    await auth.login({ username: form.username.trim(), password: form.password })
    if (auth.state.mustChangePassword) {
      showForcedChange.value = true
      return
    }
    await enterApp()
  } catch (cause) {
    error.value = cause.status === 401 ? '用户名或密码不正确' : cause.message || '登录失败，请稍后重试'
  } finally {
    loading.value = false
  }
}

async function enterApp() {
  const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/app'
  await router.replace(redirect === '/login' ? '/app' : redirect)
}
</script>

<template>
  <main class="login-page">
    <div class="login-glow one" /><div class="login-glow two" />
    <button class="theme-fab icon-button" :title="theme.value === 'dark' ? '切换到亮色' : '切换到暗色'" @click="toggleTheme">
      <Sun v-if="theme.value === 'dark'" :size="18" /><Moon v-else :size="18" />
    </button>
    <section class="login-shell">
      <div class="login-showcase">
        <div class="login-brand"><BrandMark :size="38" /><span>OneBot Studio</span></div>
        <div class="showcase-copy">
          <p class="eyebrow"><span class="status-dot online" /> ONEBOT CONTROL PLANE</p>
          <h1>一个更专注的<br /><span>Bot 工作台。</span></h1>
          <p>统一管理连接、会话与事件脚本，从一个安全的控制台驱动每个 OneBot 实例。</p>
        </div>
        <div class="showcase-terminal" aria-hidden="true">
          <div class="terminal-title"><i /><i /><i /><span>event-console.js</span></div>
          <pre><span class="code-blue">onMessage</span>((event) =&gt; {
  <span class="code-muted">// Your automation starts here</span>
  <span class="code-orange">if</span> (event.raw_message === <span class="code-green">'/ping'</span>) {
    <span class="code-blue">sendMessage</span>(event.message_type,
      event.group_id || event.user_id, <span class="code-green">'pong'</span>)
  }
})</pre>
        </div>
        <div class="showcase-footer"><ShieldCheck :size="16" /> 会话级身份验证 <span>·</span> <Bot :size="16" /> OneBot 11</div>
      </div>

      <div class="login-panel">
        <div class="login-form-wrap">
          <div class="mobile-brand"><BrandMark :size="32" /><span>OneBot Studio</span></div>
          <header>
            <p class="eyebrow">欢迎回来</p>
            <h2>登录管理端</h2>
            <p>使用部署时创建的管理员账号。</p>
          </header>
          <form class="form-stack login-form" @submit.prevent="submit">
            <label class="field-label">
              <span>用户名</span>
              <span class="field-control with-icon">
                <UserRound :size="17" />
                <input v-model="form.username" autocomplete="username" placeholder="admin" autofocus />
              </span>
            </label>
            <label class="field-label">
              <span>密码</span>
              <span class="field-control with-icon">
                <LockKeyhole :size="17" />
                <input v-model="form.password" :type="reveal ? 'text' : 'password'" autocomplete="current-password" placeholder="输入密码" />
                <button type="button" class="field-action" :aria-label="reveal ? '隐藏密码' : '显示密码'" @click="reveal = !reveal">
                  <EyeOff v-if="reveal" :size="16" /><Eye v-else :size="16" />
                </button>
              </span>
            </label>
            <p v-if="error" class="form-error" role="alert">{{ error }}</p>
            <button class="button primary login-submit" :disabled="!canSubmit || loading">
              <LoaderCircle v-if="loading" class="spin" :size="17" />
              {{ loading ? '正在验证…' : '进入工作台' }}
            </button>
          </form>
          <p class="login-note"><ShieldCheck :size="14" /> 生产环境建议通过 HTTPS 安全访问</p>
        </div>
      </div>
    </section>
    <PasswordChangeModal v-if="showForcedChange" forced @changed="enterApp" />
  </main>
</template>
