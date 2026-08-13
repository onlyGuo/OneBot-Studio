<script setup>
import { CheckCircle2, CircleAlert, Info, X, XCircle } from 'lucide-vue-next'
import { dismissToast, toasts } from '../lib/state'

const icons = { success: CheckCircle2, error: XCircle, warning: CircleAlert, info: Info }
</script>

<template>
  <TransitionGroup name="toast" tag="div" class="toast-stack" aria-live="polite">
    <div v-for="item in toasts.items" :key="item.id" class="toast" :class="`is-${item.type}`">
      <component :is="icons[item.type] || Info" :size="17" />
      <span>{{ item.message }}</span>
      <button class="icon-button toast-close" aria-label="关闭通知" @click="dismissToast(item.id)">
        <X :size="14" />
      </button>
    </div>
  </TransitionGroup>
</template>
