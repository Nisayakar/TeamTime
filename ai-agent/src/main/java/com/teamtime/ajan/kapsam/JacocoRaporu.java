package com.teamtime.ajan.kapsam;

import java.util.List;
import java.util.Map;

/**
 * @param siniflar anahtar: JaCoCo sinif adi (com/teamtime/service/X)
 * @param satirlar anahtar: paket yolu + "/" + dosya adi; deger: satir numarasi -> satir sayaci
 */
public record JacocoRaporu(Map<String, List<Metot>> siniflar, Map<String, Map<Integer, Satir>> satirlar,
                           Map<String, Sayac> toplamlar) {

    public record Metot(String ad, String tanim, int satir, Sayac komut, Sayac dal, Sayac satirSayaci) {
    }

    public record Satir(int kacirilanKomut, int kapsananKomut, int kacirilanDal) {
        public boolean hicCalismadi() {
            return kapsananKomut == 0 && kacirilanKomut > 0;
        }
    }

    public boolean paketVar(String paketYolu) {
        return siniflar.keySet().stream().anyMatch(s -> s.substring(0, s.lastIndexOf('/')).equals(paketYolu));
    }
}
