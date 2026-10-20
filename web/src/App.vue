<script setup lang="ts">
import { ConfigProvider } from 'ant-design-vue'
import zhCN from 'ant-design-vue/es/locale/zh_CN'
import { onMounted } from 'vue'
import { RouterView } from 'vue-router'
import GlobalSpin from '@/components/GlobalSpin.vue'
import { useStaticLoadingStore } from '@/stores/static-loading'
import '@/style/global-spin.css'

const staticLoading = useStaticLoadingStore()

// 首屏静态资源加载完成(组件挂载、ConfigProvider 接管渲染后)立即隐藏骨架。
// 真实业务中如果还需要等待会话校验、字典等接口,可以在 store.show() 之后由
// app.ts 在 apiHooks 里把 hide() 推迟到那一刻。
onMounted(() => {
  staticLoading.hide()
})
</script>

<template>
  <ConfigProvider :locale="zhCN">
    <RouterView />
    <GlobalSpin />
  </ConfigProvider>
</template>

<style>
/* 静态骨架淡出动画 */
#static-loading {
  transition: opacity 0.25s ease;
}
#static-loading[hidden] {
  display: none;
}
</style>
