package com.teamtime.ajan.kapsam;

import com.teamtime.ajan.kaynak.KaynakMetot;

import java.util.*;

/** Kaynaktaki metotlari (dogru liste) JaCoCo sayaclariyla eslestirir. */
public final class KapsamEslestirici {

    public List<MetotKapsami> eslestir(List<KaynakMetot> metotlar, JacocoRaporu rapor) {
        Map<KaynakMetot, Sayac[]> toplamlar = new IdentityHashMap<>();
        if (rapor != null) {
            Map<String, List<KaynakMetot>> sinifMetotlari = new HashMap<>();
            for (KaynakMetot m : metotlar) {
                sinifMetotlari.computeIfAbsent(m.jacocoSinifi(), k -> new ArrayList<>()).add(m);
            }
            rapor.siniflar().forEach((sinif, jacocoMetotlari) -> {
                for (JacocoRaporu.Metot jm : jacocoMetotlari) {
                    KaynakMetot hedef = bul(sinifMetotlari, sinif, jm);
                    if (hedef != null) {
                        Sayac[] s = toplamlar.computeIfAbsent(hedef, k -> new Sayac[]{Sayac.BOS, Sayac.BOS});
                        s[0] = s[0].topla(jm.komut());
                        s[1] = s[1].topla(jm.dal());
                    }
                }
            });
        }
        List<MetotKapsami> sonuc = new ArrayList<>();
        for (KaynakMetot m : metotlar) {
            Sayac[] s = toplamlar.get(m);
            Durum durum;
            if (s == null) {
                durum = rapor != null && rapor.paketVar(m.paket().replace('.', '/'))
                        ? Durum.RAPORDA_YOK : Durum.BILINMIYOR;
                s = new Sayac[]{Sayac.BOS, Sayac.BOS};
            } else if (s[0].kapsanan() == 0) {
                durum = Durum.HIC;
            } else if (s[0].kacirilan() > 0 || s[1].kacirilan() > 0) {
                durum = Durum.KISMEN;
            } else {
                durum = Durum.TAM;
            }
            sonuc.add(new MetotKapsami(m, durum, s[0], s[1]));
        }
        return sonuc;
    }

    private static KaynakMetot bul(Map<String, List<KaynakMetot>> sinifMetotlari, String sinif,
                                   JacocoRaporu.Metot jm) {
        // Lambda ve anonim sinif metotlari, satirlarini kapsayan metoda yazilir
        boolean anonim = sinif.matches(".*\\$\\d.*");
        boolean icKod = anonim || jm.ad().startsWith("lambda$");
        if (!icKod && (jm.ad().startsWith("<") || jm.ad().contains("$"))) {
            return null;
        }
        String anahtar = anonim ? sinif.replaceAll("\\$\\d.*", "") : sinif;
        List<KaynakMetot> satiriKapsayan = sinifMetotlari.getOrDefault(anahtar, List.of()).stream()
                .filter(m -> jm.satir() >= m.baslangicSatiri() && jm.satir() <= m.bitisSatiri())
                .toList();
        if (icKod) {
            return satiriKapsayan.stream().findFirst().orElse(null);
        }
        return satiriKapsayan.stream().filter(m -> m.ad().equals(jm.ad())).findFirst().orElse(null);
    }
}
