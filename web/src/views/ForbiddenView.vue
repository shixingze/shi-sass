<script setup lang="ts">
import { Result } from 'ant-design-vue'
import { RouterLink } from 'vue-router'
</script>

<template>
  <Result status="403" title="403" sub-title="你没有访问该页面的权限" data-testid="forbidden">
    <template #extra>
      <RouterLink to="/dashboard">返回首页</RouterLink>
    </template>
  </Result>
</template>
