package com.teamtime.unit;

import com.teamtime.entity.User;
import com.teamtime.security.JwtService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtServiceTests {

    private static final String GIZLI_ANAHTAR = "birim-testi-icin-en-az-32-karakterlik-anahtar";
    private static final String DIGER_ANAHTAR = "baska-bir-en-az-32-karakterlik-gizli-anahtar";
    private static final long BIR_SAAT = 3_600_000L;

    @Test
    @DisplayName("Gizli anahtar boş veya null ise yapılandırma reddedilir")
    void bosGizliAnahtarReddedilir() {
        // Hazırla
        JwtService bosServis = servisOlustur("   ", BIR_SAAT);
        JwtService nullServis = servisOlustur(null, BIR_SAAT);

        // Çalıştır
        IllegalStateException bosHata = assertThrows(IllegalStateException.class,
                () -> ReflectionTestUtils.invokeMethod(bosServis, "validateConfiguration"));
        IllegalStateException nullHata = assertThrows(IllegalStateException.class,
                () -> ReflectionTestUtils.invokeMethod(nullServis, "validateConfiguration"));

        // Kontrol et
        assertTrue(bosHata.getMessage().contains("JWT_SECRET"));
        assertTrue(nullHata.getMessage().contains("JWT_SECRET"));
    }

    @Test
    @DisplayName("Üretilen token geçerlidir")
    void uretilenTokenGecerlidir() {
        // Hazırla
        JwtService jwtServisi = servisOlustur(GIZLI_ANAHTAR, BIR_SAAT);

        // Çalıştır
        boolean gecerli = jwtServisi.validateToken(jwtServisi.generateToken(kullaniciOlustur()));

        // Kontrol et
        assertTrue(gecerli);
    }

    @Test
    @DisplayName("Token'dan e-posta ve id doğru okunur")
    void tokendanEpostaVeKimlikOkunur() {
        // Hazırla
        JwtService jwtServisi = servisOlustur(GIZLI_ANAHTAR, BIR_SAAT);
        String token = jwtServisi.generateToken(kullaniciOlustur());

        // Çalıştır
        String eposta = jwtServisi.extractEmail(token);
        Long kimlik = jwtServisi.extractUserId(token);

        // Kontrol et
        assertEquals("ali@ornek.com", eposta);
        assertEquals(42L, kimlik);
    }

    @Test
    @DisplayName("Süresi dolmuş token geçersizdir")
    void suresiDolmusTokenGecersizdir() {
        // Hazırla
        JwtService jwtServisi = servisOlustur(GIZLI_ANAHTAR, -BIR_SAAT);
        String token = jwtServisi.generateToken(kullaniciOlustur());

        // Çalıştır
        boolean gecerli = jwtServisi.validateToken(token);

        // Kontrol et
        assertFalse(gecerli);
    }

    @Test
    @DisplayName("Başka anahtarla imzalanmış token geçersizdir")
    void baskaAnahtarlaImzalananTokenGecersizdir() {
        // Hazırla
        String yabanciToken = servisOlustur(DIGER_ANAHTAR, BIR_SAAT).generateToken(kullaniciOlustur());
        JwtService jwtServisi = servisOlustur(GIZLI_ANAHTAR, BIR_SAAT);

        // Çalıştır
        boolean gecerli = jwtServisi.validateToken(yabanciToken);

        // Kontrol et
        assertFalse(gecerli);
    }

    @Test
    @DisplayName("Bozuk, rastgele, boş veya null metin geçersizdir")
    void bozukMetinGecersizdir() {
        // Hazırla
        JwtService jwtServisi = servisOlustur(GIZLI_ANAHTAR, BIR_SAAT);

        // Çalıştır
        boolean rastgele = jwtServisi.validateToken("rastgele-metin");
        boolean bozuk = jwtServisi.validateToken("aaa.bbb.ccc");
        boolean bos = jwtServisi.validateToken("");
        boolean yok = jwtServisi.validateToken(null);

        // Kontrol et
        assertFalse(rastgele);
        assertFalse(bozuk);
        assertFalse(bos);
        assertFalse(yok);
    }

    private JwtService servisOlustur(String anahtar, long sure) {
        JwtService servis = new JwtService();
        ReflectionTestUtils.setField(servis, "secretKey", anahtar);
        ReflectionTestUtils.setField(servis, "jwtExpiration", sure);
        return servis;
    }

    private User kullaniciOlustur() {
        User kullanici = new User();
        kullanici.setId(42L);
        kullanici.setEmail("ali@ornek.com");
        return kullanici;
    }
}
