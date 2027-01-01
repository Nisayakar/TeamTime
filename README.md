# TeamTime

Ekiplerin takım, proje ve görevlerini yönettiği web uygulaması ve onun uçtan uca CI/CD hattı. Ders projesidir:
uygulamanın yanında birim, entegrasyon ve Selenium testleri, kapsamı ve testleri denetleyen bir AI test ajanı,
sağlık kontrollü deploy ve otomatik rollback içerir.

İçindekiler: [Özellikler](#özellikler) · [Mimari](#mimari-ve-teknolojiler) · [Kurulum](#kurulum) ·
[Pipeline](#cicd-pipeline) · [Testler](#test-stratejisi) · [AI ajanı](#ai-agent-test) ·
[Deploy](#deploy-ve-rollback) · [Güvenlik](#güvenlik) · [Sonuçlar](#sonuçlar-nerede-görülür) ·
[Demo](#demo-senaryoları) · [Sınırlamalar](#bilinen-sınırlamalar)

## Özellikler

| Alan | İçerik |
|---|---|
| Kimlik ve hesap | E-posta doğrulama koduyla kayıt, giriş (JWT), kodla şifre sıfırlama, profil ve profil fotoğrafı, şifre ve e-posta değiştirme, hesap silme |
| Takım ve davet | Takım oluşturma ve düzenleme, kullanıcı arama ve davet (kabul, reddetme, geri çekme; kullanıcı başına saatte 30 davet), OWNER / ADMIN / MEMBER rolleri, sahiplik devri, takımdan ayrılma |
| Proje | Kişisel ya da takım projesi; oluşturma, düzenleme, silme, başlangıç ve bitiş tarihi |
| Görev | Durum (BEKLIYOR, DEVAM_EDIYOR, TAMAMLANDI), öncelik, teslim tarihi, atama (kabul ve reddetme, atama geçmişi), yorum, dosya eki (PNG, JPG, PDF; en fazla 5 MB) |
| Bildirim | Uygulama içi ve e-posta bildirimleri; yaklaşan ve geciken görevler için günlük hatırlatma |
| Panel | Görev ve proje özeti, son ve yaklaşan görevler |
| Yönetim (admin) | Sistem istatistikleri, kullanıcı arama, engelleme ve engel kaldırma, rol değiştirme, takımlara genel bakış, son yönetici koruması |

Gereksinimlerin kaynağı [docs/](docs/) altındaki vizyon ve kapsam belgeleridir; bunlardan çıkarılan liste
[ai-agent/gereksinimler.json](ai-agent/gereksinimler.json) dosyasındadır (34 uygulanmış, 11 planlanan).

## Mimari ve teknolojiler

```mermaid
flowchart LR
    T[Tarayıcı] --> N["frontend: nginx + React<br/>:3000"]
    N -- "/api" --> B["backend: Spring Boot<br/>:8085"]
    B --> D[(PostgreSQL 16)]
    B --> M["Mailpit (SMTP)<br/>:8025"]
    J["Jenkins :8080"] -- "test, deploy" --> N
    G[GitHub] -- "webhook (ngrok)" --> J
```

| Katman | Teknolojiler |
|---|---|
| Frontend | React 19, TypeScript, Vite, React Router, nginx |
| Backend | Java 21, Spring Boot 3.5 (Web, Security, Data JPA, Mail, Validation), JWT, BCrypt |
| Veritabanı | PostgreSQL 16 |
| Test | JUnit 5, Mockito, vitest ve Testing Library, Selenium, JaCoCo |
| Altyapı | Docker Compose, Jenkins (Configuration as Code), GitHub Actions, ngrok |
| AI ajanı | Java; Gemini (isteğe bağlı), yoksa Ollama ya da LLM'siz |

Backend katmanları controller, service, repository ve entity/DTO'dur; hepsi
[backend/src/main/java/com/teamtime/](backend/src/main/java/com/teamtime/) altındadır.

## Kurulum

Gerekli olan Docker (Docker Desktop yeterli). Testleri ana makinede koşmak için ayrıca JDK 21, Maven, Node 22,
git ve bash gerekir.

1. `.env.example` dosyasını `.env` olarak kopyalayın ve doldurun. `.env` commit edilmez.
   - Zorunlu: `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`, `VERIFICATION_CODE_SECRET`, `JENKINS_ADMIN_USER`,
     `JENKINS_ADMIN_PASSWORD`, `GITHUB_WEBHOOK_SECRET`. Örnekteki yer tutucuları değiştirin;
     anahtarlar `openssl rand -hex 32` ile üretilebilir.
   - İsteğe bağlı: `ADMIN_*` (ilk yönetici), `GEMINI_API_KEY`, `NGROK_*` (webhook). Kullanmasanız da satırları
     silmeyin; `NGROK_*` için örnekteki yer tutucular kalabilir.
2. Çalıştırın:

   ```bash
   docker compose up -d --build
   ```

3. Adresler:

| Adres | Ne |
|---|---|
| http://localhost:3000 | Uygulama |
| http://localhost:8085/api | Backend API |
| http://localhost:8025 | Mailpit: uygulamanın gönderdiği e-postalar (doğrulama kodları burada) |
| http://localhost:8080 | Jenkins (`JENKINS_PORT` ile değişir; giriş `JENKINS_ADMIN_*`) |

Bilgisayar yeniden başlayınca her şeyi (webhook tüneli dahil) açmak için:

```bash
docker compose --profile webhook up -d
```

Webhook kullanmıyorsanız `--profile webhook` olmadan çalıştırın; Jenkins depoyu yine yoklar.

Docker'sız geliştirme için `backend/.env.example` ile [backend/scripts/run-local.ps1](backend/scripts/run-local.ps1),
frontend için `frontend/.env.example` ve `npm run dev` kullanılır.

## CI/CD pipeline

Jenkins ([Jenkinsfile](Jenkinsfile)) ana hattır. GitHub Actions ([ci.yml](.github/workflows/ci.yml)) aynı
testleri yedek olarak GitHub'da koşar ve imajları yayınlar.

Akış: **Code Commit → Unit Test → Integration Test → E2E Test → AI Agent Test → Deploy**.
Jenkins'te ayrıca testlerden önce `Build` (paketleme ve frontend derlemesi), Unit Test'ten sonra `Run`
(o build'e özel E2E ortamını kurma) aşamaları vardır. Build #30 baştan sona yaklaşık 10 dakika sürdü.

| Aşama | Ne yapar | Başarısız olursa |
|---|---|---|
| Code Commit | `main`'deki commit'i tam geçmişiyle alır | Sonraki aşamalar çalışmaz |
| Unit Test | Backend (JUnit) ve frontend (vitest) unit testleri, kapsam raporu | Sonraki aşamalar çalışmaz |
| Integration Test | Ayrı test veritabanında (`teamtime_test`) gerçek PostgreSQL ile | Sonraki aşamalar çalışmaz |
| E2E Test | Ayrı ortamda Selenium testleri ve [sayfa yükleme süresi ölçümü](#performans-doğrulaması); hata olursa ekran görüntüsü arşivlenir | Sonraki aşamalar çalışmaz |
| AI Agent Test | Keşif testleri (performans bütçesi dahil) ve K1–K6 kapısı | Deploy yapılmaz |
| Deploy | Uygulamayı günceller, sağlık kontrolü ve smoke test | Önceki sürüme rollback, build kırmızı |

- Jenkins'te test ya da ajan aşaması başarısız olursa ajan ayrıca **hata analizi** yazar; bu, sonucu değiştirmez.
- Her durumda o build'in E2E ortamı silinir.

**Tetikleyiciler.** GitHub webhook'u (ngrok üzerinden, yalnızca `POST /github-webhook/`, imza doğrulamalı) ve
yedek olarak 5 dakikada bir `pollSCM`. Aynı commit için ikinci bir build tetiklenirse test etmeden `NOT_BUILT`
biter; elle başlatılan build (Build Now) her zaman koşar. Aynı anda tek build çalışır.

**GitHub Actions.** `main`'e push ve pull request'te çalışır. Unit Test ve Frontend Test paraleldir; sonra
Integration, E2E ve AI Agent Test gelir. `main`'e push'ta hepsi geçerse `ghcr.io/<sahip>/teamtime-backend` ve
`teamtime-frontend` imajları commit SHA etiketiyle yayınlanır (yalnızca `GITHUB_TOKEN`). Actions bu makineye
erişemediği için uygulamayı deploy etmez.

## Test stratejisi

Jenkins build #30 (commit `860d784`) sonuçları:

| Tür | Test sayısı | Sonuç | Neyi sınar |
|---|---|---|---|
| Backend unit | 677 | hepsi geçti | Servis, güvenlik ve yapılandırma sınıfları, bağımlılıklar mock |
| Backend integration | 277 | hepsi geçti | HTTP uçları, yetkilendirme ve veritabanı, gerçek PostgreSQL |
| Frontend | 150 | 144 geçti, 6 atlandı | Sayfa ve bileşen davranışı, rota korumaları |
| E2E (Selenium) | 38 | hepsi geçti | Kimlik, takım, proje, görev ve yönetim akışları tarayıcıda |

Kapsam (aynı build, AI ajanı raporundan, yüzde):

| Ölçüm | Komut | Dal | Satır | Metot |
|---|---|---|---|---|
| Backend, tüm sınıflar (unit + integration) | 91.8 | 92.1 | 89.0 | 85.4 |
| Backend, önemli paketler (unit + integration) | 99.3 | 96.3 | 99.2 | 99.3 |
| Backend, önemli paketler (yalnız unit) | 87.7 | 95.0 | 88.3 | 75.1 |
| Frontend | – | – | 61.8 | 66.6 |

"Önemli paketler": `service`, `controller`, `security`, `config`.

Yerelde çalıştırma:

```bash
# Backend unit (veritabanı gerekmez)
cd backend && mvn test "-Dtest=com/teamtime/unit/**" -Dsurefire.failIfNoSpecifiedTests=false

# Unit + integration + frontend kapsamı ve ajan raporu (integration için: docker compose up -d db)
bash ai-agent/run.sh

# Yalnız frontend (frontend/.env gerekir, bkz. frontend/.env.example)
cd frontend && npm ci && npm run test:run

# E2E: ortamı kurar, test eder, siler
bash e2e/run.sh

# Ajanın kendi testleri
mvn -f ai-agent/pom.xml test
```

Integration testlerini doğrudan Maven ile koşmak için `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` bir **test**
veritabanını göstermelidir (compose'daki veritabanı `localhost:5433`'tedir). Testler tabloları temizlediği için
test veritabanı olmayan bir adrese karşı çalışmayı reddeder ve gerçek SMTP sunucusuna bağlanmaz.
E2E ortamının ayrıntısı: [e2e/README.md](e2e/README.md).

### Performans doğrulaması

Yeni bir pipeline aşaması yoktur: sayfa süreleri E2E Test'te, API süreleri AI Agent Test'in keşif adımında ölçülür.

**Sayfa yükleme süresi (SRS KG-PRF-01).** `PerformansTests`, giriş yapmış kullanıcıyla `/dashboard`, `/projects`,
bir proje ayrıntısı, `/teams` ve `/my-tasks` sayfalarını açar. Her sayfa bir kez ısınma için açılır, sonra 5
ölçümün medyanı alınır. Eşik **veri göründü** süresine uygulanır: gezinmenin başından, sayfanın API'den gelen
asıl içeriği ekranda görünene ve yükleme göstergesi kaybolana kadar.

| Sayfa | Beklenen içerik |
|---|---|
| `/dashboard` | Sayaç kartlarında hazırlanan verinin sayıları, son projeler; yaklaşan görevler yüklenmiş |
| `/projects` | Proje kartı |
| Proje ayrıntısı | 5 görev kartı |
| `/teams` | Takım kartı ve rol rozeti |
| `/my-tasks` | 5 görev kartı |

Süre tarayıcının içinde `performance.now()` ile damgalanır, Selenium'un bekleme aralığı ölçüme girmez. Rapora
bilgi amaçlı iki süre daha yazılır: Navigation Timing (`loadEventEnd`) ve ilk içerik
(`first-contentful-paint`). Uygulama tek sayfalı olduğu için bunlar API verisini kapsamaz ve eşiğe girmez.
Ölçümler ısınmış tarayıcı önbelleğiyle, yerel ağda yapılır; gerçek kullanıcının ağ gecikmesini içermez.
Sonuçlar `e2e/target/performans/sayfa-sureleri.json` ve `.csv` dosyalarına yazılır. Jenkins bunları build'le,
GitHub Actions `performans-olcumleri` artifact'ında (API tablosunun `kesif.md` ve `kesif.json` dosyalarıyla
birlikte) saklar.

**API yanıt süresi ve hafif yük (keşif kontrolü 8).** Isınmadan sonra `/api/dashboard`, `/api/projects`,
`/api/tasks/my`, `/api/notifications` ve `/api/teams` uçlarına 10 eş zamanlı istemciyle toplam 300 istek
gönderilir. Uç başına medyan, p95 ve 5xx sayısı AI ajanı raporunda ayrı tabloda görünür; eşik aşımı K6
ihlalidir. p95 eşiğin en çok %25 üstünde kalırsa ölçüm bir kez tekrarlanır ve iyi olanı alınır (raporda yazar).
`/api/login`'e yük gönderilmez.

| Ortam değişkeni | Varsayılan | Anlamı |
|---|---|---|
| `PERF_SAYFA_ESIGI_MS` | `3000` | Sayfa başına "veri göründü" medyanı eşiği (ms) |
| `PERF_SAYFA_OLCUM` | `5` | Sayfa başına ölçüm sayısı (en az 3) |
| `PERF_API_P95_MS` | `500` | Uç başına p95 eşiği (ms) |
| `PERF_API_5XX_ORANI` | `0` | İzin verilen 5xx ya da yanıtsız istek oranı (%) |
| `PERF_API_ISTEK` | `300` | Beş uca toplam ölçülen istek (en az 200) |
| `PERF_API_ESZAMANLI` | `10` | Eş zamanlı istemci |
| `PERF_API_ISINMA` | `10` | Uç başına ölçüme girmeyen ısınma isteği |
| `PERF_API_SINIR_PAYI` | `25` | Tekrar için p95 eşiğinin en fazla aşılma payı (%) |

```bash
PERF_SAYFA_ESIGI_MS=2000 bash e2e/run.sh
bash e2e/run.sh up && PERF_API_P95_MS=300 bash ai-agent/run.sh kesif --kati; bash e2e/run.sh down
```

## AI Agent Test

Ajan testleri yeniden koşmaz; önceki aşamaların kapsam raporlarını, git farkını ve kaynak kodu okur, çalışan
E2E ortamına da keşif istekleri atar. Ayrıntı: [ai-agent/README.md](ai-agent/README.md).

**Kapı kuralları.** Biri ihlal edilirse build kırmızı olur ve deploy yapılmaz.

| Kural | İhlal |
|---|---|
| K1 | Önemli paketlerde hiçbir testin çalıştırmadığı metot var |
| K2 | Son başarılı build'den beri eklenen ya da değişen kod test edilmemiş |
| K3 | Kalan bir metodun (frontend'de dosyanın) kapsamı düşmüş ya da toplam kapsam 1 puandan fazla gerilemiş |
| K4 | Test silinmiş ya da devre dışı bırakılmış ve gerekçesi yazılmamış |
| K5 | Service ya da security metodunun unit testi yok |
| K6 | Keşif kontrollerinde (1–5, 7, 8) ihlal var |

**Keşif kontrolleri** (build #30'daki geçen istek sayısıyla; hiçbirinde ihlal yok):

| No | Kontrol | Geçen |
|---|---|---|
| 1 | Token'sız istek 401 döner | 64 |
| 2 | Yönetim uçları normal kullanıcıya 403 döner | 6 |
| 3 | Bozuk ya da eksik girdi 5xx döndürmez | 689 |
| 4 | Başkasının kaynağına erişilemez (IDOR) | 51 |
| 5 | Açık uçlar kayıtlı ve kayıtsız hesabı ayırt ettirmez | 5 (+5 kabul edilen) |
| 6 | Yanıtlarda hassas alan yoktur (e-posta görünmesi yalnızca uyarıdır) | 162 (+1 kabul edilen) |
| 7 | Yanıt süresi hesabın varlığını ele vermez | 3 |
| 8 | [Performans bütçesi](#performans-doğrulaması): okuma uçlarında p95 ve 5xx oranı | build #30'dan sonra eklendi (5 uç) |

**LLM'in rolü.** Karar yalnızca yukarıdaki deterministik kurallardadır. LLM (Gemini) risk yorumu, ek keşif
senaryosu, gereksinim–test eşleştirmesi ve hata analizi yazar; bunlar uyarı ya da bilgidir. Anahtar yoksa ya da
LLM yanıt vermezse pipeline aynı şekilde çalışır.
Gemini kotası harcamadan yerel modelle denemek için:
`ollama pull qwen2.5-coder:7b`, sonra `LLM_SAGLAYICI=ollama OLLAMA_MODEL=qwen2.5-coder:7b bash ai-agent/run.sh uret`
(`OLLAMA_URL`, `OLLAMA_NUM_CTX` ve diğer ayarlar: [ai-agent/README.md](ai-agent/README.md#yerel-model-ollama)).

**LLM ile test üretimi ve insan onayı.** Ajan eksik testleri LLM'e yazdırır, ağsız bir konteynerde iki kez
çalıştırır ve yalnızca iki koşuda da geçip kapsamı artıranları önerir. Yerelde `bash ai-agent/run.sh onayla` tek tek
sorar; Actions'ta `main`'e push sonrası `ai-agent/test-onerileri` dalından PR açılır. Ajan `main`'e hiçbir zaman
kendisi yazmaz ([ayrıntı](ai-agent/README.md#onay-akisi)).

**Bilerek test silmek.** [ai-agent/kabul-edilen-test-silmeleri.txt](ai-agent/kabul-edilen-test-silmeleri.txt)
dosyasına `test kimliği | gerekçe` yazılır. Bu yalnızca K4'ü kapatır; silme kapsamı düşürüyorsa K3 ve K5 yine
uygulanır.

**Raporlar.** `ai-agent/target/rapor/` altında `rapor.md`, `rapor.html`, `ozet.json`, `kesif.md` ve gerektiğinde
`hata-analizi.md`. Jenkins'te "AI Agent Raporu" bağlantısı ve artifact'lar, Actions'ta `ai-agent-raporu`
artifact'ı ve iş özeti.

**Hata analizi.** Başarısız testleri ve logu özetler; gizli değerler ve e-postalar LLM'e gitmeden maskelenir.

## Deploy ve rollback

Deploy yalnızca Jenkins'te, `main`'de ve önceki tüm aşamalar başarılıysa çalışır.
[deploy/deploy.sh](deploy/deploy.sh) **yalnızca backend ve frontend** servislerini günceller; veritabanı,
Mailpit, Jenkins, ngrok ve volume'lar olduğu gibi kalır.

1. İmajlar commit SHA'sıyla etiketlenir: `teamtime-backend:<sha>`, `teamtime-frontend:<sha>`.
2. Çalışan imajlar `:onceki` olarak işaretlenir.
3. Önce backend (sağlıklı olana kadar beklenir), sonra frontend yeniden oluşturulur. Geçiş sırasında uygulama
   kısa süre yanıt vermeyebilir.
4. Sağlık kontrolü ve smoke test: sağlık ucu 200, giriş sayfası açılıyor, `/api/login` yanlış bilgiye 401
   dönüyor, frontend ve backend yeni commit'i taşıyor.
5. Başarılıysa imajlar `:latest` olur (en yeni 3 SHA etiketi saklanır). Başarısızsa `:onceki` imajlarla eski
   sürüme dönülür, sağlık kontrolü yapılır ve build kırmızı olur.

Çalışan sürüm nereden anlaşılır:

- Jenkins build açıklaması: `Deploy: <sha>` ya da `ROLLBACK: <sha> basarisiz, calisan: <sha>`
- Frontend: http://localhost:3000/version.json
- Backend: `docker compose exec backend printenv APP_VERSION`

Elle `docker compose up -d --build` ile derlenen sürüm `yerel` görünür.

## Veritabanı şeması (Flyway)

Şemayı yalnızca Flyway değiştirir (`backend/src/main/resources/db/migration`). Hibernate `ddl-auto=validate`
ile çalışır: entity'ler şemayla uyuşmazsa uygulama açılmaz.

- **Boş veritabanı:** açılışta `V1__baslangic_semasi.sql` ve sonraki migration'lar uygulanır.
- **Flyway öncesinden kalan veritabanı:** ilk açılışta sürüm 1 olarak işaretlenir (baseline), V1 çalışmaz ve
  veriye dokunulmaz. Eski sürümün son hâliyle en az bir kez açılmamış, geride kalmış bir veritabanı `validate`'ten
  geçmez.
- **Yeni değişiklik:** `V2__aciklama.sql`, `V3__...` eklenir; yayımlanmış bir dosya değiştirilmez. Yeni bir enum
  değeri eklenirken ilgili `CHECK` kısıtı da migration ile güncellenir.
- **Test veritabanı:** testler şemayı Flyway ile kurar. Yerelde `teamtime_test` eski bir şemada kalmışsa silip
  boş olarak yeniden oluşturun.

**Kural: migration'lar yalnızca geriye uyumlu genişletme yapar.** Deploy başarısız olursa `deploy.sh` önceki
imaja döner ve o imaj yeni şemada çalışmak zorundadır (`spring.flyway.ignore-migration-patterns=*:future`).

- Tablo ve kolon eklenir. Yeni kolon boş bırakılabilir (`NULL`) ya da `DEFAULT` değerlidir; yoksa eski sürümün
  eklemeleri başarısız olur.
- Silme ve yeniden adlandırma iki aşamada yapılır: önce yeni yapı eklenir ve kod ona geçirilir; eskisi, ona dönen
  bir sürüm kalmadıktan sonraki bir deploy'da kaldırılır.
- Tip daraltma ve yeni `NOT NULL` / `UNIQUE` kısıtı da aynı şekilde aşamalıdır.

## Güvenlik

### Gizli değerler

- Depoda gerçek şifre ya da anahtar yoktur; kaynak kökteki `.env` dosyasıdır ve git'e girmez.
- Compose, Jenkins'e gerekenleri secret (`/run/secrets`) olarak verir; Jenkins bunlardan credential oluşturur.
  Jenkinsfile onları yalnızca kullanan adımda `withCredentials` ile açar, logda maskelenirler. `.env`'de bir değer
  değişirse `docker compose up -d jenkins` gerekir.
- E2E ortamı her makinede rastgele gizli değerler üretir.
- Parolalar ve doğrulama kodları özetlenerek saklanır (parolalar BCrypt).

### Oturum çerezi ve CSRF

Amaç: sayfada bir XSS açığı olsa bile JavaScript'in token'ı okuyamaması.

- `POST /api/login` JWT'yi `teamtime_token` çerezinde verir: `HttpOnly`, `SameSite=Strict`, `Path=/api`,
  `Max-Age` JWT süresi kadar (24 saat). Yanıt gövdesinde token yoktur; `localStorage`'da da tutulmaz (eski
  sürümden kalan anahtar açılışta silinir).
- `AUTH_COOKIE_SECURE` (varsayılan `false`) çerezlere `Secure` bayrağı ekler. Yerel kurulum HTTP olduğu için
  kapalıdır; uygulama HTTPS ile sunuluyorsa `true` yapılmalıdır. `docker-compose.yml` değeri `.env`'den alır;
  Jenkins deploy'unda `.env` olmadığı için varsayılan geçerlidir.
- Tarayıcı dışı istemciler (AI ajanı, testler) `Authorization: Bearer` başlığını kullanmaya devam eder. İstekte
  çerez de varsa çerez önceliklidir.
- `POST /api/logout` çerezi siler (`Max-Age=0`); oturum olmadan çağrılınca da 204 döner. Token sunucuda ayrıca
  iptal edilmez: kopyalanmış bir token süresi dolana kadar geçerlidir. Engellenen ya da silinen hesabın
  token'ı ise hemen reddedilir.
- **CSRF.** Oturum çerezi taşıyan `POST`, `PUT`, `DELETE`, `PATCH` istekleri, okunabilir `XSRF-TOKEN` çerezindeki
  değeri `X-XSRF-TOKEN` başlığında göndermelidir; yoksa 403 ve "CSRF doğrulaması başarısız" döner. Çerezsiz
  (Bearer) istekler ile giriş, kayıt ve şifre sıfırlama uçları muaftır.
- Arayüz oturumun açık olup olmadığını ve sistem rolünü `/api/profile`'dan öğrenir. Tarayıcıda yalnızca
  gösterim için ad, e-posta, avatar ve rol saklanır; yetki kararı sunucudadır.
- `SameSite=Strict` nedeniyle arayüz ile API aynı sitede olmalıdır. Docker kurulumunda nginx `/api`'yi aynı
  kaynaktan sunar. Vite geliştirme sunucusu `localhost:5173` adresinden açılmalıdır (`127.0.0.1:5173` ile
  `localhost:8085` farklı site sayılır); ya da `VITE_API_BASE_URL=/api` verilip Vite proxy'si kullanılır.

### Hatalı giriş sınırı

- Aynı e-posta adresine art arda 5 hatalı girişten sonra o adres 15 dakika kilitlenir. Kilitliyken doğru şifre
  de kabul edilmez; `/api/login` 429 döner. Başarılı giriş sayacı sıfırlar. Büyük/küçük harf ve baştaki/sondaki
  boşluk fark etmez. Şifre sıfırlama tamamlanınca
  kilit ve sayaç da sıfırlanır; yanlış ya da süresi geçmiş kodla yapılan deneme kilidi kaldırmaz.
- Kayıtsız adres de aynı şekilde sayılır ve aynı yanıtı alır; kilit hesabın varlığını belli etmez.
- `LOGIN_MAX_FAILED_ATTEMPTS` ve `LOGIN_LOCK_DURATION` (ör. `15m`) ortam değişkenleriyle değiştirilir.

### Bulunup düzeltilen açıklar

| Açık | Düzeltme | Commit |
|---|---|---|
| Bozuk girdi, NUL karakteri, aşırı uzun alan ya da sayfalama değeri 5xx döndürüyordu (keşif testleri buldu) | 400/415 yanıtları, uzunluk doğrulaması, sayfalama sınırı | `3c85a61` |
| Şifre sıfırlama yanıtları hesabın kayıtlı olup olmadığını belli ediyordu (keşif testleri buldu) | İstek ve kod doğrulama yanıtları eşitlendi | `3c85a61`, `764ee14` |
| E-posta adresleri başka kullanıcılara görünüyordu; kullanıcı aramasıyla toplanabiliyordu (ajanın keşif Kontrol 6'sı buldu) | E-posta yalnızca tam adresle eşleşir, yanıttan kaldırıldı, joker karakterler kaçırılır | `764ee14` |
| Takıma onaysız doğrudan üye eklenebiliyordu (ajanın LLM senaryosu buldu) | Katılım yalnızca davet ve kabulle | `3761cba` |
| Şifre sıfırlama ve girişte yanıt süresinden hesabın varlığı anlaşılabiliyordu (Kontrol 7 buldu: düzeltmeden önce kayıtlı/kayıtsız farkını ölçtü, sonra geçti) | Giden mail kutusu, asgari yanıt süresi, eşit süreli giriş; davetlere hız sınırı | `b32fc9a` |

### Kabul edilen riskler

[ai-agent/kabul-edilen-riskler.txt](ai-agent/kabul-edilen-riskler.txt) dosyasında yazılıdır; raporda ayrı
görünür, K6'yı düşürmez.

| Risk | Gerekçe |
|---|---|
| Kayıt uçları "Bu e-posta zaten kayıtlı" der | Kullanıcı deneyimi |
| Kullanıcı adı uygunluk sorgusu herkese açıktır | Kayıt formunda anında geri bildirim |
| Takım üye listesinde üyelerin e-postası görünür | Üyeler yalnızca davetle ve kendi onaylarıyla girer; listeyi yalnızca takım üyeleri görür |

## Sonuçlar nerede görülür

| Yer | İçerik |
|---|---|
| Jenkins build sayfası | Test Result (tüm testler), "Unit Test Kapsamı" ve "Integration Test Kapsamı", "AI Agent Raporu", artifact'lar (JaCoCo, ajan raporu, E2E ekran görüntüleri), build açıklaması (deploy edilen sürüm) |
| GitHub Actions koşusu | İş özetleri (test tabloları, kapsam, AI Agent Test), artifact'lar, yayınlanan imajlar |

## Demo senaryoları

Senaryolar `main`'e push edilerek Jenkins'te gösterilir. K2 ve K4 son **başarılı** build'e göre
karşılaştırır: hata düzeltilmeden ya da geri alınmadan sonraki build'ler de kırmızı kalır.

| Ne yapılır | Ne olur | Yakalayan |
|---|---|---|
| Bir unit test metodu silinir | Testler geçer, AI Agent Test kalır, deploy yapılmaz | K4. Kalan kodun kapsamı düştüyse K3, metodun unit testi kalmadıysa K5 de |
| Bir service sınıfına testsiz metot eklenir | AI Agent Test kalır | K1 (hiç çalışmıyor), K2 (yeni kod testsiz), K5 (unit testi yok) |
| Bir controller'a testsiz uç eklenir | AI Agent Test kalır | K1, K2 |
| `deploy.sh`'deki smoke testte beklenen `401` başka bir değere çevrilir | Testler ve ajan geçer, Deploy kalır, önceki sürüme dönülür; açıklama `ROLLBACK: …` | Smoke test ve rollback |

Smoke test senaryosundan sonra değişikliği geri alın.

## Bilinen sınırlamalar

- Jenkins `docker.sock`'a erişir; bu ana makinede root yetkisine eşdeğerdir. Pipeline'ı değiştirebilen (`main`'e
  push edebilen) kişiler güvenilir olmalıdır. Jenkins yalnızca `127.0.0.1`'e bağlıdır.
- Rollback yalnızca imajları geri alır, şemayı geri almaz. Bu yüzden migration'lar geriye uyumlu olmalıdır
  (bkz. [Veritabanı şeması](#veritabanı-şeması-flyway)).
- Deploy sırasında kısa kesinti olur.
- Yerel kurulum HTTP'dir. E-postalar gerçek adreslere gitmez, Mailpit'e düşer.
- Çıkış token'ı sunucuda iptal etmez; tarayıcıdaki çerez silinir (bkz. [Oturum çerezi ve CSRF](#oturum-çerezi-ve-csrf)).
  HttpOnly çerez token'ın çalınmasını önler, ama XSS ile sayfa içinden kullanıcının adına istek atılmasını önlemez.
- Hatalı giriş sınırı e-posta başınadır: başkasının adresini bilen biri o hesabı geçici olarak kilitleyebilir,
  çok sayıda adrese birer deneme yapan saldırı ise bu sınıra takılmaz (IP başına sınır yoktur).
- `frontend/src/pages/TeamPermissions.test.tsx` içindeki 6 test `skip` durumundadır. Takım rol yetkileri E2E ve
  backend testleriyle sınanır.
- Frontend kapsamı backend'e göre düşüktür; bazı sayfaların (ör. kayıt, davetler) frontend testi yoktur.
- Ajanın kendi testleri pipeline'da koşulmaz.
- LLM senaryoları yanlış beklenti üretebilir; bu yüzden yalnızca uyarıdır. Ücretsiz Gemini katmanında gönderilen
  kaynak kod parçaları Google tarafından ürün geliştirmede kullanılabilir.
