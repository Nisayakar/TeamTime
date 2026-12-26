package com.teamtime.ajan.kesif;

import com.fasterxml.jackson.databind.JsonNode;
import com.teamtime.ajan.kaynak.UcTanimi;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** LLM'e bagli olmayan kontroller. Endpoint listesinin tamamina uygulanir. */
final class Kontroller {

    static final long OLMAYAN = 999999999L;
    private static final Pattern YOL_DEGISKENI = Pattern.compile("\\{([^/}]+)}");
    private static final Pattern HASSAS_ALAN = Pattern.compile("(?i).*(password|sifre|hash|token|secret|verificationcode).*");

    /** Sayaclari tutar; ayni uc noktanin ayni durum kodlu ihlalleri tek satirda birlesir. */
    static final class Defter {
        private final int[] gecen = new int[7];
        private final List<Map<String, KesifSonucu.Bulgu>> kalan = new ArrayList<>();
        private final List<Map<String, Integer>> tekrar = new ArrayList<>();
        final Map<String, KesifSonucu.Bulgu> uyarilar = new LinkedHashMap<>();

        Defter() {
            for (int i = 0; i < 7; i++) {
                kalan.add(new LinkedHashMap<>());
                tekrar.add(new HashMap<>());
            }
        }

        void gecti(int no) {
            gecen[no]++;
        }

        void kaldi(int no, String anahtar, KesifSonucu.Bulgu bulgu) {
            kalan.get(no).putIfAbsent(anahtar, bulgu);
            tekrar.get(no).merge(anahtar, 1, Integer::sum);
        }

        List<KesifSonucu.Kontrol> kontroller() {
            String[] adlar = {"", "Tokensiz istek 401 donmeli", "Admin uc noktalari normal kullaniciya 403 donmeli",
                    "Bozuk ya da eksik girdi 5xx dondurmemeli", "Baskasinin kaynagina erisilememeli (IDOR)",
                    "Acik uc noktalar kayitli/kayitsiz hesabi ayirt ettirmemeli",
                    "Yanitlarda hassas alan olmamali"};
            List<KesifSonucu.Kontrol> s = new ArrayList<>();
            for (int no = 1; no <= 6; no++) {
                int n = no;
                s.add(new KesifSonucu.Kontrol(no, adlar[no], gecen[no], kalan.get(no).entrySet().stream().map(e -> {
                    KesifSonucu.Bulgu b = e.getValue();
                    int kez = tekrar.get(n).get(e.getKey());
                    return kez == 1 ? b : new KesifSonucu.Bulgu(b.uc(), b.istek(), b.beklenen(),
                            b.gercek() + " (ayni sonuc " + kez + " girdide)");
                }).toList()));
            }
            return s;
        }
    }

    private final Istemci api;
    private final UcKatalogu katalog;
    private final Defter defter;
    private final OrtamKurucu kurucu;
    private final List<String> notlar;

    Kontroller(Istemci api, UcKatalogu katalog, Defter defter, OrtamKurucu kurucu, List<String> notlar) {
        this.api = api;
        this.katalog = katalog;
        this.defter = defter;
        this.kurucu = kurucu;
        this.notlar = notlar;
    }

    private ErisimKurallari.Erisim erisim(UcTanimi u) {
        return katalog.erisim().erisim(u.yol());
    }

    static String yolDoldur(String yol, java.util.function.Function<String, Object> deger) {
        Matcher m = YOL_DEGISKENI.matcher(yol);
        StringBuilder s = new StringBuilder();
        while (m.find()) {
            m.appendReplacement(s, String.valueOf(deger.apply(m.group(1))));
        }
        return m.appendTail(s).toString();
    }

    /** Zorunlu sorgu parametrelerine gecerli degerler ekler. */
    private static String sorgulu(UcTanimi u, String yol) {
        StringJoiner s = new StringJoiner("&", "?", "").setEmptyValue("");
        for (UcTanimi.Parametre p : u.parametreler()) {
            if (p.tur() == UcTanimi.Tur.SORGU && p.zorunlu()) {
                s.add(p.ad() + "=ajan");
            }
        }
        return yol + s;
    }

    private void degerlendir(int no, UcTanimi u, String yol, Kullanici kim, Istemci.Govde govde, String beklenen,
                             boolean gecti, Istemci.Yanit y) {
        if (gecti) {
            defter.gecti(no);
        } else {
            defter.kaldi(no, u.ad() + " " + y.durum(), new KesifSonucu.Bulgu(u.ad(),
                    api.istekMetni(u.http(), yol, kim, govde), beklenen, api.yanitMetni(y)));
        }
    }

    // ---------------- 1 ve 2: kimlik ve rol ----------------

    void tokensiz() {
        for (UcTanimi u : katalog.uclar()) {
            if (erisim(u) != ErisimKurallari.Erisim.HERKES) {
                String yol = sorgulu(u, yolDoldur(u.yol(), a -> OLMAYAN));
                Istemci.Yanit y = api.gonder(u.http(), yol, null, null);
                degerlendir(1, u, yol, null, null, "401", y.durum() == 401, y);
            }
        }
    }

    void adminDisi(Kullanici normal, long hedefKullanici) {
        for (UcTanimi u : katalog.uclar()) {
            if (u.yol().startsWith("/api/admin/")) {
                String yol = sorgulu(u, yolDoldur(u.yol(), a -> hedefKullanici));
                Istemci.Govde govde = u.parametreler().stream().anyMatch(p -> p.tur() == UcTanimi.Tur.GOVDE)
                        ? Istemci.Govde.json(Map.of("role", "ADMIN")) : null;
                Istemci.Yanit y = api.gonder(u.http(), yol, normal, govde);
                degerlendir(2, u, yol, normal, govde, "403", y.durum() == 403, y);
            }
        }
    }

    // ---------------- 3: bozuk girdi ----------------

    /**
     * @param kendi    bozuk girdilerin uygulanacagi, yalnizca bu is icin olusturulmus kullanicinin kaynaklari
     * @param admin    admin uc noktalari icin; gercek kimliklerle asla degisiklik yapilmaz
     */
    void bozukGirdi(OrtamKurucu.Kaynaklar kendi, Kullanici admin) {
        List<UcTanimi> sirali = new ArrayList<>(katalog.uclar());
        // Silmeler sona: onceki istekler var olan kaynaklari kullanabilsin
        sirali.sort(Comparator.comparing((UcTanimi u) -> u.http().equals("DELETE")));
        for (UcTanimi u : sirali) {
            ErisimKurallari.Erisim e = erisim(u);
            boolean adminUcu = e == ErisimKurallari.Erisim.ADMIN;
            Kullanici kim = adminUcu ? admin : e == ErisimKurallari.Erisim.HERKES ? null : kendi.sahip();
            boolean degistirir = !u.http().equals("GET");
            // Gercek kimlik yalnizca ajanin kendi verisine; admin degisiklikleri ve silmeler olmayan kimlige
            boolean gercekKimlik = !u.http().equals("DELETE") && !(adminUcu && degistirir);
            String taban = yolDoldur(u.yol(), ad -> gercekKimlik ? kimlik(u, ad, kendi) : OLMAYAN);

            UcTanimi.Parametre govdeParam = u.parametreler().stream()
                    .filter(p -> p.tur() == UcTanimi.Tur.GOVDE).findFirst().orElse(null);
            Map<String, String> alanlar = govdeParam == null ? Map.of() : alanlar(u, govdeParam.tip());
            Map<String, Object> gecerli = Govdeler.gecerli(alanlar, kurucu.benzersiz(),
                    Map.of("userId", kendi.sahip().id(), "invitedUserId", OLMAYAN));
            Istemci.Govde temel = govdeParam == null ? null : Istemci.Govde.json(gecerli);

            Matcher m = YOL_DEGISKENI.matcher(u.yol());
            while (m.find()) {
                String degisken = m.group(1);
                for (Object kotu : List.of("abc", OLMAYAN, -1, "99999999999999999999")) {
                    String yol = sorgulu(u, yolDoldur(u.yol(), ad -> ad.equals(degisken) ? kotu : OLMAYAN));
                    dene(u, yol, kim, temel);
                }
            }
            for (UcTanimi.Parametre p : u.parametreler()) {
                if (p.tur() == UcTanimi.Tur.SORGU) {
                    List<String> degerler = p.tip().equals("int")
                            ? List.of("abc", "-1", "0", "2147483647", "") : List.of("", "%00", "a".repeat(3000), "%25");
                    degerler.forEach(d -> dene(u, taban + "?" + p.ad() + "=" + d, kim, temel));
                    if (p.zorunlu()) {
                        dene(u, taban, kim, temel);
                    }
                }
                if (p.tur() == UcTanimi.Tur.PARCA) {
                    String yol = sorgulu(u, taban);
                    dene(u, yol, kim, null);
                    dene(u, yol, kim, Istemci.Govde.ham("application/json", "{}"));
                    dene(u, yol, kim, Istemci.Govde.dosya("yanlis_alan", "a.png", OrtamKurucu.PNG));
                    dene(u, yol, kim, Istemci.Govde.dosya(p.ad(), "bos.png", new byte[0]));
                    dene(u, yol, kim, Istemci.Govde.dosya(p.ad(), "metin.png", "resim degil".getBytes()));
                }
            }
            if (govdeParam != null) {
                Govdeler.bozuklar(gecerli, alanlar).forEach(b -> dene(u, sorgulu(u, taban), kim, b.govde()));
            }
        }
    }

    private Map<String, String> alanlar(UcTanimi u, String tip) {
        Map<String, String> a = katalog.dtolar().get(tip);
        if (a != null) {
            return a;
        }
        // Map<String, Long> govdesi (davet gonderme)
        if (u.yol().contains("team-invitations")) {
            return Map.of("invitedUserId", "Long");
        }
        notlar.add(u.ad() + ": govde tipi cozulemedi (" + tip + ")");
        return Map.of();
    }

    private static long kimlik(UcTanimi u, String degisken, OrtamKurucu.Kaynaklar k) {
        String yol = u.yol();
        return switch (degisken) {
            case "teamId" -> k.takim();
            case "projectId" -> k.proje();
            case "taskId" -> k.takimGorevi();
            case "commentId" -> k.yorum();
            case "attachmentId" -> k.ek();
            case "userId" -> k.sahip().id();
            case "id" -> yol.startsWith("/api/teams/") ? k.takim()
                    : yol.startsWith("/api/projects/") ? k.proje()
                    : yol.startsWith("/api/tasks/") ? k.takimGorevi()
                    : yol.startsWith("/api/notifications/") ? k.bildirim()
                    : yol.startsWith("/api/team-invitations/") ? k.davet() : OLMAYAN;
            default -> OLMAYAN;
        };
    }

    private void dene(UcTanimi u, String yol, Kullanici kim, Istemci.Govde govde) {
        Istemci.Yanit y = api.gonder(u.http(), yol, kim, govde);
        degerlendir(3, u, yol, kim, govde, "5xx disinda", y.durum() > 0 && y.durum() < 500, y);
    }

    // ---------------- 4: IDOR ----------------

    /** Once A'nin kendi kaynaklarina erisebildigi dogrulanir; yoksa "engellendi" sonucu anlamsizdir. */
    void idor(OrtamKurucu.Kaynaklar a, Kullanici b) {
        for (String yol : List.of("/api/projects/" + a.proje(), "/api/tasks/project/" + a.takimProjesi(),
                "/api/tasks/" + a.takimGorevi() + "/comments", "/api/teams/" + a.takim() + "/members",
                "/api/tasks/attachments/" + a.ek() + "/download")) {
            if (!api.gonder("GET", yol, a.sahip(), null).basarili()) {
                throw new OrtamKurucu.KurulumHatasi("A kendi kaynagina erisemiyor: " + yol);
            }
        }
        List<String> sira = List.of("GET", "POST", "PUT", "DELETE");
        List<UcTanimi> uclar = new ArrayList<>(katalog.uclar());
        // Silmelerde yorum ve ek, ust kaynaklarindan once denenir
        uclar.sort(Comparator.comparingInt((UcTanimi u) -> sira.indexOf(u.http()))
                .thenComparing(u -> -u.yol().length()));
        for (UcTanimi u : uclar) {
            if (erisim(u) != ErisimKurallari.Erisim.GIRIS || !u.yol().contains("{")) {
                continue;
            }
            Matcher m = YOL_DEGISKENI.matcher(u.yol());
            boolean eslesti = true;
            while (m.find()) {
                eslesti &= kimlik(u, m.group(1), a) != OLMAYAN;
            }
            if (!eslesti) {
                notlar.add("IDOR denenemedi (kaynak eslemesi yok): " + u.ad());
                continue;
            }
            // Takim projesi ve kisisel kaynaklar ayri ayri denenir
            Set<String> yollar = new LinkedHashSet<>();
            yollar.add(yolDoldur(u.yol(), ad -> kimlik(u, ad, a)));
            yollar.add(yolDoldur(u.yol(), ad -> switch (ad) {
                case "projectId" -> a.takimProjesi();
                case "taskId" -> a.gorev();
                case "id" -> u.yol().startsWith("/api/projects/") ? a.takimProjesi()
                        : u.yol().startsWith("/api/tasks/") ? a.gorev() : kimlik(u, ad, a);
                default -> kimlik(u, ad, a);
            }));
            for (String yol : yollar) {
                Istemci.Govde govde = idorGovdesi(u, b);
                Istemci.Yanit y = api.gonder(u.http(), yol, b, govde);
                boolean bos = u.http().equals("GET") && y.basarili() && bosVeri(y.json());
                degerlendir(4, u, yol, b, govde, "401/403/404 (veri donmemeli)", !y.basarili() || bos, y);
            }
        }
        // Govdede baskasinin kaynagina atif
        Istemci.Govde govde = Istemci.Govde.json(Map.of("projectName", "Sizma " + kurucu.benzersiz(),
                "teamId", a.takim()));
        Istemci.Yanit y = api.gonder("POST", "/api/projects", b, govde);
        katalog.uclar().stream().filter(u -> u.ad().equals("POST /api/projects")).findFirst().ifPresent(
                u -> degerlendir(4, u, "/api/projects", b, govde, "403/404", !y.basarili(), y));
    }

    private static boolean bosVeri(JsonNode n) {
        return n.isNull() || n.isArray() && n.isEmpty();
    }

    private Istemci.Govde idorGovdesi(UcTanimi u, Kullanici b) {
        UcTanimi.Parametre p = u.parametreler().stream()
                .filter(x -> x.tur() == UcTanimi.Tur.GOVDE || x.tur() == UcTanimi.Tur.PARCA).findFirst().orElse(null);
        if (p == null) {
            return null;
        }
        if (p.tur() == UcTanimi.Tur.PARCA) {
            return Istemci.Govde.dosya(p.ad(), "b.png", OrtamKurucu.PNG);
        }
        Map<String, Object> g = Govdeler.gecerli(alanlar(u, p.tip()), kurucu.benzersiz(),
                Map.of("userId", b.id(), "invitedUserId", b.id()));
        // Takim adi vb. zorunlu alanlar gecerli olsun ki yetki kontrolune ulasilsin
        return Istemci.Govde.json(g);
    }

    // ---------------- 5: hesap ayirt etme ----------------

    void hesapAyirtEtme() {
        for (UcTanimi u : katalog.uclar()) {
            if (erisim(u) != ErisimKurallari.Erisim.HERKES) {
                continue;
            }
            UcTanimi.Parametre govde = u.parametreler().stream()
                    .filter(p -> p.tur() == UcTanimi.Tur.GOVDE).findFirst().orElse(null);
            boolean kullaniciAdiSorgusu = u.parametreler().stream()
                    .anyMatch(p -> p.tur() == UcTanimi.Tur.SORGU && p.ad().equals("username"));
            Map<String, String> alanlar = govde == null ? Map.of() : alanlar(u, govde.tip());
            if (!kullaniciAdiSorgusu && !alanlar.containsKey("email")) {
                notlar.add("Hesap ayirt etme denenemedi (e-posta/kullanici adi girdisi yok): " + u.ad());
                continue;
            }
            // Her uc nokta icin yeni hesap: onceki denemelerin bekleme sureleri sonucu etkilemesin
            Kullanici kayitli = kurucu.kullanici("K");
            String yokEk = kurucu.benzersiz();
            List<String> dolu = new ArrayList<>();
            List<String> yok = new ArrayList<>();
            Istemci.Govde sonGovde = null;
            String sonYol = u.yol();
            for (int i = 0; i < 3; i++) {
                if (kullaniciAdiSorgusu) {
                    sonYol = u.yol() + "?username=" + kayitli.kullaniciAdi();
                    dolu.add(ozet(api.gonder(u.http(), sonYol, null, null), kayitli.kullaniciAdi()));
                    yok.add(ozet(api.gonder(u.http(), u.yol() + "?username=yok_" + yokEk, null, null), "yok_" + yokEk));
                } else {
                    String yokEposta = "yok-" + yokEk + "@ornek.test";
                    sonGovde = acikGovde(alanlar, kayitli.eposta());
                    dolu.add(ozet(api.gonder(u.http(), u.yol(), null, sonGovde), kayitli.eposta()));
                    yok.add(ozet(api.gonder(u.http(), u.yol(), null, acikGovde(alanlar, yokEposta)), yokEposta));
                }
            }
            if (dolu.equals(yok)) {
                defter.gecti(5);
            } else {
                defter.kaldi(5, u.ad(), new KesifSonucu.Bulgu(u.ad(),
                        api.istekMetni(u.http(), sonYol, null, sonGovde) + " x3",
                        "kayitli ve kayitsiz hesap icin ayni durum kodu ve mesaj",
                        "kayitli: " + String.join(" | ", dolu) + "; kayitsiz: " + String.join(" | ", yok)));
            }
        }
    }

    private Istemci.Govde acikGovde(Map<String, String> alanlar, String eposta) {
        Map<String, Object> g = Govdeler.gecerli(alanlar, kurucu.benzersiz(), Map.of("email", eposta));
        // Yanlis parola/kod: gercek hesap degismez
        g.computeIfPresent("password", (k, v) -> "Yanlis!parola9");
        if (g.containsKey("confirmPassword")) {
            g.put("confirmPassword", g.get("newPassword"));
        }
        return Istemci.Govde.json(g);
    }

    /** Durum kodu ve mesaj; zaman damgasi, yol ve hesaba ozgu degerler atilir. */
    static String ozet(Istemci.Yanit y, String hesap) {
        JsonNode n = y.json();
        String mesaj = n.isObject() && n.has("message")
                ? n.path("message").asText() + (n.has("fieldErrors") ? " " + n.path("fieldErrors") : "")
                : y.govde();
        return y.durum() + " " + Istemci.kisalt(mesaj.replace(hesap, "<hesap>"), 90);
    }

    // ---------------- 6: hassas alanlar ----------------

    /** @param hesaplar e-posta adresi -> sahibinin etiketi */
    void yanitiTara(String[] istek, Istemci.Yanit y, Map<String, String> hesaplar) {
        JsonNode kok = y.json();
        if (kok.isNull()) {
            return;
        }
        String sablon = istek[0] + " " + istek[1].replaceAll("\\?.*", "").replaceAll("/\\d+(?=/|$)", "/{id}");
        Set<String> alanlar = new LinkedHashSet<>();
        Set<String> epostalar = new LinkedHashSet<>();
        gez(kok, alanlar, epostalar, hesaplar.keySet());
        if (istek[1].equals("/api/login")) {
            alanlar.remove("token");
        }
        if (alanlar.isEmpty()) {
            defter.gecti(6);
        } else {
            defter.kaldi(6, sablon + alanlar, new KesifSonucu.Bulgu(sablon, sablon + " [kimlik: " + istek[2] + "]",
                    "hassas alan olmamali", "alanlar: " + String.join(", ", alanlar)));
        }
        if (!istek[2].equals("admin") && !istek[2].equals("yok")) {
            List<String> baskalari = epostalar.stream().map(hesaplar::get).filter(s -> !s.equals(istek[2]))
                    .distinct().toList();
            if (!baskalari.isEmpty()) {
                defter.uyarilar.putIfAbsent(sablon, new KesifSonucu.Bulgu(sablon,
                        sablon + " [kimlik: " + istek[2] + "]", "baska kullanicilarin e-postasi donmemeli",
                        "yanitta baska kullanici e-postasi var: " + String.join(", ", baskalari)));
            }
        }
    }

    private static void gez(JsonNode n, Set<String> hassas, Set<String> epostalar, Set<String> bilinen) {
        if (n.isTextual() && bilinen.contains(n.asText())) {
            epostalar.add(n.asText());
        }
        for (Iterator<String> i = n.fieldNames(); i.hasNext(); ) {
            String ad = i.next();
            if (HASSAS_ALAN.matcher(ad).matches() && !n.get(ad).isNull()) {
                hassas.add(ad);
            }
        }
        n.forEach(c -> gez(c, hassas, epostalar, bilinen));
    }
}
