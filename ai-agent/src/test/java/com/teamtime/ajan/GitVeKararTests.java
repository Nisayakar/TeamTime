package com.teamtime.ajan;

import com.teamtime.ajan.git.GitFarki;
import com.teamtime.ajan.karar.KapiGirdisi;
import com.teamtime.ajan.karar.KapiKurallari;
import com.teamtime.ajan.karar.Kural;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** Gercek bir gecici git deposunda ajanin tamami (LLM'siz) calistirilir. */
class GitVeKararTests {

    @TempDir
    Path kok;

    private static final String SERVIS = "backend/src/main/java/com/teamtime/service/S.java";
    private static final String TEST = "backend/src/test/java/com/teamtime/unit/STests.java";

    @Test
    void farkSatirlariAyristirilir() {
        var fark = GitFarki.farkiAyristir("""
                diff --git a/A.java b/A.java
                --- a/A.java
                +++ b/A.java
                @@ -3 +3,2 @@ class A
                @@ -10,2 +11,0 @@
                --- a/B.java
                +++ /dev/null
                @@ -1,5 +0,0 @@
                """);
        assertEquals(Map.of("A.java", Set.of(3, 4, 11, 12)), fark);
    }

    @Test
    void yeniMetotVeSilinenTestYakalanir() throws Exception {
        yaz(SERVIS, "package com.teamtime.service;\npublic class S {\n  public int a() { return 1; }\n}\n");
        yaz(TEST, "class STests {\n  @Test void aTesti() { }\n  @Test void bTesti() { }\n}\n");
        git("init", "-q");
        git("add", ".");
        git("-c", "user.name=t", "-c", "user.email=t@t", "-c", "commit.gpgsign=false", "commit", "-qm", "ilk");

        // Commit edilmemis degisiklik: yeni metot, silinen ve devre disi birakilan test
        yaz(SERVIS, "package com.teamtime.service;\npublic class S {\n  public int a() { return 1; }\n"
                + "  public int yeni() { return 2; }\n}\n");
        yaz(TEST, "class STests {\n  @Disabled @Test void bTesti() { }\n}\n");
        yaz("backend/target/site/jacoco/jacoco.xml", "<report name=\"x\"><package name=\"com/teamtime/service\">"
                + "<class name=\"com/teamtime/service/S\"><method name=\"a\" desc=\"()I\" line=\"3\">"
                + "<counter type=\"INSTRUCTION\" missed=\"0\" covered=\"2\"/></method></class></package></report>");

        Path cikti = kok.resolve("cikti");
        String[] args = {"--kok", kok.toString(), "--karsilastir", "HEAD", "--llm-yok", "--cikti", cikti.toString()};
        assertEquals(0, new Ajan(AjanAyarlari.oku(args), Map.of(), null).calistir(), "raporlama modu");
        String ozet = Files.readString(cikti.resolve("ozet.json"));
        assertTrue(ozet.contains("service.S#yeni()"));
        assertTrue(ozet.contains("STests#aTesti (silindi)"));
        assertTrue(ozet.contains("STests#bTesti (devre disi birakildi)"));
        assertTrue(Files.readString(cikti.resolve("rapor.md")).contains("Bu commit'te eklenen test edilmemis kod"));

        List<String> kati = new ArrayList<>(List.of(args));
        kati.add("--kati");
        assertEquals(1, new Ajan(AjanAyarlari.oku(kati.toArray(String[]::new)), Map.of(), null).calistir());
    }

    @Test
    void gerekceliSilmeK4uDusurmezEslesmeyenSatirUyarir() throws Exception {
        String klasor = "backend/src/test/java/com/teamtime/unit/";
        yaz(SERVIS, "package com.teamtime.service;\npublic class S {\n}\n");
        yaz(TEST, "class STests {\n  @Test void aTesti() { }\n  @Test void bTesti() { }\n}\n");
        commit("ilk");
        yaz(TEST, "class STests {\n  @Test void bTesti() { }\n}\n");
        commit("silme");
        yaz("docs.txt", "x");
        commit("ilgisiz");

        // Tek push'ta birden fazla commit: HEAD~1 silmeyi gormez, taban commit gorur
        assertTrue(k4("HEAD~1").contains("\"K4\" : GECTI"));
        assertTrue(k4("HEAD~2").contains("\"K4\" : KALDI"));

        yaz(KabulEdilenSilmeler.YOL, "# aciklama\n" + klasor + "STests#aTesti | ozellik kalkti\n"
                + klasor + "STests#bTesti | silinmedi ki\n");
        String sonuc = k4("HEAD~2");
        assertTrue(sonuc.contains("\"K4\" : GECTI"));
        assertTrue(sonuc.contains("ozellik kalkti"));
        assertTrue(sonuc.contains("eslesmedi"));

        // Gerekcesi bos satir silmeyi kabul ettirmez
        yaz(KabulEdilenSilmeler.YOL, klasor + "STests#aTesti |  \n");
        assertTrue(k4("HEAD~2").contains("\"K4\" : KALDI"));
    }

    @Test
    void bulunamayanTabanHeadBirOncesineDuser() throws Exception {
        yaz(SERVIS, "package com.teamtime.service;\npublic class S {\n}\n");
        yaz(TEST, "class STests {\n  @Test void aTesti() { }\n}\n");
        commit("ilk");
        yaz(TEST, "class STests {\n}\n");
        commit("silme");

        String sonuc = k4("0000000000000000000000000000000000000000");
        assertTrue(sonuc.contains("(HEAD~1 kullanildi)"));
        assertTrue(sonuc.contains("\"K4\" : KALDI"));
        assertTrue(sonuc.contains("K3 atlandi"));
    }

    /** ozet.json + "K4 : sonuc" satiri */
    private String k4(String taban) throws Exception {
        Path cikti = kok.resolve("cikti");
        new Ajan(AjanAyarlari.oku(new String[]{"--kok", kok.toString(), "--karsilastir", taban, "--llm-yok",
                "--cikti", cikti.toString(), "--onceki", kok.resolve("yok.json").toString()}), Map.of(), null)
                .calistir();
        String ozet = Files.readString(cikti.resolve("ozet.json"));
        for (var k : new com.fasterxml.jackson.databind.ObjectMapper().readTree(ozet).path("kurallar")) {
            if (k.path("kod").asText().equals("K4")) {
                return ozet + "\n\"K4\" : " + k.path("sonuc").asText();
            }
        }
        return ozet;
    }

    private void commit(String mesaj) throws Exception {
        if (!Files.isDirectory(kok.resolve(".git"))) {
            git("init", "-q");
        }
        git("add", "-A");
        git("-c", "user.name=t", "-c", "user.email=t@t", "-c", "commit.gpgsign=false", "commit", "-qm", mesaj);
    }

    @Test
    void k3KaldirilanKoduSaymazKalanMetottakiKaybiYakalar() throws Exception {
        String a = "  public int a(boolean x) { return x ? 1 : 2; }\n";
        String b = "  public int b() { return 3; }\n";
        yaz(SERVIS, "package com.teamtime.service;\npublic class S {\n" + a + b + "}\n");
        commit("ilk");
        Path onceki = kok.resolve("onceki.json");

        // b yarim kapsaniyor: kaldirilinca toplam yuzde degisir ama kapsanmayan sayisi artmaz
        kapsam(metot("a", 3, 0, 10, 0, 2) + metot("b", 4, 0, 90, 0, 0));
        assertEquals("UYGULANAMADI", k3(onceki));
        Files.copy(kok.resolve("cikti/ozet.json"), onceki);

        yaz(SERVIS, "package com.teamtime.service;\npublic class S {\n" + a + "}\n");
        kapsam(metot("a", 3, 0, 10, 0, 2));
        assertEquals("GECTI", k3(onceki), "ozellik kodu ve testiyle birlikte kaldirildi");

        yaz(SERVIS, "package com.teamtime.service;\npublic class S {\n" + a + b + "}\n");
        kapsam(metot("a", 3, 0, 10, 1, 1) + metot("b", 4, 0, 90, 0, 0));
        assertEquals("KALDI", k3(onceki), "komutlar ayni, yalnizca bir dal artik calismiyor");

        kapsam(metot("a", 3, 0, 10, 0, 2) + metot("b", 4, 90, 0, 0, 0));
        assertEquals("KALDI", k3(onceki), "b'nin testi silindi, kodu duruyor");

        // Metot listesinde olmayan yerdeki kucuk toplam dususu toleransta kalir
        kapsam(metot("a", 3, 0, 1000, 0, 2) + metot("b", 4, 0, 1000, 0, 0), 0, 2000);
        k3(onceki);
        Files.copy(kok.resolve("cikti/ozet.json"), onceki, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        kapsam(metot("a", 3, 0, 1000, 0, 2) + metot("b", 4, 0, 1000, 0, 0), 10, 1990);
        assertEquals("GECTI", k3(onceki), "%0.5 toplam dususu");
        kapsam(metot("a", 3, 0, 1000, 0, 2) + metot("b", 4, 0, 1000, 0, 0), 100, 1900);
        assertEquals("KALDI", k3(onceki), "%5 toplam dususu");
    }

    private static String metot(String ad, int satir, int kacirilan, int kapsanan, int kacirilanDal,
                                int kapsananDal) {
        return "<method name=\"" + ad + "\" desc=\"()I\" line=\"" + satir + "\">"
                + sayac("INSTRUCTION", kacirilan, kapsanan) + sayac("BRANCH", kacirilanDal, kapsananDal)
                + "</method>";
    }

    private static String sayac(String tur, int kacirilan, int kapsanan) {
        return "<counter type=\"" + tur + "\" missed=\"" + kacirilan + "\" covered=\"" + kapsanan + "\"/>";
    }

    private void kapsam(String metotlar) throws IOException {
        kapsam(metotlar, -1, -1);
    }

    /** @param toplamKacirilan -1 degilse raporun kok sayaci da yazilir */
    private void kapsam(String metotlar, int toplamKacirilan, int toplamKapsanan) throws IOException {
        yaz("backend/target/site/jacoco/jacoco.xml", "<report name=\"x\"><package name=\"com/teamtime/service\">"
                + "<class name=\"com/teamtime/service/S\">" + metotlar + "</class></package>"
                + (toplamKacirilan < 0 ? "" : sayac("INSTRUCTION", toplamKacirilan, toplamKapsanan)) + "</report>");
    }

    private String k3(Path onceki) throws Exception {
        Path cikti = kok.resolve("cikti");
        new Ajan(AjanAyarlari.oku(new String[]{"--kok", kok.toString(), "--karsilastir", "HEAD", "--llm-yok",
                "--cikti", cikti.toString(), "--onceki", onceki.toString()}), Map.of(), null).calistir();
        for (var k : new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(cikti.resolve("ozet.json").toFile()).path("kurallar")) {
            if (k.path("kod").asText().equals("K3")) {
                return k.path("sonuc").asText();
            }
        }
        return "yok";
    }

    @Test
    void katiModYalnizcaSeciliKurallaraBakar() {
        KapiKurallari kapi = new KapiKurallari();
        var kurallar = kapi.degerlendir(new KapiGirdisi(List.of("x"), List.of(), null, List.of(), null, null));
        assertEquals(Kural.Sonuc.KALDI, kurallar.get(0).sonuc());
        assertEquals(Kural.Sonuc.UYGULANAMADI, kurallar.get(2).sonuc());
        assertEquals(0, kapi.cikisKodu(kurallar, false, Set.of()));
        assertEquals(1, kapi.cikisKodu(kurallar, true, Set.of()));
        assertEquals(0, kapi.cikisKodu(kurallar, true, Set.of("K2")));
    }

    @Test
    void jsTestAdlariVeAtlananlarOkunur() throws IOException {
        Map<String, Boolean> testler = new HashMap<>();
        new TestEnvanteri(kok, new GitFarki(kok)).testler("x.test.ts",
                "it('a', () => {})\n  test.skip(\"b\", f)\nit.each([1])('c %s', f)\n", testler);
        assertEquals(Map.of("x.test.ts#a", false, "x.test.ts#b", true, "x.test.ts#c %s", false), testler);
    }

    private void yaz(String yol, String icerik) throws IOException {
        Path p = kok.resolve(yol);
        Files.createDirectories(p.getParent());
        Files.writeString(p, icerik);
    }

    private void git(String... a) throws Exception {
        List<String> komut = new ArrayList<>(List.of("git"));
        komut.addAll(List.of(a));
        assertEquals(0, new ProcessBuilder(komut).directory(kok.toFile()).inheritIO().start().waitFor());
    }
}
