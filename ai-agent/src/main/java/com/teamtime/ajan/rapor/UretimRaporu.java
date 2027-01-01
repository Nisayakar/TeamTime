package com.teamtime.ajan.rapor;

import com.teamtime.ajan.uretim.TestKutusu;
import com.teamtime.ajan.uretim.UretimSonucu;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * "LLM ile test uretimi" bolumu. Kapi kararindan sonra calistigi icin mevcut rapor.md ve rapor.html'in sonuna
 * eklenir; rapor yoksa yalnizca bu bolumle olusturulur. Ayrica Actions is ozeti icin uretim-ozet.md yazar.
 */
public final class UretimRaporu {

    private static final String ISARET = "<!-- llm-test-uretimi -->";

    private UretimRaporu() {
    }

    public static void yaz(Path klasor, UretimSonucu s, String cagriOzeti) throws IOException {
        Files.createDirectories(klasor);
        RaporYazici yazici = new RaporYazici();
        List<Bolum> bolumler = bolumler(s, cagriOzeti);

        ekle(klasor.resolve("rapor.md"), "\n" + ISARET + "\n" + yazici.markdown(bolumler)
                // Ilk bolum basligi bu dosyada ikinci duzeydir
                .replaceFirst("^# ", "## "), null);
        String html = yazici.html(bolumler);
        String govde = html.substring(html.indexOf("<body>") + "<body>".length(), html.indexOf("</body>"))
                .replace("<h1>", "<h2>").replace("</h1>", "</h2>");
        Path htmlDosyasi = klasor.resolve("rapor.html");
        if (Files.isRegularFile(htmlDosyasi)) {
            ekle(htmlDosyasi, ISARET + govde, "</body>");
        } else {
            Files.writeString(htmlDosyasi, html, StandardCharsets.UTF_8);
        }
        Files.writeString(klasor.resolve("uretim-ozet.md"), ozet(s, cagriOzeti), StandardCharsets.UTF_8);
    }

    /** Onceki bir kosunun bolumu varsa degistirilir. */
    private static void ekle(Path dosya, String parca, String kapanis) throws IOException {
        String icerik = Files.isRegularFile(dosya) ? Files.readString(dosya, StandardCharsets.UTF_8) : "";
        int eski = icerik.indexOf(ISARET);
        if (eski >= 0) {
            icerik = icerik.substring(0, eski) + (kapanis == null ? "" : kapanis + "</html>\n");
        }
        int yer = kapanis == null ? -1 : icerik.lastIndexOf(kapanis);
        icerik = yer < 0 ? icerik + parca : icerik.substring(0, yer) + parca + icerik.substring(yer);
        Files.writeString(dosya, icerik, StandardCharsets.UTF_8);
    }

    static List<Bolum> bolumler(UretimSonucu s, String cagriOzeti) {
        List<Bolum> b = new ArrayList<>();
        StringBuilder ozet = new StringBuilder("Sonuc pipeline kararini degistirmez; karari K1-K6 verir.");
        ozet.append("\nModel: ").append(s.modeller().isEmpty() ? "yok" : String.join(", ", s.modeller()))
                .append("\n").append(cagriOzeti).append("\nSure: ").append(s.sureSaniye()).append(" sn");
        if (s.atlanmaNedeni() != null) {
            ozet.append("\nADIM ATLANDI: ").append(s.atlanmaNedeni());
        } else {
            ozet.append('\n').append(s.testOzeti());
        }
        s.notlar().forEach(n -> ozet.append('\n').append(n));
        b.add(Bolum.yazi("LLM ile test uretimi", ozet.toString()));
        if (s.hedefler().isEmpty()) {
            return b;
        }
        b.add(new Bolum("Uretim: hedef metotlar", "",
                List.of("Metot", "Kapsam", "Calismayan satirlar", "Eksik dal satirlari"),
                s.hedefler().stream().map(h -> List.of(h.kimlik(), h.kapsam().durum().ad(),
                        h.eksikSatirlar().toString(), h.eksikDalSatirlari().toString())).toList()));
        if (s.atlanmaNedeni() != null) {
            return b;
        }
        b.add(new Bolum("Uretim: dosyalar (derleme sonucu)", "Dosyalar artifact olarak arsivlenir; depoya girmez.",
                List.of("Dosya", "Sonuc", "Aciklama"),
                s.dosyalar().stream().map(d -> List.of(d.yol(), d.durum(), d.aciklama())).toList()));
        b.add(new Bolum("Uretim: test sonuclari", "",
                List.of("Test", "Sonuc", "Mesaj"),
                s.testler().stream().map(t -> List.of(ad(t), t.sonuc().ad(), t.mesaj())).toList()));
        b.add(artis("Uretim: hedef metotlarda kapsam artisi (iki kosuda da gecen testler)", "Metot", s.hedefKapsami()));
        b.add(artis("Uretim: service + security toplaminda artis", "Olcum", s.toplamKapsam()));
        b.add(new Bolum("Uretim: kararsiz testler (elendi)",
                "Ilk kosuda gecip ikinci kosuda ayni sonucu vermeyenler; kapsam olcumune ve onaya girmez.",
                List.of("Test", "Neden"),
                s.testler().stream().filter(t -> t.sonuc() == TestKutusu.Sonuc.KARARSIZ)
                        .map(t -> List.of(ad(t), t.mesaj())).toList()));
        b.add(new Bolum("Uretim: insan onayina uygun dosyalar",
                "Testleri iki kosuda da gecen ve kapsami artiran dosyalar (yerelde: bash ai-agent/run.sh onayla).",
                List.of("Dosya", "Testler", "Dal once", "Dal sonra", "Komut once", "Komut sonra"),
                s.adaylar().stream().map(a -> List.of(a.yol(), String.join(", ", a.testler()), a.artis().dalOnce(),
                        a.artis().dalSonra(), a.artis().komutOnce(), a.artis().komutSonra())).toList()));
        List<List<String>> uyarilar = s.testler().stream()
                .filter(t -> t.sonuc() == TestKutusu.Sonuc.KALDI || t.sonuc() == TestKutusu.Sonuc.AJAN_HATA)
                .map(t -> List.of("UYARI", ad(t), t.sonuc() == TestKutusu.Sonuc.KALDI
                        ? "test kaldi: yanlis beklenti ya da gercek hata; elle bakin"
                        : "model hata supheli (test calistirilmadi): " + t.mesaj()))
                .toList();
        b.add(new Bolum("Uretim: olasi hatalar", "", List.of("Seviye", "Test", "Aciklama"), uyarilar));
        return b;
    }

    private static Bolum artis(String baslik, String ilkSutun, List<UretimSonucu.Artis> liste) {
        return new Bolum(baslik, "kapsanan/toplam",
                List.of(ilkSutun, "Dal once", "Dal sonra", "Komut once", "Komut sonra"),
                liste.stream().map(a -> List.of(a.ad(), a.dalOnce(), a.dalSonra(), a.komutOnce(), a.komutSonra()))
                        .toList());
    }

    private static String ad(TestKutusu.TestSonucu t) {
        return t.sinif().substring(t.sinif().lastIndexOf('.') + 1) + "#" + t.metot();
    }

    static String ozet(UretimSonucu s, String cagriOzeti) {
        StringBuilder m = new StringBuilder("## LLM ile test uretimi\n\n");
        if (s.atlanmaNedeni() != null) {
            return m.append("Adim atlandi: ").append(s.atlanmaNedeni()).append('\n').toString();
        }
        m.append("- Model: ").append(s.modeller().isEmpty() ? "yok" : String.join(", ", s.modeller()))
                .append("; ").append(cagriOzeti).append("\n- Hedef metot: ").append(s.hedefler().size())
                .append(", dosya: ").append(s.dosyalar().size()).append("\n- ").append(s.testOzeti()).append('\n');
        s.toplamKapsam().forEach(a -> m.append("- ").append(a.ad()).append(": dal ").append(a.dalOnce())
                .append(" -> ").append(a.dalSonra()).append(", komut ").append(a.komutOnce()).append(" -> ")
                .append(a.komutSonra()).append('\n'));
        return m.toString();
    }
}
