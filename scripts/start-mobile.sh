#!/usr/bin/env bash
# Mobil (Expo) ayri bir terminalde baslatilir.
# Expo'nun QR kodu ve klavye kisayollari (a: android, i: ios, w: web, r: reload)
# icin kendi interaktif terminaline ihtiyaci var; bu yuzden backend+web'den
# ayri tutulur (bkz. scripts/start-backend-web.sh).
#
# Bu makinenin sistem Node.js surumu (18.x) Expo'nun web modu (Metro
# bundler) icin yetersiz (20.19.4+ gerekiyor); bu yuzden nvm ile kurulan
# proje-ozel Node 20 kullanilir. "w" tusuna basmadan sadece QR/telefon
# ile (Expo Go) kullanacaksaniz Node 18 de calisirdi, ama tutarlilik
# icin burada da Node 20'ye geciliyor.
#
# Kullanim: ./scripts/start-mobile.sh

set -euo pipefail

export NVM_DIR="$HOME/.nvm"
if [ -s "$NVM_DIR/nvm.sh" ]; then
  \. "$NVM_DIR/nvm.sh"
  nvm use 20 >/dev/null
else
  echo "UYARI: nvm bulunamadi, sistem Node surumu kullanilacak (Expo web modu calismayabilir)."
fi

cd "$(dirname "$0")/../mobile"
npm start
