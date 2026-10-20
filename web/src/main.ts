import { setupApp } from './app'
import './style.css'

// 开发时由 Vite 把 /api 代理到后端(同源,会话 Cookie 与 CSRF 无需额外配置)。
setupApp().app.mount('#app')
