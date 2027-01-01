package com.teamtime.ajan.uretim;

import java.time.Duration;

/**
 * Test uretiminin toplam suresi. Modele giden istek, kalan surenin ancak testlere ayrilan paydan artan kismini
 * bekleyebilir: yavas bir model derleme hatasi duzeltme turunu ve ikinci test kosusunu yutmasin.
 */
public final class SureButcesi {

    /** Bir istegin yanitindan sonra derleme ve iki test kosusu icin ayrilan sure. */
    static final Duration KOSU_PAYI = Duration.ofSeconds(120);
    /** Bundan kisa zaman asimiyla istek atmak kotayi bosa harcar. */
    static final Duration EN_KISA_ISTEK = Duration.ofSeconds(30);

    private final long bitis;

    public SureButcesi(Duration toplam) {
        this.bitis = System.nanoTime() + toplam.toNanos();
    }

    public Duration kalan() {
        return Duration.ofNanos(Math.max(0, bitis - System.nanoTime()));
    }

    /** Bir LLM isteginin zaman asimi; istek atilmamaliysa sifir. */
    public Duration istek(Duration enFazla) {
        Duration pay = kalan().minus(KOSU_PAYI);
        if (pay.compareTo(EN_KISA_ISTEK) < 0) {
            return Duration.ZERO;
        }
        return pay.compareTo(enFazla) < 0 ? pay : enFazla;
    }
}
