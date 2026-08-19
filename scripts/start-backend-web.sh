#!/usr/bin/env bash
# Backend (Spring Boot) + Web (Vite) birlikte baslatilir.
# Kullanim: ./scripts/start-backend-web.sh
# Durdurmak icin: Ctrl+C (ikisi de birlikte kapanir)
#
# Bu makinede sistem genelinde Java/Maven kurulu degil ve sistem
# PostgreSQL'inde "serp" rolu/veritabani yok (bkz. README notlari).
# Bu yuzden proje icin ayrilmis, sudo gerektirmeyen bir araç seti
# kullanilir:
#   - JDK21 + Maven: ~/.local/serp-tools (tasinabilir, apt disi)
#   - PostgreSQL: ~/.local/serp-pgdata, ayri bir surec, port 5433
#     (sistem postgres'i port 5432'de calismaya devam eder, dokunulmaz)

set -euo pipefail
cd "$(dirname "$0")/.."

export JAVA_HOME="$HOME/.local/serp-tools/jdk-21.0.12+8"
export PATH="$JAVA_HOME/bin:$HOME/.local/serp-tools/apache-maven-3.9.9/bin:$PATH"
export SERP_DB_URL="jdbc:postgresql://127.0.0.1:5433/serp"
export SERP_DB_USER="serp"
export SERP_DB_PASSWORD="serp"

PG_BIN=/usr/lib/postgresql/16/bin
PGDATA="$HOME/.local/serp-pgdata"
PGSOCK="$HOME/.local/serp-pgsock"
BACKEND_PORT=8080
WEB_LOG=/tmp/serp_web.log
BACKEND_LOG=/tmp/serp_backend.log

if ! "$PG_BIN/pg_isready" -h 127.0.0.1 -p 5433 >/dev/null 2>&1; then
  echo "Yerel PostgreSQL (proje-ozel, port 5433) baslatiliyor..."
  mkdir -p "$PGSOCK"
  "$PG_BIN/pg_ctl" -D "$PGDATA" -o "-k $PGSOCK -h 127.0.0.1 -p 5433" -l "$HOME/.local/serp-pgdata.log" start
else
  echo "Yerel PostgreSQL zaten calisiyor (port 5433)."
fi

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
