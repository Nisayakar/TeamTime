package com.teamtime.unit;

import com.teamtime.exception.EmailDeliveryException;
import com.teamtime.exception.MailConfigurationException;
import com.teamtime.service.EmailVerificationMailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class EmailVerificationMailServiceTests {

    private static final String GONDERICI = "gonderici@ornek.com";
    private static final String ALICI = "alici@ornek.com";
    private static final String KOD = "123456";
    private static final String AYAR_HATASI = "E-posta gönderici hesabı yapılandırılmamış";

    @Mock
    private JavaMailSender postaGonderici;

    @InjectMocks
    private EmailVerificationMailService postaServisi;

    @BeforeEach
    void ayarla() {
        ReflectionTestUtils.setField(postaServisi, "senderEmail", GONDERICI);
    }

    // ---------------- doğrulama kodu ----------------

    @Test
    @DisplayName("sendVerificationCode: doğru alıcıya kodu içeren mail gönderilir")
    void dogrulamaKoduGonderilir() {
        // Hazırla
        String alici = ALICI;

        // Çalıştır
        postaServisi.sendVerificationCode(alici, KOD);

        // Kontrol et
        iletiyiKontrolEt("TeamTime e-posta doğrulama kodu", "TeamTime kayıt işleminizi tamamlamak için");
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL", "''", "'   '"}, nullValues = "NULL")
    @DisplayName("sendVerificationCode: gönderici ayarı eksikse hata fırlatılır")
    void dogrulamaKoduAyarEksikseHataVerir(String gonderici) {
        // Hazırla
        ReflectionTestUtils.setField(postaServisi, "senderEmail", gonderici);

        // Çalıştır
        MailConfigurationException hata = assertThrows(MailConfigurationException.class,
                () -> postaServisi.sendVerificationCode(ALICI, KOD));

        // Kontrol et
        assertEquals(AYAR_HATASI, hata.getMessage());
        verifyNoInteractions(postaGonderici);
    }

    @Test
    @DisplayName("sendVerificationCode: gönderim hatası EmailDeliveryException olur")
    void dogrulamaKoduGonderimHatasiSarmalanir() {
        // Hazırla
        MailSendException neden = gonderimHatasiHazirla();

        // Çalıştır
        EmailDeliveryException hata = assertThrows(EmailDeliveryException.class,
                () -> postaServisi.sendVerificationCode(ALICI, KOD));

        // Kontrol et
        assertEquals("Doğrulama e-postası gönderilemedi", hata.getMessage());
        assertSame(neden, hata.getCause());
    }

    // ---------------- şifre sıfırlama ----------------

    @Test
    @DisplayName("sendPasswordResetCode: doğru alıcıya kodu içeren mail gönderilir")
    void sifreSifirlamaKoduGonderilir() {
        // Hazırla
        String alici = ALICI;

        // Çalıştır
        postaServisi.sendPasswordResetCode(alici, KOD);

        // Kontrol et
        iletiyiKontrolEt("TeamTime şifre sıfırlama kodu", "şifre sıfırlama kodunuz");
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL", "''", "'   '"}, nullValues = "NULL")
    @DisplayName("sendPasswordResetCode: gönderici ayarı eksikse hata fırlatılır")
    void sifreSifirlamaAyarEksikseHataVerir(String gonderici) {
        // Hazırla
        ReflectionTestUtils.setField(postaServisi, "senderEmail", gonderici);

        // Çalıştır
        MailConfigurationException hata = assertThrows(MailConfigurationException.class,
                () -> postaServisi.sendPasswordResetCode(ALICI, KOD));

        // Kontrol et
        assertEquals(AYAR_HATASI, hata.getMessage());
        verifyNoInteractions(postaGonderici);
    }

    @Test
    @DisplayName("sendPasswordResetCode: gönderim hatası EmailDeliveryException olur")
    void sifreSifirlamaGonderimHatasiSarmalanir() {
        // Hazırla
        MailSendException neden = gonderimHatasiHazirla();

        // Çalıştır
        EmailDeliveryException hata = assertThrows(EmailDeliveryException.class,
                () -> postaServisi.sendPasswordResetCode(ALICI, KOD));

        // Kontrol et
        assertEquals("Şifre sıfırlama e-postası gönderilemedi", hata.getMessage());
        assertSame(neden, hata.getCause());
    }

    // ---------------- e-posta değişikliği ----------------

    @Test
    @DisplayName("sendEmailChangeCode: doğru alıcıya kodu içeren mail gönderilir")
    void epostaDegisiklikKoduGonderilir() {
        // Hazırla
        String alici = ALICI;

        // Çalıştır
        postaServisi.sendEmailChangeCode(alici, KOD);

        // Kontrol et
        iletiyiKontrolEt("TeamTime e-posta değişikliği doğrulama kodunuz", "e-posta adresini değiştirmek için");
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL", "''", "'   '"}, nullValues = "NULL")
    @DisplayName("sendEmailChangeCode: gönderici ayarı eksikse hata fırlatılır")
    void epostaDegisikligiAyarEksikseHataVerir(String gonderici) {
        // Hazırla
        ReflectionTestUtils.setField(postaServisi, "senderEmail", gonderici);

        // Çalıştır
        MailConfigurationException hata = assertThrows(MailConfigurationException.class,
                () -> postaServisi.sendEmailChangeCode(ALICI, KOD));

        // Kontrol et
        assertEquals(AYAR_HATASI, hata.getMessage());
        verifyNoInteractions(postaGonderici);
    }

    @Test
    @DisplayName("sendEmailChangeCode: gönderim hatası EmailDeliveryException olur")
    void epostaDegisikligiGonderimHatasiSarmalanir() {
        // Hazırla
        MailSendException neden = gonderimHatasiHazirla();

        // Çalıştır
        EmailDeliveryException hata = assertThrows(EmailDeliveryException.class,
                () -> postaServisi.sendEmailChangeCode(ALICI, KOD));

        // Kontrol et
        assertEquals("E-posta değişikliği doğrulama kodu gönderilemedi", hata.getMessage());
        assertSame(neden, hata.getCause());
    }

    // ---------------- yardımcılar ----------------

    private MailSendException gonderimHatasiHazirla() {
        MailSendException neden = new MailSendException("SMTP kapali");
        doThrow(neden).when(postaGonderici).send(any(SimpleMailMessage.class));
        return neden;
    }

    private void iletiyiKontrolEt(String konu, String metinParcasi) {
        ArgumentCaptor<SimpleMailMessage> yakalayici = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(postaGonderici).send(yakalayici.capture());
        SimpleMailMessage ileti = yakalayici.getValue();

        assertEquals(GONDERICI, ileti.getFrom());
        assertArrayEquals(new String[]{ALICI}, ileti.getTo());
        assertEquals(konu, ileti.getSubject());
        assertTrue(ileti.getText().contains(metinParcasi));
        assertTrue(ileti.getText().contains(KOD));
        assertTrue(ileti.getText().contains("10 dakika"));
    }
}
