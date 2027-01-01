#!/usr/bin/env bash
# "Deploy" asamasi: asil uygulamanin (docker-compose.yml, proje "teamtime") backend ve frontend
# servislerini verilen surume gunceller. db, mailpit, jenkins, ngrok ve volume'lar degismez.
#
#   bash deploy/deploy.sh <surum>        <surum>: commit SHA'si (imaj etiketi olur)
#
#   1) teamtime-backend:<surum> ve teamtime-frontend:<surum> imajlari derlenir
#   2) calisan imajlar ":onceki" olarak isaretlenir
#   3) backend, sonra frontend yeni imajla yeniden olusturulur
#   4) saglik kontrolu ve smoke test; biri kalirsa ":onceki" imajlara donulur ve cikis kodu 1
#   5) basariliysa yeni imajlar ":latest" olur
#
# Gizli degerler: Jenkins'te ortam degiskenleri (withCredentials), yerelde kokteki .env.
set -euo pipefail
cd "$(dirname "$0")/.."

SURUM="${1:?Kullanim: deploy.sh <surum>}"
if [[ ! "$SURUM" =~ ^[0-9a-f]{7,40}(-[a-z0-9]+)?$ ]]; then
  echo "HATA: surum bir commit SHA'si olmali: $SURUM" >&2
  exit 2
fi

PROJE=teamtime
SERVISLER=(backend frontend)
SAKLANAN_SURUM=3                  # bundan eski SHA etiketli TeamTime imajlari silinir
DURUM=deploy/target/durum.txt     # Jenkins build aciklamasi buradan okur
mkdir -p deploy/target
rm -f "$DURUM"

# Jenkins'te .env yoktur. compose dosyanin tamamini okudugu icin, burada dokunulmayan jenkins ve
# ngrok servislerinin zorunlu degiskenlerine yer tutucu verilir; hicbir konteynere gitmez.
if [ ! -f .env ]; then
  : "${DB_USERNAME:?DB_USERNAME verilmedi}" "${DB_PASSWORD:?DB_PASSWORD verilmedi}"
  : "${JWT_SECRET:?JWT_SECRET verilmedi}" "${VERIFICATION_CODE_SECRET:?VERIFICATION_CODE_SECRET verilmedi}"
  for ad in JENKINS_ADMIN_USER JENKINS_ADMIN_PASSWORD GITHUB_WEBHOOK_SECRET NGROK_AUTHTOKEN NGROK_DOMAIN; do
    [ -n "${!ad:-}" ] || export "$ad=deploy-kullanmaz"
  done
fi

compose() { docker compose -p "$PROJE" -f docker-compose.yml "$@"; }

konteyner() { compose ps -a -q "$1"; }

# Imajdaki ya da konteynerdeki commit etiketi; eski imajlarda yoktur
surumu() {
  local s
  s="$(docker inspect -f '{{index .Config.Labels "org.opencontainers.image.revision"}}' "$1" 2>/dev/null || true)"
  case "$s" in ''|'<no value>') echo bilinmiyor ;; *) echo "$s" ;; esac
}

# Istekler frontend konteynerinin icinden gider: kullanicinin yolu (nginx -> backend) sinanir ve
# Jenkins'in bagli oldugu aglardaki ayni adli servislerle karisma olmaz.
istek() { docker exec "$(konteyner frontend)" curl -sS --max-time 10 "$@"; }
kod() { istek -o /dev/null -w '%{http_code}' "$@" 2>/dev/null || echo 000; }

SAGLIK_YOLU='http://127.0.0.1/api/users/username-availability?username=healthcheck'

saglik() {
  local i
  for i in $(seq 1 30); do
    if [ "$(kod http://127.0.0.1/)" = 200 ] && [ "$(kod "$SAGLIK_YOLU")" = 200 ]; then
      echo "Saglik kontrolu gecti: frontend ve backend (nginx uzerinden) 200."
      return 0
    fi
    sleep 3
  done
  echo "HATA: saglik kontrolu gecmedi (frontend: $(kod http://127.0.0.1/), API: $(kod "$SAGLIK_YOLU"))."
  return 1
}

# dogrula <aciklama> <beklenen> <gercek>
dogrula() {
  if [ "$2" = "$3" ]; then
    echo "  gecti : $1 ($3)"
  else
    echo "  KALDI : $1 (beklenen: $2, gelen: $3)"
    return 1
  fi
}

smoke() {
  local kalan=0 sayfa surum_json
  echo "Smoke test:"
  dogrula "saglik ucu" 200 "$(kod "$SAGLIK_YOLU")" || kalan=1
  sayfa="$(istek http://127.0.0.1/login || true)"
  dogrula "giris sayfasi aciliyor" 1 "$(grep -c 'id="root"' <<<"$sayfa" || true)" || kalan=1
  # E-posta her seferinde farkli: sabit adres hatali giris sinirina takilip 429 alirdi
  dogrula "giris API'si yanlis bilgiyi reddediyor" 401 "$(kod -X POST http://127.0.0.1/api/login \
      -H 'Content-Type: application/json' -d "{\"email\":\"smoke-$(date +%s)-$RANDOM@teamtime.invalid\",\"password\":\"gecersiz-smoke\"}")" || kalan=1
  surum_json="$(istek http://127.0.0.1/version.json || true)"
  dogrula "frontend surumu (/version.json)" "{\"commit\":\"$SURUM\"}" "$surum_json" || kalan=1
  dogrula "backend surumu (imaj etiketi)" "$SURUM" "$(surumu "$(konteyner backend)")" || kalan=1
  return "$kalan"
}

# gec <imaj etiketi>: once backend (saglikli olana kadar beklenir), sonra frontend. Frontend her
# seferinde yeniden olusturulur: nginx backend'in adresini yalnizca acilista cozer.
gec() {
  APP_VERSION="$1" compose up -d --no-deps --no-build --wait --wait-timeout 240 backend &&
    APP_VERSION="$1" compose up -d --no-deps --no-build --force-recreate frontend
}

# --- On kontrol: hicbir sey degismeden once ---
for servis in db mailpit; do
  if [ -z "$(compose ps -q --status running "$servis")" ]; then
    echo "HATA: $servis calismiyor. Deploy onu baslatmaz (once: docker compose up -d)." >&2
    exit 1
  fi
done

ONCEKI_SURUM=""
if [ -n "$(konteyner backend)" ] && [ -n "$(konteyner frontend)" ]; then
  ONCEKI_SURUM="$(surumu "$(konteyner backend)")"
  for servis in "${SERVISLER[@]}"; do
    docker tag "$(docker inspect -f '{{.Image}}' "$(konteyner "$servis")")" "$PROJE-$servis:onceki"
  done
fi
echo "Deploy edilecek surum: $SURUM (calisan surum: ${ONCEKI_SURUM:-yok})"

# --- Derleme: basarisiz olursa calisan uygulamaya dokunulmamis olur ---
for servis in "${SERVISLER[@]}"; do
  APP_VERSION="$SURUM" compose build "$servis"
done

# --- Gecis; bundan sonra her cikis ya basari ya da geri donustur ---
BITTI=0
geri_don() {
  local kod_=$?
  trap - EXIT INT TERM
  [ "$BITTI" = 1 ] && exit "$kod_"
  set +e
  echo "----- yeni surumun backend logu (son 40 satir) -----"
  docker logs --tail 40 "$(konteyner backend)" 2>&1 | cut -c1-300
  echo "----------------------------------------------------"
  if [ -z "$ONCEKI_SURUM" ]; then
    echo "HATA: deploy basarisiz ve geri donulecek onceki surum yok."
    echo "Deploy basarisiz: $SURUM (onceki surum yok)" > "$DURUM"
    exit 1
  fi
  echo "DEPLOY BASARISIZ: onceki surume ($ONCEKI_SURUM) donuluyor."
  if gec onceki && saglik; then
    echo "ROLLBACK tamam: uygulama onceki surumde ($ONCEKI_SURUM) calisiyor."
    echo "ROLLBACK: ${SURUM:0:12} basarisiz, calisan: ${ONCEKI_SURUM:0:12}" > "$DURUM"
  else
    echo "HATA: ROLLBACK de basarisiz; uygulamayi elle kontrol edin (imajlar: $PROJE-*:onceki)."
    echo "Deploy ve rollback basarisiz: ${SURUM:0:12}" > "$DURUM"
  fi
  exit 1
}
trap geri_don EXIT
trap 'exit 1' INT TERM

gec "$SURUM"
saglik
smoke

BITTI=1
for servis in "${SERVISLER[@]}"; do
  docker tag "$PROJE-$servis:$SURUM" "$PROJE-$servis:latest"
done
echo "Deploy: ${SURUM:0:12}" > "$DURUM"
echo "DEPLOY TAMAM: calisan surum $SURUM (frontend: http://localhost:3000/version.json)"

# Eski SHA etiketleri birikmesin: yalnizca teamtime-backend/frontend, en yeni SAKLANAN_SURUM kalir
for servis in "${SERVISLER[@]}"; do
  docker image ls "$PROJE-$servis" --format '{{.Tag}}' \
    | { grep -E '^[0-9a-f]{40}$' || true; } | { grep -vx "$SURUM" || true; } \
    | tail -n +"$SAKLANAN_SURUM" \
    | while read -r eski; do docker image rm "$PROJE-$servis:$eski" >/dev/null || true; done
done
