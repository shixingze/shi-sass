<script setup lang="ts">
import { computed, onMounted } from 'vue'
import { RouterView } from 'vue-router'
import { App as AntApp, ConfigProvider, theme as antdTheme } from 'ant-design-vue'
import zhCN from 'ant-design-vue/es/locale/zh_CN'
import GlobalSpin from '@/components/GlobalSpin.vue'
import { useStaticLoadingStore } from '@/stores/static-loading'
import { useThemeStore } from '@/stores/theme'
import '@/style/global-spin.css'

const staticLoading = useStaticLoadingStore()
const theme = useThemeStore()

// ant v4 的 colorLink 默认取 colorInfoText(蓝),不随 colorPrimary 走,这里显式指向主题色,
// 让 Typography.Link / Button type="link" / 分页等链接与主色保持一致。
// 白天/夜晚用 algorithm 切换;背景相关 token 与 shi.css 的 --shi-content-bg / --shi-surface 对齐,
// 否则 antd 组件(表格、输入框)会比卡片深一档,看起来像拼起来的。
const antTheme = computed(() => {
  const dark = theme.isDark
  const r = theme.radius
  return {
    algorithm: dark ? antdTheme.darkAlgorithm : antdTheme.defaultAlgorithm,
    token: {
      colorPrimary: theme.preset.primary,
      colorLink: theme.preset.primary,
      colorLinkHover: theme.preset.primaryAccent,
      colorLinkActive: theme.preset.primary,
      // 布局底色必须与 shi.css 的 --shi-content-bg 一致:内容区四周的留白走的是 Layout 底色,
      // 两边不一致就会在画布外露出"白框套灰块"
      colorBgLayout: dark ? '#0b0d10' : '#eef1f5',
      colorBgContainer: dark ? '#14171c' : '#ffffff',
      colorBgElevated: dark ? '#191d23' : '#ffffff',
      colorBorderSecondary: dark ? '#232830' : '#e2e7ee',
      // 全局圆角:antd 组件(按钮/输入/表格/弹窗/下拉)全部由这四个 token 推导,
      // 数值与 shi.css 的 --shi-radius 系列变量同源(都来自 theme.radius)
      borderRadius: r.base,
      borderRadiusLG: r.lg,
      borderRadiusSM: r.sm,
      borderRadiusXS: r.xs,
    },
  }
})

// 首屏静态资源加载完成(组件挂载、ConfigProvider 接管渲染后)立即隐藏骨架。
// 真实业务中如果还需要等待会话校验、字典等接口,可以在 store.show() 之后由
// app.ts 在 apiHooks 里把 hide() 推迟到那一刻。
onMounted(() => {
  staticLoading.hide()
})
</script>

<template>
  <!--
    ConfigProvider 提供主题/语言配置,AntApp 提供 message / notification / modal
    的 Vue 上下文(替代原 naive-ui 的 createDiscreteApi + 4 层 Provider)。
    locale 固定简体中文:分页的 "10 / page" 会变成 "10 条/页",弹窗按钮、日期选择、
    表格空状态等也一并中文,避免中英混排。
  -->
  <ConfigProvider :theme="antTheme" :locale="zhCN">
    <AntApp>
      <RouterView />
      <GlobalSpin />
    </AntApp>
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