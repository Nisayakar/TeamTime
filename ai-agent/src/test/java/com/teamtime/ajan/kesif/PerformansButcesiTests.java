package com.teamtime.ajan.kesif;

import com.teamtime.ajan.Gizlilik;
import com.teamtime.ajan.llm.HttpTasima;
import org.junit.jupiter.api.Test;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class PerformansButcesiTests {

    private static final PerformansButcesi.Ayarlar VARSAYILAN = PerformansButcesi.Ayarlar.oku(Map.of());

    @Test
    void medyanVeP95() {
        List<Double> yirmi = IntStream.rangeClosed(1, 20).mapToObj(i -> (double) i).toList();
        PerformansButcesi.Olcum o = PerformansButcesi.Olcum.hesapla("/api/x", yirmi, 0);
        assertEquals(10.5, o.medyanMs());
        assertEquals(19, o.p95Ms(), "nearest-rank: 20 olcumun 19.'su");
        assertEquals(7, PerformansButcesi.yuzdelik95(List.of(7.0)));

        List<Double> tekYavas = new ArrayList<>(Collections.nCopies(39, 20.0));
        tekYavas.add(5000.0);
        assertEquals(20, PerformansButcesi.yuzdelik95(tekYavas), "tek yavas istek sonucu belirlemez");
    }

    @Test
    void esiklerVarsayilanVeOrtamdan() {
        assertEquals(500, VARSAYILAN.p95EsikMs());
        assertEquals(0, VARSAYILAN.hataOrani());
        assertEquals(10, VARSAYILAN.esZamanli());
        assertTrue(VARSAYILAN.istek() >= 200);

        PerformansButcesi.Ayarlar a = PerformansButcesi.Ayarlar.oku(Map.of("PERF_API_P95_MS", "800",
                "PERF_API_5XX_ORANI", "1.5", "PERF_API_ISTEK", "10", "PERF_API_ESZAMANLI", "4"));
        assertEquals(800, a.p95EsikMs());
        assertEquals(1.5, a.hataOrani());
        assertEquals(200, a.istek(), "toplam istek 200'un altina inmez");
        assertEquals(4, a.esZamanli());
        assertThrows(IllegalArgumentException.class,
                () -> PerformansButcesi.Ayarlar.oku(Map.of("PERF_API_P95_MS", "yarim saniye")));
    }

    @Test
    void esikSiniriVeHataOrani() {
        assertTrue(olcum(500, 0).gecti(VARSAYILAN), "esige esit gecer");
        assertFalse(olcum(500.1, 0).gecti(VARSAYILAN));
        assertFalse(olcum(20, 1).gecti(VARSAYILAN), "tek 5xx ihlal");
        assertTrue(olcum(625, 0).sinirda(VARSAYILAN));
        assertFalse(olcum(626, 0).sinirda(VARSAYILAN), "acik asim tekrarlanmaz");
        assertFalse(olcum(510, 1).sinirda(VARSAYILAN), "5xx varken tekrar yok");
        assertFalse(olcum(400, 0).sinirda(VARSAYILAN));
    }

    @Test
    void sinirdaKalanBirKezTekrarlanirVeIyisiAlinir() {
        AtomicInteger tur = new AtomicInteger();
        KesifSonucu.Performans p = PerformansButcesi.degerlendir(VARSAYILAN,
                () -> List.of(olcum(tur.incrementAndGet() == 1 ? 550 : 300, 0))).get(0);

        assertEquals(2, tur.get());
        assertEquals(300, p.p95Ms());
        assertEquals(550.0, p.ilkP95Ms());
        assertTrue(p.gecti());
    }

    @Test
    void tekrarDahaKotuyseIlkOlcumKalirVeIhlalOlur() {
        AtomicInteger tur = new AtomicInteger();
        KesifSonucu.Performans p = PerformansButcesi.degerlendir(VARSAYILAN,
                () -> List.of(olcum(tur.incrementAndGet() == 1 ? 550 : 900, 0))).get(0);

        assertEquals(2, tur.get());
        assertEquals(550, p.p95Ms());
        assertFalse(p.gecti());
    }

    @Test
    void gecenYaDaAcikAsanOlcumTekrarlanmaz() {
        for (double p95 : new double[] {100, 2000}) {
            AtomicInteger tur = new AtomicInteger();
            KesifSonucu.Performans p = PerformansButcesi.degerlendir(VARSAYILAN, () -> {
                tur.incrementAndGet();
                return List.of(olcum(p95, 0));
            }).get(0);
            assertEquals(1, tur.get());
            assertNull(p.ilkP95Ms());
        }
    }

    @Test
    void yukBesUcaDagitilirVe5xxKontrol8IhlaliOlur() {
        Map<String, AtomicInteger> sayac = new java.util.concurrent.ConcurrentHashMap<>();
        HttpTasima tasima = istek -> {
            String yol = istek.uri().getPath();
            sayac.computeIfAbsent(yol, y -> new AtomicInteger()).incrementAndGet();
            return new HttpTasima.Yanit(yol.equals("/api/teams") ? 500 : 200, "[]");
        };
        Kontroller.Defter defter = new Kontroller.Defter();
        List<String> notlar = new ArrayList<>();
        List<KesifSonucu.Performans> sonuc = new PerformansButcesi(
                new Istemci("http://localhost:3100/api", tasima, new Gizlilik(List.of())), defter, VARSAYILAN, notlar)
                .olc(new Kullanici("H", 1, "h@ornek.test", "x", "h", "jeton"));

        assertEquals(PerformansButcesi.UCLAR.size(), sonuc.size());
        assertFalse(sayac.containsKey("/api/login"), "girise yuk gonderilmez");
        sayac.values().forEach(n -> assertEquals(70, n.get(), "10 isinma + 60 olcum"));
        KesifSonucu.Kontrol k = defter.kontroller().get(7);
        assertEquals(8, k.no());
        assertEquals("Performans butcesi (p95 yanit suresi ve 5xx orani)", k.ad());
        assertEquals(4, k.gecen());
        assertEquals(List.of("GET /api/teams"), k.kalan().stream().map(KesifSonucu.Bulgu::uc).toList());
        KesifSonucu kesif = new KesifSonucu("", "", List.of(), defter.kontroller(), List.of(), List.of(), List.of(),
                null, null, null, sonuc);
        assertTrue(kesif.ihlaller().get(0).startsWith("kontrol 8"), "K6'ya girer");
    }

    @Test
    void yetkisizYanitOlcumuGecersizKilar() {
        PerformansButcesi butce = new PerformansButcesi(new Istemci("http://localhost:3100/api",
                i -> new HttpTasima.Yanit(401, ""), new Gizlilik(List.of())), new Kontroller.Defter(), VARSAYILAN,
                new ArrayList<>());

        assertThrows(OrtamKurucu.KurulumHatasi.class,
                () -> butce.olc(new Kullanici("H", 1, "h@ornek.test", "x", "h", "jeton")));
    }

    private static PerformansButcesi.Olcum olcum(double p95, int hata) {
        return new PerformansButcesi.Olcum("/api/x", 60, p95 / 2, p95, hata);
    }
}
