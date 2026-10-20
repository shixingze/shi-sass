<script setup lang="ts">
import { RouterLink } from 'vue-router'
import { Result } from 'ant-design-vue'
</script>

<template>
  <Result status="404" title="404" sub-title="页面不存在">
    <template #extra>
      <RouterLink to="/dashboard">返回首页</RouterLink>
    </template>
  </Result>
</template>
