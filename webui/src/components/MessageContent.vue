<script setup>
import { messageImageUrl } from '../lib/api'

defineProps({ text: { type: String, default: '' }, segments: { type: Array, default: null } })

function segmentText(segment) {
  return segment?.data?.text ?? segment?.text ?? ''
}

function segmentUrl(segment) {
  const value = segment?.data?.url || segment?.data?.file || segment?.url || ''
  if (!String(value).startsWith('base64://')) return segment?.type === 'image' ? messageImageUrl(value) : value
  const name = String(segment?.data?.name || '').toLowerCase()
  const mime = segment?.type === 'image'
    ? name.endsWith('.png') ? 'image/png' : name.endsWith('.gif') ? 'image/gif' : name.endsWith('.webp') ? 'image/webp' : 'image/jpeg'
    : 'application/octet-stream'
  return `data:${mime};base64,${String(value).slice(9)}`
}
</script>

<template>
  <div class="message-content">
    <template v-if="segments?.length">
      <template v-for="(segment, index) in segments" :key="index">
        <span v-if="segment.type === 'text'" class="message-text">{{ segmentText(segment) }}</span>
        <img v-else-if="segment.type === 'image' && segmentUrl(segment)" class="message-image" :src="segmentUrl(segment)" alt="图片" loading="lazy" />
        <a v-else-if="segment.type === 'file'" class="message-attachment" :href="segmentUrl(segment) || '#'" target="_blank" rel="noopener">📎 {{ segment.data?.name || segment.data?.file || '文件' }}</a>
        <span v-else-if="segment.type === 'at'" class="message-at">@{{ segment.data?.name || segment.data?.qq }}</span>
        <span v-else-if="segment.type === 'reply'" class="message-segment-tag">回复 #{{ segment.data?.id }}</span>
        <audio v-else-if="['record', 'voice'].includes(segment.type) && segmentUrl(segment)" :src="segmentUrl(segment)" controls preload="none" />
        <video v-else-if="segment.type === 'video' && segmentUrl(segment)" :src="segmentUrl(segment)" controls preload="metadata" />
        <span v-else class="message-segment-tag">[{{ segment.type || '消息' }}]</span>
      </template>
    </template>
    <span v-else class="message-text">{{ text || '[不支持的消息]' }}</span>
  </div>
</template>
