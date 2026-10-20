import { defineStore } from 'pinia'
import { ref } from 'vue'

export const useAppStore = defineStore('app', () => {
  const collapsed = ref(false)
  function toggle() {
    collapsed.value = !collapsed.value
  }
  return { collapsed, toggle }
})
