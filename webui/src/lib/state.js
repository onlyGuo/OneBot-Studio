import { reactive, readonly } from 'vue'
import { api, firstOf } from './api'

const authState = reactive({
  ready: false,
  checking: null,
  authenticated: false,
  user: null,
  mustChangePassword: false,
})

function applySession(data) {
  const user = data?.user || data?.account || (data?.username ? data : null)
  authState.authenticated = Boolean(
    data?.authenticated ?? data?.loggedIn ?? data?.login ?? user,
  )
  authState.user = user
  authState.mustChangePassword = Boolean(
    firstOf(data, ['mustChangePassword', 'passwordChangeRequired', 'forcePasswordChange', 'user.mustChangePassword'], false),
  )
  authState.ready = true
  return authState.authenticated
}

export const auth = {
  state: readonly(authState),
  async check(force = false) {
    if (authState.ready && !force) return authState.authenticated
    if (authState.checking) return authState.checking
    authState.checking = api.auth
      .session()
      .then(applySession)
      .catch((error) => {
        if (error.status !== 401) console.warn('Session check failed', error)
        authState.authenticated = false
        authState.user = null
        authState.mustChangePassword = false
        authState.ready = true
        return false
      })
      .finally(() => {
        authState.checking = null
      })
    return authState.checking
  },
  async login(credentials) {
    const data = (await api.auth.login(credentials)) || {}
    applySession({ authenticated: true, ...data })
    if (!authState.user) authState.user = { username: credentials.username }
    return data
  },
  async logout() {
    try {
      await api.auth.logout()
    } finally {
      authState.authenticated = false
      authState.user = null
      authState.mustChangePassword = false
      authState.ready = true
    }
  },
  passwordChanged() {
    authState.mustChangePassword = false
  },
}

const initialTheme = localStorage.getItem('onebot-theme') === 'light' ? 'light' : 'dark'
export const theme = reactive({ value: initialTheme })

export function setTheme(value) {
  theme.value = value === 'light' ? 'light' : 'dark'
  localStorage.setItem('onebot-theme', theme.value)
  document.documentElement.dataset.theme = theme.value
  document.documentElement.style.colorScheme = theme.value
}

export function toggleTheme() {
  setTheme(theme.value === 'dark' ? 'light' : 'dark')
}

setTheme(initialTheme)

const toastState = reactive({ items: [] })
let toastId = 0

export const toasts = readonly(toastState)

export function notify(message, type = 'info', timeout = 3200) {
  const id = ++toastId
  toastState.items.push({ id, message, type })
  window.setTimeout(() => dismissToast(id), timeout)
  return id
}

export function dismissToast(id) {
  const index = toastState.items.findIndex((item) => item.id === id)
  if (index >= 0) toastState.items.splice(index, 1)
}
