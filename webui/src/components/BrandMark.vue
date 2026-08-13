<script setup>
defineProps({ size: { type: Number, default: 30 } })
</script>

<template>
  <span class="brand-mark" :style="{ width: `${size}px`, height: `${size}px` }" aria-hidden="true">
    <span class="brand-mark-core">1</span>
  </span>
</template>
