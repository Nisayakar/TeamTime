package com.teamtime.ajan.rapor;

import com.teamtime.ajan.Gizlilik;
import com.teamtime.ajan.gereksinim.GereksinimEslestirici;
import com.teamtime.ajan.hata.HataAnalizi;
import com.teamtime.ajan.hata.TestSonucuOkuyucu;
import com.teamtime.ajan.kesif.KesifSonucu;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Gereksinim, kesif ve hata analizi bolumleri. */
public final class EkBolumler {

    private EkBolumler() {
    }

    static List<Bolum> gereksinim(GereksinimEslestirici.Sonuc g) {
        if (g == null) {
            return List.of(Bolum.yazi("Testi olmayan gereksinimler",
                    "Degerlendirilemedi: ai-agent/gereksinimler.json yok."));
        }
        return List.of(new Bolum("Testi olmayan gereksinimler",
                "Bilgi amaclidir, kapi kurali degildir. Yalnizca uygulanmis gereksinimler. Eslestirme yontemi: "
                        + g.yontem() + "\n" + g.testsiz().size() + " / " + g.eslesmeler().size()
                        + " gereksinimin testi bulunamadi.",
                List.of("Id", "Modul", "Gereksinim", "Kaynak"),
                g.testsiz().stream().map(r -> List.of(r.id(), r.modul(), r.aciklama(), r.kaynak())).toList()),
                new Bolum("Gereksinim - test eslesmeleri",
                        "Testi olan gereksinimlerin dayandigi testler. Eslestirme tahmindir; gozden gecirin.",
                        List.of("Id", "Gereksinim", "Eslesen testler"),
                        g.eslesmeler().stream().filter(e -> !e.testler().isEmpty())
                                .map(e -> List.of(e.gereksinim().id(), e.gereksinim().aciklama(),
                                        String.join("; ", e.testler()))).toList()),
                new Bolum("Planlanan, henuz uygulanmamis", "Belgede olup uygulamada olmayanlar; test beklenmez.",
                        List.of("Id", "Modul", "Gereksinim"),
                        g.planlanan().stream().map(r -> List.of(r.id(), r.modul(), r.aciklama())).toList()));
    }

    static List<Bolum> kesif(KesifSonucu k) {
        if (k == null) {
            return List.of(Bolum.yazi("Kesif testleri",
                    "Calistirilmadi. E2E ortami acikken: bash ai-agent/run.sh kesif"));
        }
        List<Bolum> b = new ArrayList<>();
        StringBuilder not = new StringBuilder("Kosu: " + k.olusturma() + "\nHedef: " + k.hedef());
        k.notlar().forEach(n -> not.append('\n').append(n));
        k.kullanilmayanIstisnalar().forEach(s -> not.append('\n').append(eskiIstisna(s)));
        b.add(new Bolum("Kesif testleri", not.toString(),
                List.of("Kontrol", "Aciklama", "Gecen", "Kalan", "Kabul edilen", "Sonuc"),
                k.kontroller().stream().map(c -> List.of(String.valueOf(c.no()), c.ad(), String.valueOf(c.gecen()),
                        String.valueOf(c.kalan().size()),
                        String.valueOf(k.kabulEdilen().stream().filter(x -> x.kontrol() == c.no()).count()),
                        c.kalan().isEmpty() ? "GECTI" : "KALDI")).toList()));
        b.add(new Bolum("Kesif: yanit sureleri (kontrol 7)",
                "Kayitli ve kayitsiz hesap icin medyan yanit suresi; fark esigi asarsa ihlal.",
                List.of("Uc nokta", "Ornek (grup basina)", "Kayitli (ms)", "Kayitsiz (ms)", "Fark (ms)",
                        "Esik (ms)", "Sonuc"),
                k.sureler().stream().map(s -> List.of(s.uc(), String.valueOf(s.ornek()),
                        String.valueOf(s.kayitliMs()), String.valueOf(s.kayitsizMs()),
                        String.format(java.util.Locale.ROOT, "%.1f", Math.abs(s.kayitliMs() - s.kayitsizMs())),
                        String.valueOf(s.esikMs()),
                        Math.abs(s.kayitliMs() - s.kayitsizMs()) <= s.esikMs() ? "GECTI" : "KALDI")).toList()));
        b.add(new Bolum("Kesif: performans butcesi (kontrol 8)",
                "Kimligi dogrulanmis okuma uclarina es zamanli yuk; p95 esigi ya da 5xx orani asilirsa ihlal. "
                        + "p95 esigin az ustunde kalirsa olcum bir kez tekrarlanir ve iyi olani alinir "
                        + "(\"Ilk p95\" sutunu dolu olanlar).",
                List.of("Uc nokta", "Istek", "Medyan (ms)", "p95 (ms)", "Hata (5xx)", "p95 esigi (ms)",
                        "Ilk p95 (ms)", "Sonuc"),
                k.performans().stream().map(p -> List.of(p.uc(), String.valueOf(p.istek()),
                        String.valueOf(p.medyanMs()), String.valueOf(p.p95Ms()), String.valueOf(p.hata()),
                        String.valueOf(p.esikMs()), p.ilkP95Ms() == null ? "-" : String.valueOf(p.ilkP95Ms()),
                        p.gecti() ? "GECTI" : "KALDI")).toList()));
        b.add(new Bolum("Kesif: kabul edilen riskler",
                "ai-agent/kabul-edilen-riskler.txt ile bilincli kabul edildi; K6'ya girmez.",
                List.of("Kontrol", "Uc nokta", "Gerekce", "Gercek yanit"),
                k.kabulEdilen().stream().map(x -> List.of(String.valueOf(x.kontrol()), x.uc(), x.gerekce(),
                        x.gercek())).toList()));
        b.add(bulgular("Kesif: kalan kontroller", "1-5, 7 ve 8 K6 kuralina girer; 6 uyari disinda raporlanir.",
                k.kontroller().stream().flatMap(c -> c.kalan().stream().map(x ->
                        List.of(String.valueOf(c.no()), x.istek(), x.beklenen(), x.gercek()))).toList()));
        b.add(bulgular("Kesif: uyarilar", "Baska kullanicilarin kisisel verisi; kural ihlali sayilmaz.",
                k.uyarilar().stream().map(x -> List.of("6", x.istek(), x.beklenen(), x.gercek())).toList()));
        long uyumsuz = k.senaryolar().stream().filter(s -> !s.uyumlu()).count();
        b.add(new Bolum("Kesif: LLM senaryolari", "Beklenti yanlis olabilir; sonuclar uyaridir.\n"
                + k.senaryolar().size() + " senaryo calisti, " + uyumsuz + " tanesi beklentiyle uyusmadi.",
                List.of("Sonuc", "Istek", "Beklenen", "Gercek yanit", "Gerekce"),
                k.senaryolar().stream().filter(s -> !s.uyumlu())
                        .map(s -> List.of("UYARI", s.istek(), s.beklenen(), s.yanit(), s.gerekce())).toList()));
        b.add(Bolum.yazi("Kesif: kimlik dogrulamasi istemeyen uc noktalar (SecurityConfig)",
                String.join("\n", k.acikUclar())));
        return b;
    }

    /** Rapor ve konsol icin ayni uyari metni. */
    public static String eskiIstisna(String satir) {
        return "UYARI: kabul edilen risk artik tetiklenmiyor, istisna dosyasindan silin: " + satir;
    }

    private static Bolum bulgular(String baslik, String metin, List<List<String>> satirlar) {
        return new Bolum(baslik, metin, List.of("Kontrol", "Istek", "Beklenen", "Gercek yanit"), satirlar);
    }

    /** kesif.md */
    public static void kesifRaporu(Path dosya, KesifSonucu k) throws IOException {
        Files.writeString(dosya, new RaporYazici().markdown(kesif(k)), StandardCharsets.UTF_8);
    }

    /** hata-analizi.md */
    public static void hataRaporu(Path dosya, HataAnalizi.Sonuc s, Gizlilik gizlilik) throws IOException {
        TestSonucuOkuyucu.Sonuc t = s.testler();
        List<Bolum> b = new ArrayList<>();
        StringBuilder ozet = new StringBuilder("Okunan rapor: " + t.rapor() + ", test: " + t.test()
                + ", basarisiz: " + t.basarisiz().size());
        s.notlar().forEach(n -> ozet.append('\n').append(n));
        b.add(Bolum.yazi("TeamTime hata analizi", ozet.toString()));
        b.add(new Bolum("Basarisiz testler", "", List.of("Test", "Tur", "Mesaj", "Olasi neden", "Oneri"),
                t.basarisiz().stream().map(h -> {
                    HataAnalizi.Analiz a = s.analizler().get(h.kimlik());
                    String mesaj = gizlilik.maskele(h.mesaj().length() > 300 ? h.mesaj().substring(0, 300) + "..."
                            : h.mesaj());
                    return List.of(h.kimlik(), h.tur(), mesaj, a == null ? "-" : a.olasiNeden(),
                            a == null ? "-" : a.oneri());
                }).toList()));
        b.add(new Bolum("Log", s.logDegerlendirmesi(), List.of("Logdaki hata satirlari"),
                s.logHatalari().stream().map(List::of).toList()));
        Files.createDirectories(dosya.getParent());
        Files.writeString(dosya, new RaporYazici().markdown(b), StandardCharsets.UTF_8);
    }
}
