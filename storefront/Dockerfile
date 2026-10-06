# ── Vitrin (Next.js) ─────────────────────────────────────────────────────
# Tek imaj, iki süreç: B2C (3100) ve B2B (3101) docker-compose'da aynı imajdan farklı komutla çalışır;
# vitrin Host (alan adı ya da IP:port "Geçici Adres") başlığına göre seçilir. API adresi STORE_API_URL.
FROM node:22-alpine AS build
WORKDIR /build
COPY package.json package-lock.json* ./
RUN npm ci
COPY . .
RUN npm run build

FROM node:22-alpine
WORKDIR /app
ENV NODE_ENV=production
COPY --from=build /build/package.json /build/package-lock.json* ./
RUN npm ci --omit=dev && npm cache clean --force
COPY --from=build /build/.next ./.next
COPY --from=build /build/next.config.mjs ./
RUN chown -R node:node /app
USER node
EXPOSE 3100 3101
