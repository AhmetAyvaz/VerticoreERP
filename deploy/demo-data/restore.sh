#!/bin/sh
# Demo veri geri yükleme (BİR KEZ). docker-compose'daki "demo-restore" servisi, backend başlamadan önce çalıştırır.
#
# Ne yapar: deploy/demo-data/demo.dump (yerel geliştirme veritabanının, günlük/oturum/gelen e-belge verisi HARİÇ dökümü) dosyası varsa ve bu veritabanında
# "deploy_demo_restore" işaret tablosu YOKSA: public şemasını siler, dökümü yükler, işaret tablosunu yazar. İşaret varsa hiçbir şey yapmaz (yani sonraki deploy'lar
# canlıdaki veriye DOKUNMAZ). Yeniden yüklemek için işaret tablosunu elle silin (DROP TABLE deploy_demo_restore).
#
# UYARI: yükleme sırasında mevcut tüm veri silinir. Yalnızca henüz gerçek müşteri verisi olmayan ortam için tasarlandı.
# Hata olursa deploy'u engellemez (her durumda 0 ile çıkar): şema boş kalırsa backend Flyway ile şemayı baştan kurar, işaret yazılmadığı için sonraki deploy'da yeniden denenir.
#
# Notlar: şifreli entegrasyon kimlik bilgileri bu ortamın SERP_SECRET_KEY'iyle çözülemeyeceği için temizlenir (Entegrasyonlar'dan yeniden girin);
# yerel geliştirme migration'larının (V301-V305) geçmiş satırları silinir (bu ortamda bu dosyalar yok).
set -u
H="${PGHOST:-db}"
U="${PGUSER:-serp}"
D="${PGDATABASE:-serp}"
export PGPASSWORD="${PGPASSWORD:-serp}"
DUMP="${DEMO_DUMP:-/seed/demo.dump}"

[ -f "$DUMP" ] || { echo "[demo-restore] döküm yok, atlandı"; exit 0; }

i=0
until pg_isready -h "$H" -U "$U" -d "$D" >/dev/null 2>&1; do
  i=$((i + 1))
  [ "$i" -gt 60 ] && { echo "[demo-restore] veritabanı hazır değil, atlandı"; exit 0; }
  sleep 2
done

done_flag=$(psql -h "$H" -U "$U" -d "$D" -tAc "select to_regclass('public.deploy_demo_restore') is not null" 2>/dev/null || echo "f")
if [ "$done_flag" = "t" ]; then
  echo "[demo-restore] daha önce yüklenmiş, atlandı"
  exit 0
fi

echo "[demo-restore] yükleniyor..."
psql -h "$H" -U "$U" -d "$D" -qtAc "select pg_terminate_backend(pid) from pg_stat_activity where datname='$D' and pid <> pg_backend_pid()" >/dev/null 2>&1
psql -h "$H" -U "$U" -d "$D" -q -v ON_ERROR_STOP=1 -c "drop schema public cascade" -c "create schema public" || { echo "[demo-restore] şema sıfırlanamadı"; exit 0; }
pg_restore -h "$H" -U "$U" -d "$D" --no-owner --no-privileges "$DUMP" || echo "[demo-restore] pg_restore uyarı verdi (devam)"

# yükleme gerçekten oldu mu?
ok=$(psql -h "$H" -U "$U" -d "$D" -tAc "select count(*) from users" 2>/dev/null || echo "0")
if [ "$ok" = "0" ] || [ -z "$ok" ]; then
  echo "[demo-restore] yükleme doğrulanamadı; işaret yazılmadı (backend şemayı baştan kuracak, sonraki deploy'da yeniden denenir)"
  exit 0
fi

psql -h "$H" -U "$U" -d "$D" -q -v ON_ERROR_STOP=0 <<'SQL'
delete from flyway_schema_history where version in ('301', '302', '303', '304', '305');
update integration_configs set credentials_json = '{}', is_active = false;
create table deploy_demo_restore (done_at timestamptz not null default now());
insert into deploy_demo_restore default values;
SQL
echo "[demo-restore] tamam"
exit 0
