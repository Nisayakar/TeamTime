#!/usr/bin/env bash
# TeamTime E2E: ortamı kurar, testleri çalıştırır, ortamı ve verisini siler.
#   ./run.sh          -> up + test + down (tek komut)
#   ./run.sh up|test|down
#   ./run.sh ekran    -> up + yalnızca tasarım ekran görüntüsü testi + down (pipeline'da çalışmaz)
#                        görüntüler: e2e/target/admin-ekranlari/*.png
set -euo pipefail
cd "$(dirname "$0")"

# Rastgele gizli değerler e2e/.env dosyasına yazılır (git yok sayar). Compose bu dosyayı
# proje klasöründen kendisi okur; bu yüzden elle "docker compose -p teamtime-e2e down -v" da çalışır.
ENV_FILE=.env
rastgele() { head -c 32 /dev/urandom | od -An -tx1 | tr -d ' \n'; }

if [ ! -f "$ENV_FILE" ]; then
  {
    echo "E2E_DB_USERNAME=teamtime_e2e"
    echo "E2E_DB_PASSWORD=$(rastgele)"
    echo "E2E_JWT_SECRET=$(rastgele)"
    echo "E2E_VERIFICATION_CODE_SECRET=$(rastgele)"
    echo "E2E_ADMIN_PASSWORD=$(rastgele)"
  } > "$ENV_FILE"
fi
# Eski .env dosyalarında yönetici şifresi yoksa eklenir (mevcut değerlere dokunulmaz)
if ! grep -q '^E2E_ADMIN_PASSWORD=' "$ENV_FILE"; then
  echo "E2E_ADMIN_PASSWORD=$(rastgele)" >> "$ENV_FILE"
fi
compose() { docker compose -p teamtime-e2e "$@"; }

up()   { compose up -d --build --wait; }
down() { compose down -v; }   # konteynerler, ağ ve veritabanı volume'u silinir
# Yönetici şifresi yalnızca mvn sürecinin ortamına verilir; komut satırına ve loga yazılmaz.
test_() {
  E2E_ADMIN_PASSWORD="$(grep '^E2E_ADMIN_PASSWORD=' "$ENV_FILE" | cut -d= -f2-)" mvn -B clean test
}

# Ekran görüntüsü testleri ("ekran" etiketi) varsayılan koşudan çıkarılmıştır; yalnızca bunlar çalışır.
ekran_() {
  E2E_ADMIN_PASSWORD="$(grep '^E2E_ADMIN_PASSWORD=' "$ENV_FILE" | cut -d= -f2-)" \
    mvn -B clean test -Dgroups=ekran -De2e.excludedGroups=yok
}

case "${1:-all}" in
  up) up ;;
  test) test_ ;;
  down) down ;;
  all)
    trap 'down' EXIT
    up
    test_
    ;;
  ekran)
    trap 'down' EXIT
    up
    ekran_
    ;;
  *) echo "Kullanım: $0 [up|test|down|ekran|all]"; exit 2 ;;
esac
