package com.teamtime.ajan.kesif;

import java.net.URI;
import java.util.Locale;
import java.util.Set;

/**
 * Kesif testleri veri olusturur ve siler; bu yuzden yalnizca E2E ortamina izin verilir.
 * Izinli sunucular: localhost, 127.0.0.1 ve e2e-* servis adlari. Yerel makinede asil uygulamanin ve
 * yardimci servislerin portlari reddedilir.
 */
public final class HedefGuvenligi {

    /** docker-compose.yml: frontend, backend, jenkins, mailpit, veritabani. */
    private static final Set<Integer> ASIL_PORTLAR = Set.of(3000, 8085, 8081, 8025, 1025, 5432, 5433);

    private HedefGuvenligi() {
    }

    public static URI dogrula(String adres) {
        URI uri;
        try {
            uri = URI.create(adres.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Gecersiz adres: " + adres);
        }
        String sunucu = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        boolean yerel = sunucu.equals("localhost") || sunucu.equals("127.0.0.1");
        boolean e2e = sunucu.matches("e2e-[a-z0-9-]+");
        if (!"http".equalsIgnoreCase(uri.getScheme()) || uri.getRawUserInfo() != null || !(yerel || e2e)) {
            throw new IllegalArgumentException("Guvenlik: kesif testleri yalnizca E2E ortamina istek atar "
                    + "(http://localhost, 127.0.0.1 ya da e2e-*). Reddedilen adres: " + adres);
        }
        // Yerel adreste port acik yazilmali: varsayilan 80'de ne calistigi bilinmiyor
        if (yerel && (uri.getPort() < 0 || ASIL_PORTLAR.contains(uri.getPort()))) {
            throw new IllegalArgumentException("Guvenlik: " + adres + " asil uygulamaya ait olabilir; "
                    + "E2E portlarini kullanin (varsayilan 3100 ve 8026).");
        }
        return uri;
    }
}
