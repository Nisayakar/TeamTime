# E2E testleri

Selenium testleri kendi ortamında çalışır: db, mailpit, backend, frontend, selenium
(`docker-compose.yml`). Asıl uygulamanın verisine ve portlarına dokunmaz.

```bash
bash e2e/run.sh            # kur, test et, sil
bash e2e/run.sh up         # yalnızca kur
bash e2e/run.sh test       # ayaktaki ortamda testler
bash e2e/run.sh down       # ortamı ve verisini sil
```

## Koşular birbirinden nasıl ayrılır

| Koşu | Compose proje adı (`E2E_PROJE`) | Ana makine portları |
|---|---|---|
| Yerel / ajan | `teamtime-e2e-yerel` | 3100 (frontend/API), 8026 (mailpit), 4455 (selenium) |
| Jenkins | `teamtime-e2e-jenkins-<build no>` | yok (`E2E_PORTSUZ=1`) |
| GitHub Actions | `teamtime-e2e-gha-<run id>-<deneme>` | yereldekiyle aynı; her koşu ayrı makinede |

- Aynı adlı ortam zaten varsa ya da port doluysa `up` hiçbir şeye dokunmadan hata verir.
- `down` yalnızca komutu veren çalışma kopyasının kurduğu ortamı siler (`.sahip-<proje>` dosyası).
  Kod değişikliğinden sonra yeniden kurmak için `down`, ardından `up`.
- `up` ve `down` komutlarında `E2E_PROJE` aynı olmalı.

Makinede ikinci bir ortam (ör. başka bir ajan oturumu) için ayrı ad ve port verin:

```bash
export E2E_PROJE=teamtime-e2e-ajan E2E_FRONTEND_PORT=3200 E2E_MAILPIT_PORT=8126 E2E_SELENIUM_PORT=4555
bash e2e/run.sh up
```

Jenkins, Deploy aşamasına gelince bellek açılsın diye E2E ortamını geçişten önce kapatır.

## Pipeline'da keşif testleri

"AI Agent Test" aşamasının keşif adımı (`bash ai-agent/ci.sh kesif`) Selenium testlerinden sonra, ortam
silinmeden önce aynı ortama istek atar (Jenkins'te `e2e-frontend`, `e2e-mailpit` adlarıyla; Actions'ta E2E
işinin içinde). Ayrıntı: `ai-agent/README.md`.

Aynı çalışma kopyasında iki `test` koşusu aynı `target/` klasörünü kullanır; aynı anda çalıştırmayın.

## Geride kalan ortamlar

Yarıda kesilen bir koşunun ortamı kendiliğinden silinmez (başka koşunun ortamına dokunulmaz):

```bash
docker compose ls -a                                   # teamtime-e2e-* projeleri
cd e2e && docker compose -p <proje> down -v            # o projenin koşusu bitmişse
```
