const JSON_TYPE = 'application/json'

export class ApiError extends Error {
  constructor(message, status = 0, details = null) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.details = details
  }
}

function isJsonResponse(response) {
  return (response.headers.get('content-type') || '').includes('json')
}

export function unwrap(payload) {
  if (payload == null) return payload
  if (typeof payload !== 'object') return payload
  if ('success' in payload && payload.success === false) {
    throw new ApiError(payload.message || payload.error || '请求失败', payload.code || 0, payload)
  }
  if ('data' in payload) return payload.data
  if ('result' in payload) return payload.result
  return payload
}

export async function request(path, options = {}) {
  const headers = new Headers(options.headers || {})
  const bodyIsForm = options.body instanceof FormData
  if (options.body != null && !bodyIsForm && !headers.has('Content-Type')) {
    headers.set('Content-Type', JSON_TYPE)
  }
  if (!headers.has('Accept')) headers.set('Accept', JSON_TYPE)

  const response = await fetch(path, {
    credentials: 'same-origin',
    ...options,
    headers,
    body:
      options.body != null && !bodyIsForm && typeof options.body !== 'string'
        ? JSON.stringify(options.body)
        : options.body,
  })

  let payload = null
  if (response.status !== 204) {
    payload = isJsonResponse(response)
      ? await response.json().catch(() => null)
      : await response.text().catch(() => '')
  }

  if (!response.ok) {
    const message =
      payload?.message || payload?.error || (typeof payload === 'string' && payload) || `请求失败 (${response.status})`
    throw new ApiError(message, response.status, payload)
  }
  return unwrap(payload)
}

export function query(params = {}) {
  const search = new URLSearchParams()
  Object.entries(params).forEach(([key, value]) => {
    if (value !== undefined && value !== null && value !== '') search.set(key, String(value))
  })
  const value = search.toString()
  return value ? `?${value}` : ''
}

export function messageImageUrl(source) {
  const value = String(source || '')
  if (!/^https?:\/\//i.test(value)) return value
  return `/api/showImage?src=${encodeURIComponent(value)}`
}

export const api = {
  auth: {
    session: () => request('/api/auth/session'),
    login: (credentials) => request('/api/auth/login', { method: 'POST', body: credentials }),
    logout: () => request('/api/auth/logout', { method: 'POST' }),
    changePassword: (passwords) =>
      request('/api/auth/change-password', { method: 'POST', body: passwords }),
  },
  bots: {
    list: () => request('/api/bots'),
    create: (bot) => request('/api/bots', { method: 'POST', body: bot }),
    update: (id, bot) => request(`/api/bots/${encodeURIComponent(id)}`, { method: 'PUT', body: bot }),
    remove: (id, confirmation = '删除') =>
      request(`/api/bots/${encodeURIComponent(id)}`, {
        method: 'DELETE',
        body: { confirmation },
      }),
    test: (bot, id) =>
      request(id ? `/api/bots/${encodeURIComponent(id)}/test-connection` : '/api/bots/test-connection', {
        method: 'POST',
        body: id ? undefined : bot,
      }),
    connect: (id) => request(`/api/bots/${encodeURIComponent(id)}/connect`, { method: 'POST' }),
    disconnect: (id) => request(`/api/bots/${encodeURIComponent(id)}/disconnect`, { method: 'POST' }),
  },
  data: {
    conversations: (botId) => request(`/api/bots/${encodeURIComponent(botId)}/conversations`),
    friends: (botId) => request(`/api/bots/${encodeURIComponent(botId)}/friends`),
    groups: (botId) => request(`/api/bots/${encodeURIComponent(botId)}/groups`),
    members: (botId, groupId) =>
      request(`/api/bots/${encodeURIComponent(botId)}/groups/${encodeURIComponent(groupId)}/members`),
    messages: (botId, target, params = {}) =>
      request(
        `/api/bots/${encodeURIComponent(botId)}/messages${query({
          conversationId: typeof target === 'object' ? target.conversationId : target,
          targetType: typeof target === 'object' ? target.type : undefined,
          targetId: typeof target === 'object' ? target.id : undefined,
          ...params,
        })}`,
      ),
    send: (botId, payload) =>
      request(`/api/bots/${encodeURIComponent(botId)}/send`, { method: 'POST', body: payload }),
    markRead: (botId, payload) =>
      request(`/api/bots/${encodeURIComponent(botId)}/mark-read`, {
        method: 'POST',
        body: payload,
      }),
    action: (botId, action, params = {}) =>
      request(`/api/bots/${encodeURIComponent(botId)}/actions/${encodeURIComponent(action)}`, {
        method: 'POST',
        body: params,
      }),
  },
  script: {
    get: (botId) => request(`/api/bots/${encodeURIComponent(botId)}/script`),
    save: (botId, code, options = {}) =>
      request(`/api/bots/${encodeURIComponent(botId)}/script`, {
        method: 'PUT',
        body: { code, activate: true, ...options },
      }),
    logs: (botId, after = 0, limit = 1000) =>
      request(`/api/bots/${encodeURIComponent(botId)}/script/logs${query({ after, limit })}`),
    clearLogs: (botId) =>
      request(`/api/bots/${encodeURIComponent(botId)}/script/logs`, { method: 'DELETE' }),
    definition: () =>
      request('/api/script/definition', {
        headers: {
          Accept: 'text/plain',
          'Accept-Language': globalThis.navigator?.languages?.join(',') || globalThis.navigator?.language || 'en',
        },
      }),
    help: () => request('/api/script/help', { headers: { Accept: 'text/markdown' } }),
  },
}

export function arrayOf(value) {
  if (Array.isArray(value)) return value
  if (Array.isArray(value?.content)) return value.content
  if (Array.isArray(value?.items)) return value.items
  if (Array.isArray(value?.records)) return value.records
  if (Array.isArray(value?.list)) return value.list
  return []
}

export function firstOf(source, keys, fallback = undefined) {
  for (const key of keys) {
    const value = key.split('.').reduce((current, part) => current?.[part], source)
    if (value !== undefined && value !== null && value !== '') return value
  }
  return fallback
}

export function formatTime(value, includeDate = false) {
  if (!value) return ''
  const date = value instanceof Date ? value : new Date(value)
  if (Number.isNaN(date.getTime())) return String(value)
  const now = new Date()
  const sameDay = date.toDateString() === now.toDateString()
  if (sameDay && !includeDate) {
    return new Intl.DateTimeFormat('zh-CN', { hour: '2-digit', minute: '2-digit', hour12: false }).format(date)
  }
  return new Intl.DateTimeFormat('zh-CN', {
    month: '2-digit',
    day: '2-digit',
    ...(includeDate ? { year: 'numeric' } : {}),
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  }).format(date)
}

export function messageText(message) {
  const raw = firstOf(message, ['summary', 'lastMessageSummary', 'preview', 'content', 'segments', 'message', 'rawMessage', 'raw_message'], '')
  if (typeof raw === 'string') return raw
  if (Array.isArray(raw)) {
    return raw
      .map((segment) => {
        const type = segment?.type || segment?.data?.type
        if (type === 'text') return segment.data?.text ?? segment.text ?? ''
        if (type === 'image') return '[图片]'
        if (type === 'file') return '[文件]'
        if (type === 'record' || type === 'voice') return '[语音]'
        if (type === 'video') return '[视频]'
        if (type === 'at') return `@${segment.data?.name || segment.data?.qq || ''}`
        return type ? `[${type}]` : ''
      })
      .join('')
  }
  return raw?.text || ''
}
