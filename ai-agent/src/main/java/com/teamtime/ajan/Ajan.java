package com.teamtime.ajan;

import com.teamtime.ajan.gereksinim.EslesmeOnbellegi;
import com.teamtime.ajan.llm.SayanTasima;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.teamtime.ajan.gereksinim.*;
import com.teamtime.ajan.git.GitFarki;
import com.teamtime.ajan.hata.HataAnalizi;
import com.teamtime.ajan.kesif.KesifCalistirici;
import com.teamtime.ajan.kesif.KesifSonucu;
import com.teamtime.ajan.kesif.PerformansButcesi;
import com.teamtime.ajan.rapor.EkBolumler;
import com.teamtime.ajan.kapsam.*;
import com.teamtime.ajan.karar.KapiGirdisi;
import com.teamtime.ajan.karar.KapiKurallari;
import com.teamtime.ajan.karar.Kural;
import com.teamtime.ajan.kaynak.JavaKaynakCozumleyici;
import com.teamtime.ajan.kaynak.KaynakMetot;
import com.teamtime.ajan.llm.*;
import com.teamtime.ajan.rapor.RaporVerisi;
import com.teamtime.ajan.rapor.RaporYazici;
import com.teamtime.ajan.rapor.UretimRaporu;
import com.teamtime.ajan.uretim.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Stream;

public final class Ajan {

    private static final String BACKEND_KAYNAK = "backend/src/main/java";
    private static final String UNIT_RAPORU = "backend/target/site/jacoco-unit/jacoco.xml";
    private static final String TOPLAM_RAPOR = "backend/target/site/jacoco/jacoco.xml";

    private final AjanAyarlari ayar;
    private final Map<String, String> ortam;
    private final SayanTasima tasima;
    private final List<String> uyarilar = new ArrayList<>();
    private final FiltreKurallari filtre = new FiltreKurallari();
    private final JavaKaynakCozumleyici cozumleyici = new JavaKaynakCozumleyici();
    private final List<LlmYorumlayici.Aday> adaylar = new ArrayList<>();
    private final Set<String> adayKimlikleri = new HashSet<>();

    public Ajan(AjanAyarlari ayar, Map<String, String> ortam, HttpTasima tasima) {
        this.ayar = ayar;
        this.ortam = ortam;
        this.tasima = new SayanTasima(tasima);
    }

    public static void main(String[] args) {
        try {
            AjanAyarlari ayar = AjanAyarlari.oku(args);
            Ajan ajan = new Ajan(ayar, System.getenv(), HttpTasima.gercek());
            System.exit(switch (ayar.mod()) {
                case KAPSAM -> ajan.calistir();
                case GEREKSINIM_URET -> ajan.gereksinimUret();
                case KESIF -> ajan.kesif();
                case HATA_ANALIZI -> ajan.hataAnalizi();
                case TEST_URET -> ajan.testUret();
                case ONAYLA -> ajan.onayla();
                case PR_HAZIRLA -> new Onay(ayar.kok()).prHazirla(System.out);
            });
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage() + "\n" + AjanAyarlari.KULLANIM);
            System.exit(2);
        } catch (IOException e) {
            System.err.println("Ajan calisamadi: " + e.getMessage());
            System.exit(2);
        }
    }

    public int calistir() throws IOException {
        uyarilar.addAll(ayar.notlar());
        Path kok = ayar.kok();
        List<KaynakMetot> kaynak = kaynakMetotlari();
        JacocoRaporu unit = rapor(UNIT_RAPORU, "Unit kapsam raporu");
        // Unit modunda "toplam" diye ayri bir olcum yoktur
        JacocoRaporu toplam = ayar.yalnizUnit() ? unit : rapor(TOPLAM_RAPOR, "Toplam kapsam raporu");
        if (ayar.yalnizUnit()) {
            uyarilar.add("Unit modu: integration testleri calistirilmadi; yalnizca service ve security "
                    + "paketleri degerlendirildi (controller/config bu kosuda denetlenmedi).");
        }
        KapsamEslestirici eslestirici = new KapsamEslestirici();
        List<MetotKapsami> kapsam = eslestirici.eslestir(kaynak, toplam);
        Map<KaynakMetot, MetotKapsami> unitKapsam = new IdentityHashMap<>();
        if (unit != null) {
            eslestirici.eslestir(kaynak, unit).forEach(k -> unitKapsam.put(k.metot(), k));
        }
        if (toplam != null && kapsam.stream().anyMatch(k -> k.durum() == Durum.BILINMIYOR
                && filtre.grup(k.metot()) == FiltreKurallari.Grup.ONEMLI)) {
            uyarilar.add("Raporda bazi onemli paketler hic yok (pom.xml 'includes' filtresi?). Tam rapor icin "
                    + "ai-agent/run.sh calistirin; bu paketler 'bilinmiyor' gorunur.");
        }

        GitFarki git = new GitFarki(kok);
        String referans = karsilastirmaNoktasi(git);
        boolean depo = git.gecerli(referans);

        Optional<FrontendKapsami> frontend = new FrontendKapsamOkuyucu().oku(kok.resolve("frontend/coverage"));
        if (frontend.isPresent()) {
            eskilikDenetimi(kok.resolve("frontend/coverage"), "frontend/src", "Frontend coverage");
        }

        // Degisen kod (aday listesinde ilk sirada)
        List<RaporVerisi.Degisen> degisen = null;
        if (depo) {
            degisen = new ArrayList<>(degisenBackend(git, referans, kapsam, unitKapsam, toplam));
            degisen.addAll(degisenFrontend(git, referans, frontend.orElse(null)));
        }

        List<RaporVerisi.Satir> hic = new ArrayList<>();
        List<RaporVerisi.Satir> kismen = new ArrayList<>();
        List<RaporVerisi.Satir> unitsiz = new ArrayList<>();
        List<RaporVerisi.Uc> uclar = new ArrayList<>();
        Map<String, RaporVerisi.Iz> izler = new TreeMap<>();
        for (MetotKapsami k : kapsam) {
            KaynakMetot m = k.metot();
            MetotKapsami u = unitKapsam.get(m);
            String unitDurumu = u == null ? "olculmedi" : u.durum().ad();
            m.endpointler().forEach(e -> uclar.add(
                    new RaporVerisi.Uc(e.httpMetodu(), e.yol(), m.kimlik(), k.durum().ad(), unitDurumu)));
            FiltreKurallari.Grup grup = filtre.grup(m);
            if (grup == FiltreKurallari.Grup.YOK_SAY || k.durum() == Durum.BILINMIYOR || kapsamDisi(m)) {
                continue;
            }
            // K3 izi listelerden genistir: onemli paketler disindaki metotlar da tek tek karsilastirilir
            izler.put(m.kimlik(), iz(k, u));
            if (grup != FiltreKurallari.Grup.ONEMLI) {
                continue;
            }
            RaporVerisi.Satir satir = new RaporVerisi.Satir(m.kimlik(), yer(m), k.durum().ad(), unitDurumu,
                    k.komut().yuzde());
            if (k.durum().testEdilmemis()) {
                hic.add(satir);
                aday(m, "hic kapsanmiyor");
            } else if (k.durum() == Durum.KISMEN) {
                kismen.add(satir);
            }
            if (!k.durum().testEdilmemis() && u != null && u.durum().testEdilmemis() && filtre.unitTestiBeklenir(m)) {
                unitsiz.add(satir);
            }
        }
        // Unit testi olmayanlar kota kalirsa yorumlanir
        for (MetotKapsami k : kapsam) {
            if (unitsiz.stream().anyMatch(s -> s.id().equals(k.metot().kimlik()))) {
                aday(k.metot(), "unit testi yok, yalnizca integration testiyle calisiyor");
            }
        }
        kismen.sort(Comparator.comparingDouble(RaporVerisi.Satir::komutYuzdesi));
        uclar.sort(Comparator.comparing(RaporVerisi.Uc::yol).thenComparing(RaporVerisi.Uc::http));

        List<TestEnvanteri.Degisiklik> testDegisiklikleri = null;
        if (depo) {
            testDegisiklikleri = new TestEnvanteri(kok, git)
                    .degisiklikler(new ArrayList<>(new LinkedHashSet<>(List.of(referans, "HEAD"))));
        }
        surefireDenetimi();

        // Gerekcesi yazilmis silmeler K4'u dusurmez, raporda ayri gorunur
        KabulEdilenSilmeler.Ayrim silmeler = null;
        if (testDegisiklikleri != null) {
            silmeler = KabulEdilenSilmeler.oku(kok).ayir(testDegisiklikleri);
            silmeler.uyarilar().forEach(uyarilar::add);
        }

        // Frontend'de metot yerine dosya karsilastirilir (satir ve fonksiyon sayaclari)
        frontend.ifPresent(f -> f.dosyalar().forEach(
                d -> izler.put(d.yol(), new RaporVerisi.Iz(d.satir(), d.fonksiyon(), null, null))));

        Map<String, Map<String, Sayac>> sayaclar = sayaclar(toplam, unit, frontend.orElse(null));
        Map<String, Map<String, Double>> yuzdeler = yuzdeler(sayaclar);
        List<String> gerileyen = gerileyenler(izler, sayaclar);
        if (gerileyen == null) {
            uyarilar.add("K3 atlandi: karsilastirilacak onceki kosu (ozet.json) yok.");
        }

        LlmYorumlayici.Sonuc llm = new LlmYorumlayici(saglayicilar(java.time.Duration.ofSeconds(60))).yorumla(adaylar);

        GereksinimEslestirici.Sonuc gereksinim = gereksinimler();
        KesifSonucu kesifSonucu = oncekiKesif();

        if (kesifSonucu != null) {
            kesifSonucu.kullanilmayanIstisnalar().forEach(s -> uyarilar.add(EkBolumler.eskiIstisna(s)));
        }
        // Bu kosudaki tum LLM cagrilari (yorum ve eslestirme) burada tamamlanmistir
        List<String> llmNotlari = new ArrayList<>(llm.notlar());
        llmNotlari.add(0, tasima.ozet());
        uyarilar.add(tasima.ozet() + "; yorum modeli: "
                + (llm.kullanilan().isEmpty() ? "yok" : String.join(", ", llm.kullanilan()))
                + (gereksinim == null ? "" : "; gereksinim eslestirme: " + gereksinim.yontem()));

        KapiKurallari kapi = new KapiKurallari();
        List<Kural> kurallar = kapi.degerlendir(new KapiGirdisi(
                toplam == null ? null : hic.stream().map(RaporVerisi.Satir::id).toList(),
                degisen == null || toplam == null ? null : degisen.stream().map(d -> d.id() + " - " + d.aciklama()).toList(),
                gerileyen,
                silmeler == null ? null
                        : silmeler.gerekcesiz().stream().map(d -> d.test() + " (" + d.tur() + ")").toList(),
                unit == null ? null : unitsiz.stream().map(RaporVerisi.Satir::id).toList(),
                kesifSonucu == null ? null : kesifSonucu.ihlaller()));

        RaporVerisi veri = new RaporVerisi(
                LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")),
                referans, uyarilar, yuzdeler, sayaclar, hic, kismen, unitsiz,
                degisen == null ? List.of() : degisen, uclar,
                silmeler == null ? List.of() : silmeler.gerekcesiz(),
                silmeler == null ? List.of() : silmeler.kabulEdilen(), gerileyen, frontendBolumu(frontend),
                new RaporVerisi.Llm(llm.kullanilan(), llmNotlari, llm.gonderilmeyen(), llm.yorumlar()),
                kurallar, izler, gereksinim, kesifSonucu);
        new RaporYazici().yaz(ayar.cikti(), veri);
        konsol(veri);

        int kod = kapi.cikisKodu(kurallar, ayar.kati(), ayar.kurallar());
        // Kati modda olcum yapilamamasi basari sayilmaz
        return ayar.kati() && toplam == null ? 1 : kod;
    }

    /** Verilen taban yoksa (ilk build, force push, sifir SHA) HEAD~1, o da yoksa HEAD. */
    private String karsilastirmaNoktasi(GitFarki git) {
        String istenen = ayar.karsilastirma().isBlank() ? "HEAD~1" : ayar.karsilastirma();
        if (git.gecerli(istenen)) {
            return istenen;
        }
        String yedek = git.gecerli("HEAD~1") ? "HEAD~1" : "HEAD";
        uyarilar.add("Git karsilastirma noktasi bulunamadi: " + istenen + " (" + yedek + " kullanildi)");
        return yedek;
    }

    int gereksinimUret() throws IOException {
        Map<String, String> belgeler = new LinkedHashMap<>();
        for (String ad : GereksinimUretici.BELGELER) {
            Path pdf = ayar.kok().resolve("docs").resolve(ad);
            if (Files.isRegularFile(pdf)) {
                belgeler.put(ad, GereksinimUretici.pdfMetni(pdf));
            } else {
                System.out.println("UYARI: belge yok: " + ad);
            }
        }
        if (belgeler.isEmpty()) {
            throw new IOException("Gereksinim belgesi bulunamadi.");
        }
        LlmZinciri llm = new LlmZinciri(saglayicilar(UZUN_ISTEK));
        Optional<List<Gereksinim>> liste = new GereksinimUretici()
                .uret(belgeler, KodEnvanteri.cikar(ayar.kok()), llm);
        llm.notlar().forEach(n -> System.out.println("LLM notu: " + n));
        if (liste.isEmpty() || liste.get().isEmpty()) {
            System.err.println("Gereksinimler uretilemedi (LLM yok); mevcut dosya degistirilmedi.");
            return 2;
        }
        Path dosya = ayar.kok().resolve(GereksinimDosyasi.YOL);
        GereksinimDosyasi.yaz(dosya, liste.get(), String.join(", ", llm.kullanilan()));
        System.out.println(liste.get().size() + " gereksinim yazildi: " + dosya + " (commitlemeden once gozden gecirin)");
        return 0;
    }

    private GereksinimEslestirici.Sonuc gereksinimler() throws IOException {
        Path dosya = ayar.kok().resolve(GereksinimDosyasi.YOL);
        if (!Files.isRegularFile(dosya)) {
            return null;
        }
        // Bilgi amacli bir bolum: pipeline'i dakikalarca bekletmesin (yanit yoksa anahtar kelimeyle eslestirilir)
        LlmZinciri llm = new LlmZinciri(saglayicilar(java.time.Duration.ofSeconds(90)));
        GereksinimEslestirici.Sonuc sonuc = new GereksinimEslestirici()
                .eslestir(GereksinimDosyasi.oku(dosya), TestListesi.topla(ayar.kok()), llm,
                        new EslesmeOnbellegi(ayar.kok().resolve(EslesmeOnbellegi.YOL)));
        llm.notlar().forEach(n -> uyarilar.add("Gereksinim eslestirme: " + n));
        return sonuc;
    }

    private KesifSonucu oncekiKesif() throws IOException {
        Path dosya = ayar.cikti().resolve("kesif.json");
        if (!Files.isRegularFile(dosya)) {
            return null;
        }
        eskilikDenetimi(dosya, "backend/src/main", "Kesif sonucu");
        return new ObjectMapper().readValue(dosya.toFile(), KesifSonucu.class);
    }

    int kesif() throws IOException {
        KesifCalistirici.Hedef hedef = new KesifCalistirici.Hedef(
                ayar.apiAdresi() != null ? ayar.apiAdresi() : dolu("E2E_API_URL", "http://localhost:3100/api"),
                ayar.mailpitAdresi() != null ? ayar.mailpitAdresi() : dolu("MAILPIT_URL", "http://localhost:8026"),
                dolu("E2E_ADMIN_EMAIL", "e2e-admin@teamtime.local"), ortam.get("E2E_ADMIN_PASSWORD"));
        // Onceki kosunun sonucu, bu kosu yarida kalirsa gecerli sanilmasin
        Files.deleteIfExists(ayar.cikti().resolve("kesif.json"));
        // Senaryolar yalnizca uyaridir; yanit vermeyen model asamayi (ci.sh LLM_SURESI) asacak kadar bekletmesin
        LlmZinciri llm = new LlmZinciri(saglayicilar(java.time.Duration.ofSeconds(75)));
        KesifSonucu sonuc = new KesifCalistirici(hedef, tasima, Gizlilik.topla(ortam, ayar.kok()), llm,
                PerformansButcesi.Ayarlar.oku(ortam))
                .calistir(ayar.kok());
        sonuc.notlar().add(tasima.ozet() + "; yanit veren model: "
                + (llm.kullanilan().isEmpty() ? "yok" : String.join(", ", llm.kullanilan())));
        Files.createDirectories(ayar.cikti());
        new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT)
                .writeValue(ayar.cikti().resolve("kesif.json").toFile(), sonuc);
        EkBolumler.kesifRaporu(ayar.cikti().resolve("kesif.md"), sonuc);

        System.out.println("=== Kesif testleri (" + sonuc.hedef() + ") ===");
        sonuc.notlar().forEach(n -> System.out.println("Not: " + n));
        sonuc.kontroller().forEach(k -> {
            System.out.println("Kontrol " + k.no() + " " + k.ad() + ": gecen " + k.gecen() + ", kalan " + k.kalan().size());
            k.kalan().forEach(b -> System.out.println("  - " + b.istek() + " -> " + b.gercek()));
        });
        sonuc.sureler().forEach(s -> System.out.println("Sure " + s.uc() + ": medyan kayitli " + s.kayitliMs()
                + " ms, kayitsiz " + s.kayitsizMs() + " ms (esik " + s.esikMs() + " ms, " + s.ornek() + " ornek)"));
        sonuc.performans().forEach(p -> System.out.println("Performans " + p.uc() + ": " + p.istek()
                + " istek, medyan " + p.medyanMs() + " ms, p95 " + p.p95Ms() + " ms, 5xx " + p.hata()
                + (p.ilkP95Ms() == null ? "" : " (tekrarlandi, ilk p95 " + p.ilkP95Ms() + " ms)")));
        System.out.println("Uyarilar: " + sonuc.uyarilar().size());
        System.out.println("Kabul edilen riskler: " + sonuc.kabulEdilen().size());
        sonuc.kabulEdilen().forEach(r -> System.out.println("  - kontrol " + r.kontrol() + " " + r.uc()));
        sonuc.kullanilmayanIstisnalar().forEach(s -> System.out.println(EkBolumler.eskiIstisna(s)));
        System.out.println("LLM senaryosu: " + sonuc.senaryolar().size() + ", beklentiyle uyusmayan: "
                + sonuc.senaryolar().stream().filter(s -> !s.uyumlu()).count());
        KapiKurallari kapi = new KapiKurallari();
        Kural k6 = kapi.kesif(sonuc.ihlaller());
        System.out.println(k6.kod() + " " + k6.sonuc() + " (" + k6.ihlaller().size() + ") " + k6.aciklama());
        System.out.println("Rapor: " + ayar.cikti().resolve("kesif.md"));
        return kapi.cikisKodu(List.of(k6), ayar.kati(), ayar.kurallar());
    }

    int hataAnalizi() throws IOException {
        Gizlilik gizlilik = Gizlilik.topla(ortam, ayar.kok());
        HataAnalizi.Sonuc sonuc = new HataAnalizi(ayar.kok(), gizlilik).calistir(ayar.raporKlasorleri(), ayar.log(),
                new LlmZinciri(saglayicilar(UZUN_ISTEK)));
        Path dosya = ayar.cikti().resolve("hata-analizi.md");
        EkBolumler.hataRaporu(dosya, sonuc, gizlilik);
        System.out.println("Basarisiz test: " + sonuc.testler().basarisiz().size() + " / " + sonuc.testler().test());
        sonuc.notlar().forEach(n -> System.out.println("Not: " + n));
        System.out.println("Rapor: " + dosya);
        return 0;
    }

    int onayla() throws IOException {
        new Onay(ayar.kok()).sor(new java.io.BufferedReader(
                new java.io.InputStreamReader(System.in, StandardCharsets.UTF_8)), System.out);
        return 0;
    }

    /** LLM ile test uretimi. Sonuc yalnizca raporlanir: cikis kodu her zaman 0. */
    int testUret() throws IOException {
        Gizlilik gizlilik = Gizlilik.topla(ortam, ayar.kok());
        SureButcesi butce = new SureButcesi(java.time.Duration.ofSeconds(sayi("URETIM_SURESI", 600)));
        java.time.Duration istekSuresi = java.time.Duration.ofSeconds(sayi("URETIM_LLM_SURESI", 150));
        LlmZinciri llm = new LlmZinciri(saglayicilar(() -> butce.istek(istekSuresi)));
        TestKutusu kutu = new UretilenTestCalistirici(ayar.kok(), ayar.sinifYolu(),
                dolu("URETIM_IMAJI", UretilenTestCalistirici.VARSAYILAN_IMAJ),
                dolu("URETIM_KIMLIK", "yerel-" + ProcessHandle.current().pid()));
        UretimSonucu s;
        if (ayar.llmKapali()) {
            new TestDosyasiYazici(ayar.kok()).temizle();
            s = new UretimSonucu("LLM yok (GEMINI_API_KEY ve OLLAMA_URL verilmemis ya da --llm-yok)", List.of(),
                    List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), 0, List.of());
        } else {
            try {
                s = new TestUretici(ayar.kok(), llm, kutu, KapsamOlcer.jacocoCli(ayar.kok()), gizlilik,
                        sayi("URETIM_HEDEF", 3), butce)
                        .uret(kaynakMetotlari());
            } catch (IOException e) {
                // Rapor yine yazilsin: adimin neden sonuc vermedigi gorunsun
                s = new UretimSonucu("adim tamamlanamadi: " + gizlilik.maskele(e.getMessage()), List.of(),
                        List.of(), List.of(), List.of(), List.of(), llm.kullanilan(), llm.notlar(), 0,
                        List.of());
            }
        }
        UretimRaporu.yaz(ayar.cikti(), s, tasima.ozet());
        uretimKonsolu(s);
        return 0;
    }

    private void uretimKonsolu(UretimSonucu s) throws IOException {
        Path klasor = new TestDosyasiYazici(ayar.kok()).klasor();
        if (ayar.ekranaYaz()) {
            for (UretimSonucu.Dosya d : s.dosyalar()) {
                Path p = klasor.resolve(d.yol());
                if (!d.durum().equals("reddedildi") && Files.isRegularFile(p)) {
                    System.out.println("\n----- " + d.yol() + " -----");
                    System.out.println(Files.readString(p, StandardCharsets.UTF_8));
                }
            }
        }
        if (s.atlanmaNedeni() != null) {
            System.out.println("Test uretimi ATLANDI: " + s.atlanmaNedeni());
        }
        s.hedefler().forEach(h -> System.out.println("Hedef: " + h.kimlik() + " (" + h.kapsam().durum().ad() + ")"));
        System.out.println("Model: " + (s.modeller().isEmpty() ? "yok" : String.join(", ", s.modeller()))
                + "; " + tasima.ozet());
        s.notlar().forEach(n -> System.out.println("Not: " + n));
        s.dosyalar().forEach(d -> System.out.println("Dosya " + d.yol() + ": " + d.durum()
                + (d.aciklama().isEmpty() ? "" : " - " + d.aciklama())));
        s.testler().forEach(t -> System.out.println("  [" + t.sonuc().ad() + "] "
                + t.sinif().substring(t.sinif().lastIndexOf('.') + 1) + "#" + t.metot()
                + (t.mesaj().isEmpty() ? "" : " - " + t.mesaj())));
        if (s.atlanmaNedeni() == null) {
            System.out.println("Sonuc: " + s.testOzeti());
        }
        s.hedefKapsami().forEach(a -> System.out.println("Kapsam " + a.ad() + ": dal " + a.dalOnce() + " -> "
                + a.dalSonra() + ", komut " + a.komutOnce() + " -> " + a.komutSonra()));
        s.toplamKapsam().forEach(a -> System.out.println("Toplam (service+security, " + a.ad() + "): dal "
                + a.dalOnce() + " -> " + a.dalSonra() + ", komut " + a.komutOnce() + " -> " + a.komutSonra()));
        System.out.println("Sure: " + s.sureSaniye() + " sn. Rapor: " + ayar.cikti()
                + ". Uretilen testler: " + klasor);
    }

    private int sayi(String ad, int varsayilan) {
        String deger = dolu(ad, "");
        return deger.matches("\\d{1,5}") ? Integer.parseInt(deger) : varsayilan;
    }

    private boolean kapsamDisi(KaynakMetot m) {
        return ayar.yalnizUnit() && !filtre.unitTestiBeklenir(m);
    }

    private List<KaynakMetot> kaynakMetotlari() throws IOException {
        List<KaynakMetot> sonuc = new ArrayList<>();
        try (Stream<Path> akis = Files.walk(ayar.kok().resolve(BACKEND_KAYNAK))) {
            for (Path p : akis.filter(p -> p.toString().endsWith(".java")).sorted().toList()) {
                String goreli = ayar.kok().relativize(p).toString().replace('\\', '/');
                sonuc.addAll(cozumleyici.metotlar(goreli, Files.readString(p, StandardCharsets.UTF_8)));
            }
        }
        return sonuc;
    }

    private JacocoRaporu rapor(String yol, String ad) throws IOException {
        Path dosya = ayar.kok().resolve(yol);
        if (!Files.isRegularFile(dosya)) {
            uyarilar.add(ad + " yok: " + yol + " (uretmek icin: ai-agent/run.sh)");
            return null;
        }
        eskilikDenetimi(dosya, "backend/src", ad);
        return new JacocoOkuyucu().oku(dosya);
    }

    /** Kaynak ya da test dosyasi rapordan yeniyse (silme klasor tarihini degistirir) uyarir. */
    private void eskilikDenetimi(Path rapor, String klasor, String ad) throws IOException {
        FileTime raporZamani = Files.getLastModifiedTime(rapor);
        try (Stream<Path> akis = Files.walk(ayar.kok().resolve(klasor))) {
            boolean eski = akis.anyMatch(p -> {
                try {
                    return Files.getLastModifiedTime(p).compareTo(raporZamani) > 0;
                } catch (IOException e) {
                    return false;
                }
            });
            if (eski) {
                uyarilar.add(ad + " ESKI olabilir: " + klasor + " altinda rapordan sonra degisiklik var.");
            }
        }
    }

    private List<RaporVerisi.Degisen> degisenBackend(GitFarki git, String referans, List<MetotKapsami> kapsam,
                                                     Map<KaynakMetot, MetotKapsami> unitKapsam, JacocoRaporu toplam) {
        Map<String, Set<Integer>> fark = git.degisenSatirlar(referans, BACKEND_KAYNAK);
        Map<String, Set<String>> eskiImzalar = new HashMap<>();
        List<RaporVerisi.Degisen> sonuc = new ArrayList<>();
        for (MetotKapsami k : kapsam) {
            KaynakMetot m = k.metot();
            Set<Integer> satirlar = fark.get(m.dosya());
            if (satirlar == null || filtre.grup(m) == FiltreKurallari.Grup.YOK_SAY || kapsamDisi(m)) {
                continue;
            }
            List<Integer> degisenler = satirlar.stream()
                    .filter(s -> s >= m.baslangicSatiri() && s <= m.bitisSatiri()).toList();
            if (degisenler.isEmpty()) {
                continue;
            }
            Set<String> eski = eskiImzalar.computeIfAbsent(m.dosya(), d -> git.icerik(referans, d)
                    .map(i -> cozumleyici.metotlar(d, i).stream().map(KaynakMetot::kimlik).collect(
                            java.util.stream.Collectors.toSet()))
                    .orElse(Set.of()));
            String aciklama = null;
            if (k.durum().testEdilmemis()) {
                aciklama = k.durum() == Durum.HIC ? "metot hic calistirilmiyor" : "metot kapsam raporunda yok";
            } else if (toplam != null) {
                String anahtar = m.paket().replace('.', '/') + "/"
                        + m.dosya().substring(m.dosya().lastIndexOf('/') + 1);
                Map<Integer, JacocoRaporu.Satir> sayaclar = toplam.satirlar().getOrDefault(anahtar, Map.of());
                List<Integer> calismayan = degisenler.stream()
                        .filter(s -> sayaclar.containsKey(s) && sayaclar.get(s).hicCalismadi()).toList();
                if (!calismayan.isEmpty()) {
                    aciklama = "degisen satirlar calistirilmiyor: " + calismayan;
                }
            }
            if (aciklama != null) {
                MetotKapsami u = unitKapsam.get(m);
                if (u != null && !u.durum().testEdilmemis()) {
                    aciklama += " (unit testi metodun bir kismini calistiriyor)";
                }
                String tur = eski.contains(m.kimlik()) ? "degismis" : "yeni";
                sonuc.add(new RaporVerisi.Degisen(m.kimlik(), yer(m), tur, aciklama));
                aday(m, tur + " kod, " + aciklama);
            }
        }
        return sonuc;
    }

    private List<RaporVerisi.Degisen> degisenFrontend(GitFarki git, String referans, FrontendKapsami frontend)
            throws IOException {
        Map<String, Set<Integer>> fark = git.degisenSatirlar(referans, "frontend/src");
        List<RaporVerisi.Degisen> sonuc = new ArrayList<>();
        for (var giris : fark.entrySet()) {
            String yol = giris.getKey();
            if (!yol.matches(".*\\.tsx?") || yol.matches(".*(\\.(test|spec)\\.tsx?|\\.d\\.ts)")
                    || yol.startsWith("frontend/src/test/") || !Files.exists(ayar.kok().resolve(yol))) {
                continue;
            }
            if (frontend == null) {
                uyarilar.add("Degisen frontend dosyasi denetlenemedi (coverage yok): " + yol);
                continue;
            }
            Optional<FrontendKapsami.Dosya> dosya = frontend.dosyalar().stream()
                    .filter(d -> d.yol().equals(yol)).findFirst();
            if (dosya.isEmpty()) {
                sonuc.add(new RaporVerisi.Degisen(yol, yol, "degismis", "dosya coverage raporunda yok"));
                continue;
            }
            List<Integer> calismayan = giris.getValue().stream()
                    .filter(dosya.get().hicCalismayanSatirlar()::contains).toList();
            if (calismayan.isEmpty()) {
                continue;
            }
            List<String> satirlar = Files.readAllLines(ayar.kok().resolve(yol), StandardCharsets.UTF_8);
            String id = yol + ":" + calismayan.get(0);
            sonuc.add(new RaporVerisi.Degisen(id, yol, "degismis",
                    "degisen satirlar calistirilmiyor: " + kisalt(calismayan)));
            int bas = Math.max(0, calismayan.get(0) - 6);
            int son = Math.min(satirlar.size(), calismayan.get(calismayan.size() - 1) + 5);
            adayEkle(id, "degisen ve test edilmeyen frontend kodu",
                    String.join("\n", satirlar.subList(bas, Math.min(son, bas + 80))));
        }
        return sonuc;
    }

    private static String kisalt(List<Integer> satirlar) {
        return satirlar.size() <= 12 ? satirlar.toString()
                : satirlar.subList(0, 12).toString().replace("]", ", ...] (" + satirlar.size() + " satir)");
    }

    private void aday(KaynakMetot m, String neden) {
        // LLM'e yalnizca ana kaynak kodundaki metot govdesi gider
        adayEkle(m.kimlik(), neden, m.govde());
    }

    private void adayEkle(String id, String neden, String kod) {
        if (adayKimlikleri.add(id)) {
            adaylar.add(new LlmYorumlayici.Aday(id, neden, kod));
        }
    }

    private static final java.time.Duration UZUN_ISTEK = java.time.Duration.ofMinutes(4);

    private List<LlmSaglayici> saglayicilar(java.time.Duration zamanAsimi) {
        return saglayicilar(() -> zamanAsimi);
    }

    private List<LlmSaglayici> saglayicilar(java.util.function.Supplier<java.time.Duration> zamanAsimi) {
        if (ayar.llmKapali()) {
            return List.of();
        }
        List<LlmSaglayici> sonuc = new ArrayList<>();
        // LLM_SAGLAYICI=ollama: Gemini hic cagrilmaz. Taninmayan deger de kota harcamasin
        String yalniz = dolu("LLM_SAGLAYICI", "");
        if (!yalniz.isEmpty() && !yalniz.equalsIgnoreCase("ollama")) {
            System.err.println("UYARI: taninmayan LLM_SAGLAYICI (yalnizca 'ollama'); LLM kullanilmiyor.");
            return sonuc;
        }
        String anahtar = ortam.getOrDefault("GEMINI_API_KEY", "");
        if (yalniz.isEmpty() && !anahtar.isBlank()) {
            String secilen = dolu("GEMINI_MODEL", "");
            for (String model : secilen.isEmpty()
                    ? List.of(GeminiSaglayici.VARSAYILAN_MODEL, GeminiSaglayici.YEDEK_MODEL,
                            GeminiSaglayici.HAFIF_MODEL) : List.of(secilen)) {
                sonuc.add(new GeminiSaglayici(anahtar, model, tasima, this::bekle, zamanAsimi));
            }
        }
        sonuc.add(new OllamaSaglayici(dolu("OLLAMA_URL", OllamaSaglayici.VARSAYILAN_ADRES),
                dolu("OLLAMA_MODEL", OllamaSaglayici.VARSAYILAN_MODEL), tasima, this::bekle,
                sayi("OLLAMA_NUM_CTX", OllamaSaglayici.VARSAYILAN_PENCERE),
                java.time.Duration.ofSeconds(
                        sayi("OLLAMA_SURESI", (int) OllamaSaglayici.VARSAYILAN_SURE.toSeconds()))));
        return sonuc;
    }

    private void bekle(java.time.Duration sure) {
        try {
            Thread.sleep(sure);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private String dolu(String ad, String varsayilan) {
        String deger = ortam.getOrDefault(ad, "");
        return deger.isBlank() ? varsayilan : deger.trim();
    }

    private void surefireDenetimi() throws IOException {
        Path klasor = ayar.kok().resolve("backend/target/surefire-reports");
        if (!Files.isDirectory(klasor)) {
            return;
        }
        int hata = 0;
        int atlanan = 0;
        try (Stream<Path> akis = Files.list(klasor)) {
            for (Path p : akis.filter(p -> p.getFileName().toString().matches("TEST-.*\\.xml")).toList()) {
                String bas = Files.readString(p, StandardCharsets.UTF_8);
                var m = java.util.regex.Pattern.compile("<testsuite [^>]*>").matcher(bas);
                if (m.find()) {
                    hata += nitelik(m.group(), "failures") + nitelik(m.group(), "errors");
                    atlanan += nitelik(m.group(), "skipped");
                }
            }
        }
        if (hata > 0 || atlanan > 0) {
            uyarilar.add("Backend testleri: " + hata + " basarisiz, " + atlanan + " atlanan.");
        }
    }

    private static int nitelik(String etiket, String ad) {
        var m = java.util.regex.Pattern.compile(" " + ad + "=\"(\\d+)\"").matcher(etiket);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    private static RaporVerisi.Iz iz(MetotKapsami k, MetotKapsami u) {
        return new RaporVerisi.Iz(komut(k), k.dal(), u == null ? null : komut(u), u == null ? null : u.dal());
    }

    /** Raporda olmayan metot "hic kapsanmiyor" sayilir (bos sayac %100 gorunurdu). */
    private static Sayac komut(MetotKapsami k) {
        return k.durum() == Durum.RAPORDA_YOK || k.durum() == Durum.BILINMIYOR ? new Sayac(1, 0) : k.komut();
    }

    private Map<String, Map<String, Sayac>> sayaclar(JacocoRaporu toplam, JacocoRaporu unit, FrontendKapsami frontend) {
        Map<String, Map<String, Sayac>> sonuc = new LinkedHashMap<>();
        if (toplam != null) {
            sonuc.put("backend - tum siniflar", tumu(toplam));
            sonuc.put("backend - onemli paketler", onemli(toplam));
        }
        if (unit != null) {
            sonuc.put("backend unit - onemli paketler", onemli(unit));
        }
        if (frontend != null) {
            Map<String, Sayac> f = new LinkedHashMap<>();
            f.put("satir", frontend.satirToplami());
            f.put("metot", frontend.fonksiyonToplami());
            sonuc.put("frontend", f);
        }
        return sonuc;
    }

    private static Map<String, Map<String, Double>> yuzdeler(Map<String, Map<String, Sayac>> sayaclar) {
        Map<String, Map<String, Double>> sonuc = new LinkedHashMap<>();
        sayaclar.forEach((olcum, turler) -> {
            Map<String, Double> y = new LinkedHashMap<>();
            turler.forEach((tur, sayac) -> y.put(tur, sayac.yuzde()));
            sonuc.put(olcum, y);
        });
        return sonuc;
    }

    private static Map<String, Sayac> tumu(JacocoRaporu r) {
        Map<String, Sayac> y = new LinkedHashMap<>();
        y.put("komut", r.toplamlar().getOrDefault("INSTRUCTION", Sayac.BOS));
        y.put("dal", r.toplamlar().getOrDefault("BRANCH", Sayac.BOS));
        y.put("satir", r.toplamlar().getOrDefault("LINE", Sayac.BOS));
        y.put("metot", r.toplamlar().getOrDefault("METHOD", Sayac.BOS));
        return y;
    }

    private Map<String, Sayac> onemli(JacocoRaporu r) {
        Sayac komut = Sayac.BOS;
        Sayac dal = Sayac.BOS;
        Sayac satir = Sayac.BOS;
        Sayac metot = Sayac.BOS;
        for (var sinif : r.siniflar().entrySet()) {
            if (!filtre.onemliSinif(sinif.getKey())) {
                continue;
            }
            for (JacocoRaporu.Metot m : sinif.getValue()) {
                komut = komut.topla(m.komut());
                dal = dal.topla(m.dal());
                satir = satir.topla(m.satirSayaci());
                metot = metot.topla(m.komut().kapsanan() == 0 ? new Sayac(1, 0) : new Sayac(0, 1));
            }
        }
        Map<String, Sayac> y = new LinkedHashMap<>();
        y.put("komut", komut);
        y.put("dal", dal);
        y.put("satir", satir);
        y.put("metot", metot);
        return y;
    }

    /** Toplam yuzdelerde bu kadar puanlik dusus tek basina ihlal degildir. */
    private static final double TOPLAM_TOLERANSI = 1.0;

    /**
     * K3. Metot (frontend'de dosya) bazinda katidir, toplamlarda toleranslidir. Artik var olmayan metotlar
     * karsilastirilmaz; yeni metotlar K2'nin isidir.
     *
     * @return null: karsilastirilacak onceki kosu yok
     */
    private List<String> gerileyenler(Map<String, RaporVerisi.Iz> izler, Map<String, Map<String, Sayac>> sayaclar)
            throws IOException {
        if (!Files.isRegularFile(ayar.onceki())) {
            return null;
        }
        JsonNode onceki;
        try {
            onceki = new ObjectMapper().readTree(ayar.onceki().toFile());
        } catch (IOException e) {
            uyarilar.add("Onceki kosu dosyasi okunamadi, karsilastirma yapilmadi.");
            return null;
        }
        if (!onceki.has("sayaclar")) {
            uyarilar.add("Onceki kosu dosyasi eski bicimde, karsilastirma yapilmadi.");
            return null;
        }
        List<String> sonuc = new ArrayList<>();
        izler.forEach((id, iz) -> {
            JsonNode eski = onceki.path("metotlar").path(id);
            boolean dosya = id.startsWith("frontend/");
            if (!ayar.yalnizUnit() || dosya) {
                dusus(sonuc, id, dosya ? "satir" : "toplam komut", eski.path("komut"), iz.komut(), 0);
                dusus(sonuc, id, dosya ? "fonksiyon" : "toplam dal", eski.path("dal"), iz.dal(), 0);
            }
            dusus(sonuc, id, "unit komut", eski.path("unitKomut"), iz.unitKomut(), 0);
            dusus(sonuc, id, "unit dal", eski.path("unitDal"), iz.unitDal(), 0);
        });
        sayaclar.forEach((olcum, turler) -> {
            // Unit modunda "backend - ..." olcumleri integration'li kosuyla karsilastirilamaz
            if (!ayar.yalnizUnit() || !olcum.startsWith("backend -")) {
                turler.forEach((tur, yeni) -> dusus(sonuc, olcum, tur,
                        onceki.path("sayaclar").path(olcum).path(tur), yeni, TOPLAM_TOLERANSI));
            }
        });
        return sonuc;
    }

    /**
     * Ihlal icin iki kosul birden gerekir: yuzde toleranstan fazla dusmus VE kapsanmayan sayisi artmis (ya da
     * hicbir sey kapsanmiyor). Testi silinip kodu kalan metotta kapsanmayan sayisi mutlaka artar; kod
     * testleriyle birlikte kaldirildiginda ise artmaz, yalnizca oran kayar.
     */
    private static void dusus(List<String> sonuc, String ad, String tur, JsonNode eski, Sayac yeni,
                              double tolerans) {
        if (!eski.has("kapsanan") || yeni == null) {
            return;
        }
        Sayac once = new Sayac(eski.path("kacirilan").asInt(), eski.path("kapsanan").asInt());
        boolean yuzdeDustu = yeni.yuzde() < once.yuzde() - tolerans - 0.05;
        if (yuzdeDustu && (yeni.kacirilan() > once.kacirilan() || yeni.kapsanan() == 0)) {
            sonuc.add(String.format(Locale.ROOT, "%s [%s]: %%%.1f -> %%%.1f (kapsanmayan %d -> %d)",
                    ad, tur, once.yuzde(), yeni.yuzde(), once.kacirilan(), yeni.kacirilan()));
        }
    }

    private RaporVerisi.FrontendBolumu frontendBolumu(Optional<FrontendKapsami> frontend) {
        if (frontend.isEmpty()) {
            return new RaporVerisi.FrontendBolumu(false, "Frontend coverage bulunamadi. Uretmek icin: cd frontend && "
                    + "npx vitest run --coverage.enabled --coverage.reporter=json --coverage.include=src/**/*.{ts,tsx}",
                    List.of());
        }
        List<RaporVerisi.FrontendDosya> dosyalar = frontend.get().dosyalar().stream()
                .filter(d -> !d.kapsanmayanlar().isEmpty() || d.satir().kacirilan() > 0 && d.satir().kapsanan() == 0)
                .sorted(Comparator.comparingDouble(d -> d.satir().yuzde()))
                .map(d -> new RaporVerisi.FrontendDosya(d.yol(), d.satir().yuzde(),
                        d.kapsanmayanlar().stream().map(f -> f.ad() + ":" + f.baslangic()).toList()))
                .toList();
        return new RaporVerisi.FrontendBolumu(true, "Kapsanmayan fonksiyonu olan dosyalar (ad:satir).", dosyalar);
    }

    private static String yer(KaynakMetot m) {
        return m.dosya().substring(m.dosya().lastIndexOf('/') + 1) + ":" + m.baslangicSatiri();
    }

    private void konsol(RaporVerisi v) {
        System.out.println("=== TeamTime test acigi ajani ===");
        System.out.println("Karsilastirma noktasi: " + v.karsilastirma());
        v.uyarilar().forEach(u -> System.out.println("UYARI: " + u));
        v.yuzdeler().forEach((ad, y) -> System.out.println("Kapsam " + ad + ": " + y));
        liste("Hic kapsanmayan onemli metotlar", v.hicKapsanmayan().stream().map(s -> s.id() + "  (" + s.yer() + ")"));
        liste("Unit testi olmayan service/security metotlari",
                v.unitTestiOlmayan().stream().map(s -> s.id() + "  (" + s.yer() + ")"));
        liste("Bu commit'te eklenen test edilmemis kod",
                v.degisenTestEdilmemis().stream().map(d -> "[" + d.tur() + "] " + d.id() + " - " + d.aciklama()));
        liste("Silinen/devre disi testler (gerekcesiz)",
                v.testDegisiklikleri().stream().map(d -> d.tur() + ": " + d.test()));
        liste("Gerekcesi kabul edilen test silmeleri",
                v.kabulEdilenSilmeler().stream().map(k -> k.tur() + ": " + k.test() + " - " + k.gerekce()));
        liste("Kapsami dusenler", v.gerileyenler() == null ? Stream.of() : v.gerileyenler().stream());
        System.out.println("Kismen kapsanan onemli metot: " + v.kismen().size());
        if (v.gereksinim() != null) {
            System.out.println("Testi olmayan gereksinim: " + v.gereksinim().testsiz().size() + " / "
                    + v.gereksinim().eslesmeler().size() + " (" + v.gereksinim().yontem() + ")");
        }
        System.out.println("LLM: " + (v.llm().kullanilan().isEmpty() ? "kullanilmadi" : v.llm().kullanilan())
                + ", yorumlanan metot: " + v.llm().yorumlar().size());
        v.llm().notlar().forEach(n -> System.out.println("LLM notu: " + n));
        v.kurallar().forEach(k -> System.out.println(k.kod() + " " + k.sonuc() + " (" + k.ihlaller().size() + ") "
                + k.aciklama()));
        System.out.println("Rapor: " + ayar.cikti());
    }

    private static void liste(String baslik, Stream<String> satirlar) {
        List<String> l = satirlar.toList();
        System.out.println(baslik + ": " + l.size());
        l.forEach(s -> System.out.println("  - " + s));
    }
}
