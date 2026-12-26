package com.teamtime.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;

import com.teamtime.entity.MailOutbox;
import com.teamtime.entity.MailType;
import com.teamtime.exception.EmailDeliveryException;
import com.teamtime.repository.MailOutboxRepository;
import com.teamtime.service.EmailVerificationMailService;
import com.teamtime.service.MailOutboxService;

@ExtendWith(MockitoExtension.class)
class MailOutboxServiceTests {

    @Mock
    private MailOutboxRepository depo;

    @Mock
    private EmailVerificationMailService postaServisi;

    @Mock
    private PlatformTransactionManager transactionManager;

    @InjectMocks
    private MailOutboxService servis;

    @Test
    @DisplayName("Sırası gelen mail gönderilir ve silinir")
    void gonderirVeSiler() {
        MailOutbox mail = kayit();
        when(depo.lockNextDue(any())).thenReturn(Optional.of(mail), Optional.empty());

        assertEquals(1, servis.processDue());

        verify(postaServisi).sendPasswordResetCode("a@ornek.com", "123456");
        verify(depo).delete(mail);
    }

    @Test
    @DisplayName("Gönderim hatasında kayıt silinmez; sınırda başarısız işaretlenir")
    void hataKaydedilir() {
        MailOutbox mail = kayit();
        when(depo.lockNextDue(any())).thenReturn(Optional.of(mail), Optional.empty());
        doThrow(new EmailDeliveryException("x", new IllegalStateException()))
                .when(postaServisi).sendPasswordResetCode("a@ornek.com", "123456");

        servis.processDue();

        assertEquals(1, mail.getAttempts());
        assertEquals("EmailDeliveryException: IllegalStateException", mail.getLastError());
        assertNull(mail.getFailedAt());

        mail.setAttempts(MailOutboxService.MAX_ATTEMPTS - 1);
        when(depo.lockNextDue(any())).thenReturn(Optional.of(mail), Optional.empty());
        servis.processDue();

        assertNotNull(mail.getFailedAt());
        verify(depo, never()).delete(mail);
    }

    @Test
    @DisplayName("enqueue eski kodu kaldırıp yenisini yazar, discard alıcının maillerini siler")
    void yazarVeSiler() {
        servis.enqueuePasswordResetCode("a@ornek.com", "123456", Instant.now());
        servis.discard("a@ornek.com");

        verify(depo).deleteByRecipientAndMailType("a@ornek.com", MailType.PASSWORD_RESET_CODE.name());
        verify(depo).save(any(MailOutbox.class));
        verify(depo).deleteByRecipient("a@ornek.com");
    }

    private static MailOutbox kayit() {
        return new MailOutbox("a@ornek.com", MailType.PASSWORD_RESET_CODE, "123456", Instant.now().plusSeconds(60));
    }
}
