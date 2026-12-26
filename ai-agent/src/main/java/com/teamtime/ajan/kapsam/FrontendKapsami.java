package com.teamtime.ajan.kapsam;

import java.util.List;

public record FrontendKapsami(List<Dosya> dosyalar) {

    /** @param hicCalismayanSatirlar yalnizca coverage-final.json / lcov satir bilgisi */
    public record Dosya(String yol, Sayac satir, Sayac fonksiyon, List<Fonksiyon> kapsanmayanlar,
                        List<Integer> hicCalismayanSatirlar) {
    }

    public record Fonksiyon(String ad, int baslangic, int bitis) {
    }

    public Sayac satirToplami() {
        return dosyalar.stream().map(Dosya::satir).reduce(Sayac.BOS, Sayac::topla);
    }

    public Sayac fonksiyonToplami() {
        return dosyalar.stream().map(Dosya::fonksiyon).reduce(Sayac.BOS, Sayac::topla);
    }
}
