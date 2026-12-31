package com.teamtime.ajan;

import com.teamtime.ajan.kapsam.JacocoRaporu;
import com.teamtime.ajan.kapsam.Sayac;
import com.teamtime.ajan.kaynak.JavaKaynakCozumleyici;
import com.teamtime.ajan.kaynak.KaynakMetot;
import com.teamtime.ajan.llm.LlmSaglayici;
import com.teamtime.ajan.llm.LlmZinciri;
import com.teamtime.ajan.uretim.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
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
    private final List<Set<String>> kutuyaGiden = new ArrayList<>();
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
        TestKutusu kutu = (klasor, haric, sure) -> {
            try (var akis = Files.walk(klasor)) {
                kutuyaGiden.add(akis.filter(Files::isRegularFile)
                        .map(p -> klasor.relativize(p).toString().replace('\\', '/'))
                        .collect(java.util.stream.Collectors.toSet()));
            }
            return kosular.remove();
        };
        KapsamOlcer olcer = execler -> new JacocoRaporu(Map.of("com/teamtime/service/OrnekService",
                List.of(new JacocoRaporu.Metot("etiket", "(I)Ljava/lang/String;", 5, new Sayac(2, 4),
                        new Sayac(1, 1), new Sayac(1, 2)))), Map.of(), Map.of());
        return new TestUretici(kok, llm, kutu, olcer, new Gizlilik(List.of()), 5, Duration.ofMinutes(3))
                .uret(metotlar);
    }

    private static TestKutusu.Kosu derlenmedi() {
        return new TestKutusu.Kosu(false, "/kaynak/testler/" + YOL + ":4: error: cannot find symbol\n", List.of(),
                null, null);
    }

    private static TestKutusu.Kosu gecti() {
        return new TestKutusu.Kosu(true, "", List.of(new TestKutusu.TestSonucu(
                "com.teamtime.uretilen.OrnekServiceUretilenTests", "eksiyiDoner", TestKutusu.Sonuc.GECTI, "")),
                null, null);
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

        UretimSonucu s = uret(sahteLlm());

        assertEquals("derlendi", s.dosyalar().get(0).durum());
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
