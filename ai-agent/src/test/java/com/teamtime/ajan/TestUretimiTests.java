package com.teamtime.ajan;

import com.teamtime.ajan.kapsam.Durum;
import com.teamtime.ajan.kapsam.JacocoRaporu;
import com.teamtime.ajan.kapsam.MetotKapsami;
import com.teamtime.ajan.kapsam.Sayac;
import com.teamtime.ajan.kaynak.JavaKaynakCozumleyici;
import com.teamtime.ajan.kaynak.KaynakMetot;
import com.teamtime.ajan.llm.GeminiSaglayici;
import com.teamtime.ajan.llm.LlmSaglayici;
import com.teamtime.ajan.llm.LlmZinciri;
import com.teamtime.ajan.uretim.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** LLM ile test uretimi; model ve test konteyneri sahtedir. */
class TestUretimiTests {

    private static final String YOL = "com/teamtime/uretilen/OrnekServiceUretilenTests.java";
    private static final String SERVIS = """
            package com.teamtime.service;

            public class OrnekService {
                public String etiket(int n) {
                    if (n > 0) {
                        return "arti";
                    }
                    return "eksi";
                }
            }
            """;

    @TempDir
    Path kok;

    /** Sirayla verilecek model yanitlari; gonderilen (sistem, istem) ciftleri kaydedilir. */
    private final Deque<String> yanitlar = new ArrayDeque<>();
    private final List<String[]> gonderilen = new ArrayList<>();
    private final Deque<TestKutusu.Kosu> kosular = new ArrayDeque<>();
    /** Konteynere her cagrida giden dosyalar: yol -> icerik. */
    private final List<Map<String, String>> kutuyaGiden = new ArrayList<>();
    private boolean artisVar = true;
    private List<KaynakMetot> metotlar;

    @BeforeEach
    void projeKur() throws IOException {
        Path kaynak = kok.resolve("backend/src/main/java/com/teamtime/service/OrnekService.java");
        Files.createDirectories(kaynak.getParent());
        Files.writeString(kaynak, SERVIS);
        Files.createDirectories(kok.resolve("backend/target"));
        Files.write(kok.resolve("backend/target/jacoco.exec"), new byte[0]);
        metotlar = new JavaKaynakCozumleyici()
                .metotlar("backend/src/main/java/com/teamtime/service/OrnekService.java", SERVIS);
    }

    private static String testKaynagi(String govde) {
        return "package com.teamtime.uretilen;\n\nclass OrnekServiceUretilenTests {\n" + govde + "\n}\n";
    }

    private static String yanit(String yol, String icerik) {
        return "{\"dosyalar\":[{\"yol\":\"" + yol + "\",\"icerik\":\"" + icerik.replace("\\", "\\\\")
                .replace("\"", "\\\"").replace("\n", "\\n") + "\"}]}";
    }

    private LlmZinciri sahteLlm() {
        return new LlmZinciri(List.of(new LlmSaglayici() {
            @Override
            public String ad() {
                return "sahte";
            }

            @Override
            public String sor(String istem) throws LlmHatasi {
                return sor("", istem);
            }

            @Override
            public String sor(String sistem, String istem) throws LlmHatasi {
                gonderilen.add(new String[]{sistem, istem});
                if (yanitlar.isEmpty()) {
                    throw new LlmHatasi("HTTP 429");
                }
                return yanitlar.poll();
            }
        }));
    }

    private UretimSonucu uret(LlmZinciri llm) throws IOException {
        TestKutusu kutu = (klasor, sure) -> {
            try (var akis = Files.walk(klasor)) {
                Map<String, String> icerikler = new TreeMap<>();
                for (Path p : akis.filter(Files::isRegularFile).toList()) {
                    icerikler.put(klasor.relativize(p).toString().replace('\\', '/'), Files.readString(p));
                }
                kutuyaGiden.add(icerikler);
            }
            return kosular.remove();
        };
        // Taban: bir dal eksik. Uretilen testin exec dosyasi eklenince o dal da kapanir (artisVar ise).
        KapsamOlcer olcer = execler -> {
            boolean ek = execler.stream().anyMatch(p -> p.toString().endsWith("uretilen.exec"));
            return new JacocoRaporu(Map.of("com/teamtime/service/OrnekService",
                    List.of(new JacocoRaporu.Metot("etiket", "(I)Ljava/lang/String;", 5, new Sayac(2, 4),
                            ek && artisVar ? new Sayac(0, 2) : new Sayac(1, 1), new Sayac(1, 2)))), Map.of(), Map.of());
        };
        return new TestUretici(kok, llm, kutu, olcer, new Gizlilik(List.of()), 3,
                new SureButcesi(Duration.ofMinutes(5))).uret(metotlar);
    }

    private static TestKutusu.Kosu derlenmedi() {
        return new TestKutusu.Kosu(false, "/kaynak/testler/" + YOL + ":4: error: cannot find symbol\n", List.of(),
                Map.of(), null);
    }

    private static final String SINIF = "com.teamtime.uretilen.OrnekServiceUretilenTests";

    /** "metot:SONUC" ciftlerinden bir konteyner sonucu. */
    private static TestKutusu.Kosu kosu(String... sonuclar) {
        return new TestKutusu.Kosu(true, "", Arrays.stream(sonuclar).map(x -> x.split(":"))
                .map(x -> new TestKutusu.TestSonucu(SINIF, x[0], TestKutusu.Sonuc.valueOf(x[1]), ""))
                .toList(), Map.of(SINIF, Path.of("uretilen.exec")), null);
    }

    private static TestKutusu.Kosu gecti() {
        return kosu("eksiyiDoner:GECTI");
    }

    private static final String UC_TEST = testKaynagi("""
            @Test
            void saglam() { }

            @Test
            @DisplayName("bazen")
            void oynak() { }

            @Test
            void yanlis() { }
            """);

    private Path adayDosyasi() {
        return kok.resolve(AdayListesi.KLASOR).resolve(YOL);
    }

    @Test
    void yalnizcaUretilenTestKlasorundeTestsDosyasiYazilir() throws Exception {
        TestDosyasiYazici yazici = new TestDosyasiYazici(kok);
        yazici.temizle();
        Path mevcut = kok.resolve("backend/src/test/java/com/teamtime/unit/VarTests.java");
        Files.createDirectories(mevcut.getParent());
        Files.writeString(mevcut, "eski");

        Path yazilan = yazici.testDosyasiYaz(YOL, testKaynagi(""));

        assertTrue(yazilan.startsWith(kok.resolve(TestDosyasiYazici.KLASOR).toAbsolutePath()));
        for (String yasak : List.of(
                "src/main/java/com/teamtime/uretilen/OrnekServiceTests.java",
                "backend/src/main/java/com/teamtime/service/OrnekService.java",
                "com/teamtime/unit/VarTests.java",
                "com/teamtime/uretilen/../../../../../backend/src/main/java/XTests.java",
                "../XTests.java",
                "/etc/XTests.java",
                "C:\\XTests.java",
                "com\\teamtime\\uretilen\\XTests.java",
                "com/teamtime/uretilen/Yardimci.java",
                "com/teamtime/uretilen/alt/XTests.java")) {
            assertThrows(TestDosyasiYazici.Reddedildi.class,
                    () -> yazici.testDosyasiYaz(yasak, testKaynagi("")), yasak);
        }
        assertThrows(TestDosyasiYazici.Reddedildi.class,
                () -> yazici.testDosyasiYaz(YOL, "package com.teamtime.service;\nclass OrnekServiceUretilenTests {}"));
        assertEquals("eski", Files.readString(mevcut));
        assertEquals(SERVIS, Files.readString(
                kok.resolve("backend/src/main/java/com/teamtime/service/OrnekService.java")));
    }

    @Test
    void statikDenetimTehlikeliKoduReddeder() {
        StatikDenetim denetim = new StatikDenetim();
        for (String kod : List.of(
                "new ProcessBuilder(\"sh\").start();",
                "Runtime.getRuntime().exec(\"id\");",
                "System.exit(1);",
                "String s = System.getenv(\"X\");",
                "new java.net.Socket(\"a\", 1);",
                "import java.net.*;",
                "Files.writeString(p, \"x\");",
                "import static java.nio.file.Files.writeString;",
                "new FileOutputStream(\"a\");",
                "@TempDir Path p;",
                "alan.setAccessible(true);",
                "ReflectionTestUtils.setField(a, \"b\", 1);",
                "Class.forName(\"java.lang.\" + \"Runtime\");",
                "char c = '\\u0041';")) {
            assertFalse(denetim.denetle(kod).isEmpty(), kod);
        }
        String temiz = """
                // soket, ProcessBuilder ve System.exit yalnizca yorumda
                when(depo.findById(1L)).thenReturn(Optional.empty());
                depo.delete(gorev);
                assertEquals("Runtime.exec", "Runtime.exec");
                URI adres = java.net.URI.create("x");
                request.getMethod();
                """;
        assertEquals(List.of(), denetim.denetle(temiz));
    }

    @Test
    void reddedilenDosyaCalistirilmaz() throws IOException {
        yanitlar.add(yanit(YOL, testKaynagi("void a() { System.exit(0); }")));

        UretimSonucu s = uret(sahteLlm());

        assertEquals("reddedildi", s.dosyalar().get(0).durum());
        assertTrue(kutuyaGiden.isEmpty());
        assertFalse(Files.exists(kok.resolve(TestDosyasiYazici.KLASOR).resolve(YOL)));
    }

    @Test
    void derlemeHatasindaModeleBirKezDahaSorulur() throws IOException {
        yanitlar.add(yanit(YOL, testKaynagi("void a() { yok(); }")));
        yanitlar.add(yanit(YOL, testKaynagi("void a() {}")));
        kosular.add(derlenmedi());
        kosular.add(gecti());
        kosular.add(gecti());

        UretimSonucu s = uret(sahteLlm());

        assertEquals(2, gonderilen.size());
        assertEquals(UretimIstemi.SISTEM_PROMPTU, gonderilen.get(0)[0]);
        assertTrue(gonderilen.get(0)[1].contains("return \"eksi\""), "gercek kaynak kodu gonderilmeli");
        assertTrue(gonderilen.get(1)[1].contains("cannot find symbol"));
        assertEquals("duzeltilip derlendi", s.dosyalar().get(0).durum());
        assertEquals(1, s.say(TestKutusu.Sonuc.GECTI));
    }

    @Test
    void ikinciKezDerlenmeyenDosyaAtilir() throws IOException {
        yanitlar.add(yanit(YOL, testKaynagi("void a() { yok(); }")));
        yanitlar.add(yanit(YOL, testKaynagi("void a() { yineYok(); }")));
        yanitlar.add(yanit(YOL, testKaynagi("void a() {}")));
        kosular.add(derlenmedi());
        kosular.add(derlenmedi());

        UretimSonucu s = uret(sahteLlm());

        assertEquals(2, gonderilen.size(), "ucuncu deneme yapilmaz");
        assertEquals("derlenemedi, atildi", s.dosyalar().get(0).durum());
        assertFalse(Files.exists(kok.resolve(TestDosyasiYazici.KLASOR).resolve(YOL)));
        assertTrue(s.testler().isEmpty());
    }

    @Test
    void llmYoksaAdimNotlaAtlanir() throws IOException {
        UretimSonucu s = uret(sahteLlm());

        assertTrue(s.atlanmaNedeni().contains("LLM yok"));
        assertTrue(s.notlar().stream().anyMatch(n -> n.contains("429")));
        assertTrue(kutuyaGiden.isEmpty());
        assertTrue(s.dosyalar().isEmpty());
    }

    @Test
    void jsonDisiYanitReddedilir() throws IOException {
        yanitlar.add("Tabii, iste testler: class OrnekServiceUretilenTests {}");

        UretimSonucu s = uret(sahteLlm());

        assertNotNull(s.atlanmaNedeni());
        assertTrue(s.notlar().stream().anyMatch(n -> n.contains("JSON")));
        assertTrue(kutuyaGiden.isEmpty());
    }

    @Test
    void koddakiKacissizSatirSonuKabulEdilir() throws IOException {
        yanitlar.add(yanit(YOL, testKaynagi("void a() {}")).replace("\\n", "\n"));
        kosular.add(gecti());
        kosular.add(gecti());

        UretimSonucu s = uret(sahteLlm());

        assertEquals("derlendi", s.dosyalar().get(0).durum());
    }

    @Test
    void ikinciKosudaSonucuDegisenTestKararsizSayilipElenir() throws IOException {
        yanitlar.add(yanit(YOL, UC_TEST));
        kosular.add(kosu("saglam:GECTI", "oynak:GECTI", "yanlis:KALDI"));
        kosular.add(kosu("saglam:GECTI", "oynak:KALDI"));
        kosular.add(kosu("saglam:GECTI"));

        UretimSonucu s = uret(sahteLlm());

        assertEquals(3, kutuyaGiden.size(), "ilk kosu, ikinci kosu, ayiklanmis dosyanin olcum kosusu");
        String ikinci = kutuyaGiden.get(1).get(YOL);
        assertTrue(ikinci.contains("oynak") && !ikinci.contains("yanlis"), "kalan test ikinci kez kosulmaz");
        assertFalse(kutuyaGiden.get(2).get(YOL).contains("oynak"));
        assertEquals(1, s.say(TestKutusu.Sonuc.GECTI));
        assertEquals(1, s.say(TestKutusu.Sonuc.KARARSIZ));
        assertEquals(1, s.say(TestKutusu.Sonuc.KALDI));
        assertEquals(List.of("OrnekServiceUretilenTests#saglam"), s.adaylar().get(0).testler());
        String aday = Files.readString(adayDosyasi());
        assertTrue(aday.contains("saglam") && !aday.contains("oynak") && !aday.contains("bazen"));
        assertTrue(Files.readString(kok.resolve(TestDosyasiYazici.KLASOR).resolve(YOL)).contains("oynak"),
                "modelin yazdigi ozgun dosya degismez");
    }

    @Test
    void ikinciKosuSonucVermezseHicbirTestOnayaGitmez() throws IOException {
        yanitlar.add(yanit(YOL, UC_TEST));
        kosular.add(kosu("saglam:GECTI"));
        kosular.add(new TestKutusu.Kosu(true, "", List.of(), Map.of(), "sure siniri asildi"));

        UretimSonucu s = uret(sahteLlm());

        assertEquals(0, s.say(TestKutusu.Sonuc.GECTI));
        assertEquals(1, s.say(TestKutusu.Sonuc.KARARSIZ));
        assertTrue(s.adaylar().isEmpty() && s.hedefKapsami().isEmpty());
        assertFalse(Files.exists(adayDosyasi()));
    }

    @Test
    void kapsamiArtirmayanDosyaOnayaSunulmaz() throws IOException {
        artisVar = false;
        yanitlar.add(yanit(YOL, testKaynagi("void a() {}")));
        kosular.add(gecti());
        kosular.add(gecti());

        UretimSonucu s = uret(sahteLlm());

        assertEquals(1, s.say(TestKutusu.Sonuc.GECTI));
        assertTrue(s.adaylar().isEmpty());
        assertFalse(Files.exists(adayDosyasi()));
        assertFalse(Files.exists(kok.resolve(AdayListesi.KLASOR).resolve("aday.json")));
    }

    private void adayUret() throws IOException {
        yanitlar.add(yanit(YOL, testKaynagi("""
                @Test
                void saglam() { }

                @Test
                @Disabled("AJAN-HATA: @birisi `eksi` yanlis")
                void supheli() { }
                """)));
        TestKutusu.Kosu k = kosu("saglam:GECTI", "supheli:AJAN_HATA");
        kosular.add(k);
        kosular.add(k);
        assertEquals(1, uret(sahteLlm()).adaylar().size());
    }

    private String onayla(String cevaplar) throws IOException {
        ByteArrayOutputStream cikti = new ByteArrayOutputStream();
        new Onay(kok).sor(new BufferedReader(new StringReader(cevaplar)),
                new PrintStream(cikti, true, StandardCharsets.UTF_8));
        return cikti.toString(StandardCharsets.UTF_8);
    }

    @Test
    void onaylananTestUnitPaketineYeniDosyaOlarakKopyalanir() throws IOException {
        adayUret();
        Path unit = Files.createDirectories(kok.resolve("backend/src/test/java/com/teamtime/unit"));
        Files.writeString(unit.resolve("OrnekServiceUretilenTests.java"), "elle yazilmis");

        String cikti = onayla("hayir\n");
        assertTrue(cikti.contains("Kopyalanmadi") && cikti.contains("void saglam"));
        assertTrue(onayla("").contains("Kopyalanmadi"), "girdi yoksa kopyalanmaz");

        onayla("evet\n");

        assertEquals("elle yazilmis", Files.readString(unit.resolve("OrnekServiceUretilenTests.java")));
        String yeni = Files.readString(unit.resolve("OrnekServiceUretilen2Tests.java"));
        assertTrue(yeni.contains("package com.teamtime.unit;"));
        assertTrue(yeni.contains("class OrnekServiceUretilen2Tests"));
        assertEquals("com.teamtime.unit.OrnekServiceUretilen2Tests",
                Files.readString(kok.resolve("ai-agent/target/onaylanan.txt")));
        assertTrue(onayla("evet\n").contains("ayni icerik zaten var"));
        assertFalse(Files.exists(unit.resolve("OrnekServiceUretilen3Tests.java")));
    }

    @Test
    void prAciklamasiSonuclariAjanHatayiVeInsanNotunuTasir() throws IOException {
        adayUret();

        new Onay(kok).prHazirla(new PrintStream(new ByteArrayOutputStream()));

        assertEquals(List.of("backend/src/test/java/com/teamtime/unit/OrnekServiceUretilenTests.java"),
                Files.readAllLines(kok.resolve("ai-agent/target/pr-dosyalari.txt")));
        String govde = Files.readString(kok.resolve("ai-agent/target/pr-govdesi.md"));
        for (String beklenen : List.of("birleştirme kararı insana aittir", "OrnekService#etiket(int)", "sahte",
                "Kapsam artışı", "1/2 (%50.0) → 2/2 (%100.0)", "Ön kontrol", "## AJAN-HATA", "#supheli`")) {
            assertTrue(govde.contains(beklenen), beklenen + "\n" + govde);
        }
    }

    @Test
    void istemeYalnizcaIlgiliTestlerVeKullanilanTiplerGirer() throws IOException {
        Path kaynak = kok.resolve("backend/src/main/java/com/teamtime");
        Files.writeString(Files.createDirectories(kaynak.resolve("repository")).resolve("KayitRepository.java"),
                "package com.teamtime.repository;\npublic interface KayitRepository {\n"
                        + "    String bul(int n);\n    void hicCagrilmayan();\n}\n");
        Files.writeString(kaynak.resolve("repository/BosRepository.java"),
                "package com.teamtime.repository;\npublic interface BosRepository {\n    void bosMetot();\n}\n");
        String servis = """
                package com.teamtime.service;
                public class KayitService {
                    private final KayitRepository depo;
                    private final BosRepository bos;
                    public String oku(int n) { return depo.bul(n); }
                }
                """;
        Files.writeString(kaynak.resolve("service/KayitService.java"), servis);
        Files.writeString(Files.createDirectories(kok.resolve("backend/src/test/java/com/teamtime/unit"))
                .resolve("KayitServiceTests.java"), """
                package com.teamtime.unit;
                class KayitServiceTests {
                    @Test
                    void okumaTesti() { servis.oku(1); }

                    @Test
                    void ilgisizTest() { servis.sil(1); }
                }
                """);
        List<KaynakMetot> kayit = new JavaKaynakCozumleyici()
                .metotlar("backend/src/main/java/com/teamtime/service/KayitService.java", servis);
        Hedef hedef = new Hedef(new MetotKapsami(kayit.get(0), Durum.HIC, Sayac.BOS, Sayac.BOS), List.of(), List.of());

        String istem = new UretimIstemi(kok, new Gizlilik(List.of())).istem(List.of(hedef), kayit);

        assertTrue(istem.contains("okumaTesti") && !istem.contains("ilgisizTest"));
        assertTrue(istem.contains("bul(") && !istem.contains("hicCagrilmayan"));
        assertFalse(istem.contains("bosMetot"));
        assertTrue(istem.contains("com.teamtime.repository.BosRepository"), "mock'lanacak sinifin tam adi");
    }

    @Test
    void sureButcesiTestKosularinaPayBirakir() {
        Duration enFazla = Duration.ofSeconds(150);
        assertEquals(enFazla, new SureButcesi(Duration.ofSeconds(600)).istek(enFazla));
        assertTrue(new SureButcesi(Duration.ofSeconds(200)).istek(enFazla).toSeconds() <= 80);
        assertEquals(Duration.ZERO, new SureButcesi(Duration.ofSeconds(140)).istek(enFazla));
    }

    @Test
    void sureDolduysaGeminiyeIstekAtilmaz() {
        GeminiSaglayici gemini = new GeminiSaglayici("sahte-anahtar", "gemini-3.8-flash",
                istek -> fail("istek atilmamaliydi"), sure -> { }, () -> Duration.ZERO);

        assertThrows(LlmSaglayici.LlmHatasi.class, () -> gemini.sor("merhaba"));
    }

    @Test
    void konteynerAgsizSinirliVeKaynakSaltOkunurKurulur() {
        List<String> komut = UretilenTestCalistiriciErisimi.komut(kok);
        String tek = String.join(" ", komut);

        assertTrue(tek.contains("--network none"));
        assertTrue(tek.contains("--memory 768m"));
        assertTrue(tek.contains("--cpus 2"));
        assertTrue(tek.contains("hacim:/kaynak:ro"));
        assertFalse(tek.contains("docker.sock"));
        assertFalse(komut.contains("-e") || komut.contains("--env") || komut.contains("--privileged"));
    }

    @Test
    void kaynakMaskesiKodIfadeleriniBozmazGizliDegerleriGizler() {
        Gizlilik g = new Gizlilik(List.of());
        String sonuc = g.kaynakIcin("String code = uretici.uret();\npassword = \"cok-gizli\";\na@b.com");

        assertTrue(sonuc.contains("code = uretici.uret();"));
        assertFalse(sonuc.contains("cok-gizli"));
        assertFalse(sonuc.contains("a@b.com"));
    }
}
