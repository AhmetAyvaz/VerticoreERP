#!/usr/bin/env bash
# Mobil (Expo) ayri bir terminalde baslatilir.
# Expo'nun QR kodu ve klavye kisayollari (a: android, i: ios, w: web, r: reload)
# icin kendi interaktif terminaline ihtiyaci var; bu yuzden backend+web'den
# ayri tutulur (bkz. scripts/start-backend-web.sh).
# Kullanim: ./scripts/start-mobile.sh

set -euo pipefail
cd "$(dirname "$0")/../mobile"

npm start
