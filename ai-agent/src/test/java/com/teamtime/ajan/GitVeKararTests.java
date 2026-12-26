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
