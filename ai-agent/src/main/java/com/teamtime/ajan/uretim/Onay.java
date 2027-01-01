package com.teamtime.ajan.uretim;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Insan onayi: aday testleri projenin test paketine tasir. Uretilen kod burada CALISTIRILMAZ, var olan hicbir
 * dosyanin uzerine yazilmaz ve commit yapilmaz. Yerelde her dosya icin sorulur; Actions'ta dosyalar yalnizca
 * bir PR dalina konur ve karari PR'i birlestiren insan verir.
 */
public final class Onay {

    static final String HEDEF_PAKET = "com.teamtime.unit";
    private static final String HEDEF_KLASOR = "backend/src/test/java/com/teamtime/unit";
    private static final Pattern ADAY_YOLU =
            Pattern.compile("com/teamtime/uretilen/([A-Z][A-Za-z0-9_]{0,80}?)Tests\\.java");
    static final String NOT = "Bu testler AI ajanı tarafından üretildi; birleştirme kararı insana aittir.";

    /** @param zatenVar ayni icerikli dosya projede duruyor; kopyalanmaz */
    record Kopya(Path hedef, String sinif, String icerik, boolean zatenVar) {
    }

    private final Path kok;
    private final StatikDenetim denetim = new StatikDenetim();

    public Onay(Path kok) {
        this.kok = kok;
    }

    /** Her aday dosyayi icerigi ve kapsam artisiyla gosterip sorar; yalnizca "evet"/"e" kopyalar. */
    public void sor(BufferedReader girdi, PrintStream cikti) throws IOException {
        Path liste = kok.resolve("ai-agent/target/onaylanan.txt");
        Files.deleteIfExists(liste);
        AdayListesi adaylar = AdayListesi.oku(kok);
        if (adaylar == null) {
            cikti.println("Onaya uygun test yok. Once: bash ai-agent/run.sh uret");
            return;
        }
        cikti.println("Son uretimde iki kosuda da gecen ve kapsami artiran testler ("
                + String.join(", ", adaylar.modeller()) + "):");
        adaylar.adaylar().forEach(a -> a.testler().forEach(t -> cikti.println("  - " + t)));
        List<String> onaylanan = new ArrayList<>();
        for (UretimSonucu.Aday a : adaylar.adaylar()) {
            Kopya k = hazirla(a);
            if (k.zatenVar()) {
                cikti.println("\n" + a.yol() + ": ayni icerik zaten var (" + kok.relativize(k.hedef()) + "), atlandi.");
                continue;
            }
            cikti.println("\n----- " + a.yol() + " -> " + goreli(k.hedef()) + " -----");
            cikti.println(k.icerik());
            cikti.println("----- kapsam artisi (service+security): dal " + a.artis().dalOnce() + " -> "
                    + a.artis().dalSonra() + ", komut " + a.artis().komutOnce() + " -> " + a.artis().komutSonra());
            cikti.print("Kopyalansin mi? (evet/hayir): ");
            cikti.flush();
            String cevap = girdi.readLine();
            if (cevap != null && List.of("evet", "e").contains(cevap.strip().toLowerCase(Locale.ROOT))) {
                yaz(k);
                onaylanan.add(HEDEF_PAKET + "." + k.sinif());
                cikti.println("Kopyalandi: " + goreli(k.hedef()));
            } else {
                cikti.println("Kopyalanmadi.");
            }
        }
        if (!onaylanan.isEmpty()) {
            Files.writeString(liste, String.join(",", onaylanan), StandardCharsets.UTF_8);
        }
    }

    /**
     * Butun adaylari calisma agacina koyar (PR dalinda commitlenmek uzere); eklenen yollari
     * ai-agent/target/pr-dosyalari.txt'ye, PR aciklamasini pr-govdesi.md'ye yazar.
     */
    public int prHazirla(PrintStream cikti) throws IOException {
        AdayListesi adaylar = AdayListesi.oku(kok);
        List<String> eklenen = new ArrayList<>();
        List<UretimSonucu.Aday> eklenenAdaylar = new ArrayList<>();
        if (adaylar != null) {
            for (UretimSonucu.Aday a : adaylar.adaylar()) {
                Kopya k = hazirla(a);
                if (!k.zatenVar()) {
                    yaz(k);
                    eklenen.add(goreli(k.hedef()));
                    eklenenAdaylar.add(a);
                }
            }
        }
        Path hedef = Files.createDirectories(kok.resolve("ai-agent/target"));
        Files.write(hedef.resolve("pr-dosyalari.txt"), eklenen, StandardCharsets.UTF_8);
        Files.deleteIfExists(hedef.resolve("pr-govdesi.md"));
        if (!eklenen.isEmpty()) {
            Files.writeString(hedef.resolve("pr-govdesi.md"), govde(adaylar, eklenenAdaylar, eklenen),
                    StandardCharsets.UTF_8);
        }
        eklenen.forEach(y -> cikti.println("Eklendi: " + y));
        return 0;
    }

    /** Paket ve gerekiyorsa sinif adi degistirilmis icerik; dosya adi bos olan ilk adi alir. */
    Kopya hazirla(UretimSonucu.Aday aday) throws IOException {
        var yol = ADAY_YOLU.matcher(aday.yol());
        if (!yol.matches()) {
            throw new IOException("gecersiz aday yolu");
        }
        Path kaynak = kok.resolve(AdayListesi.KLASOR).resolve(aday.yol());
        if (!Files.isRegularFile(kaynak, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("aday dosyasi yok: " + aday.yol());
        }
        String icerik = Files.readString(kaynak, StandardCharsets.UTF_8);
        // Aday klasoru artifact'tan gelmis olabilir: denetim yeniden uygulanir
        if (!denetim.denetle(icerik).isEmpty()) {
            throw new IOException("statik denetimden gecmeyen aday: " + aday.yol());
        }
        String eski = yol.group(1) + "Tests";
        String paketli = icerik.replaceAll("(?m)^(\\s*package\\s+)" + Pattern.quote(TestDosyasiYazici.PAKET)
                + "\\s*;", "$1" + HEDEF_PAKET + ";").replace(TestDosyasiYazici.PAKET + ".", HEDEF_PAKET + ".");
        for (int n = 1; ; n++) {
            String sinif = n == 1 ? eski : yol.group(1) + n + "Tests";
            String yeni = paketli.replaceAll("\\b" + eski + "\\b", sinif);
            Path hedef = kok.resolve(HEDEF_KLASOR).resolve(sinif + ".java");
            if (!Files.exists(hedef, LinkOption.NOFOLLOW_LINKS)) {
                return new Kopya(hedef, sinif, yeni, false);
            }
            if (Files.readString(hedef, StandardCharsets.UTF_8).replace("\r\n", "\n")
                    .equals(yeni.replace("\r\n", "\n"))) {
                return new Kopya(hedef, sinif, yeni, true);
            }
        }
    }

    /** CREATE_NEW: var olan dosyanin uzerine yazmak mumkun degildir. */
    private static void yaz(Kopya k) throws IOException {
        Files.createDirectories(k.hedef().getParent());
        Files.writeString(k.hedef(), k.icerik(), StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
    }

    private String goreli(Path p) {
        return kok.relativize(p).toString().replace('\\', '/');
    }

    static String govde(AdayListesi l, List<UretimSonucu.Aday> eklenen, List<String> yollar) {
        StringBuilder s = new StringBuilder("> " + NOT + "\n\n## Hedef metotlar\n");
        l.hedefler().forEach(h -> s.append("- ").append(kod(h)).append('\n'));
        s.append("\n## Model\n").append(String.join(", ", l.modeller())).append('\n');
        s.append("\n## Kapsam artışı (service + security)\n| Ölçüm | Dal | Komut |\n|---|---|---|\n");
        l.toplamKapsam().forEach(a -> satir(s, a.ad(), a));
        for (int i = 0; i < eklenen.size(); i++) {
            satir(s, "yalnız " + kod(yollar.get(i).substring(yollar.get(i).lastIndexOf('/') + 1)), eklenen.get(i).artis());
        }
        s.append("\n## Ön kontrol (statik denetim ve derleme)\n| Dosya | Sonuç | Açıklama |\n|---|---|---|\n");
        l.dosyalar().forEach(d -> s.append("| ").append(kod(d.yol())).append(" | ").append(d.durum()).append(" | ")
                .append(d.aciklama().isEmpty() ? "" : kod(d.aciklama())).append(" |\n"));
        s.append("\n## Çalıştırma sonuçları (ağsız konteynerde, iki koşu)\n").append(l.testOzeti())
                .append("\n\n| Test | Sonuç |\n|---|---|\n");
        l.testler().stream().filter(t -> t.sonuc() != TestKutusu.Sonuc.AJAN_HATA)
                .forEach(t -> s.append("| ").append(kod(kisa(t))).append(" | ").append(t.sonuc().ad()).append(" |\n"));
        s.append("\nBu PR'a yalnızca iki koşuda da geçen ve kapsamı artıran dosyalar alındı; kalan ve kararsız test "
                + "metotları dosyalardan çıkarıldı.\n");
        s.append("\n## AJAN-HATA (modelin hata şüphesi, test çalıştırılmadı)\n");
        List<TestKutusu.TestSonucu> supheli = l.testler().stream()
                .filter(t -> t.sonuc() == TestKutusu.Sonuc.AJAN_HATA).toList();
        if (supheli.isEmpty()) {
            s.append("Yok.\n");
        }
        supheli.forEach(t -> s.append("- ").append(kod(kisa(t))).append(": ").append(kod(t.mesaj())).append('\n'));
        return s.toString();
    }

    private static void satir(StringBuilder s, String ad, UretimSonucu.Artis a) {
        s.append("| ").append(ad).append(" | ").append(a.dalOnce()).append(" → ").append(a.dalSonra()).append(" | ")
                .append(a.komutOnce()).append(" → ").append(a.komutSonra()).append(" |\n");
    }

    private static String kisa(TestKutusu.TestSonucu t) {
        return t.sinif().substring(t.sinif().lastIndexOf('.') + 1) + "#" + t.metot();
    }

    /** Model kaynakli metin kod bicimine alinir: GitHub'da bahsetme (@), baglanti ve baslik uretemesin. */
    private static String kod(String metin) {
        return "`" + metin.replaceAll("[\\r\\n]+", " ").replace('`', '\'').replace('|', '/') + "`";
    }
}
