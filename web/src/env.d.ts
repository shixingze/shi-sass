/// <reference types="vite/client" />

interface ImportMetaEnv {
  /**
   * 接口基址。同源反代部署时留空(默认),请求就是 `/api/v1/...`;
   * 前端与后端分开部署、或前端挂在子路径而 API 在另一个源时,在构建前设置,例如
   * `VITE_API_BASE=https://api.example.com` 或 `VITE_API_BASE=/gateway/shi`。
   *
   * 注意:后端会话 Cookie 是 SameSite=Lax 且未开 CORS,跨源时浏览器不会带 Cookie,
   * 所以跨源部署必须同时改后端配置;默认推荐同源反代(见 docs/14-deployment-ops.md)。
   */
  readonly VITE_API_BASE?: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}
