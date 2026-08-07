# syntax=docker/dockerfile:1
# cherry-web 多阶段镜像：node 构建 -> nginx 托管静态 + 反代后端（§12.3 同源，§9 refresh cookie 依赖）
# 构建上下文 = cherry-web/

# ---- build stage ----
FROM node:22-alpine AS builder
WORKDIR /app
COPY package*.json ./
RUN npm ci
COPY . .
RUN npm run build

# ---- runtime stage ----
FROM nginx:alpine
COPY --from=builder /app/dist /usr/share/nginx/html
COPY nginx.conf /etc/nginx/conf.d/default.conf
EXPOSE 80
