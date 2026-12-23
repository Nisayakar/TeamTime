package com.teamtime.e2e.destek;

import java.security.SecureRandom;
import java.util.UUID;

/** Her test için benzersiz kullanıcı bilgileri. Şifre her çalıştırmada rastgele üretilir. */
public record TestKullanicisi(String ad, String soyad, String kullaniciAdi, String eposta, String sifre) {

    private static final SecureRandom RASTGELE = new SecureRandom();

    public static TestKullanicisi yeni() {
        String ek = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String sifre = "Aa1-" + Long.toHexString(RASTGELE.nextLong()) + Long.toHexString(RASTGELE.nextLong());
        return new TestKullanicisi(
                "Deneme", "Kullanici" + ek.substring(0, 4),
                "e2e_" + ek,
                "e2e." + ek + "@teamtime.test",
                sifre);
    }
}
