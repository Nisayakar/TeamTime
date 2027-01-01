#!/usr/bin/env bash
# TeamTime AI test ajani: kapsami uretir, ajani calistirir.
#   ./run.sh [ajan secenekleri]        unit + integration + frontend kapsami, sonra ajan
#   ./run.sh unit [secenekler]         integration testleri atlanir (veritabani gerekmez)
#   ./run.sh ajan [secenekler]         yalnizca ajan (mevcut raporlarla)
#   ./run.sh kesif [secenekler]        calisan E2E ortamina kesif testleri (once: bash e2e/run.sh up)
#                                      baska adli ortam icin iki komutta da ayni E2E_PROJE verilir
#   ./run.sh uret                      LLM ile eksik testleri uretir, yalitilmis konteynerde calistirir ve
#                                      testlerle sonuclarini ekrana yazar (JDK, Maven, Docker; GEMINI_API_KEY)
#                                      yalnizca yerel model: LLM_SAGLAYICI=ollama OLLAMA_MODEL=... ./run.sh uret
#   ./run.sh onayla                    son uretimin aday testlerini tek tek gosterir; "evet" denenler
#                                      backend/src/test/java'ya yeni dosya olarak kopyalanir ve calistirilir.
#                                      Commit yapmaz.
# Ornek: ./run.sh --karsilastir origin/main --kati --kurallar K2,K4
# Integration testleri icin DB_URL verilmezse docker compose'daki "db" servisinde ayri bir
# teamtime_agent_test veritabani kullanilir (Jenkins'in teamtime_test'i ile cakismaz); her kosuda bos olarak
# yeniden olusturulur ve semasini testler Flyway ile kurar.
set -euo pipefail
AJAN_KLASORU="$(cd "$(dirname "$0")" && pwd)"
KOK="$(dirname "$AJAN_KLASORU")"
LOG="$AJAN_KLASORU/target/log"
mkdir -p "$LOG"

MOD=tam
case "${1:-}" in unit|ajan|tam|kesif|uret|onayla) MOD="$1"; shift ;; esac

# Kok .env'den tek bir degeri okur; dosya "source" edilmez, deger ekrana yazilmaz.
env_oku() { [ -f "$KOK/.env" ] && grep -E "^$1=" "$KOK/.env" | tail -n 1 | cut -d= -f2- | tr -d '\r' || true; }

calistir() { # ad, komut...
  local ad="$1"; shift
  echo "> $ad"
  if ! "$@" > "$LOG/$ad.log" 2>&1; then
    echo "HATA: $ad basarisiz. Son satirlar ($LOG/$ad.log):"
    tail -n 30 "$LOG/$ad.log"
    return 1
  fi
}

NOTLAR=()

onayla() { # LLM anahtari bu modda hicbir surece verilmez
  (cd "$AJAN_KLASORU" && calistir ajan-derleme mvn -B -q -DskipTests package)
  cd "$KOK"
  java -Dfile.encoding=UTF-8 -jar ai-agent/target/ai-agent.jar --onayla "$@"
  local liste=ai-agent/target/onaylanan.txt kod=0
  [ -s "$liste" ] || { echo "Kopyalanan test yok."; return 0; }
  echo "> yalnizca onaylanan test calistiriliyor: $(cat "$liste")"
  # Ayri kapsam dosyasi: test uretiminin tabani olan jacoco.exec degismesin
  mvn -B -f backend/pom.xml test "-Dtest=$(cat "$liste")" -Djacoco.destFile=target/jacoco-onay.exec \
    > "$LOG/onay-testi.log" 2>&1 || kod=$?
  grep -E 'Tests run:|Tests in error|FAIL|ERROR|BUILD' "$LOG/onay-testi.log" | tail -n 30
  echo "Tam log: $LOG/onay-testi.log. Commit yapilmadi; dosyalari inceleyip kendiniz commitleyin."
  return "$kod"
}

backend_kapsami() {
  cd "$KOK/backend"
  local rapor=org.jacoco:jacoco-maven-plugin:0.8.16:report   # pom'daki "includes" filtresi olmadan tam rapor
  local ortak=(-B -Dsurefire.failIfNoSpecifiedTests=false -Dmaven.test.failure.ignore=true)
  # clean: silinen bir testin eski .class dosyasi ya da eski jacoco.exec kalmasin
  calistir backend-unit mvn "${ortak[@]}" clean test "-Dtest=com/teamtime/unit/**"
  cp target/jacoco.exec target/jacoco-unit.exec   # test uretimi "yalnizca unit" artisini bununla olcer
  calistir backend-unit-rapor mvn -B "$rapor"
  mkdir -p target/site/jacoco-unit
  cp target/site/jacoco/jacoco.xml target/site/jacoco-unit/jacoco.xml

  if [ "$MOD" = unit ]; then
    NOTLAR+=(--yalniz-unit)
    return
  fi
  local url="${DB_URL:-}" kullanici="${DB_USERNAME:-$(env_oku DB_USERNAME)}" sifre="${DB_PASSWORD:-$(env_oku DB_PASSWORD)}"
  if [ -z "$url" ]; then
    local vt=teamtime_agent_test
    if (cd "$KOK" && docker compose exec -T db sh -c \
          "dropdb -U \"\$POSTGRES_USER\" --if-exists --force $vt && createdb -U \"\$POSTGRES_USER\" $vt") > "$LOG/db.log" 2>&1; then
      url="jdbc:postgresql://127.0.0.1:5433/$vt"   # "localhost" once ::1 dener, her baglanti gecikir
    else
      echo "UYARI: veritabani hazirlanamadi (docker compose up -d db); integration testleri atlandi."
      NOTLAR+=(--not "Integration testleri calistirilamadi (veritabani yok); toplam kapsam eksik.")
      return
    fi
  fi
  # jacoco.exec'e eklenir: ikinci rapor = unit + integration
  DB_URL="$url" DB_USERNAME="$kullanici" DB_PASSWORD="$sifre" \
    calistir backend-integration mvn "${ortak[@]}" test "-Dtest=com/teamtime/integration/**"
  calistir backend-toplam-rapor mvn -B "$rapor"
}

frontend_kapsami() {
  cd "$KOK/frontend"
  rm -rf coverage
  [ -d node_modules/@vitest/coverage-v8 ] || calistir frontend-npm-ci npm ci
  if ! VITE_API_BASE_URL="${VITE_API_BASE_URL:-http://localhost:8085/api}" \
      calistir frontend-test npx vitest run --coverage.enabled --coverage.provider=v8 \
        --coverage.reporter=json --coverage.reporter=lcov --coverage.reportOnFailure=true \
        "--coverage.include=src/**/*.{ts,tsx}" "--coverage.exclude=src/**/*.{test,spec}.{ts,tsx}" \
        "--coverage.exclude=src/test/**" "--coverage.exclude=src/**/*.d.ts"; then
    NOTLAR+=(--not "Frontend testlerinde hata var (ai-agent/target/log/frontend-test.log).")
  fi
}

if [ "$MOD" = onayla ]; then
  onayla "$@"
  exit
elif [ "$MOD" = kesif ]; then
  # Sifre yalnizca ajan surecinin ortamina verilir; verilmemisse e2e/run.sh'nin urettigi dosyadan okunur
  if [ -z "${E2E_ADMIN_PASSWORD:-}" ] && [ -f "$KOK/e2e/.env" ]; then
    E2E_ADMIN_PASSWORD="$(grep '^E2E_ADMIN_PASSWORD=' "$KOK/e2e/.env" | cut -d= -f2- | tr -d '\r')"
    export E2E_ADMIN_PASSWORD
  fi
  # Adresler elle verilmediyse bu kopyanin kurdugu E2E ortamindan alinir; ortam yoksa burada durulur
  if [ -z "${E2E_API_URL:-}${MAILPIT_URL:-}" ] && [[ " $* " != *" --api-url "* ]]; then
    adresler="$(bash "$KOK/e2e/run.sh" adresler)" || exit 1
    while IFS='=' read -r ad deger; do export "$ad=$deger"; done <<< "$adresler"
  fi
  set -- --kesif "$@"
elif [ "$MOD" = uret ]; then
  # Kapsam verisi yoksa ya da kaynak ondan yeniyse once testler kosulur (frontend gerekmez)
  EXEC="$KOK/backend/target/jacoco.exec"
  if [ ! -f "$EXEC" ] || [ -n "$(find "$KOK/backend/src" -name '*.java' -newer "$EXEC" -print -quit)" ]; then
    backend_kapsami
  fi
  cd "$KOK/backend"
  calistir backend-sinif-yolu mvn -B -q compile dependency:build-classpath \
    -Dmdep.outputFile=../ai-agent/target/uretim-sinif-yolu.txt
  IMAJ="${URETIM_IMAJI:-maven:3.9-eclipse-temurin-21}"
  docker image inspect "$IMAJ" > /dev/null 2>&1 || calistir uretim-imaji docker pull -q "$IMAJ"
  set -- --test-uret --ekrana-yaz "$@"
  echo "=== AI Agent Test 3/3: LLM ile test üretimi ==="
elif [ "$MOD" != ajan ]; then
  backend_kapsami
  frontend_kapsami
fi

cd "$AJAN_KLASORU"
calistir ajan-derleme mvn -B -q -DskipTests package

# LLM ayarlari ortamda yoksa kok .env'den alinir; yalnizca ajan surecine verilir
for ad in GEMINI_API_KEY GEMINI_MODEL LLM_SAGLAYICI OLLAMA_URL OLLAMA_MODEL OLLAMA_NUM_CTX OLLAMA_SURESI; do
  if [ -z "${!ad:-}" ]; then
    deger="$(env_oku "$ad")"
    [ -z "$deger" ] || export "$ad=$deger"
  fi
done

# Yalnizca yerel model: anahtar surece hic verilmez; yavas model icin sureler uzatilir (yalnizca burada;
# ci.sh'nin sinirlari degismez)
if [ "${LLM_SAGLAYICI:-}" = ollama ]; then
  unset GEMINI_API_KEY
  export OLLAMA_SURESI="${OLLAMA_SURESI:-600}" URETIM_SURESI="${URETIM_SURESI:-900}"
fi

cd "$KOK"
exec java -Dfile.encoding=UTF-8 -jar ai-agent/target/ai-agent.jar ${NOTLAR[@]+"${NOTLAR[@]}"} "$@"
