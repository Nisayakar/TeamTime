#!/usr/bin/env bash
# TeamTime E2E: ortamı kurar, testleri çalıştırır, ortamı ve verisini siler.
#   ./run.sh          -> up + test + down (tek komut)
#   ./run.sh up|test|down
#   ./run.sh ekran    -> up + yalnızca tasarım ekran görüntüsü testi + down (pipeline'da çalışmaz)
#                        görüntüler: e2e/target/admin-ekranlari/*.png
#   ./run.sh adresler -> ayaktaki ortamın API ve Mailpit adresleri (ai-agent/run.sh kesif kullanır)
#
# Koşular birbirinden compose proje adıyla ayrılır (E2E_PROJE, ayrıntı: README.md):
#   yerel: teamtime-e2e-yerel  Jenkins: teamtime-e2e-jenkins-<build>  GitHub Actions: teamtime-e2e-gha-<run>-<deneme>
# Aynı adlı ortam zaten varsa "up" durur; "down" yalnızca bu çalışma kopyasının kurduğu ortamı siler.
set -euo pipefail
cd "$(dirname "$0")"

PROJE="${E2E_PROJE:-teamtime-e2e-yerel}"
# Önek zorunlu: yanlış bir ad (ör. asıl uygulamanın "teamtime" projesi) "down -v" ile silinmesin
if [[ ! "$PROJE" =~ ^teamtime-e2e-[a-z0-9_-]+$ ]]; then
  echo "HATA: E2E_PROJE \"teamtime-e2e-\" ile başlamalı ve küçük harf, rakam, - ya da _ içermeli: $PROJE" >&2
  exit 2
fi
PORTSUZ="${E2E_PORTSUZ:-0}"        # 1: ana makineye port açılmaz, testler compose ağının içinden bağlanır
SAHIP_DOSYASI=".sahip-$PROJE"      # bu kopyanın kurduğu ortamın kimliği ve portları (git yok sayar)
KILIT="${TMPDIR:-/tmp}/$PROJE.kilit"

# Rastgele gizli değerler e2e/.env dosyasına yazılır (git yok sayar). Compose bu dosyayı
# proje klasöründen kendisi okur.
ENV_FILE=.env
rastgele() { head -c 32 /dev/urandom | od -An -tx1 | tr -d ' \n'; }

env_hazirla() {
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
}

kayit() { [ -f "$SAHIP_DOSYASI" ] && sed -n "s/^$1=//p" "$SAHIP_DOSYASI" || true; }

compose() {
  local dosyalar=(-f docker-compose.yml)
  [ "$PORTSUZ" = 1 ] || dosyalar+=(-f docker-compose.portlar.yml)
  docker compose -p "$PROJE" "${dosyalar[@]}" "$@"
}

konteynerler() { docker ps -a --filter "label=com.docker.compose.project=$PROJE" "$@"; }

# Projedeki her konteyner bu kopyanın kimliğini mi taşıyor? (konteyner yoksa da evet)
bizim_mi() {
  local kimlik etiket
  kimlik="$(kayit SAHIP)"
  [ -n "$kimlik" ] || return 1
  while IFS= read -r etiket; do
    [ "$etiket" = "$kimlik" ] || return 1
  done < <(konteynerler --format '{{.Label "teamtime.e2e.sahip"}}')
}

port_dolu() { (exec 3<>"/dev/tcp/127.0.0.1/$1") 2>/dev/null; }

# up öncesi: aynı adlı ortam ya da dolu port varsa hiçbir şeye dokunmadan durulur.
on_kontrol() {
  if ! mkdir "$KILIT" 2>/dev/null; then
    echo "HATA: $PROJE ortamını şu an başka bir koşu kuruyor. Öyle bir koşu yoksa kilidi silin: rmdir \"$KILIT\"" >&2
    exit 1
  fi
  trap 'rmdir "$KILIT" 2>/dev/null || true' EXIT

  if [ -n "$(konteynerler -q)" ]; then
    echo "HATA: $PROJE ortamı zaten var; üzerine kurulmadı." >&2
    echo "  Sizinse: bash e2e/run.sh down. Başka bir koşununsa ayrı ad ve port verin, ör.:" >&2
    echo "  E2E_PROJE=teamtime-e2e-ajan E2E_FRONTEND_PORT=3200 E2E_MAILPIT_PORT=8126 E2E_SELENIUM_PORT=4555" >&2
    exit 1
  fi

  FRONTEND_PORT="${E2E_FRONTEND_PORT:-3100}"
  MAILPIT_PORT="${E2E_MAILPIT_PORT:-8026}"
  SELENIUM_PORT="${E2E_SELENIUM_PORT:-4455}"
  if [ "$PORTSUZ" != 1 ]; then
    local port
    for port in "$FRONTEND_PORT" "$MAILPIT_PORT" "$SELENIUM_PORT"; do
      if port_dolu "$port"; then
        echo "HATA: 127.0.0.1:$port kullanımda; $PROJE kurulmadı." >&2
        docker ps --filter "publish=$port" --format '  Portu tutan konteyner: {{.Names}}' >&2
        echo "  E2E_FRONTEND_PORT, E2E_MAILPIT_PORT, E2E_SELENIUM_PORT ile başka port verin." >&2
        exit 1
      fi
    done
  fi
}

baslat() {
  env_hazirla
  {
    echo "SAHIP=$(rastgele)"
    echo "PORTSUZ=$PORTSUZ"
    echo "FRONTEND_PORT=$FRONTEND_PORT"
    echo "MAILPIT_PORT=$MAILPIT_PORT"
    echo "SELENIUM_PORT=$SELENIUM_PORT"
  } > "$SAHIP_DOSYASI"
  E2E_SAHIP="$(kayit SAHIP)"
  export E2E_SAHIP
  export E2E_FRONTEND_PORT="$FRONTEND_PORT" E2E_MAILPIT_PORT="$MAILPIT_PORT" E2E_SELENIUM_PORT="$SELENIUM_PORT"
  # İmaj adı varsayılan olarak proje adıdır; Jenkins her build'de yeni imaj adı birikmesin diye sabit verir
  export E2E_IMAJ="${E2E_IMAJ:-$PROJE}"

  if ! compose up -d --build --wait; then
    echo "HATA: $PROJE ayağa kalkmadı. db ve backend logları:" >&2
    compose logs --no-color --tail=60 db backend >&2 || true
    return 1
  fi
}

up() {
  on_kontrol
  baslat
}

# Konteynerler, ağ ve veritabanı volume'u silinir; yalnızca bu kopyanın kurduğu ortam için.
down() {
  if ! bizim_mi; then
    if [ -z "$(konteynerler -q)" ]; then
      echo "$PROJE: silinecek ortam yok."
      return 0
    fi
    echo "HATA: $PROJE ortamını bu çalışma kopyası kurmadı; silinmedi." >&2
    echo "  Bilerek silmek için: cd e2e && docker compose -p $PROJE down -v" >&2
    return 1
  fi
  docker compose -p "$PROJE" -f docker-compose.yml down -v
  rm -f "$SAHIP_DOSYASI"
}

# Ayaktaki ortamın adresleri; ortam değişkeniyle verilenler korunur.
adresleri_ayarla() {
  if ! bizim_mi || [ -z "$(konteynerler -q --filter status=running)" ]; then
    echo "HATA: $PROJE ayakta değil ya da bu kopya kurmadı (önce: bash e2e/run.sh up; E2E_PROJE aynı olmalı)." >&2
    exit 1
  fi
  if [ "$(kayit PORTSUZ)" = 1 ]; then
    export E2E_API_URL="${E2E_API_URL:-http://e2e-frontend/api}"
    export MAILPIT_URL="${MAILPIT_URL:-http://e2e-mailpit:8025}"
    export SELENIUM_URL="${SELENIUM_URL:-http://e2e-selenium:4444/wd/hub}"
  else
    export E2E_API_URL="${E2E_API_URL:-http://localhost:$(kayit FRONTEND_PORT)/api}"
    export MAILPIT_URL="${MAILPIT_URL:-http://localhost:$(kayit MAILPIT_PORT)}"
    export SELENIUM_URL="${SELENIUM_URL:-http://localhost:$(kayit SELENIUM_PORT)/wd/hub}"
  fi
}

# Yönetici şifresi yalnızca mvn sürecinin ortamına verilir; komut satırına ve loga yazılmaz.
mvn_() {
  adresleri_ayarla
  E2E_ADMIN_PASSWORD="$(grep '^E2E_ADMIN_PASSWORD=' "$ENV_FILE" | cut -d= -f2-)" mvn -B clean test "$@"
}

test_() { mvn_; }

# Ekran görüntüsü testleri ("ekran" etiketi) varsayılan koşudan çıkarılmıştır; yalnızca bunlar çalışır.
ekran_() { mvn_ -Dgroups=ekran -De2e.excludedGroups=yok; }

# up + verilen testler + down. down tuzağı ancak ön kontrol geçince kurulur: var olan ortam silinmez.
tam() {
  on_kontrol
  trap 'rmdir "$KILIT" 2>/dev/null || true; down' EXIT
  baslat
  rmdir "$KILIT"
  "$1"
}

case "${1:-all}" in
  up) up ;;
  test) test_ ;;
  down) down ;;
  all) tam test_ ;;
  ekran) tam ekran_ ;;
  adresler)
    adresleri_ayarla
    echo "E2E_API_URL=$E2E_API_URL"
    echo "MAILPIT_URL=$MAILPIT_URL"
    ;;
  *) echo "Kullanım: $0 [up|test|down|ekran|all|adresler]"; exit 2 ;;
esac
