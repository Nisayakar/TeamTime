# AI test ajani

Uc is yapar: test edilmemis kodu bulur, calisan E2E ortamina kesif testleri atar ve basarisiz testleri/logu
degerlendirir. Kapsam tespiti tamamen deterministiktir (JaCoCo, vitest coverage, git, kaynak ayristirma);
LLM yalnizca bulunan metotlar icin risk yorumu ve senaryo onerisi yazar.

## Calistirma

```bash
bash ai-agent/run.sh                  # unit + integration + frontend kapsami, sonra ajan
bash ai-agent/run.sh unit             # hizli: yalnizca unit testleri; service/security degerlendirilir
bash ai-agent/run.sh ajan --llm-yok   # yalnizca ajan, mevcut raporlarla
```

Gerekenler: JDK 21, Maven, Node, git. Integration testleri icin `docker compose up -d db`
(ayri `teamtime_agent_test` veritabani kullanilir).

Secenekler: `--karsilastir <ref>` (varsayilan `HEAD~1`), `--kati`, `--kurallar K1,K4`, `--llm-yok`,
`--onceki <ozet.json>`, `--cikti <klasor>`.

Cikti: `ai-agent/target/rapor/` altinda `rapor.md`, `rapor.html`, `ozet.json`.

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
istegi (yeniden denemeler dahil) ve yanit veren model yazar.

## Gereksinimler

`gereksinimler.json` vizyon/kapsam PDF'lerinden LLM ile bir kez uretilip gozden gecirilir ve commitlenir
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
edilemez, 6 hassas alan yok (uyari), 7 yanit suresi kayitli hesabi ele vermez (sifre sifirlama kodu isteme,
yeniden gonderme ve giris; grup basina 21 ayri hesapla olculen medyanlarin farki max(5 ms, %10) esigini asamaz;
medyanlar raporda gorunur). 1-5 ve 7 ihlali K6'dir; LLM senaryolari yalnizca uyaridir.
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
