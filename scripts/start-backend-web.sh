#!/usr/bin/env bash
# Backend (Spring Boot) + Web (Vite) birlikte baslatilir.
# Kullanim: ./scripts/start-backend-web.sh
# Durdurmak icin: Ctrl+C (ikisi de birlikte kapanir)

set -euo pipefail
cd "$(dirname "$0")/.."

BACKEND_PORT=8080
WEB_LOG=/tmp/serp_web.log
BACKEND_LOG=/tmp/serp_backend.log

cleanup() {
  echo ""
  echo "Kapatiliyor..."
  [[ -n "${BACKEND_PID:-}" ]] && kill "$BACKEND_PID" 2>/dev/null || true
}
trap cleanup EXIT INT TERM

echo "Backend baslatiliyor (log: $BACKEND_LOG)..."
mvn -q spring-boot:run > "$BACKEND_LOG" 2>&1 &
BACKEND_PID=$!

echo "Backend hazir olana kadar bekleniyor (http://localhost:$BACKEND_PORT)..."
for i in $(seq 1 60); do
  if grep -q "Started SerpApplication" "$BACKEND_LOG" 2>/dev/null; then
    echo "Backend hazir."
    break
  fi
  if ! kill -0 "$BACKEND_PID" 2>/dev/null; then
    echo "Backend baslatilamadi, log:"
    tail -50 "$BACKEND_LOG"
    exit 1
  fi
  sleep 2
done

echo "Web (Vite) baslatiliyor..."
cd web
npm run dev
