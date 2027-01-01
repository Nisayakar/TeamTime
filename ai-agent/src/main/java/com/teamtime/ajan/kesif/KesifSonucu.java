package com.teamtime.ajan.kesif;

import java.util.ArrayList;
import java.util.List;

/** Kesif kosusunun sonucu (kesif.json). Metinler maskelenmis halde tutulur. */
public record KesifSonucu(String olusturma, String hedef, List<String> notlar, List<Kontrol> kontroller,
                          List<Bulgu> uyarilar, List<Senaryo> senaryolar, List<String> acikUclar,
                          List<KabulEdilen> kabulEdilen, List<String> kullanilmayanIstisnalar,
                          List<Sure> sureler, List<Performans> performans) {

    /** Onceki surumle yazilmis kesif.json'da istisna, sure ve performans alanlari yoktur. */
    public KesifSonucu {
        kabulEdilen = kabulEdilen == null ? List.of() : kabulEdilen;
        kullanilmayanIstisnalar = kullanilmayanIstisnalar == null ? List.of() : kullanilmayanIstisnalar;
        sureler = sureler == null ? List.of() : sureler;
        performans = performans == null ? List.of() : performans;
    }

    /** Istisna dosyasindaki bir satirla eslestigi icin K6'ya girmeyen bulgu. */
    public record KabulEdilen(int kontrol, String uc, String gerekce, String gercek) {
    }

    /** Kontrol 7 olcumu: ayni uc noktada kayitli ve kayitsiz hesap icin medyan yanit suresi. */
    public record Sure(String uc, int ornek, double kayitliMs, double kayitsizMs, double esikMs) {
    }

    /**
     * Kontrol 8 olcumu: bir uc noktanin yuk altindaki yanit suresi.
     *
     * @param hata     5xx donen ya da yanit alinamayan istek sayisi
     * @param ilkP95Ms sinirda kaldigi icin tekrarlandiysa ilk olcumun p95'i; tekrarlanmadiysa null.
     *                 medyanMs ve p95Ms iki olcumden iyisinindir
     */
    public record Performans(String uc, int istek, double medyanMs, double p95Ms, int hata, double esikMs,
                             Double ilkP95Ms, boolean gecti) {
    }

    /** @param no 1-8; 6 disindakiler K6 kapsamindadir */
    public record Kontrol(int no, String ad, int gecen, List<Bulgu> kalan) {
    }

    public record Bulgu(String uc, String istek, String beklenen, String gercek) {
    }

    public record Senaryo(String istek, String kimlik, String beklenen, int gercek, boolean uyumlu, String gerekce,
                          String yanit) {
    }

    /** K6 ihlalleri: deterministik kontrollerde (1-5, 7 ve 8) kalanlar. */
    public List<String> ihlaller() {
        List<String> sonuc = new ArrayList<>();
        kontroller.stream().filter(k -> k.no() != 6).forEach(k -> k.kalan()
                .forEach(b -> sonuc.add("kontrol " + k.no() + ": " + b.uc() + " -> " + b.gercek())));
        return sonuc;
    }
}
