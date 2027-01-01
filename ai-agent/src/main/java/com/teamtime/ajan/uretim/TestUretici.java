package com.teamtime.ajan.uretim;

import com.fasterxml.jackson.databind.JsonNode;
import com.teamtime.ajan.Gizlilik;
import com.teamtime.ajan.kapsam.*;
import com.teamtime.ajan.kaynak.JavaKaynakCozumleyici;
import com.teamtime.ajan.kaynak.KaynakMetot;
import com.teamtime.ajan.llm.JsonYaniti;
import com.teamtime.ajan.llm.LlmZinciri;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * LLM ile test uretimi akisi:
 * <ol>
 * <li>{@link HedefSecici#sec} - ajanin buldugu aciklardan hedef secer</li>
 * <li>{@link UretimIstemi#istem} - sistem promptu + gercek kaynak kod</li>
 * <li>{@link #modeleSor} - MODELE ISTEK burada atilir</li>
 * <li>{@link #dosyalariYaz} - cevap {@link TestDosyasiYazici#testDosyasiYaz} ile dosyaya yazilir</li>
 * <li>{@link #derleVeCalistir} - testler {@link UretilenTestCalistirici} konteynerinde calisir;
 * derleme hatasinda modele BIR kez geri gonderilir</li>
 * <li>{@link #kararliliginiDogrula} - gecen testler ikinci kez calistirilir; sonucu degisen elenir</li>
 * <li>{@link #kapsamArtisi} - iki kosuda da gecen testlerin ekledigi kapsam olculur</li>
 * </ol>
 * Sonuc yalnizca raporlanir; pipeline kararini degistirmez.
 */
public final class TestUretici {

    private static final Duration KOSU_SURESI = Duration.ofSeconds(90);
    /** Kararsiz test ayiklandikca yeniden kosulur; bu kadar kosuda durulmuyorsa vazgecilir. */
    private static final int EN_FAZLA_DOGRULAMA = 3;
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
    private final SureButcesi butce;
    private final Path adayKlasoru;
    private final JavaKaynakCozumleyici cozumleyici = new JavaKaynakCozumleyici();

    /** Uretilen klasordeki dosyalarin durumu; yol -> kayit. */
    private final Map<String, UretimSonucu.Dosya> dosyalar = new LinkedHashMap<>();
    private final List<String> notlar = new ArrayList<>();

    public TestUretici(Path kok, LlmZinciri llm, TestKutusu kutu, KapsamOlcer olcer, Gizlilik gizlilik,
                       int hedefSiniri, SureButcesi butce) {
        this.kok = kok;
        this.llm = llm;
        this.kutu = kutu;
        this.olcer = olcer;
        this.gizlilik = gizlilik;
        this.istemKurucu = new UretimIstemi(kok, gizlilik);
        this.yazici = new TestDosyasiYazici(kok);
        this.hedefSiniri = hedefSiniri;
        this.butce = butce;
        this.adayKlasoru = kok.resolve(AdayListesi.KLASOR);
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

        // Istem saglayiciya gore kurulur: kucuk pencereli modele daha az hedef ve kisa baglam gider
        AtomicReference<Istem> son = new AtomicReference<>();
        List<Hedef> secilen = hedefler;
        Optional<JsonNode> yanit = modeleSor(sinir -> {
            son.set(sigdir(secilen, metotlar, sinir));
            return son.get().metin();
        });
        if (son.get() != null) {
            if (son.get().hedefler().size() < secilen.size()) {
                notlar.add("Istem modelin penceresine gore daraltildi: " + secilen.size() + " hedeften "
                        + son.get().hedefler().size() + " tanesi soruldu.");
            }
            hedefler = son.get().hedefler();
            notlar.add("Istem boyutu: " + (son.get().metin().length() + UretimIstemi.SISTEM_PROMPTU.length())
                    + " karakter.");
        }
        if (yanit.isEmpty()) {
            return atlandi("LLM yok ya da yanit alinamadi (anahtar, kota, sure)", hedefler, bas);
        }
        dosyalariYaz(yanit.get());

        List<TestKutusu.TestSonucu> testler = new ArrayList<>();
        Map<String, Path> kapsam = Map.of();
        TestKutusu.Kosu ilk = derleVeCalistir(hedefler, metotlar);
        if (ilk != null) {
            testler.addAll(ilk.testler().stream().map(this::maskele).toList());
            kapsam = kararliliginiDogrula(testler);
        }

        List<UretimSonucu.Artis> hedefArtisi = new ArrayList<>();
        List<UretimSonucu.Artis> toplamArtisi = new ArrayList<>();
        List<UretimSonucu.Aday> adaylar = new ArrayList<>();
        if (!kapsam.isEmpty()) {
            kapsamArtisi(metotlar, hedefler, taban, once, List.copyOf(kapsam.values()), hedefArtisi, toplamArtisi);
            adaylar = adaylar(metotlar, taban, once, kapsam, testler);
        }
        UretimSonucu sonuc = new UretimSonucu(null, hedefler, List.copyOf(dosyalar.values()), testler, hedefArtisi,
                toplamArtisi, llm.kullanilan(), tumNotlar(), sure(bas), adaylar);
        AdayListesi.yaz(kok, sonuc);
        return sonuc;
    }

    private record Istem(List<Hedef> hedefler, String metin) {
    }

    /**
     * Sinirsiz saglayiciya butun hedefler tam baglamla gider. Sinirliysa baglam daraltilir ve hedefler sondan
     * azaltilir; duzeltme istemine yer kalsin diye sinirin dortte ucu hedeflenir. Tek hedef de sigmiyorsa
     * saglayici istemi reddeder.
     */
    private Istem sigdir(List<Hedef> hedefler, List<KaynakMetot> metotlar, int sinir) {
        try {
            String metin = istemKurucu.istem(hedefler, metotlar);
            int butce = sinir / 4 * 3 - UretimIstemi.SISTEM_PROMPTU.length();
            int adet = hedefler.size();
            if (metin.length() <= butce) {
                return new Istem(hedefler, metin);
            }
            metin = istemKurucu.darIstem(hedefler, metotlar);
            while (metin.length() > butce && adet > 1) {
                metin = istemKurucu.darIstem(hedefler.subList(0, --adet), metotlar);
            }
            return new Istem(List.copyOf(hedefler.subList(0, adet)), metin);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Modele istek burada atilir: sistem promptu + istem gider, "dosyalar" tasiyan JSON beklenir. */
    private Optional<JsonNode> modeleSor(IntFunction<String> istem) {
        if (butce.istek(SureButcesi.EN_KISA_ISTEK).isZero()) {
            notlar.add("Sure siniri doldu, modele yeni istek atilmadi.");
            return Optional.empty();
        }
        return llm.sorSigdirarak(UretimIstemi.SISTEM_PROMPTU, istem, m -> {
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
     * @return ilk kosu; calistirilacak dosya kalmadiysa ya da konteyner sonuc vermediyse null
     */
    private TestKutusu.Kosu derleVeCalistir(List<Hedef> hedefler, List<KaynakMetot> metotlar) throws IOException {
        boolean duzeltmeHakki = true;
        while (!yazilanlar().isEmpty()) {
            TestKutusu.Kosu kosu = kutu.calistir(yazici.klasor(), kosuSuresi());
            if (kosu.hata() != null) {
                notlar.add(kosu.hata());
                return null;
            }
            if (kosu.derlendi()) {
                return kosu;
            }
            Map<String, String> hatalar = derlemeHatalari(kosu.derlemeCiktisi());
            if (duzeltmeHakki) {
                duzeltmeHakki = false;
                duzelt(hatalininHedefleri(hedefler, hatalar), metotlar, kosu.derlemeCiktisi(), hatalar);
            } else {
                at(hatalar);
            }
        }
        return null;
    }

    /** Duzeltme istemine yalnizca hatali dosyalarin hedefleri girer: istem kucuk, yanit hizli olur. */
    private static List<Hedef> hatalininHedefleri(List<Hedef> hedefler, Map<String, String> hatalar) {
        List<Hedef> ilgili = hedefler.stream().filter(h -> hatalar.keySet().stream()
                .anyMatch(y -> y.endsWith("/" + h.kapsam().metot().sinif() + "UretilenTests.java"))).toList();
        return ilgili.isEmpty() ? hedefler : ilgili;
    }

    private void duzelt(List<Hedef> hedefler, List<KaynakMetot> metotlar, String derlemeCiktisi,
                        Map<String, String> hatalar) throws IOException {
        Map<String, String> icerikler = new LinkedHashMap<>();
        for (String yol : hatalar.keySet()) {
            icerikler.put(yol, Files.readString(yazici.klasor().resolve(yol), StandardCharsets.UTF_8));
        }
        notlar.add("Derleme hatasi: " + hatalar.size() + " dosya modele bir kez geri gonderildi.");
        Optional<JsonNode> yanit = modeleSor(sinir -> {
            String baglam = sigdir(hedefler, metotlar, sinir).metin();
            boolean sinirli = sinir != Integer.MAX_VALUE;
            // Mevcut testler derleme hatasini duzeltmek icin gerekmez
            return istemKurucu.duzeltmeIstemi(UretimIstemi.mevcutTestsiz(baglam), derlemeCiktisi, icerikler,
                    sinirli ? 2_500 : 6_000);
        });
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
                sonuc.putIfAbsent(m.group(1), kisalt(gizlilik.maskele(satir.replace("/kaynak/testler/", ""))));
            }
        }
        if (sonuc.isEmpty()) {
            yazilanlar().forEach(y -> sonuc.put(y, "derleme hatasi: "
                    + kisalt(gizlilik.maskele(satirlar.isEmpty() ? "?" : satirlar.get(0)))));
        }
        return sonuc;
    }

    /** Modelin yazdigi adlar hata satirini rapora ve PR aciklamasina sigmayacak kadar uzatabiliyor. */
    private static String kisalt(String satir) {
        return satir.length() > 300 ? satir.substring(0, 300) + "..." : satir;
    }

    private List<String> yazilanlar() {
        return dosyalar.keySet().stream()
                .filter(y -> dosyalar.get(y).durum().endsWith("derlendi"))
                .filter(y -> Files.isRegularFile(yazici.klasor().resolve(y))).toList();
    }

    /**
     * Ilk kosuda gecen testleri ayni konteyner ortaminda ikinci kez calistirir. Aday klasorune yalnizca gecen
     * testler kalacak sekilde kopyalanir (kalan ve kararsiz metotlar silinir); boylece onaya sunulan icerik
     * dogrulanan icerikle aynidir.
     *
     * @param testler ilk kosunun sonuclari; sonucu degisenler KARARSIZ yapilir
     * @return iki kosuda da gecen testlerin sinif basina kapsam dosyalari; yoksa bos
     */
    private Map<String, Path> kararliliginiDogrula(List<TestKutusu.TestSonucu> testler) throws IOException {
        Set<String> gecen = gecenler(testler);
        Set<String> cikarilacak = testler.stream().filter(t -> t.sonuc() == TestKutusu.Sonuc.KALDI)
                .map(TestUretici::kimlik).collect(Collectors.toSet());
        for (String yol : yazilanlar()) {
            if (gecen.stream().anyMatch(k -> dosyaninTesti(yol, k))) {
                Path hedef = adayKlasoru.resolve(yol);
                Files.createDirectories(hedef.getParent());
                Files.writeString(hedef, cozumleyici.metotlariCikar(
                        Files.readString(yazici.klasor().resolve(yol), StandardCharsets.UTF_8),
                        yontemler(yol, cikarilacak)), StandardCharsets.UTF_8);
            }
        }
        for (int tur = 1; tur <= EN_FAZLA_DOGRULAMA && !gecen.isEmpty(); tur++) {
            TestKutusu.Kosu kosu = kutu.calistir(adayKlasoru, kosuSuresi());
            if (kosu.hata() != null || !kosu.derlendi()) {
                notlar.add("Ikinci kosu sonuc vermedi: " + (kosu.hata() != null ? kosu.hata() : "derlenemedi"));
                break;
            }
            Set<String> simdi = gecenler(kosu.testler());
            Set<String> degisen = new LinkedHashSet<>(gecen);
            degisen.removeAll(simdi);
            if (degisen.isEmpty()) {
                return kosu.kapsam();
            }
            kararsizYap(testler, degisen, "iki kosuda sonucu degisti");
            gecen.removeAll(degisen);
            for (String yol : yazilanlar()) {
                Path aday = adayKlasoru.resolve(yol);
                if (!Files.isRegularFile(aday)) {
                    continue;
                }
                if (gecen.stream().noneMatch(k -> dosyaninTesti(yol, k))) {
                    Files.delete(aday);
                } else {
                    Files.writeString(aday, cozumleyici.metotlariCikar(
                            Files.readString(aday, StandardCharsets.UTF_8), yontemler(yol, degisen)),
                            StandardCharsets.UTF_8);
                }
            }
        }
        // Dogrulanamayan hicbir test "gecti" sayilmaz
        kararsizYap(testler, gecen, "ikinci kosuda dogrulanamadi");
        UretilenTestCalistirici.sil(adayKlasoru);
        return Map.of();
    }

    /** "Sinif#metot" (paketsiz); metodun butun cagrilari gectiyse. */
    private static Set<String> gecenler(List<TestKutusu.TestSonucu> testler) {
        Set<String> gecen = testler.stream().filter(t -> t.sonuc() == TestKutusu.Sonuc.GECTI)
                .map(TestUretici::kimlik).collect(Collectors.toCollection(LinkedHashSet::new));
        testler.stream().filter(t -> t.sonuc() != TestKutusu.Sonuc.GECTI).forEach(t -> gecen.remove(kimlik(t)));
        return gecen;
    }

    private static String kimlik(TestKutusu.TestSonucu t) {
        return t.sinif().substring(t.sinif().lastIndexOf('.') + 1) + "#" + t.metot();
    }

    private static String sinifAdi(String yol) {
        return yol.substring(yol.lastIndexOf('/') + 1, yol.length() - ".java".length());
    }

    private static boolean dosyaninTesti(String yol, String kimlik) {
        String sinif = sinifAdi(yol);
        return kimlik.startsWith(sinif + "#") || kimlik.startsWith(sinif + "$");
    }

    private static Set<String> yontemler(String yol, Set<String> kimlikler) {
        return kimlikler.stream().filter(k -> dosyaninTesti(yol, k)).collect(Collectors.toSet());
    }

    private static void kararsizYap(List<TestKutusu.TestSonucu> testler, Set<String> kimlikler, String neden) {
        testler.replaceAll(t -> kimlikler.contains(kimlik(t))
                ? new TestKutusu.TestSonucu(t.sinif(), t.metot(), TestKutusu.Sonuc.KARARSIZ, neden) : t);
    }

    /** Tek basina kapsami artiran dosyalar aday kalir; digerleri aday klasorunden silinir. */
    private List<UretimSonucu.Aday> adaylar(List<KaynakMetot> metotlar, List<Path> taban, JacocoRaporu once,
                                            Map<String, Path> kapsam, List<TestKutusu.TestSonucu> testler)
            throws IOException {
        Set<String> gecen = gecenler(testler);
        List<UretimSonucu.Aday> sonuc = new ArrayList<>();
        for (String yol : yazilanlar()) {
            Path exec = kapsam.get(TestDosyasiYazici.PAKET + "." + sinifAdi(yol));
            Path aday = adayKlasoru.resolve(yol);
            if (!Files.isRegularFile(aday)) {
                continue;
            }
            if (exec != null) {
                List<Path> hepsi = new ArrayList<>(taban);
                hepsi.add(exec);
                Sayac[] s = onemliToplam(metotlar, once, olcer.olc(hepsi));
                if (s[1].kapsanan() > s[0].kapsanan() || s[3].kapsanan() > s[2].kapsanan()) {
                    sonuc.add(new UretimSonucu.Aday(yol,
                            gecen.stream().filter(k -> dosyaninTesti(yol, k)).toList(), artis(yol, s)));
                    continue;
                }
            }
            Files.delete(aday);
        }
        return sonuc;
    }

    private void kapsamArtisi(List<KaynakMetot> metotlar, List<Hedef> hedefler, List<Path> taban, JacocoRaporu once,
                              List<Path> ek, List<UretimSonucu.Artis> hedefArtisi, List<UretimSonucu.Artis> toplamArtisi)
            throws IOException {
        List<Path> hepsi = new ArrayList<>(taban);
        hepsi.addAll(ek);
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
            List<Path> unitVeEk = new ArrayList<>(List.of(unit));
            unitVeEk.addAll(ek);
            toplamArtisi.add(toplam("unit + uretilen", metotlar, olcer.olc(List.of(unit)), olcer.olc(unitVeEk)));
        }
    }

    private static UretimSonucu.Artis toplam(String ad, List<KaynakMetot> metotlar, JacocoRaporu once,
                                             JacocoRaporu sonra) {
        return artis(ad, onemliToplam(metotlar, once, sonra));
    }

    private static UretimSonucu.Artis artis(String ad, Sayac[] s) {
        return new UretimSonucu.Artis(ad, oran(s[0]), oran(s[1]), oran(s[2]), oran(s[3]));
    }

    /** Service ve security metotlarinin toplami: dal once, dal sonra, komut once, komut sonra. */
    private static Sayac[] onemliToplam(List<KaynakMetot> metotlar, JacocoRaporu once, JacocoRaporu sonra) {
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
        return s;
    }

    private static String oran(Sayac s) {
        return s.kapsanan() + "/" + s.toplam() + " (%" + s.yuzde() + ")";
    }

    private TestKutusu.TestSonucu maskele(TestKutusu.TestSonucu t) {
        String mesaj = gizlilik.maskele(t.mesaj());
        return new TestKutusu.TestSonucu(t.sinif(), t.metot(), t.sonuc(),
                mesaj.length() > 300 ? mesaj.substring(0, 300) + "..." : mesaj);
    }

    /** Sure dolmak uzereyken bile yazilmis testler calisabilsin. */
    private Duration kosuSuresi() {
        Duration k = butce.kalan();
        return k.compareTo(KOSU_SURESI) > 0 ? KOSU_SURESI : k.toSeconds() < 45 ? Duration.ofSeconds(45) : k;
    }

    private List<String> tumNotlar() {
        List<String> sonuc = new ArrayList<>(notlar);
        sonuc.addAll(llm.notlar());
        return sonuc;
    }

    private UretimSonucu atlandi(String neden, List<Hedef> hedefler, long bas) {
        return new UretimSonucu(neden, hedefler, List.of(), List.of(), List.of(), List.of(), llm.kullanilan(),
                tumNotlar(), sure(bas), List.of());
    }

    private static long sure(long bas) {
        return Duration.ofNanos(System.nanoTime() - bas).toSeconds();
    }
}
