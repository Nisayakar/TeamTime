# AI test ajani

Test edilmemis kodu bulur. Tespit tamamen deterministiktir (JaCoCo, vitest coverage, git, kaynak ayristirma);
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

`GEMINI_API_KEY` varsa Gemini (varsayilan `gemini-3.8-flash`, yogunsa `gemini-3.6-flash`; `GEMINI_MODEL` ile tek model secilir), olmazsa Ollama
(`OLLAMA_URL`, `OLLAMA_MODEL`), o da olmazsa LLM'siz rapor. Yalnizca ilgili metotlarin kaynak kodu gonderilir;
ayar dosyalari gonderilmez. Ucretsiz Gemini katmaninda gonderilen icerik Google tarafindan urun gelistirmede
kullanilabilir. En fazla 4 cagri yapilir (40 metot).
