package com.teamtime.ajan.kesif;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Supplier;

/**
 * Kontrol 8: kimligi dogrulanmis okuma uclarina hafif es zamanli yuk. Uc nokta basina medyan, p95 ve 5xx
 * sayisi olculur. Token bir kez alinir; /api/login'e yuk gonderilmez (hatali giris kilidi ve BCrypt olcumu
 * bozar).
 */
public final class PerformansButcesi {

    static final List<String> UCLAR = List.of("/api/dashboard", "/api/projects", "/api/tasks/my",
            "/api/notifications", "/api/teams");

    /**
     * @param p95EsikMs    PERF_API_P95_MS (500)
     * @param hataOrani    PERF_API_5XX_ORANI: izin verilen 5xx yuzdesi (0)
     * @param istek        PERF_API_ISTEK: bes uca toplam olculen istek (300, en az 200)
     * @param esZamanli    PERF_API_ESZAMANLI: es zamanli istemci (10)
     * @param isinma       PERF_API_ISINMA: uc nokta basina olcume girmeyen istek (10)
     * @param sinirPayi    PERF_API_SINIR_PAYI: p95 esigi en cok bu yuzde kadar asarsa olcum tekrarlanir (25)
     */
    public record Ayarlar(double p95EsikMs, double hataOrani, int istek, int esZamanli, int isinma, double sinirPayi) {

        public static Ayarlar oku(Map<String, String> ortam) {
            return new Ayarlar(sayi(ortam, "PERF_API_P95_MS", 500), sayi(ortam, "PERF_API_5XX_ORANI", 0),
                    Math.max(200, (int) sayi(ortam, "PERF_API_ISTEK", 300)),
                    Math.max(1, (int) sayi(ortam, "PERF_API_ESZAMANLI", 10)),
                    Math.max(0, (int) sayi(ortam, "PERF_API_ISINMA", 10)),
                    sayi(ortam, "PERF_API_SINIR_PAYI", 25));
        }

        private static double sayi(Map<String, String> ortam, String ad, double varsayilan) {
            String deger = ortam.get(ad);
            if (deger == null || deger.isBlank()) {
                return varsayilan;
            }
            try {
                double d = Double.parseDouble(deger.trim());
                if (d >= 0 && Double.isFinite(d)) {
                    return d;
                }
            } catch (NumberFormatException e) {
                // asagida bildirilir
            }
            // Yanlis yazilmis esik sessizce varsayilana donmesin
            throw new IllegalArgumentException(ad + " negatif olmayan bir sayi olmali: " + deger);
        }
    }

    /** Bir ucun tek olcum turu. */
    record Olcum(String uc, int istek, double medyanMs, double p95Ms, int hata) {

        static Olcum hesapla(String uc, List<Double> sureler, int hata) {
            return new Olcum(uc, sureler.size(), yuvarla(Kontroller.medyan(sureler)),
                    yuvarla(yuzdelik95(sureler)), hata);
        }

        double hataYuzdesi() {
            return 100.0 * hata / istek;
        }

        boolean gecti(Ayarlar a) {
            return p95Ms <= a.p95EsikMs() && hataYuzdesi() <= a.hataOrani();
        }

        /** Yalnizca sure yuzunden ve esigin az ustunde kaldiysa; 5xx yuk dalgalanmasi sayilmaz. */
        boolean sinirda(Ayarlar a) {
            return hataYuzdesi() <= a.hataOrani() && p95Ms > a.p95EsikMs()
                    && p95Ms <= a.p95EsikMs() * (1 + a.sinirPayi() / 100);
        }
    }

    /** Nearest-rank: olcumlerin en az %95'i bu degerden buyuk degildir. Tek yavas istek sonucu belirlemez. */
    static double yuzdelik95(List<Double> degerler) {
        List<Double> s = degerler.stream().sorted().toList();
        return s.get((int) Math.ceil(s.size() * 95 / 100.0) - 1);
    }

    /**
     * Sinirda kalan uc varsa butun yuk bir kez daha olculur (yuk karisimi ayni kalsin); yalnizca sinirda
     * kalan uclar icin iki olcumden p95'i kucuk olan alinir.
     */
    static List<KesifSonucu.Performans> degerlendir(Ayarlar a, Supplier<List<Olcum>> olcum) {
        List<Olcum> ilk = olcum.get();
        List<Olcum> ikinci = ilk.stream().anyMatch(o -> o.sinirda(a)) ? olcum.get() : null;
        List<KesifSonucu.Performans> sonuc = new ArrayList<>();
        for (int i = 0; i < ilk.size(); i++) {
            Olcum secilen = ilk.get(i);
            Double ilkP95 = null;
            if (ikinci != null && secilen.sinirda(a)) {
                ilkP95 = secilen.p95Ms();
                Olcum diger = ikinci.get(i);
                // Tekrarda 5xx cikan olcum, suresi iyi olsa da tercih edilmez
                if (diger.p95Ms() < secilen.p95Ms() && diger.hataYuzdesi() <= a.hataOrani()) {
                    secilen = diger;
                }
            }
            sonuc.add(new KesifSonucu.Performans("GET " + secilen.uc(), secilen.istek(), secilen.medyanMs(),
                    secilen.p95Ms(), secilen.hata(), a.p95EsikMs(), ilkP95, secilen.gecti(a)));
        }
        return sonuc;
    }

    private final Istemci api;
    private final Kontroller.Defter defter;
    private final Ayarlar ayarlar;
    private final List<String> notlar;

    PerformansButcesi(Istemci api, Kontroller.Defter defter, Ayarlar ayarlar, List<String> notlar) {
        this.api = api;
        this.defter = defter;
        this.ayarlar = ayarlar;
        this.notlar = notlar;
    }

    List<KesifSonucu.Performans> olc(Kullanici kim) {
        int ucBasina = (int) Math.ceil(ayarlar.istek() / (double) UCLAR.size());
        ExecutorService havuz = Executors.newFixedThreadPool(ayarlar.esZamanli());
        List<KesifSonucu.Performans> sonuc;
        try {
            yukle(havuz, kim, ayarlar.isinma());
            sonuc = degerlendir(ayarlar, () -> yukle(havuz, kim, ucBasina));
        } finally {
            havuz.shutdownNow();
        }
        for (KesifSonucu.Performans p : sonuc) {
            if (p.gecti()) {
                defter.gecti(8);
            } else {
                defter.kaldi(8, p.uc(), new KesifSonucu.Bulgu(p.uc(),
                        p.uc() + " [kimlik: " + kim.etiket() + "] " + p.istek() + " istek, "
                                + ayarlar.esZamanli() + " es zamanli",
                        String.format(Locale.ROOT, "p95 <= %.0f ms, 5xx orani <= %%%.1f", p.esikMs(),
                                ayarlar.hataOrani()),
                        String.format(Locale.ROOT, "p95 %.1f ms, medyan %.1f ms, 5xx %d/%d", p.p95Ms(),
                                p.medyanMs(), p.hata(), p.istek())));
            }
        }
        List<String> tekrar = sonuc.stream().filter(p -> p.ilkP95Ms() != null).map(KesifSonucu.Performans::uc)
                .toList();
        notlar.add("Performans butcesi (kontrol 8): " + ayarlar.esZamanli() + " es zamanli istemci, "
                + ucBasina * UCLAR.size() + " istek, uc nokta basina " + ayarlar.isinma() + " isinma istegi. "
                + (tekrar.isEmpty() ? "Sinirda kalan olcum yok, tekrar yapilmadi."
                : "Sinirda kalindigi icin olcum bir kez tekrarlandi, iyi olan alindi: " + String.join(", ", tekrar)));
        return sonuc;
    }

    private record Istek(int durum, double ms) {
    }

    /** Her uca adet istek; uclar donusumlu siralanir, boylece yuk altinda hepsi birlikte olculur. */
    private List<Olcum> yukle(ExecutorService havuz, Kullanici kim, int adet) {
        if (adet == 0) {
            return List.of();
        }
        List<List<Future<Istek>>> bekleyen = UCLAR.stream().<List<Future<Istek>>>map(u -> new ArrayList<>()).toList();
        for (int i = 0; i < adet; i++) {
            for (int u = 0; u < UCLAR.size(); u++) {
                String yol = UCLAR.get(u);
                bekleyen.get(u).add(havuz.submit(() -> {
                    long bas = System.nanoTime();
                    int durum = api.durumKodu(yol, kim);
                    return new Istek(durum, (System.nanoTime() - bas) / 1_000_000.0);
                }));
            }
        }
        List<Olcum> sonuc = new ArrayList<>();
        for (int u = 0; u < UCLAR.size(); u++) {
            List<Double> sureler = new ArrayList<>();
            int hata = 0;
            for (Future<Istek> f : bekleyen.get(u)) {
                Istek i = bekle(f);
                // 2xx ve 5xx disindaki yanit (or. 401) hizli doner: olcum anlamsiz olur, gecmis sayilmasin
                if (i.durum() != 0 && i.durum() / 100 != 2 && i.durum() < 500) {
                    throw new OrtamKurucu.KurulumHatasi("Performans olcumu gecersiz: GET " + UCLAR.get(u)
                            + " -> " + i.durum());
                }
                if (i.durum() == 0 || i.durum() >= 500) {
                    hata++;
                }
                sureler.add(i.ms());
            }
            sonuc.add(Olcum.hesapla(UCLAR.get(u), sureler, hata));
        }
        return sonuc;
    }

    private static Istek bekle(Future<Istek> f) {
        try {
            return f.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new OrtamKurucu.KurulumHatasi("kesildi");
        } catch (ExecutionException e) {
            throw new OrtamKurucu.KurulumHatasi("Performans istegi basarisiz: " + e.getCause());
        }
    }

    private static double yuvarla(double ms) {
        return Math.round(ms * 10) / 10.0;
    }
}
