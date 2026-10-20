<script setup lang="ts">
import { Alert, Typography } from 'ant-design-vue'
import { APP_TITLE } from '@/config'

const title = APP_TITLE
</script>

<template>
  <Typography.Title :level="3">欢迎使用 {{ title }}</Typography.Title>
  <Alert
    type="info"
    show-icon
    message="M0 骨架"
    description="认证、权限、审计等能力随 1.0.0 逐步接入;当前可通过左侧菜单访问部门管理,验证前后端链路。"
  />
</template>
