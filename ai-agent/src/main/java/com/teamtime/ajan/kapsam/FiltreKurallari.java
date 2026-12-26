package com.teamtime.ajan.kapsam;

import com.teamtime.ajan.kaynak.KaynakMetot;

import java.util.List;
import java.util.Set;

/** Neyin raporlanacagina karar veren TEK yer. Kurallari degistirmek icin yalnizca bu dosya duzenlenir. */
public final class FiltreKurallari {

    public enum Grup {
        /** Is mantigi: listelenir ve kapi kurallarina girer. */
        ONEMLI,
        /** Diger kod: yalnizca bilgi olarak ve degisen kod denetiminde yer alir. */
        DIGER,
        /** Sadece veri tasiyan ya da kendiliginden uretilen kod: yok sayilir. */
        YOK_SAY
    }

    private static final List<String> ONEMLI_PAKETLER = List.of("com.teamtime.service", "com.teamtime.controller",
            "com.teamtime.security", "com.teamtime.config");

    private static final List<String> VERI_PAKETLERI = List.of("com.teamtime.dto", "com.teamtime.entity",
            "com.teamtime.exception", "com.teamtime.event");

    /** Veri paketinde durdugu halde mantik iceren siniflar (yok sayilmaz, DIGER grubuna girer). */
    private static final Set<String> VERI_PAKETINDE_MANTIK = Set.of("GlobalExceptionHandler");

    private static final Set<String> YOK_SAYILAN_METOTLAR = Set.of("equals", "hashCode", "toString");

    /** Service/security metotlarinda unit testi de beklenir (controller/config integration ile sinanir). */
    private static final List<String> UNIT_BEKLENEN = List.of("com.teamtime.service", "com.teamtime.security");

    public Grup grup(KaynakMetot m) {
        // Kurucu, basit getter/setter ve equals/hashCode/toString test hedefi degildir.
        // Lambda'lar ayri metot sayilmaz; kapsamlari icinde bulunduklari metoda eklenir.
        if (m.kurucu() || m.basitErisimci() || YOK_SAYILAN_METOTLAR.contains(m.ad())) {
            return Grup.YOK_SAY;
        }
        if (altinda(m.paket(), VERI_PAKETLERI)) {
            return VERI_PAKETINDE_MANTIK.contains(m.sinif()) ? Grup.DIGER : Grup.YOK_SAY;
        }
        return altinda(m.paket(), ONEMLI_PAKETLER) ? Grup.ONEMLI : Grup.DIGER;
    }

    public boolean unitTestiBeklenir(KaynakMetot m) {
        return altinda(m.paket(), UNIT_BEKLENEN);
    }

    public boolean onemliSinif(String jacocoSinifi) {
        return altinda(jacocoSinifi.replace('/', '.'), ONEMLI_PAKETLER);
    }

    private static boolean altinda(String ad, List<String> paketler) {
        return paketler.stream().anyMatch(p -> ad.equals(p) || ad.startsWith(p + "."));
    }
}
