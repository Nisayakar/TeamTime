package com.teamtime.ajan.kaynak;

import java.util.List;

/** Bir controller uc noktasi ve istek parametreleri. */
public record UcTanimi(String http, String yol, List<Parametre> parametreler) {

    public enum Tur {
        YOL, SORGU, GOVDE, PARCA
    }

    public record Parametre(Tur tur, String ad, String tip, boolean zorunlu) {
    }

    public String ad() {
        return http + " " + yol;
    }
}
