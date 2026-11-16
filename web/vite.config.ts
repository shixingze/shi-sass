import vue from '@vitejs/plugin-vue'
import { fileURLToPath, URL } from 'node:url'
import { defineConfig } from 'vitest/config'

// 后端默认在 8080;本机 8080 被占用时设置环境变量 SHI_API_TARGET=http://localhost:18080
const apiTarget = process.env.SHI_API_TARGET ?? 'http://localhost:18099'

export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) },
  },
  server: {
    port: 5173,
    proxy: {
      '/api': apiTarget,
      '/v3': apiTarget,
    },
  },
  test: {
    environment: 'jsdom',
    setupFiles: ['./src/test-setup.ts'],
    // ant-design-vue 的整页挂载在慢机器上单个用例可到 5s 以上(默认超时就是 5s),
    // 全量跑时容易偶发超时;这里放宽到 15s,真正的死循环仍然会失败。
    testTimeout: 15000,
    hookTimeout: 15000,
  },
})
