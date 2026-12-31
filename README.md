# ⏱️ TeamTime - Project Management Platform

## 📌 Proje Hakkında

TeamTime, ekiplerin proje süreçlerini daha düzenli ve verimli şekilde yönetebilmesi amacıyla geliştirilmekte olan web tabanlı bir proje yönetim platformudur.

Uygulamanın temel amacı; ekiplerin projelerini oluşturabilmesi, görevlerini takip edebilmesi, proje ilerleyişlerini yönetebilmesi ve tüm çalışma süreçlerini tek bir platform üzerinden kontrol edebilmesini sağlamaktır.

Bu proje, Yazılım Mühendisliği staj süreci kapsamında geliştirilen full-stack bir uygulamadır.

---

# 🚀 Proje Amacı ve Kapsamı

Modern yazılım ekiplerinde proje yönetimi sırasında görev takibi, kullanıcı yönetimi ve ekip içi koordinasyon önemli bir süreçtir.

TeamTime ile aşağıdaki ihtiyaçların karşılanması hedeflenmektedir:

- Proje oluşturma ve yönetme
- Kullanıcı kayıt ve giriş işlemleri
- Projelere bağlı görev yönetimi
- Görev durumlarının takip edilmesi
- Ekip çalışmalarının merkezi bir sistem üzerinden yönetilmesi
- Kullanıcı bazlı çalışma alanlarının oluşturulması


---

# ✨ Temel Özellikler

## 👤 Kullanıcı Yönetimi

- Kullanıcı kayıt sistemi
- Kullanıcı giriş sistemi
- Kullanıcı bilgilerinin yönetilmesi
- Oturum kapatma (Logout)
- Kullanıcı bilgilerinin frontend tarafında saklanması


## 📁 Proje Yönetimi

Kullanıcıların projelerini yönetebilmesini sağlayan modül.

Desteklenen işlemler:

- Yeni proje oluşturma
- Projeleri listeleme
- Proje bilgilerini güncelleme
- Proje silme


## ✅ Görev Yönetimi

Projeler içerisinde görev takibi yapılmasını sağlayan modül.

Desteklenen işlemler:

- Projeye görev ekleme
- Görevleri listeleme
- Görev güncelleme
- Görev silme
- Görev durumlarını takip etme


Görev durumları:

- BEKLIYOR
- DEVAM_EDIYOR
- TAMAMLANDI


---

# 🔁 CI/CD Pipeline

Jenkins (`Jenkinsfile`) ana hattır; GitHub Actions (`.github/workflows/ci.yml`) aynı aşamaları yedek olarak koşar.
Sıra: Code Commit → Unit Test → Integration Test → E2E Test → AI Agent Test → Deploy.
Bir aşama başarısız olursa sonrakiler çalışmaz ve deploy yapılmaz.

| Aşama | Ne yapar |
|---|---|
| Code Commit (Checkout) | `main`'e push edilen commit alınır. Aynı commit için ikinci build test etmeden `NOT_BUILT` biter. |
| Build | Backend paketlenir, frontend derlenir. |
| Unit Test | Backend (JUnit) ve frontend (vitest) unit testleri; kapsam raporları. |
| Run | Bu koşuya özel E2E ortamı kurulur. |
| Integration Test | Ayrı test veritabanında integration testleri. |
| E2E Test | Selenium testleri. |
| AI Agent Test | Keşif testleri ve AI ajanının kapsam/test denetimi (`ai-agent/README.md`). |
| Deploy | Jenkins: bu makinedeki uygulama güncellenir. Actions: imajlar ghcr.io'ya yayınlanır. |

AI ajanı şu durumlarda pipeline'ı durdurur:

| Kural | Durum |
|---|---|
| K1 | Önemli paketlerde hiçbir testin çalıştırmadığı metot var |
| K2 | Son başarılı build'den beri eklenen ya da değişen kod test edilmemiş |
| K3 | Kalan bir metodun (frontend'de dosyanın) kapsamı son başarılı build'e göre düşmüş ya da toplam kapsam 1 puandan fazla gerilemiş |
| K4 | Test silinmiş ya da devre dışı bırakılmış ve gerekçesi yazılmamış (`ai-agent/kabul-edilen-test-silmeleri.txt`) |
| K5 | Service ya da security metodunun unit testi yok |
| K6 | Keşif testlerinde ihlal (yetkisiz erişim, IDOR, 5xx, hesap ayırt etme vb.) |

Kararı yalnızca bu kurallar verir; LLM (Gemini) yalnızca yorum ve öneri yazar, yoksa da pipeline çalışır.
Sonuçlar Jenkins build sayfasında (test sonuçları, kapsam, AI Agent Raporu) ve Actions iş özetinde görünür.

## Deploy (Jenkins)

Yalnızca `main`'de ve önceki tüm aşamalar başarılıysa çalışır; aynı commit için atlanan (`NOT_BUILT`) build deploy
yapmaz. `deploy/deploy.sh`, `docker-compose.yml`'deki **yalnızca backend ve frontend** servislerini (8085, 3000)
günceller; `db`, `mailpit`, `jenkins`, `ngrok` ve volume'lar (`db-data`, `uploads`) olduğu gibi kalır.

1. İmajlar commit SHA'sıyla etiketlenir: `teamtime-backend:<sha>`, `teamtime-frontend:<sha>`.
2. Çalışan imajlar `:onceki` olarak işaretlenir.
3. Önce backend (sağlıklı olana kadar beklenir), sonra frontend yeniden oluşturulur. Geçiş sırasında uygulama
   kısa süre (yaklaşık bir dakikaya kadar) yanıt vermeyebilir.
4. Sağlık kontrolü ve smoke test: sağlık ucu 200, giriş sayfası açılıyor, `/api/login` yanlış bilgiye 401 dönüyor,
   frontend ve backend yeni commit'i taşıyor.
5. Başarılıysa imajlar `:latest` olur (en yeni 3 SHA etiketi saklanır). Başarısızsa **rollback**: `:onceki`
   imajlarla eski sürüme dönülür, sağlık kontrolü yapılır ve build kırmızı olur.

Rollback yalnızca imajları geri alır. Veritabanı şeması geri alınmaz (`ddl-auto=update` yalnızca ekleme yapar);
sütun silen ya da anlam değiştiren bir değişiklikte bu yetmez.

**Hangi sürüm çalışıyor?**

- Jenkins build açıklaması: `Deploy: <sha>` ya da `ROLLBACK: <sha> basarisiz, calisan: <sha>`
- Frontend: http://localhost:3000/version.json
- Backend: `docker compose exec backend printenv APP_VERSION`

Elle `docker compose up -d --build` ile derlenen sürüm `yerel` görünür.

**Gizli değerler.** Kaynak yine kökteki `.env`'dir: compose bunları Jenkins'e secret (`/run/secrets`) olarak verir,
JCasC `deploy-*` credential'larını oluşturur ve Jenkinsfile bunları yalnızca Deploy adımında `withCredentials` ile
açar. Böylece değerler depoda ve Jenkins'in ortam değişkenlerinde durmaz, logda maskelenir ve deploy'un ihtiyacı
olmayan değerler (ngrok, webhook) bu adıma verilmez. Veritabanı kullanıcı adı gizli sayılmaz; integration
testlerinin kullandığı `TEST_DB_USERNAME`'den alınır. `.env` dosyasını Jenkins'e bağlamak her build adımına tüm
değerleri açardı. Bu, `docker.sock` yetkisine karşı bir koruma değildir (aşağıdaki güvenlik notu geçerlidir).
`.env`'de bir değer değişirse `docker compose up -d jenkins` gerekir. `ADMIN_*` satırları boş olabilir ama
dosyada bulunmalıdır.

## Deploy (GitHub Actions)

Actions bu makineye erişemez. `main`'e push'ta tüm işler geçerse `Deploy (imaj yayını)` işi
`ghcr.io/<sahip>/teamtime-backend` ve `teamtime-frontend` imajlarını commit SHA etiketiyle yayınlar. Yalnızca
`GITHUB_TOKEN` kullanır; pull request'te çalışmaz.


---

# 🏗️ Sistem Mimarisi

Uygulama modern katmanlı mimari yapısı kullanılarak geliştirilmiştir.



Frontend
|
|
React Application
|
|
REST API
|
|
Spring Boot Backend
|
|
Service Layer
|
|
Repository Layer
|
|
PostgreSQL Database



---

# 🛠️ Kullanılan Teknolojiler


## Frontend

- React
- TypeScript
- Vite
- React Router
- Fetch API
- LocalStorage


## Backend

- Java
- Spring Boot
- Spring Data JPA
- Hibernate
- REST API


## Database

- PostgreSQL


## Development Tools

- Docker
- Git
- GitHub
- Thunder Client
- IntelliJ IDEA
- Visual Studio Code


---

# 🔧 Backend Mimarisi


Backend tarafında katmanlı mimari kullanılmıştır.


## Controller Layer

API isteklerini karşılayan katmandır.

Görevleri:

- HTTP isteklerini almak
- Service katmanına yönlendirmek
- Response döndürmek


## Service Layer

Uygulamanın iş mantığının bulunduğu katmandır.

Görevleri:

- Veri kontrolleri
- İş kurallarının uygulanması
- Repository işlemlerinin yönetilmesi


## Repository Layer

Database işlemlerini gerçekleştiren katmandır.

Spring Data JPA kullanılarak geliştirilmiştir.


## Entity Layer

Veritabanındaki tabloların Java nesneleri ile temsil edilmesini sağlar.


## DTO Layer

Frontend ve backend arasındaki veri transferlerini düzenlemek amacıyla kullanılmıştır.


---

# 🌐 API Yapısı


## User API

### Kullanıcı Kaydı


POST /api/register


Yeni kullanıcı oluşturur.


### Kullanıcı Girişi


POST /api/login


Kullanıcı doğrulaması yapar.


---


## Project API


### Projeleri Listeleme


GET /api/projects



### Proje Oluşturma


POST /api/projects



### Proje Güncelleme


PUT /api/projects/{id}



### Proje Silme


DELETE /api/projects/{id}



---


## Task API


### Görev Oluşturma


POST /api/tasks/{projectId}



### Projeye Ait Görevleri Listeleme


GET /api/tasks/project/{projectId}



### Görev Güncelleme


PUT /api/tasks/{id}



### Görev Silme


DELETE /api/tasks/{id}



---

# 🗄️ Veritabanı Yapısı


Mevcut veritabanı modelleri:


## User

Kullanıcı bilgilerini tutar.

Alanlar:

- id
- name
- surname
- email
- password


## Project

Proje bilgilerini tutar.

Alanlar:

- id
- projectName
- description
- teamName
- startDate
- endDate


## Task

Projeye ait görevleri tutar.

Alanlar:

- id
- title
- description
- status
- project


İlişkiler:


Project 1 ---- N Task


Bir proje birden fazla göreve sahip olabilir.


---

# 📌 Geliştirme Süreci


## Tamamlanan Modüller

✅ React proje altyapısı  
✅ Kullanıcı kayıt sistemi  
✅ Kullanıcı giriş sistemi  
✅ Dashboard kullanıcı gösterimi  
✅ Logout işlemi  
✅ PostgreSQL bağlantısı  
✅ Project CRUD işlemleri  
✅ Task CRUD işlemleri  
✅ Project-Task ilişkisi  


---

# 🔮 Planlanan Geliştirmeler


Projeye ilerleyen süreçlerde aşağıdaki özelliklerin eklenmesi planlanmaktadır:


- Kullanıcı yetkilendirme sistemi
- JWT Authentication
- BCrypt ile şifre güvenliği
- Takım yönetimi
- Dosya paylaşımı
- Proje ilerleme takibi
- Dashboard ekranı
- Docker ile production ortamı
- Deployment işlemleri


---

# 📚 Öğrenilen Teknik Konular


Bu proje geliştirme sürecinde aşağıdaki konularda uygulamalı deneyim kazanılmıştır:


- React component yapısı
- React Router kullanımı
- State yönetimi
- REST API iletişimi
- Spring Boot mimarisi
- Entity ilişkileri
- Spring Data JPA
- PostgreSQL kullanımı
- Docker ile geliştirme ortamı hazırlama
- Git versiyon kontrol sistemi


---

# 👨‍💻 Geliştirici

Bu proje Yazılım Mühendisliği staj çalışması kapsamında geliştirilmiştir.


**Project Status:** 🚧 Under Development

**Version:** v0.1
