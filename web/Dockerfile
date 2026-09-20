# ── Frontend (React/Vite) ────────────────────────────────────────────────
# 1) Node ile statik üretim derlemesi (tsc -b && vite build), 2) nginx ile
# statik dosyaları sun + /api ve /graphql isteklerini backend'e proxy'le
# (Vite dev sunucusundaki proxy davranışıyla AYNI, tek-origin/CORS'suz).

FROM node:20-alpine AS build
WORKDIR /build

COPY package.json package-lock.json* ./
RUN npm ci

COPY . .
RUN npm run build

FROM nginx:1.27-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /build/dist /usr/share/nginx/html

EXPOSE 80
HEALTHCHECK --interval=10s --timeout=5s --start-period=10s --retries=5 \
    CMD wget -q -O /dev/null http://127.0.0.1/ || exit 1
