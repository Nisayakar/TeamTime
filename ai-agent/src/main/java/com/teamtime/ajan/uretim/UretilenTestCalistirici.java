package com.teamtime.ajan.uretim;

import org.w3c.dom.Element;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Uretilen testlerin calistigi TEK yer: gecici bir Docker konteyneri.
 *
 * <p>Model ciktisi olan kod ajanin (Jenkins'in) surecinde hic calismaz. Konteynerde ag yoktur
 * ({@code --network none}), docker.sock ve ortam degiskeni (anahtar) verilmez, kaynak salt okunur baglanir,
 * bellek/CPU/surec/sure sinirlidir. Kaynak, ana makine yolu yerine gecici bir volume'a kopyalanir: Jenkins'in
 * calisma alani ana makinede bir yol degildir.</p>
 */
public final class UretilenTestCalistirici implements TestKutusu {

    public static final String VARSAYILAN_IMAJ = "maven:3.9-eclipse-temurin-21";
    static final String BELLEK = "768m";

    private final Path kok;
    private final Path sinifYoluDosyasi;
    private final Path calismaKlasoru;
    private final String imaj;
    private final String kimlik;

    /**
     * @param sinifYoluDosyasi "mvn dependency:build-classpath" ciktisi (backend test bagimliliklari)
     * @param kimlik           konteyner ve volume etiketi; yarida kalan kosuyu ci.sh bununla temizler
     */
    public UretilenTestCalistirici(Path kok, Path sinifYoluDosyasi, String imaj, String kimlik) {
        this.kok = kok;
        this.sinifYoluDosyasi = sinifYoluDosyasi;
        this.calismaKlasoru = kok.resolve("ai-agent/target/uretim-calisma");
        this.imaj = imaj;
        this.kimlik = kimlik.replaceAll("[^A-Za-z0-9_.-]", "");
    }

    @Override
    public Kosu calistir(Path testKlasoru, Duration sure) throws IOException {
        Path hazirlik = calismaKlasoru.resolve("girdi");
        Path cikti = calismaKlasoru.resolve("cikti");
        sil(hazirlik);
        sil(cikti);
        Files.createDirectories(hazirlik);
        List<String> siniflar = hazirla(hazirlik, testKlasoru, sure);

        String ad = "teamtime-uretilen-" + kimlik + "-" + UUID.randomUUID().toString().substring(0, 8);
        String hacim = ad + "-kaynak";
        try {
            zorunlu("docker", "volume", "create", "--label", etiket(), hacim);
            // Kopyalama icin hic calistirilmayan yardimci konteyner
            zorunlu("docker", "create", "--name", ad + "-kopya", "--label", etiket(), "--network", "none",
                    "-v", hacim + ":/kaynak", imaj);
            zorunlu("docker", "cp", hazirlik.toString() + File.separator + ".", ad + "-kopya:/kaynak");
            zorunlu("docker", "rm", "-v", ad + "-kopya");

            zorunlu(olusturKomutu(ad, hacim).toArray(String[]::new));
            // Konteyner icinde de "timeout" vardir; bu, Docker'in takilmasina karsi ikinci sinirdir
            Surec kosu = komut(sure.plusSeconds(30), "docker", "start", "-a", ad);
            Files.createDirectories(cikti);
            komut(Duration.ofSeconds(60), "docker", "cp", ad + ":/tmp/cikti/.", cikti.toString());
            return sonuc(cikti, kosu, siniflar);
        } catch (IOException e) {
            return new Kosu(true, "", List.of(), Map.of(), "test konteyneri calistirilamadi: " + e.getMessage());
        } finally {
            komut(Duration.ofSeconds(30), "docker", "rm", "-f", "-v", ad, ad + "-kopya");
            komut(Duration.ofSeconds(30), "docker", "volume", "rm", "-f", hacim);
        }
    }

    /** Konteynerin butun yetki ve kaynak sinirlari buradadir. */
    List<String> olusturKomutu(String ad, String hacim) {
        return List.of("docker", "create", "--name", ad, "--label", etiket(),
                "--network", "none",
                "--memory", BELLEK, "--memory-swap", BELLEK,
                "--cpus", "2",
                "--pids-limit", "512",
                "--cap-drop", "ALL",
                "--security-opt", "no-new-privileges",
                "--user", "1000:1000",
                "-v", hacim + ":/kaynak:ro",
                "--entrypoint", "sh",
                imaj, "/kaynak/calistir.sh");
    }

    private String etiket() {
        return "teamtime-uretim=" + kimlik;
    }

    /** Konteynere gidecek her sey: derlenmis uygulama siniflari, bagimliliklar, araclar ve uretilen testler. */
    private List<String> hazirla(Path hazirlik, Path testKlasoru, Duration sure) throws IOException {
        Path siniflar = kok.resolve("backend/target/classes");
        if (!Files.isDirectory(siniflar)) {
            throw new IOException("backend/target/classes yok (once backend derlenmeli)");
        }
        kopyala(siniflar, hazirlik.resolve("siniflar"));
        kopyala(testKlasoru, hazirlik.resolve("testler"));

        Path lib = Files.createDirectories(hazirlik.resolve("lib"));
        String mockito = null;
        for (String yol : Files.readString(sinifYoluDosyasi, StandardCharsets.UTF_8).trim()
                .split(Pattern.quote(File.pathSeparator))) {
            Path jar = Path.of(yol);
            String ad = jar.getFileName().toString();
            // JUnit, konsol baslaticinin icinden gelir
            if (ad.startsWith("junit-") || ad.startsWith("opentest4j") || ad.startsWith("apiguardian")) {
                continue;
            }
            Files.copy(jar, lib.resolve(ad), StandardCopyOption.REPLACE_EXISTING);
            if (ad.startsWith("mockito-core-")) {
                mockito = ad;
            }
        }
        Path arac = Files.createDirectories(hazirlik.resolve("arac"));
        for (String ad : List.of("junit-console.jar", "jacoco-agent.jar")) {
            Files.copy(kok.resolve("ai-agent/target/araclar").resolve(ad), arac.resolve(ad));
        }

        List<String> kaynaklar;
        try (Stream<Path> akis = Files.walk(testKlasoru)) {
            kaynaklar = akis.filter(p -> p.toString().endsWith(".java"))
                    .map(p -> "/kaynak/testler/" + testKlasoru.relativize(p).toString().replace('\\', '/'))
                    .sorted().toList();
        }
        Files.write(hazirlik.resolve("kaynaklar.txt"), kaynaklar, StandardCharsets.UTF_8);

        // Dosya adi = sinif adi (TestDosyasiYazici kurali); harf, rakam ve "_" disinda karakter tasimaz
        List<String> siniflarAdlari = kaynaklar.stream()
                .map(k -> k.substring(k.lastIndexOf('/') + 1, k.length() - ".java".length())).toList();
        Files.writeString(hazirlik.resolve("calistir.sh"), betik(mockito, siniflarAdlari, sure),
                StandardCharsets.UTF_8);
        return siniflarAdlari;
    }

    /** Her test sinifi ayri JVM'de: kapsam ve sonuc sinif (dosya) basina ayrilir. */
    static String betik(String mockitoJar, List<String> siniflar, Duration sure) {
        String mockito = mockitoJar == null ? "" : " -javaagent:/kaynak/lib/" + mockitoJar;
        return """
                export HOME=/tmp LANG=C.UTF-8
                mkdir -p /tmp/cikti/exec /tmp/siniflar
                CP=/kaynak/siniflar:/kaynak/arac/junit-console.jar
                for j in /kaynak/lib/*.jar; do CP="$CP:$j"; done
                javac -J-Xmx384m -proc:none -encoding UTF-8 -d /tmp/siniflar -cp "$CP" @/kaynak/kaynaklar.txt \\
                    > /tmp/cikti/derleme.txt 2>&1 || { echo derlenemedi > /tmp/cikti/derleme-hatasi; exit 0; }
                for S in %s; do
                    timeout %d java -Xmx384m -Xshare:off -Dfile.encoding=UTF-8 \\
                        -javaagent:/kaynak/arac/jacoco-agent.jar=destfile=/tmp/cikti/exec/$S.exec,includes=com.teamtime.*%s \\
                        -cp "/tmp/siniflar:$CP" org.junit.platform.console.ConsoleLauncher execute \\
                        --disable-banner --details=summary --select-class %s.$S \\
                        --config=junit.jupiter.execution.timeout.default=20s --reports-dir=/tmp/cikti/raporlar/$S \\
                        >> /tmp/cikti/calistirma.txt 2>&1
                    echo "$S $?" >> /tmp/cikti/cikis-kodu
                done
                """.formatted(String.join(" ", siniflar), Math.max(20, sure.toSeconds()), mockito,
                TestDosyasiYazici.PAKET);
    }

    /** Konteynerden gelen dosyalara guvenilmez: yalnizca gercek dosyalar okunur (sembolik bag izlenmez). */
    private Kosu sonuc(Path cikti, Surec kosu, List<String> siniflar) throws IOException {
        if (dosya(cikti.resolve("derleme-hatasi"))) {
            String cikisi = dosya(cikti.resolve("derleme.txt"))
                    ? Files.readString(cikti.resolve("derleme.txt"), StandardCharsets.UTF_8) : "";
            return new Kosu(false, cikisi, List.of(), Map.of(), null);
        }
        List<TestSonucu> testler = new ArrayList<>();
        Map<String, Path> kapsam = new LinkedHashMap<>();
        for (String sinif : siniflar) {
            Path klasor = cikti.resolve("raporlar").resolve(sinif);
            Path rapor = klasor.resolve("TEST-junit-jupiter.xml");
            if (!Files.isDirectory(klasor, LinkOption.NOFOLLOW_LINKS) || !dosya(rapor)) {
                String neden = kosu.zamanAsimi() ? "sure siniri asildi" : "cikis kodu " + kosu.kod();
                return new Kosu(true, "", List.of(), Map.of(),
                        "testler sonuc uretmedi: " + sinif + " (" + neden + "; bellek " + BELLEK + ")");
            }
            testler.addAll(testler(rapor));
            Path exec = cikti.resolve("exec").resolve(sinif + ".exec");
            if (dosya(exec)) {
                kapsam.put(TestDosyasiYazici.PAKET + "." + sinif, exec);
            }
        }
        return new Kosu(true, "", testler, kapsam, null);
    }

    private static boolean dosya(Path p) {
        return Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS);
    }

    static List<TestSonucu> testler(Path junitXml) throws IOException {
        List<TestSonucu> sonuc = new ArrayList<>();
        try (var akis = Files.newInputStream(junitXml)) {
            DocumentBuilderFactory fabrika = DocumentBuilderFactory.newInstance();
            fabrika.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            var vakalar = fabrika.newDocumentBuilder().parse(akis).getElementsByTagName("testcase");
            for (int i = 0; i < vakalar.getLength(); i++) {
                Element v = (Element) vakalar.item(i);
                Sonuc s = Sonuc.GECTI;
                String mesaj = "";
                Element hata = cocuk(v, "failure") != null ? cocuk(v, "failure") : cocuk(v, "error");
                Element atlanan = cocuk(v, "skipped");
                if (hata != null) {
                    s = Sonuc.KALDI;
                    mesaj = hata.getAttribute("message");
                } else if (atlanan != null) {
                    mesaj = atlanan.getTextContent().trim();
                    s = mesaj.contains("AJAN-HATA") ? Sonuc.AJAN_HATA : Sonuc.ATLANDI;
                }
                sonuc.add(new TestSonucu(v.getAttribute("classname"), v.getAttribute("name").replaceAll("\\(.*", ""),
                        s, mesaj));
            }
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("test sonucu okunamadi");
        }
        return sonuc;
    }

    private static Element cocuk(Element ust, String etiket) {
        var liste = ust.getElementsByTagName(etiket);
        return liste.getLength() == 0 ? null : (Element) liste.item(0);
    }

    private record Surec(int kod, boolean zamanAsimi, String cikti) {
    }

    private void zorunlu(String... komut) throws IOException {
        Surec s = komut(Duration.ofMinutes(3), komut);
        if (s.kod() != 0) {
            String son = s.cikti().strip();
            throw new IOException("docker " + komut[1] + " basarisiz: "
                    + (son.length() > 300 ? son.substring(son.length() - 300) : son));
        }
    }

    private Surec komut(Duration sure, String... komut) throws IOException {
        Files.createDirectories(calismaKlasoru);
        Path log = calismaKlasoru.resolve("docker.log");
        Process p = new ProcessBuilder(komut).redirectErrorStream(true).redirectOutput(log.toFile()).start();
        try {
            if (!p.waitFor(sure.toMillis(), TimeUnit.MILLISECONDS)) {
                p.destroyForcibly();
                return new Surec(-1, true, "zaman asimi");
            }
        } catch (InterruptedException e) {
            p.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new IOException("kesildi");
        }
        return new Surec(p.exitValue(), false, new String(Files.readAllBytes(log), StandardCharsets.UTF_8));
    }

    private static void kopyala(Path kaynak, Path hedef) throws IOException {
        try (Stream<Path> akis = Files.walk(kaynak)) {
            for (Path p : akis.toList()) {
                Path yeni = hedef.resolve(kaynak.relativize(p).toString());
                if (Files.isDirectory(p)) {
                    Files.createDirectories(yeni);
                } else {
                    Files.createDirectories(yeni.getParent());
                    Files.copy(p, yeni, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    static void sil(Path klasor) throws IOException {
        if (!Files.exists(klasor, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        try (Stream<Path> akis = Files.walk(klasor)) {
            for (Path p : akis.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(p);
            }
        }
    }
}
