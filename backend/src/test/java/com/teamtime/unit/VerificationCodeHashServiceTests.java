package com.teamtime.unit;

import com.teamtime.exception.MailConfigurationException;
import com.teamtime.service.VerificationCodeHashService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ExtendWith(MockitoExtension.class)
class VerificationCodeHashServiceTests {

    private static final String EPOSTA = "ali@ornek.com";
    private static final String KOD = "123456";

    private final VerificationCodeHashService ozetServisi = new VerificationCodeHashService("test-gizli-anahtar");

    @Test
    @DisplayName("Gizli anahtar boş veya null ise servis oluşturulamaz")
    void gizliAnahtarBosVeyaNullIseHataFirlatir() {
        // Hazırla
        String bosAnahtar = "   ";

        // Çalıştır
        assertThrows(MailConfigurationException.class, () -> new VerificationCodeHashService(bosAnahtar));

        // Kontrol et
        assertThrows(MailConfigurationException.class, () -> new VerificationCodeHashService(""));
        assertThrows(MailConfigurationException.class, () -> new VerificationCodeHashService(null));
    }

    @Test
    @DisplayName("Aynı e-posta ve kod aynı hash'i üretir")
    void ayniGirdiAyniOzetiUretir() {
        // Hazırla
        String ilkOzet = ozetServisi.hash(EPOSTA, KOD);

        // Çalıştır
        String ikinciOzet = ozetServisi.hash(EPOSTA, KOD);

        // Kontrol et
        assertEquals(ilkOzet, ikinciOzet);
    }

    @Test
    @DisplayName("Farklı kod farklı hash üretir")
    void farkliKodFarkliOzetUretir() {
        // Hazırla
        String digerKod = "654321";

        // Çalıştır
        String ilkOzet = ozetServisi.hash(EPOSTA, KOD);
        String digerOzet = ozetServisi.hash(EPOSTA, digerKod);

        // Kontrol et
        assertNotEquals(ilkOzet, digerOzet);
    }

    @Test
    @DisplayName("Hash 64 karakterlik hex string'dir")
    void ozetAltmisDortKarakterlikHexOlur() {
        // Hazırla
        String beklenenBicim = "[0-9a-f]{64}";

        // Çalıştır
        String ozet = ozetServisi.hash(EPOSTA, KOD);

        // Kontrol et
        assertTrue(ozet.matches(beklenenBicim));
    }

    @Test
    @DisplayName("matches doğru kodla true, yanlış kodla false döner")
    void eslesmeYalnizcaDogruKodlaBasarili() {
        // Hazırla
        String ozet = ozetServisi.hash(EPOSTA, KOD);

        // Çalıştır
        boolean dogruSonuc = ozetServisi.matches(EPOSTA, KOD, ozet);
        boolean yanlisSonuc = ozetServisi.matches(EPOSTA, "000000", ozet);

        // Kontrol et
        assertTrue(dogruSonuc);
        assertFalse(yanlisSonuc);
    }
}
