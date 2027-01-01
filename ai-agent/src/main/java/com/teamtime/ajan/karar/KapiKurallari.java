package com.teamtime.ajan.karar;

import java.util.List;
import java.util.Set;

/** Kapi kurallari. Raporlama modunda yalnizca gosterilir; "--kati" ile ihlal cikis kodunu 1 yapar. */
public final class KapiKurallari {

    public List<Kural> degerlendir(KapiGirdisi g) {
        return List.of(
                kural("K1", "Onemli paketlerde hic kapsanmayan metot olmamali", g.hicKapsanmayanOnemli()),
                kural("K2", "Degisen ya da yeni eklenen kod test edilmis olmali", g.testEdilmemisDegisiklik()),
                kural("K3", "Kapsam onceki kosuya gore dusmemeli", g.gerileyenler()),
                kural("K4", "Test silinmemeli ya da devre disi birakilmamali", g.silinenTestler()),
                kural("K5", "Service ve security metotlarinin unit testi olmali", g.unitTestiOlmayan()),
                kesif(g.kesifIhlalleri()));
    }

    /** K6 yalnizca kesif kosusunda ya da kesif.json varsa uygulanir. */
    public Kural kesif(List<String> ihlaller) {
        return kural("K6", "Deterministik kesif kontrollerinde (1-5, 7, 8) ihlal olmamali", ihlaller);
    }

    /** @param secili bos ise tum kurallar sayilir */
    public int cikisKodu(List<Kural> kurallar, boolean kati, Set<String> secili) {
        boolean ihlal = kurallar.stream()
                .filter(k -> secili.isEmpty() || secili.contains(k.kod()))
                .anyMatch(k -> k.sonuc() == Kural.Sonuc.KALDI);
        return kati && ihlal ? 1 : 0;
    }

    private static Kural kural(String kod, String aciklama, List<String> ihlaller) {
        if (ihlaller == null) {
            return new Kural(kod, aciklama, Kural.Sonuc.UYGULANAMADI, List.of());
        }
        return new Kural(kod, aciklama, ihlaller.isEmpty() ? Kural.Sonuc.GECTI : Kural.Sonuc.KALDI, ihlaller);
    }
}
