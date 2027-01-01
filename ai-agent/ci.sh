#!/usr/bin/env bash
# "AI Agent Test" asamasi. Jenkins, GitHub Actions ve yerel kosu ayni komutlari kullanir.
# Testleri yeniden kosmaz; onceki asamalarin biraktigi raporlari okur:
#   backend/target/jacoco-unit.exec   Unit Test asamasi
#   backend/target/jacoco.exec        Integration Test asamasi
#   backend/target/classes            derlenmis siniflar
#   frontend/coverage/                Unit Test asamasi (vitest)
#
#   ci.sh kesif   ayaktaki E2E ortamina kesif testleri (K6)
#   ci.sh karar   K1-K6 kapisi; ihlalde cikis kodu 1. kesif.json varsa K6 da girer
#                   TABAN_COMMIT  son basarili build'in commit'i (bos ya da bulunamazsa HEAD~1)
#                   ONCEKI_OZET   son basarili build'in ozet.json'u (yoksa K3 atlanir)
#   ci.sh uret    LLM ile eksik testleri uretir, yalitilmis konteynerde calistirir; sonucu degistirmez,
#                   her zaman 0 doner. karar'dan sonra kosulur (rapora bolum ekler)
#                   URETIM_SURESI (600) modele istek ve test kosulari; URETIM_UST_SINIRI (URETIM_SURESI+180)
#                   surecin kesildigi sinir
#   ci.sh pr      yalnizca GitHub Actions: aday testleri ai-agent/test-onerileri dalina commitler ve main'e PR
#                   acar ya da acik PR'i gunceller (GH_TOKEN gerekir). main'e hicbir sey yazmaz
#   ci.sh ozet    rapor.md'nin kisa hali (GitHub Actions is ozeti icin)
#   ci.sh hata    hata analizi; pipeline sonucunu degistirmez, her zaman 0 doner
#
# GEMINI_API_KEY yoksa LLM'siz calisir. Karari yalnizca deterministik kurallar verir.
set -uo pipefail
cd "$(dirname "$0")/.."

RAPOR=ai-agent/target/rapor
LOG=ai-agent/target/log
LLM_SURESI="${LLM_SURESI:-300}"     # ajan bu surede bitmezse LLM'siz yeniden calistirilir
KARAR_LLM_SURESI="${KARAR_LLM_SURESI:-150}"   # kapi: karar LLM'e bagli degil, yavas model beklenmez
mkdir -p "$RAPOR" "$LOG"

LLM=()
if [ -z "${GEMINI_API_KEY:-}" ] && [ -z "${OLLAMA_URL:-}" ]; then
  LLM=(--llm-yok)
fi

# Anahtar Maven'a verilmez, yalnizca ajan surecine
derle() { env -u GEMINI_API_KEY mvn -B -q -f ai-agent/pom.xml -DskipTests package; }

ajan() {
  local kod=0
  timeout "$LLM_SURESI" java -Dfile.encoding=UTF-8 -jar ai-agent/target/ai-agent.jar "$@" ${LLM[@]+"${LLM[@]}"} || kod=$?
  if [ "$kod" = 124 ] && [ -z "${LLM[*]-}" ]; then
    echo "UYARI: LLM yaniti ${LLM_SURESI} sn icinde tamamlanmadi; ajan LLM'siz yeniden calistiriliyor."
    kod=0
    java -Dfile.encoding=UTF-8 -jar ai-agent/target/ai-agent.jar "$@" --llm-yok || kod=$?
  fi
  return "$kod"
}

kesif() {
  echo "=== AI Agent Test 1/3: kesif testleri (K6), ayaktaki E2E ortami ==="
  local kod=0
  timeout "$LLM_SURESI" bash ai-agent/run.sh kesif --kati ${LLM[@]+"${LLM[@]}"} || kod=$?
  if [ "$kod" = 124 ] && [ -z "${LLM[*]-}" ]; then
    echo "UYARI: kesif ${LLM_SURESI} sn icinde bitmedi; LLM'siz yeniden calistiriliyor."
    kod=0
    bash ai-agent/run.sh kesif --kati --llm-yok || kod=$?
  fi
  return "$kod"
}

karar() {
  echo "=== AI Agent Test 2/3: kapsam ve test denetimi (K1-K6), onceki asamalarin raporlari ==="
  local eksik=0 dosya
  for dosya in backend/target/jacoco-unit.exec backend/target/jacoco.exec backend/target/classes \
               frontend/coverage/coverage-final.json; do
    if [ ! -e "$dosya" ]; then
      echo "HATA: onceki asamanin ciktisi yok: $dosya"
      eksik=1
    fi
  done
  [ "$eksik" = 0 ] || return 1

  # Tam rapor (pom'daki "includes" filtresi olmadan): once yalnizca unit, sonra unit + integration.
  # JaCoCo exec dosyalari uc uca eklenerek birlestirilebilir.
  local rapor=org.jacoco:jacoco-maven-plugin:0.8.16:report
  (
    set -e
    cd backend
    mvn -B -q "$rapor" -Djacoco.dataFile=target/jacoco-unit.exec
    mkdir -p target/site/jacoco-unit
    cp target/site/jacoco/jacoco.xml target/site/jacoco-unit/jacoco.xml
    cat target/jacoco-unit.exec target/jacoco.exec > target/jacoco-toplam.exec
    mvn -B -q "$rapor" -Djacoco.dataFile=target/jacoco-toplam.exec
  ) || { echo "HATA: JaCoCo raporu uretilemedi."; return 1; }

  derle || { echo "HATA: ajan derlenemedi."; return 1; }
  rm -f "$RAPOR"/rapor.md "$RAPOR"/rapor.html "$RAPOR"/ozet.json "$RAPOR"/uretim-ozet.md

  echo "Karsilastirma tabani: ${TABAN_COMMIT:-(verilmedi: HEAD~1)}"
  local onceki="${ONCEKI_OZET:-.onceki/ozet.json}"
  if [ -f "$onceki" ]; then echo "Onceki kosu (K3): $onceki"; else echo "Onceki kosu (K3): yok, K3 atlanacak"; fi

  local LLM_SURESI="$KARAR_LLM_SURESI"
  ajan --kati --karsilastir "${TABAN_COMMIT:-HEAD~1}" --onceki "$onceki" 2>&1 | tee "$LOG/karar.log"
  return "${PIPESTATUS[0]}"
}

uret() {
  echo "=== AI Agent Test 3/3: LLM ile test üretimi ==="
  derle || { echo "UYARI: ajan derlenemedi; test uretimi atlandi."; return 0; }
  # Uretilen testler ayri konteynerde calisir; etiket yarida kalan kosunun temizligi icindir
  export URETIM_KIMLIK="${URETIM_KIMLIK:-ci-$$}"
  if [ -n "${LLM[*]-}" ]; then
    java -Dfile.encoding=UTF-8 -jar ai-agent/target/ai-agent.jar --test-uret --llm-yok \
      || echo "UYARI: test uretimi adimi tamamlanamadi."
    return 0
  fi
  local imaj="${URETIM_IMAJI:-maven:3.9-eclipse-temurin-21}"
  docker image inspect "$imaj" > /dev/null 2>&1 || docker pull -q "$imaj" \
    || { echo "UYARI: $imaj imaji alinamadi; test uretimi atlandi."; return 0; }
  env -u GEMINI_API_KEY mvn -B -q -f backend/pom.xml dependency:build-classpath \
      -Dmdep.outputFile=../ai-agent/target/uretim-sinif-yolu.txt \
    || { echo "UYARI: backend bagimliliklari cozulemedi; test uretimi atlandi."; return 0; }
  # Butce dolduktan sonra da yazilmis testler iki kez kosulup olculur; ust sinir ona gore genistir
  export URETIM_SURESI="${URETIM_SURESI:-600}"
  timeout "${URETIM_UST_SINIRI:-$((URETIM_SURESI + 180))}" java -Dfile.encoding=UTF-8 -jar ai-agent/target/ai-agent.jar --test-uret \
    || echo "UYARI: test uretimi adimi tamamlanamadi (pipeline sonucu degismez)."
  local artik
  artik="$(docker ps -aq --filter "label=teamtime-uretim=$URETIM_KIMLIK")"
  [ -z "$artik" ] || docker rm -f -v $artik > /dev/null 2>&1
  artik="$(docker volume ls -q --filter "label=teamtime-uretim=$URETIM_KIMLIK")"
  [ -z "$artik" ] || docker volume rm -f $artik > /dev/null 2>&1
  return 0
}

pr() {
  local dal=ai-agent/test-onerileri bot='41898282+github-actions[bot]@users.noreply.github.com'
  local dosyalar=ai-agent/target/pr-dosyalari.txt govde=ai-agent/target/pr-govdesi.md
  local baslik="AI ajanı test önerileri" eski acik cikti dosya
  derle || { echo "HATA: ajan derlenemedi."; return 1; }
  git fetch -q origin "+refs/heads/$dal:refs/remotes/origin/$dal" 2>/dev/null || true
  eski="$(git rev-parse -q --verify "refs/remotes/origin/$dal" || true)"
  acik="$(gh pr list --head "$dal" --base main --state open --json number --jq '.[0].number // empty')" || return 1
  # Dal her seferinde main'den yeniden kurulur; acik PR'da insanin commit'i varsa uzerine yazilmaz
  if [ -n "$acik" ] && [ -n "$eski" ] && [ -n "$(git log --format=%ae "HEAD..$eski" | grep -vFx "$bot")" ]; then
    echo "::warning::PR #$acik dalinda elle yapilmis commit var; dal guncellenmedi. Birlestirin ya da kapatin."
    return 0
  fi
  java -Dfile.encoding=UTF-8 -jar ai-agent/target/ai-agent.jar --pr-hazirla || return 1
  [ -s "$dosyalar" ] || { echo "PR'a eklenecek yeni test yok."; return 0; }

  git switch -q -C "$dal" || return 1
  while IFS= read -r dosya; do git add -- "$dosya" || return 1; done < <(tr -d '\r' < "$dosyalar")
  GIT_AUTHOR_NAME='github-actions[bot]' GIT_AUTHOR_EMAIL="$bot" \
  GIT_COMMITTER_NAME='github-actions[bot]' GIT_COMMITTER_EMAIL="$bot" \
    git commit -q -m "AI ajani test onerileri (main $(git rev-parse --short HEAD))" || return 1
  git push -q --force-with-lease="$dal:$eski" origin "HEAD:refs/heads/$dal" || return 1

  if [ -n "$acik" ]; then
    gh api -X PATCH "repos/{owner}/{repo}/pulls/$acik" -F body=@"$govde" --silent || return 1
    echo "PR #$acik guncellendi."
  elif cikti="$(gh pr create --base main --head "$dal" --title "$baslik" --body-file "$govde" 2>&1)"; then
    echo "PR acildi: $cikti"
  else
    echo "$cikti"
    grep -q 'not permitted to create' <<< "$cikti" || return 1
    echo "::warning::Dal $dal gonderildi ama PR acilamadi: Settings > Actions > General >" \
      "'Allow GitHub Actions to create and approve pull requests' kapali."
  fi
}

ozet() {
  if [ ! -f "$RAPOR/rapor.md" ]; then
    echo "## AI Agent Test"
    echo
    echo "Rapor uretilemedi; adim loguna bakin."
    return 0
  fi
  echo "## AI Agent Test"
  echo
  # Kapi kurallari, uyarilar, kabul edilen silmeler ve ihlaller; uzun tablolar artifact'ta
  awk '/^## /{yaz = /^## (Uyarilar|Kapi kurallari|Gerekcesi kabul edilen test silmeleri|Kural ihlalleri)/} yaz' \
    "$RAPOR/rapor.md" | head -n 150
  [ ! -f "$RAPOR/uretim-ozet.md" ] || { echo; cat "$RAPOR/uretim-ozet.md"; }
}

hata() {
  [ -f ai-agent/pom.xml ] || { echo "Hata analizi atlandi: kaynak kod yok."; return 0; }
  derle || { echo "Hata analizi atlandi: ajan derlenemedi."; return 0; }
  local argumanlar=(--hata-analizi) klasor log
  for klasor in ${HATA_KLASORLERI:-backend/target/surefire-reports frontend/reports e2e/target/surefire-reports}; do
    [ ! -d "$klasor" ] || argumanlar+=(--rapor-klasoru "$klasor")
  done
  for log in "$LOG/karar.log" "${HATA_LOG:-$LOG/backend.log}"; do
    if [ -s "$log" ]; then argumanlar+=(--log "$log"); break; fi
  done
  rm -f "$RAPOR/hata-analizi.md"
  ajan "${argumanlar[@]}" || echo "Hata analizi tamamlanamadi (pipeline sonucu degismez)."
  if [ -f "$RAPOR/hata-analizi.md" ]; then
    echo "----- hata-analizi.md (ozet) -----"
    head -n 40 "$RAPOR/hata-analizi.md" | cut -c1-300
    echo "----------------------------------"
  fi
  return 0
}

case "${1:-}" in
  kesif) kesif ;;
  karar) karar ;;
  uret) uret ;;
  pr) pr ;;
  ozet) ozet ;;
  hata) hata ;;
  *) echo "Kullanim: $0 kesif|karar|uret|pr|ozet|hata"; exit 2 ;;
esac
