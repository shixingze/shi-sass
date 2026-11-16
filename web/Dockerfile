# 前端:构建成静态产物,由 Nginx 托管并对 /api 同源反代。
# 同源是硬要求:会话 Cookie 是 SameSite=Lax 且后端未开 CORS,分域部署会丢 Cookie。
#
# 注意:VITE_API_BASE 是构建期变量(烘进产物),不是运行期配置。
# 默认留空 = 请求同源 /api/v1/...,由下面的 Nginx 反代到后端;只有必须跨源时才设置。

FROM node:22-alpine AS build
WORKDIR /app

COPY package.json package-lock.json ./
RUN npm ci

COPY . .
ARG VITE_API_BASE=""
ENV VITE_API_BASE=$VITE_API_BASE
RUN npm run build

FROM nginx:1.27-alpine

# 去掉默认站点,换成我们的配置
RUN rm -f /etc/nginx/conf.d/default.conf
COPY nginx.conf /etc/nginx/conf.d/shi.conf
COPY --from=build /app/dist /usr/share/nginx/html

# 健康检查:静态首页可访问即可;不依赖后端,后端挂了前端也应该能打开登录页
HEALTHCHECK --interval=30s --timeout=3s --start-period=5s --retries=3 \
  CMD wget -q --spider http://127.0.0.1/ || exit 1

EXPOSE 80
