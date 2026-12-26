package com.teamtime.ajan.kapsam;

public record Sayac(int kacirilan, int kapsanan) {

    public static final Sayac BOS = new Sayac(0, 0);

    public Sayac topla(Sayac diger) {
        return new Sayac(kacirilan + diger.kacirilan, kapsanan + diger.kapsanan);
    }

    public int toplam() {
        return kacirilan + kapsanan;
    }

    /** Olculecek bir sey yoksa 100 kabul edilir. */
    public double yuzde() {
        return toplam() == 0 ? 100.0 : Math.round(1000.0 * kapsanan / toplam()) / 10.0;
    }
}
