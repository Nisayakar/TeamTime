package com.teamtime.ajan.uretim;

import com.teamtime.ajan.kapsam.*;
import com.teamtime.ajan.kaynak.KaynakMetot;

import java.util.*;

/**
 * Ajanin zaten buldugu aciklardan (hic ya da kismen kapsanan service/security metotlari) bu kosuda test
 * yazdirilacak olanlari secer: once hic kapsanmayanlar, sonra en cok eksik dali olanlar.
 */
public final class HedefSecici {

    /** Tek sinif butun hakki kullanmasin. */
    static final int SINIF_BASINA = 2;

    private final FiltreKurallari filtre = new FiltreKurallari();

    public List<Hedef> sec(List<KaynakMetot> metotlar, JacocoRaporu rapor, int enFazla) {
        List<MetotKapsami> adaylar = new KapsamEslestirici().eslestir(metotlar, rapor).stream()
                .filter(k -> filtre.grup(k.metot()) == FiltreKurallari.Grup.ONEMLI
                        && filtre.unitTestiBeklenir(k.metot()))
                .filter(k -> k.durum().testEdilmemis() || k.durum() == Durum.KISMEN)
                .sorted(Comparator.comparing((MetotKapsami k) -> !k.durum().testEdilmemis())
                        .thenComparing(k -> -k.dal().kacirilan())
                        .thenComparing(k -> -k.komut().kacirilan())
                        .thenComparing(k -> k.metot().kimlik()))
                .toList();
        List<Hedef> sonuc = new ArrayList<>();
        Map<String, Integer> sinifSayisi = new HashMap<>();
        for (MetotKapsami k : adaylar) {
            if (sonuc.size() >= enFazla) {
                break;
            }
            if (sinifSayisi.merge(k.metot().jacocoSinifi(), 1, Integer::sum) <= SINIF_BASINA) {
                sonuc.add(hedef(k, rapor));
            }
        }
        return sonuc;
    }

    private static Hedef hedef(MetotKapsami k, JacocoRaporu rapor) {
        KaynakMetot m = k.metot();
        String anahtar = m.paket().replace('.', '/') + "/" + m.dosya().substring(m.dosya().lastIndexOf('/') + 1);
        List<Integer> calismayan = new ArrayList<>();
        List<Integer> eksikDal = new ArrayList<>();
        rapor.satirlar().getOrDefault(anahtar, Map.of()).entrySet().stream()
                .filter(e -> e.getKey() >= m.baslangicSatiri() && e.getKey() <= m.bitisSatiri())
                .sorted(Map.Entry.comparingByKey())
                .forEach(e -> {
                    if (e.getValue().hicCalismadi()) {
                        calismayan.add(e.getKey());
                    }
                    if (e.getValue().kacirilanDal() > 0) {
                        eksikDal.add(e.getKey());
                    }
                });
        return new Hedef(k, calismayan, eksikDal);
    }
}
