package com.teamtime.unit;

import com.teamtime.entity.LoginAttempt;
import com.teamtime.exception.TooManyVerificationAttemptsException;
import com.teamtime.repository.LoginAttemptRepository;
import com.teamtime.service.LoginAttemptLimiter;
import com.teamtime.service.VerificationCodeHashService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LoginAttemptLimiterTests {

    private static final String EPOSTA = "ali@ornek.com";

    @Mock
    private LoginAttemptRepository depo;

    /** Özet gerçek servisle alınır; anahtar her koşuda rastgele. */
    private final VerificationCodeHashService ozetServisi = new VerificationCodeHashService(UUID.randomUUID().toString());

    private LoginAttemptLimiter sinir;

    @BeforeEach
    void kur() {
        sinir = new LoginAttemptLimiter(depo, ozetServisi, 5, Duration.ofMinutes(15));
    }

    private LoginAttempt kayit(int deneme, Instant kilit) {
        LoginAttempt kayit = new LoginAttempt("ozet");
        kayit.setFailedAttempts(deneme);
        kayit.setLockedUntil(kilit);
        when(depo.findById(anyString())).thenReturn(Optional.of(kayit));
        return kayit;
    }

    @Test
    @DisplayName("registerAttempt: sınırın altında sayaç artar, kilit konmaz")
    void sinirinAltindaSayacArtar() {
        LoginAttempt kayit = kayit(3, null);

        sinir.registerAttempt(EPOSTA);

        assertEquals(4, kayit.getFailedAttempts());
        assertNull(kayit.getLockedUntil());
        verify(depo).insertOrLock(anyString());
        verify(depo).save(kayit);
    }

    @Test
    @DisplayName("registerAttempt: beşinci denemede 15 dakikalık kilit konur")
    void besinciDenemeKilitler() {
        LoginAttempt kayit = kayit(4, null);
        Instant once = Instant.now();

        sinir.registerAttempt(EPOSTA);

        assertEquals(5, kayit.getFailedAttempts());
        assertNotNull(kayit.getLockedUntil());
        assertTrue(!kayit.getLockedUntil().isBefore(once.plus(Duration.ofMinutes(15))));
        assertTrue(kayit.getLockedUntil().isBefore(Instant.now().plus(Duration.ofMinutes(16))));
    }

    @Test
    @DisplayName("registerAttempt: kilitliyken 429 hatası verir; sayaç ve kilit değişmez")
    void kilitliykenReddeder() {
        Instant kilit = Instant.now().plusSeconds(60);
        LoginAttempt kayit = kayit(5, kilit);

        TooManyVerificationAttemptsException hata = assertThrows(TooManyVerificationAttemptsException.class,
                () -> sinir.registerAttempt(EPOSTA));

        assertEquals("Çok fazla hatalı deneme. Lütfen 15 dakika sonra tekrar deneyin.", hata.getMessage());
        assertEquals(5, kayit.getFailedAttempts());
        assertEquals(kilit, kayit.getLockedUntil());
        verify(depo, never()).save(any());
    }

    @Test
    @DisplayName("registerAttempt: kilit süresi dolunca sayaç baştan başlar")
    void sureDolunceSayacBastanBaslar() {
        LoginAttempt kayit = kayit(5, Instant.now().minusSeconds(1));

        sinir.registerAttempt(EPOSTA);

        assertEquals(1, kayit.getFailedAttempts());
        assertNull(kayit.getLockedUntil());
    }

    @Test
    @DisplayName("registerAttempt: sınır ve süre yapılandırmadan gelir; mesaj dakikayı yukarı yuvarlar")
    void yapilandirmaUygulanir() {
        LoginAttemptLimiter kisa = new LoginAttemptLimiter(depo, ozetServisi, 2, Duration.ofSeconds(90));
        kayit(2, Instant.now().plusSeconds(60));

        TooManyVerificationAttemptsException hata = assertThrows(TooManyVerificationAttemptsException.class,
                () -> kisa.registerAttempt(EPOSTA));

        assertTrue(hata.getMessage().contains("2 dakika"), hata.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {"  ALI@Ornek.COM ", "al\u0131@ornek.com"})
    @DisplayName("reset: büyük/küçük harf, boşluk ve noktasız ı aynı sayaca gider")
    void yazimFarkiAyniSayacaGider(String yazim) {
        sinir.reset(EPOSTA);
        sinir.reset(yazim);

        ArgumentCaptor<String> anahtar = ArgumentCaptor.forClass(String.class);
        verify(depo, times(2)).deleteByEmailHash(anahtar.capture());
        assertEquals(anahtar.getAllValues().get(0), anahtar.getAllValues().get(1));
    }

    @Test
    @DisplayName("reset: anahtar adresin kendisi değil, sütuna sığan özetidir")
    void anahtarOzettir() {
        sinir.reset("a".repeat(5000) + "@ornek.com");

        ArgumentCaptor<String> anahtar = ArgumentCaptor.forClass(String.class);
        verify(depo).deleteByEmailHash(anahtar.capture());
        assertTrue(anahtar.getValue().matches("[0-9a-f]{64}"), anahtar.getValue());
    }
}
