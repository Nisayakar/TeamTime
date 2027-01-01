# AI test ajani

Dort is yapar: test edilmemis kodu bulur, calisan E2E ortamina kesif testleri atar, LLM'e eksik testleri
yazdirip calistirir ve basarisiz testleri/logu degerlendirir. Kapsam tespiti ve pipeline karari tamamen
deterministiktir (JaCoCo, vitest coverage, git, kaynak ayristirma); LLM risk yorumu, senaryo onerisi ve test
kodu yazar, karara katilmaz.

## Calistirma

```bash
bash ai-agent/run.sh                  # unit + integration + frontend kapsami, sonra ajan
bash ai-agent/run.sh unit             # hizli: yalnizca unit testleri; service/security degerlendirilir
bash ai-agent/run.sh ajan --llm-yok   # yalnizca ajan, mevcut raporlarla
bash ai-agent/run.sh uret             # LLM ile test uretimi (Docker + GEMINI_API_KEY); testler ekrana yazilir
bash ai-agent/run.sh onayla           # uretilen testleri tek tek gosterir; onaylananlar projeye kopyalanir
```

Gerekenler: JDK 21, Maven, Node, git. Integration testleri icin `docker compose up -d db`
(ayri `teamtime_agent_test` veritabani kullanilir).

Secenekler: `--karsilastir <ref>` (varsayilan `HEAD~1`; ref bulunamazsa yine `HEAD~1`), `--kati`, `--kurallar K1,K4`, `--llm-yok`,
`--onceki <ozet.json>`, `--cikti <klasor>`.

Ajanin kendi testleri: `mvn -f ai-agent/pom.xml test` (pipeline'da kosulmaz; model ve konteyner sahtedir).

Cikti: `ai-agent/target/rapor/` altinda `rapor.md`, `rapor.html`, `ozet.json`.

## Pipeline'da: "AI Agent Test" asamasi

Jenkins (`Jenkinsfile`) ve GitHub Actions (`.github/workflows/ci.yml`) E2E testlerinden sonra `ci.sh` ile
ajani `--kati` modunda calistirir. K1-K6'dan biri kalirsa pipeline kirmizi olur ve Deploy asamasi calismaz. Testler yeniden kosulmaz.

| Adim | Komut | Girdi |
|---|---|---|
| 1/3 kesif (K6) | `bash ai-agent/ci.sh kesif` | ayaktaki E2E ortami (Actions'ta E2E isinin icinde) |
| 2/3 kapi (K1-K6) | `bash ai-agent/ci.sh karar` | `backend/target/jacoco-unit.exec` (Unit), `backend/target/jacoco.exec` (Integration), `backend/target/classes`, `frontend/coverage/` (Unit) |
| 3/3 LLM ile test uretimi | `bash ai-agent/ci.sh uret` | `backend/target/classes`, `jacoco*.exec`, kaynak kod; Docker. Sonucu degistirmez. Actions'ta yalnizca main'e push'ta |
| Test onerisi PR'i (yalnizca Actions) | `bash ai-agent/ci.sh pr` | 3/3'un aday testleri; ayri "Test Önerisi PR" isi |
| hata analizi | `bash ai-agent/ci.sh hata` | yalnizca pipeline basarisizsa; sonucu degistirmez |

Karsilastirma tabani:

- **K2 ve K4:** son basarili build'in commit'i (`TABAN_COMMIT`); tek push'taki butun commit'ler denetlenir.
  Jenkins: `GIT_PREVIOUS_SUCCESSFUL_COMMIT`. Actions: main'deki son basarili kosunun commit'i (PR'da hedef dalin
  ucu; kosu yoksa `github.event.before`). Bulunamazsa `HEAD~1`.
- **K3:** ayni build'in `ozet.json`'u (`ONCEKI_OZET`). Yoksa (ilk build) K3 atlanir ve raporda yazar.

LLM karara katilmaz. `GEMINI_API_KEY` yoksa ajan LLM'siz calisir; LLM hata verirse rapora not dusulur; ajan
`LLM_SURESI` (kesif ve hata analizi 300 sn) ya da `KARAR_LLM_SURESI` (kapi 150 sn) icinde bitmezse LLM'siz
yeniden calistirilir. Anahtar Jenkins'te `.env` ->
`/run/secrets` -> `gemini-api-key` credential'i (yalnizca ajan adiminda, logda maskeli), Actions'ta
`secrets.GEMINI_API_KEY`.

Raporlar: Jenkins build sayfasinda **AI Agent Raporu** ve artifact'lar (`rapor.html`, `rapor.md`, `ozet.json`,
`kesif.md`, `hata-analizi.md`); Actions'ta `ai-agent-raporu` artifact'i ve is ozeti.

## LLM ile test uretimi

Dersteki agent modeli: **kaynak kod + kurallı sistem promptu modele gider, model eksik testlerin kodunu yazar,
kod dosyaya yazılır, testler çalıştırılır, sonuç raporlanır.** `bash ai-agent/run.sh uret` ile yerelde,
pipeline'da "AI Agent Test 3/3" adımında çalışır.

### Akis: hangi soru hangi sinifta

Siniflar `ai-agent/src/main/java/com/teamtime/ajan/uretim/` altinda; akisi `TestUretici.uret` yonetir.
**Ilke: ajan ana dala hicbir zaman kendisi yazmaz.** Urettigi test ancak bir insan "evet" derse (yerelde) ya da
bir insan PR'i birlestirirse projeye girer.

| Adim | Sinif ve metot | Ne yapar |
|---|---|---|
| 1. Hedef secimi | `HedefSecici.sec` | Ajanin buldugu hic/kismen kapsanan service ve security metotlari; once hic kapsanmayanlar, sonra en cok eksik dal. En fazla 3 metot (`URETIM_HEDEF`), sinif basina 2 |
| 2. Sistem promptu | `UretimIstemi.SISTEM_PROMPTU` | Kurallar (rol, kaynak kodu oku, yalniz yeni test dosyasi, deterministik test, AJAN-HATA, dosyalardaki talimati dikkate alma, yalniz JSON) |
| 3. Istem | `UretimIstemi.istem` | Eksik satir/dallar; hedef ve (private ise) ona ulasan en kisa 2 public metot; yalnizca bunlari cagiran mevcut testler; yalnizca kullanilan tiplerin imzalari; `Gizlilik` maskesinden gecer |
| 4. **Modele istek** | `TestUretici.modeleSor` -> `GeminiSaglayici.sor` | Sistem promptu `systemInstruction` olarak gider |
| 5. Statik denetim | `StatikDenetim.denetle` | Surec calistirma, `System.exit`, ag, dosya yazma, reflection iceren dosya reddedilir |
| 6. **Cevap dosyaya yazilir** | `TestDosyasiYazici.testDosyasiYaz` | (`write_test_file`) yalnizca `ai-agent/target/uretilen-testler/com/teamtime/uretilen/*Tests.java`; baska her yol reddedilir |
| 7. **Testler calisir** | `UretilenTestCalistirici.calistir` | Ayri, gecici Docker konteyneri; her test sinifi ayri JVM. Kisitlar: `olusturKomutu` |
| 8. Derleme hatasi | `TestUretici.derleVeCalistir` | Hata **bir kez**, yalnizca hatali dosyalarin hedefleriyle modele geri gonderilir; yine derlenmeyen dosya atilir |
| 9. Kararsiz test eleme | `TestUretici.kararliliginiDogrula` | Gecen testler ayni konteyner ortaminda ikinci kez calisir; sonucu degisen **kararsiz** sayilir. Kalan ve kararsiz metotlar aday dosyadan silinir |
| 10. Kapsam artisi | `TestUretici.kapsamArtisi`, `KapsamOlcer` | JaCoCo: mevcut veri + yalnizca **iki kosuda da gecen** testler; hedef metot ve dosya bazinda |
| 11. Rapor ve adaylar | `rapor/UretimRaporu.yaz`, `AdayListesi` | `rapor.md`/`rapor.html`, Actions is ozeti; kapsami artiran dosyalar `ai-agent/target/uretim-adaylari/` |
| 12. **Insan onayi** | `Onay.sor` / `Onay.prHazirla` | Yerelde dosya dosya sorar; Actions'ta PR acar. Paket `com.teamtime.unit` olur, var olan dosyanin uzerine yazilmaz |

Her test **gecti / kaldi / kararsiz / AJAN-HATA** olarak raporlanir. `@Disabled("AJAN-HATA: ...")` modelin hata
suphesidir: test calistirilmaz, gerekcesi raporda "olasi hatalar" altinda (PR'da ayri baslikta) cikar.
Uretilen dosyalar Jenkins build artifact'i ve Actions'ta `ai-agent-uretilen-testler` olarak arsivlenir.

Son gercek Gemini kosusundan ornek: 3 hedef, model `gemini-3.8-flash` (istem 36.260 karakter, 2 istek, 174 sn).
3 dosyadan biri derlendi, biri duzeltme turunda derlendi, biri yine derlenmeyip atildi; 4 test iki kosuda da gecti.
`TaskService#convertToResponse` dal 6/8 -> 8/8, service+security toplam dal 800 -> 802. Kapsami artirmayan dosya
(`UserServiceUretilenTests`) onaya sunulmadi.

### Onay akisi

**Yerelde:** `bash ai-agent/run.sh uret`, sonra `bash ai-agent/run.sh onayla`. Aday testler listelenir; her dosya
icerigi ve kapsam artisiyla gosterilip `evet/hayir` sorulur (yalnizca `evet` ya da `e` kopyalar). Onaylanan
dosya `backend/src/test/java/com/teamtime/unit/` altina yeni dosya olarak yazilir (ad doluysa
`...Uretilen2Tests`), ardindan yalnizca o testler `mvn test` ile bir kez calistirilir. Commit yapilmaz.

**Pull request (GitHub Actions):** main'e push'ta, "AI Agent Test" isi basariliysa ve aday test varsa
"Test Önerisi PR" isi calisir: adaylari `ai-agent/test-onerileri` dalina `github-actions[bot]` olarak commitler
ve main'e PR acar; PR aciksa ayni dali ve aciklamayi gunceller. Aciklamada hedef metotlar, model, kapsam artisi,
on kontrol ve calistirma sonuclari, AJAN-HATA olanlar ve "birlestirme karari insana aittir" notu vardir.

- Dal her seferinde guncel main'den yeniden kurulur; PR son uretimin onerisini gosterir, birlestirilmemis eski
  oneriler birikmez. Acik PR'in dalina elle commit atildiysa dala dokunulmaz, uyari yazilir.
- Yazma izni (`contents`, `pull-requests`) yalnizca bu istedir ve bu is uretilen kodu derlemez, calistirmaz.
  Jenkins'in GitHub'a yazma yetkisi yoktur.
- Depo ayari gerekir: Settings > Actions > General > **Allow GitHub Actions to create and approve pull
  requests**. Kapaliysa dal gonderilir, is uyari yazip gecer.
- `GITHUB_TOKEN` ile acilan PR'in `pull_request` kosulari onay bekler: PR sayfasinda **Approve workflows to
  run** ile baslatilir. O kosularda test uretimi atlanir.

### Sure ve boyut ayarlari

| Degisken | Varsayilan | Anlami ve gerekcesi |
|---|---|---|
| `URETIM_HEDEF` | `3` | Hedef metot. 5 hedefte istem 109.200 karakterdi; az hedef = kisa istem, kisa yanit |
| `URETIM_LLM_SURESI` | `150` sn | Tek Gemini isteginin zaman asimi. 90 sn'de varsayilan model yanit veremiyordu |
| `URETIM_SURESI` | `600` sn | Butun uretim. Bir istek en fazla "kalan - 120 sn" bekler; kalan pay derleme ve iki test kosusuna ayrilir. En kotu durumda iki model 150'ser sn harcasa bile duzeltme turuna 120 sn civari kalir |
| `URETIM_UST_SINIRI` | `URETIM_SURESI` + `180` sn | `ci.sh` sureci burada keser. Butce bittikten sonra da iki test kosusu (45'er sn + Docker) ve JaCoCo olcumu yapilabilsin |
| test kosusu / test basi | `90` / `20` sn | |

Jenkins'in build siniri 45 dakikadir; onceki basarili build'ler en fazla 16 dakika surdu, adimin ust siniri 13
dakikadir (780 sn).

Istem boyutu, ayni kod ve kapsam verisinde: eski 5 hedef 109.200 karakter; yeni 3 hedef 36.300 (ayni 3 hedefle
eski kod 81.800).

### Guvenlik

Modelin yazdigi kod guvenilmez sayilir ve ajanin ya da Jenkins'in surecinde hic calismaz (Jenkins
konteynerinde `docker.sock` vardir, o da ana makinede root demektir). Derleme ve calistirma ayri konteynerde:
`--network none`, `docker.sock` ve ortam degiskeni (anahtar) yok, `--cap-drop ALL`, `no-new-privileges`, root
olmayan kullanici, 768 MB / 2 CPU / surec siniri, kaynak `:ro`. Kaynak, ana makine yolu yerine gecici bir
volume'a kopyalanir (Jenkins'in calisma alani ana makinede bir yol degildir); konteyner ve volume kosudan
sonra silinir. Statik denetim ikinci bir katmandir, kara liste oldugu icin tek basina sinir sayilmaz.

### Karar neden buna bagli degil

Uretilen testlerin sonucu pipeline'i **dusurmez**; karari yine K1-K6 verir. Gerekce: cikti LLM'e bagli ve
deterministik degildir (ayni commit bir kosuda gecer, digerinde kalir), model yanlis beklenti yazabilir ya da
kota bitebilir. Boyle bir adim kapi olsaydi kodda hata yokken Deploy dururdu ve sonuc yeniden uretilemezdi.
Kalan ve AJAN-HATA isaretli testler raporda uyaridir; insan inceler. LLM yoksa, kota bitmisse ya da Docker
kullanilamiyorsa adim raporda "atlandi" notuyla gecer.

Bilinen sinirlar: PR'daki testler iki kosuda gecmis olsa da beklentinin **dogru** oldugu garanti degildir;
model mevcut (hatali) davranisi dogrulayan bir test yazabilir. Ucretsiz Gemini katmaninda guclu modelin gunluk kotasi dardir; yedek modele dusuldugunde
testlerin niteligi belirgin duser (statik denetimden reddedilen ya da kapsam artirmayan testler gorulebilir).
Yalnizca backend icin test uretilir.

## Kapsam dususu (K3)

Onceki kosuyla iki duzeyde karsilastirilir. Her ikisinde de ihlal icin yuzdenin dusmesi **ve kapsanmayan
sayisinin artmasi** gerekir.

| Duzey | Ne karsilastirilir | Tolerans |
|---|---|---|
| Metot (backend), dosya (frontend) | komut ve dal; toplam ve yalniz unit (frontend: satir ve fonksiyon) | yok |
| Toplam yuzdeler | tum siniflar, onemli paketler, unit, frontend | 1 puan |

- Testi silinip kodu kalan metotta kapsanmayan komut ya da dal sayisi artar: metot duzeyinde hemen yakalanir.
- Kod testleriyle birlikte kaldirilinca kapsanmayan sayisi artmaz, yalnizca oranlar kayar: ihlal degildir.
  Artik var olmayan (ya da yeni eklenen) metot ve dosyalar tek tek karsilastirilmaz; yeni kod K2'nin isidir.
- Tolerans yalnizca toplamlar icindir: tek tek karsilastirilmayan yerlerdeki (veri siniflari, kurucular)
  kucuk oynamalar pipeline'i durdurmasin.

Olcum ayni kodda kosudan kosuya degismiyor (iki unit ve iki integration kosusunda 1149 metodun sayaclari,
uc frontend kosusunda 65 dosya ayni); bu yuzden metot duzeyinde tolerans gerekmiyor.

## Bilerek silinen testler (K4)

`kabul-edilen-test-silmeleri.txt` dosyasina `test kimligi | gerekce` yazilir; kimlik K4 ihlalinde yazdigi
gibidir:

```
backend/src/test/java/com/teamtime/unit/OrnekServiceTests#ornekTest | Ozellik kaldirildi
frontend/src/pages/Ornek.test.tsx#dugme gorunur | Dugme tasarimdan cikarildi
```

Yalnizca o turda gercekten silinen ya da devre disi birakilan testler icin gecerlidir; raporda ayri bolumde
gorunur. Eslesmeyen satir uyari verir. Gerekce **yalnizca K4'u** kapatir: **kodu duran** bir metodun kapsami
dusuyorsa K3 (ve metodun unit testi kalmadiysa K5) yine uygulanir. Yani bir testi kaldirmak icin ayni kodu
calistiran baska bir test bulunmali ya da kod da kaldirilmalidir. Yeniden adlandirma da silme sayilir.

## Test acigi nasil yakalanir

| Durum | Yakalayan |
|---|---|
| Metot hicbir testle calismiyor | toplam JaCoCo raporu (K1) |
| Metot yalnizca integration testiyle calisiyor | ayri unit raporu (K5) |
| Unit test silindi, kapsam dustu | onceki `ozet.json` ile karsilastirma (K3) |
| Test silindi ama baska test ayni kodu calistiriyor | test kaynaklarinin git ile karsilastirilmasi (K4) |
| Yeni ya da degisen kod testsiz | git farki + satir kapsami (K2) |

Filtre kurallari: `kapsam/FiltreKurallari.java`. Kapi kurallari: `karar/KapiKurallari.java`.

## LLM

`GEMINI_API_KEY` varsa Gemini (varsayilan `gemini-3.8-flash`, yogunsa `gemini-3.6-flash`, o da olmazsa `gemini-3.5-flash-lite`; `GEMINI_MODEL` ile tek model secilir), olmazsa Ollama
(`OLLAMA_URL`, `OLLAMA_MODEL`), o da olmazsa LLM'siz rapor. Yalnizca ilgili metotlarin kaynak kodu gonderilir;
ayar dosyalari gonderilmez. Ucretsiz Gemini katmaninda gonderilen icerik Google tarafindan urun gelistirmede
kullanilabilir. Metot yorumu icin en fazla 4 istem gonderilir (40 metot). Raporda bu kosudaki toplam LLM
istegi (yeniden denemeler dahil) ve yanit veren model yazar. Test uretimi bunlarin disinda 1 istem (derleme
hatasi olursa 2) gonderir; hedef siniflarin ilgili kaynak parcalari ve ilgili mevcut testleri gider.

### Yerel model (Ollama)

[Ollama](https://ollama.com) kurulduktan sonra:

```bash
ollama pull qwen2.5-coder:7b
LLM_SAGLAYICI=ollama OLLAMA_MODEL=qwen2.5-coder:7b bash ai-agent/run.sh uret
```

| Degisken | Anlami | Varsayilan |
|---|---|---|
| `LLM_SAGLAYICI` | `ollama`: Gemini hic cagrilmaz (kota harcanmaz). Bossa Gemini -> Ollama -> LLM'siz | bos |
| `OLLAMA_URL` | Sunucu adresi | `http://localhost:11434` |
| `OLLAMA_MODEL` | Model adi | `llama3.2` |
| `OLLAMA_NUM_CTX` | Baglam penceresi (simge). Sigmayan istem gonderilmez, rapora not dusulur | `16384` |
| `OLLAMA_SURESI` | Istek zaman asimi (sn) | `300`; `run.sh` ve `LLM_SAGLAYICI=ollama` ile `600` |

Test uretiminde yerel modele daraltilmis istem gider (daha az hedef, kisa baglam; raporda yazar). 6 GB GPU'da
`qwen2.5-coder:7b` 16384 pencereyle bir kismi RAM'de calisir (toplam yaklasik 5,9 GB, yaklasik 9 simge/sn).
Kucuk model derlenmeyen test yazabilir; bu dosyalar atilir. Jenkins ve Actions'ta Ollama yoktur.

## Gereksinimler

`gereksinimler.json`, `docs/` altindaki vizyon/kapsam PDF'lerinden LLM ile bir kez uretilip gozden gecirilir ve commitlenir
(`durum`: `uygulandi` / `kapsam_disi`). Her kosuda testlerle eslestirilir (LLM varsa LLM, yoksa anahtar
kelime); raporda "Testi olmayan gereksinimler" ve "Planlanan, henuz uygulanmamis" bolumleri cikar.
Kapi kurali degildir.

LLM eslestirmesi `gereksinim-eslesmeleri.json` dosyasinda saklanir (gereksinim ve test listesinin hash'i ile);
ikisi de degismedikce LLM cagrilmaz. Dosyayi commitleyin; test ekleyip sildikten sonra yeniden uretilir.
Yeniden uretmek (elle duzeltmelerin uzerine yazar):

```bash
bash ai-agent/run.sh ajan --gereksinim-uret
```

## Kesif testleri (K6)

```bash
bash e2e/run.sh up
bash ai-agent/run.sh kesif          # --kati ile K6 ihlalinde cikis kodu 1
bash e2e/run.sh down
```

Adresler verilmezse `e2e/run.sh`'nin bu kopyada kurdugu ortamdan alinir; ortam ayakta degilse kesif
baslamaz. Baska adli bir ortam icin uc komutta da ayni `E2E_PROJE` verilir (bkz. `e2e/README.md`).

Yalnizca `localhost`, `127.0.0.1` ve `e2e-*` adreslerine istek atilir; asil uygulamanin portlari reddedilir.
Adresler `E2E_API_URL`, `MAILPIT_URL` (ya da `--api-url`, `--mailpit-url`), admin sifresi
`E2E_ADMIN_PASSWORD` ile verilir. Endpoint listesi ve erisim kurallari kaynak koddan okunur. Kontroller:
1 tokensiz 401, 2 admin uclari 403, 3 bozuk girdide 5xx yok, 4 IDOR, 5 kayitli/kayitsiz hesap ayirt
edilemez, 6 hassas alan yok (uyari; giris yanitinin govdesinde de token olmamali, token oturum cerezinden alinip
Bearer basligiyla kullanilir), 7 yanit suresi kayitli hesabi ele vermez (sifre sifirlama kodu isteme,
yeniden gonderme ve giris; grup basina 21 ayri hesapla olculen medyanlarin farki max(5 ms, %10) esigini asamaz;
medyanlar raporda gorunur), 8 performans butcesi (isinmadan sonra `/api/dashboard`, `/api/projects`,
`/api/tasks/my`, `/api/notifications`, `/api/teams` uclarina 10 es zamanli istemciyle toplam 300 GET; uc basina
p95 en fazla 500 ms ve 5xx orani %0). 1-5, 7 ve 8 ihlali K6'dir; LLM senaryolari yalnizca uyaridir.

Kontrol 8'de medyan, p95 (nearest-rank; tek yavas istek sonucu belirlemez) ve 5xx sayisi raporda ayri tablodadir.
p95 esigi en cok %25 asarsa butun yuk bir kez daha olculur ve o uc icin iki olcumden iyisi alinir; 5xx ve daha
buyuk asimlar tekrarlanmaz. Token bir kez alinir, `/api/login`'e yuk gonderilmez; 2xx ve 5xx disinda bir yanit
(or. 401) olcumu gecersiz sayar. Esikler `PERF_API_*` ortam degiskenleriyle degistirilir
([ana README](../README.md#performans-doğrulaması)).
Cikti: `rapor/kesif.md`, `kesif.json`; sonraki kapsam raporu da bu sonucu icerir.

Bilincli kabul edilen bulgular `kabul-edilen-riskler.txt` dosyasina `uc nokta | kontrol no | gerekce` olarak
yazilir (kontrol 6 satiri yalnizca e-posta uyarisini kabul eder, hassas alan ihlalini degil): K6'yi dusurmez, raporda ayri "kabul edilen riskler" bolumunde gorunur, artik tetiklenmeyen satir
uyari verir.

## Hata analizi

```bash
bash ai-agent/run.sh ajan --hata-analizi --rapor-klasoru backend/target/surefire-reports --log uygulama.log
```

`rapor/hata-analizi.md` yazilir. Gizli degerler ve e-postalar LLM'e gitmeden maskelenir; LLM yoksa yalnizca
basarisiz testlerin ozeti cikar. vitest icin: `npx vitest run --reporter=junit --outputFile=<dosya>.xml`.
Kesif ve hata analizinde LLM'e uc nokta listesi, DTO alanlari, ilgili kaynak parcasi ve log sonu gonderilir.
