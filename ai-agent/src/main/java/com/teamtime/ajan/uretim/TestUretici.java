package com.teamtime.ajan.uretim;

import com.fasterxml.jackson.databind.JsonNode;
import com.teamtime.ajan.Gizlilik;
import com.teamtime.ajan.kapsam.*;
import com.teamtime.ajan.kaynak.KaynakMetot;
import com.teamtime.ajan.llm.JsonYaniti;
import com.teamtime.ajan.llm.LlmZinciri;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * LLM ile test uretimi akisi:
 * <ol>
 * <li>{@link HedefSecici#sec} - ajanin buldugu aciklardan hedef secer</li>
 * <li>{@link UretimIstemi#istem} - sistem promptu + gercek kaynak kod</li>
 * <li>{@link #modeleSor} - MODELE ISTEK burada atilir</li>
 * <li>{@link #dosyalariYaz} - cevap {@link TestDosyasiYazici#testDosyasiYaz} ile dosyaya yazilir</li>
 * <li>{@link #derleVeCalistir} - testler {@link UretilenTestCalistirici} konteynerinde calisir;
 * derleme hatasinda modele BIR kez geri gonderilir</li>
 * <li>{@link #kapsamArtisi} - gecen testlerin ekledigi kapsam olculur</li>
 * </ol>
 * Sonuc yalnizca raporlanir; pipeline kararini degistirmez.
 */
public final class TestUretici {

    private static final Duration KOSU_SURESI = Duration.ofSeconds(90);
    private static final Pattern HATALI_DOSYA = Pattern.compile("/kaynak/testler/([\\w/.$]+\\.java):\\d+: error");

    private final Path kok;
    private final LlmZinciri llm;
    private final TestKutusu kutu;
    private final KapsamOlcer olcer;
    private final UretimIstemi istemKurucu;
    private final TestDosyasiYazici yazici;
    private final StatikDenetim denetim = new StatikDenetim();
    private final Gizlilik gizlilik;
    private final int hedefSiniri;
    private final long bitis;

    /** Uretilen klasordeki dosyalarin durumu; yol -> kayit. */
    private final Map<String, UretimSonucu.Dosya> dosyalar = new LinkedHashMap<>();
    private final List<String> notlar = new ArrayList<>();

    public TestUretici(Path kok, LlmZinciri llm, TestKutusu kutu, KapsamOlcer olcer, Gizlilik gizlilik,
                       int hedefSiniri, Duration sureSiniri) {
        this.kok = kok;
        this.llm = llm;
        this.kutu = kutu;
        this.olcer = olcer;
        this.gizlilik = gizlilik;
        this.istemKurucu = new UretimIstemi(kok, gizlilik);
        this.yazici = new TestDosyasiYazici(kok);
        this.hedefSiniri = hedefSiniri;
        this.bitis = System.nanoTime() + sureSiniri.toNanos();
    }

    public UretimSonucu uret(List<KaynakMetot> metotlar) throws IOException {
        long bas = System.nanoTime();
        yazici.temizle();
        List<Path> taban = new ArrayList<>();
        for (String ad : List.of("jacoco-unit.exec", "jacoco.exec")) {
            Path p = kok.resolve("backend/target").resolve(ad);
            if (Files.isRegularFile(p)) {
                taban.add(p);
            }
        }
        if (taban.isEmpty()) {
            return atlandi("kapsam verisi yok (backend/target/jacoco*.exec); once testler kosulmali", List.of(), bas);
        }
        JacocoRaporu once = olcer.olc(taban);
        List<Hedef> hedefler = new HedefSecici().sec(metotlar, once, hedefSiniri);
        if (hedefler.isEmpty()) {
            return atlandi("hic ya da kismen kapsanan service/security metodu yok", hedefler, bas);
        }

        String istem = istemKurucu.istem(hedefler, metotlar);
        notlar.add("Istem boyutu: " + (istem.length() + UretimIstemi.SISTEM_PROMPTU.length()) + " karakter.");
        Optional<JsonNode> yanit = modeleSor(istem);
        if (yanit.isEmpty()) {
            return atlandi("LLM yok ya da yanit alinamadi (anahtar, kota, sure)", hedefler, bas);
        }
        dosyalariYaz(yanit.get());

        List<TestKutusu.TestSonucu> testler = new ArrayList<>();
        Path ekKapsam = derleVeCalistir(istem, testler);

        List<UretimSonucu.Artis> hedefArtisi = new ArrayList<>();
        List<UretimSonucu.Artis> toplamArtisi = new ArrayList<>();
        if (ekKapsam != null) {
            kapsamArtisi(metotlar, hedefler, taban, once, ekKapsam, hedefArtisi, toplamArtisi);
        }
        return new UretimSonucu(null, hedefler, List.copyOf(dosyalar.values()), testler, hedefArtisi, toplamArtisi,
                llm.kullanilan(), tumNotlar(), sure(bas));
    }

    /** Modele istek burada atilir: sistem promptu + istem gider, "dosyalar" tasiyan JSON beklenir. */
    private Optional<JsonNode> modeleSor(String istem) {
        if (kalan().toSeconds() < 10) {
            notlar.add("Sure siniri doldu, modele yeni istek atilmadi.");
            return Optional.empty();
        }
        return llm.sor(UretimIstemi.SISTEM_PROMPTU, istem, m -> {
            Optional<JsonNode> dizi = JsonYaniti.dizi(m, "dosyalar");
            if (dizi.isEmpty()) {
                notlar.add("Reddedilen yanit (" + m.length() + " karakter), basi: "
                        + gizlilik.maskele(m.substring(0, Math.min(160, m.length()))).replaceAll("\\s+", " "));
            }
            return dizi;
        });
    }

    /** Modelin cevabi burada dosyaya yazilir: once statik denetim, sonra yol kurali. */
    private void dosyalariYaz(JsonNode liste) throws IOException {
        for (JsonNode n : liste) {
            String yol = n.path("yol").asText("");
            String icerik = n.path("icerik").asText("");
            List<String> yasak = denetim.denetle(icerik);
            if (!yasak.isEmpty()) {
                dosyalar.put(yol, new UretimSonucu.Dosya(yol, "reddedildi", "statik denetim: "
                        + String.join("; ", yasak)));
                continue;
            }
            try {
                yazici.testDosyasiYaz(yol, icerik);
                dosyalar.put(yol, new UretimSonucu.Dosya(yol, "derlendi", ""));
            } catch (TestDosyasiYazici.Reddedildi e) {
                dosyalar.put(yol, new UretimSonucu.Dosya(yol, "reddedildi", e.getMessage()));
            }
        }
    }

    /**
     * Derler ve calistirir. Derlenmeyen dosyalar modele bir kez geri gonderilir; yine derlenmezse atilir ve
     * kalanlar calistirilir.
     *
     * @param testler gecen/kalan sonuclar buraya yazilir
     * @return yalnizca gecen testlerin kapsam dosyasi; yoksa null
     */
    private Path derleVeCalistir(String istem, List<TestKutusu.TestSonucu> testler) throws IOException {
        boolean duzeltmeHakki = true;
        while (!yazilanlar().isEmpty()) {
            TestKutusu.Kosu kosu = kutu.calistir(yazici.klasor(), List.of(), kosuSuresi());
            if (kosu.hata() != null) {
                notlar.add(kosu.hata());
                return null;
            }
            if (kosu.derlendi()) {
                testler.addAll(kosu.testler().stream().map(this::maskele).toList());
                return gecenlerinKapsami(kosu);
            }
            Map<String, String> hatalar = derlemeHatalari(kosu.derlemeCiktisi());
            if (duzeltmeHakki) {
                duzeltmeHakki = false;
                duzelt(istem, kosu.derlemeCiktisi(), hatalar);
            } else {
                at(hatalar);
            }
        }
        return null;
    }

    private void duzelt(String istem, String derlemeCiktisi, Map<String, String> hatalar) throws IOException {
        Map<String, String> icerikler = new LinkedHashMap<>();
        for (String yol : hatalar.keySet()) {
            icerikler.put(yol, Files.readString(yazici.klasor().resolve(yol), StandardCharsets.UTF_8));
        }
        notlar.add("Derleme hatasi: " + hatalar.size() + " dosya modele bir kez geri gonderildi.");
        Optional<JsonNode> yanit = modeleSor(istemKurucu.duzeltmeIstemi(istem, derlemeCiktisi, icerikler));
        if (yanit.isEmpty()) {
            at(hatalar);
            return;
        }
        // Yalnizca hatali dosyalarin yeni surumu kabul edilir
        Set<String> gelen = new HashSet<>();
        for (JsonNode n : yanit.get()) {
            String yol = n.path("yol").asText("");
            if (!hatalar.containsKey(yol)) {
                continue;
            }
            Files.delete(yazici.klasor().resolve(yol));
            dosyalariYaz(new com.fasterxml.jackson.databind.ObjectMapper().createArrayNode().add(n));
            gelen.add(yol);
            if (dosyalar.get(yol).durum().equals("derlendi")) {
                dosyalar.put(yol, new UretimSonucu.Dosya(yol, "duzeltilip derlendi", ""));
            }
        }
        // Model geri vermedigi dosyayi duzeltmemistir
        Map<String, String> gelmeyen = new LinkedHashMap<>(hatalar);
        gelmeyen.keySet().removeAll(gelen);
        at(gelmeyen);
    }

    private void at(Map<String, String> hatalar) throws IOException {
        for (var h : hatalar.entrySet()) {
            Files.deleteIfExists(yazici.klasor().resolve(h.getKey()));
            dosyalar.put(h.getKey(), new UretimSonucu.Dosya(h.getKey(), "derlenemedi, atildi", h.getValue()));
        }
    }

    /** Hatali dosya -> ilk hata satiri. Hata hicbir dosyaya baglanamiyorsa hepsi hatali sayilir. */
    private Map<String, String> derlemeHatalari(String cikti) {
        Map<String, String> sonuc = new LinkedHashMap<>();
        List<String> satirlar = cikti.lines().toList();
        for (String satir : satirlar) {
            Matcher m = HATALI_DOSYA.matcher(satir);
            if (m.find() && yazilanlar().contains(m.group(1))) {
                sonuc.putIfAbsent(m.group(1), gizlilik.maskele(satir.replace("/kaynak/testler/", "")));
            }
        }
        if (sonuc.isEmpty()) {
            yazilanlar().forEach(y -> sonuc.put(y, "derleme hatasi: "
                    + gizlilik.maskele(satirlar.isEmpty() ? "?" : satirlar.get(0))));
        }
        return sonuc;
    }

    private List<String> yazilanlar() {
        return dosyalar.keySet().stream()
                .filter(y -> dosyalar.get(y).durum().endsWith("derlendi"))
                .filter(y -> Files.isRegularFile(yazici.klasor().resolve(y))).toList();
    }

    /** "Gecen testlerle" kapsam: kalan test varsa onlar haric bir kez daha kosulur. */
    private Path gecenlerinKapsami(TestKutusu.Kosu kosu) throws IOException {
        List<String> kalanlar = kosu.testler().stream().filter(t -> t.sonuc() == TestKutusu.Sonuc.KALDI)
                .map(t -> t.sinif() + "#" + t.metot()).distinct().toList();
        if (kosu.testler().stream().noneMatch(t -> t.sonuc() == TestKutusu.Sonuc.GECTI)) {
            return null;
        }
        if (kalanlar.isEmpty()) {
            return kosu.kapsamDosyasi();
        }
        // Calisma klasoru ikinci kosuda temizlenir; ilk kosunun dosyasi gerekmez
        TestKutusu.Kosu yalnizGecen = kutu.calistir(yazici.klasor(), kalanlar, kosuSuresi());
        if (yalnizGecen.hata() != null || yalnizGecen.kapsamDosyasi() == null) {
            notlar.add("Kapsam artisi olculemedi (yalnizca gecen testlerin kosusu basarisiz).");
            return null;
        }
        return yalnizGecen.kapsamDosyasi();
    }

    private void kapsamArtisi(List<KaynakMetot> metotlar, List<Hedef> hedefler, List<Path> taban, JacocoRaporu once,
                              Path ek, List<UretimSonucu.Artis> hedefArtisi, List<UretimSonucu.Artis> toplamArtisi)
            throws IOException {
        List<Path> hepsi = new ArrayList<>(taban);
        hepsi.add(ek);
        JacocoRaporu sonra = olcer.olc(hepsi);
        KapsamEslestirici eslestirici = new KapsamEslestirici();
        Map<String, MetotKapsami> yeni = new HashMap<>();
        eslestirici.eslestir(metotlar, sonra).forEach(k -> yeni.put(k.metot().kimlik(), k));
        for (Hedef h : hedefler) {
            MetotKapsami y = yeni.get(h.kimlik());
            hedefArtisi.add(new UretimSonucu.Artis(h.kimlik(), oran(h.kapsam().dal()), oran(y.dal()),
                    oran(h.kapsam().komut()), oran(y.komut())));
        }
        toplamArtisi.add(toplam("unit + integration + uretilen", metotlar, once, sonra));
        // Yalnizca unit olcumune gore artis (integration testlerinin zaten calistirdigi dallar da gorunur)
        Path unit = kok.resolve("backend/target/jacoco-unit.exec");
        if (Files.isRegularFile(unit)) {
            toplamArtisi.add(toplam("unit + uretilen", metotlar, olcer.olc(List.of(unit)),
                    olcer.olc(List.of(unit, ek))));
        }
    }

    /** Service ve security metotlarinin toplami. */
    private static UretimSonucu.Artis toplam(String ad, List<KaynakMetot> metotlar, JacocoRaporu once,
                                             JacocoRaporu sonra) {
        FiltreKurallari filtre = new FiltreKurallari();
        KapsamEslestirici eslestirici = new KapsamEslestirici();
        Sayac[] s = {Sayac.BOS, Sayac.BOS, Sayac.BOS, Sayac.BOS};
        List<KaynakMetot> onemli = metotlar.stream().filter(m -> filtre.grup(m) == FiltreKurallari.Grup.ONEMLI
                && filtre.unitTestiBeklenir(m)).toList();
        eslestirici.eslestir(onemli, once).forEach(k -> {
            s[0] = s[0].topla(k.dal());
            s[2] = s[2].topla(k.komut());
        });
        eslestirici.eslestir(onemli, sonra).forEach(k -> {
            s[1] = s[1].topla(k.dal());
            s[3] = s[3].topla(k.komut());
        });
        return new UretimSonucu.Artis(ad, oran(s[0]), oran(s[1]), oran(s[2]), oran(s[3]));
    }

    private static String oran(Sayac s) {
        return s.kapsanan() + "/" + s.toplam() + " (%" + s.yuzde() + ")";
    }

    private TestKutusu.TestSonucu maskele(TestKutusu.TestSonucu t) {
        String mesaj = gizlilik.maskele(t.mesaj());
        return new TestKutusu.TestSonucu(t.sinif(), t.metot(), t.sonuc(),
                mesaj.length() > 300 ? mesaj.substring(0, 300) + "..." : mesaj);
    }

    private Duration kalan() {
        return Duration.ofNanos(Math.max(0, bitis - System.nanoTime()));
    }

    /** Sure dolmak uzereyken bile yazilmis testler calisabilsin. */
    private Duration kosuSuresi() {
        Duration k = kalan();
        return k.compareTo(KOSU_SURESI) > 0 ? KOSU_SURESI : k.toSeconds() < 45 ? Duration.ofSeconds(45) : k;
    }

    private List<String> tumNotlar() {
        List<String> sonuc = new ArrayList<>(notlar);
        sonuc.addAll(llm.notlar());
        return sonuc;
    }

    private UretimSonucu atlandi(String neden, List<Hedef> hedefler, long bas) {
        return new UretimSonucu(neden, hedefler, List.of(), List.of(), List.of(), List.of(), llm.kullanilan(),
                tumNotlar(), sure(bas));
    }

    private static long sure(long bas) {
        return Duration.ofNanos(System.nanoTime() - bas).toSeconds();
    }
}
