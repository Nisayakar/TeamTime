package com.teamtime.ajan.kaynak;

import java.util.List;

/**
 * Kaynak koddan okunan bir metot.
 *
 * @param paket   noktali paket adi (ornek: com.teamtime.service)
 * @param sinif   paket icindeki sinif adi; ic siniflar '$' ile ayrilir
 * @param dosya   depo kokune gore yol, '/' ayracli
 */
public record KaynakMetot(String paket, String sinif, String ad, List<String> parametreler, String dosya,
                          int baslangicSatiri, int bitisSatiri, String govde, boolean basitErisimci,
                          boolean kurucu, List<Endpoint> endpointler) {

    public record Endpoint(String httpMetodu, String yol) {
    }

    /** JaCoCo'daki sinif adi bicimi: com/teamtime/service/TaskService */
    public String jacocoSinifi() {
        return paket.replace('.', '/') + "/" + sinif;
    }

    public String imza() {
        return ad + "(" + String.join(",", parametreler) + ")";
    }

    /** Raporlarda ve kosular arasi karsilastirmada kullanilan kararli kimlik. */
    public String kimlik() {
        String kisaPaket = paket.startsWith("com.teamtime.") ? paket.substring("com.teamtime.".length())
                : paket.equals("com.teamtime") ? "" : paket;
        return (kisaPaket.isEmpty() ? "" : kisaPaket + ".") + sinif + "#" + imza();
    }
}
