<script setup lang="ts">
import { computed, Transition } from 'vue'
import { useGlobalSpinStore } from '@/stores/global-spin'

const store = useGlobalSpinStore()

// 把 0~120 的进度限制在 0~100 之间,避免超出环的可绘长度造成视觉抖动。
const clampedPercent = computed(() => Math.max(0, Math.min(100, store.percent)))

// SVG 圆环周长 = 2πr,r=26 → ≈163.36
const CIRCUMFERENCE = 2 * Math.PI * 26

const dashOffset = computed(() => {
  const ratio = clampedPercent.value / 100
  return CIRCUMFERENCE * (1 - ratio)
})
</script>

<template>
  <Transition name="global-spin-fade">
    <div v-if="store.spinning" class="global-spin" role="status" aria-live="assertive">
      <div class="global-spin__panel">
        <div class="global-spin__ring">
          <svg viewBox="0 0 64 64">
            <circle class="global-spin__track" cx="32" cy="32" r="26" />
            <circle
              class="global-spin__bar"
              cx="32"
              cy="32"
              r="26"
              :stroke-dasharray="CIRCUMFERENCE"
              :stroke-dashoffset="dashOffset"
            />
          </svg>
          <div class="global-spin__label">{{ Math.round(clampedPercent) }}%</div>
        </div>
        <div v-if="store.hint" class="global-spin__hint">{{ store.hint }}</div>
      </div>
    </div>
  </Transition>
</template>

<style>
.global-spin-fade-enter-active,
.global-spin-fade-leave-active {
  transition: opacity 0.2s ease;
}
.global-spin-fade-enter-from,
.global-spin-fade-leave-to {
  opacity: 0;
}
</style>