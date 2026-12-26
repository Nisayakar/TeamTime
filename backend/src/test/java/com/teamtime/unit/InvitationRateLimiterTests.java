package com.teamtime.unit;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.teamtime.exception.InvitationLimitExceededException;
import com.teamtime.repository.InvitationSendLogRepository;
import com.teamtime.service.InvitationRateLimiter;

@ExtendWith(MockitoExtension.class)
class InvitationRateLimiterTests {

    @Mock
    private InvitationSendLogRepository depo;

    private InvitationRateLimiter sinir() {
        return new InvitationRateLimiter(depo, 30, Duration.ofHours(1));
    }

    @Test
    @DisplayName("Sınıra sığan davetler kullanıcı kilitlenerek kaydedilir")
    void sigarsaKaydeder() {
        when(depo.countByUserIdAndSentAtAfter(eq(1L), any(Instant.class))).thenReturn(28L);

        sinir().reserve(1L, 2);

        verify(depo).lockUser(1L);
        verify(depo).saveAll(anyList());
    }

    @Test
    @DisplayName("Sınırı aşan istek hiç kaydedilmeden reddedilir")
    void asarsaReddeder() {
        when(depo.countByUserIdAndSentAtAfter(eq(1L), any(Instant.class))).thenReturn(29L);
        InvitationRateLimiter sinir = sinir();

        assertThrows(InvitationLimitExceededException.class, () -> sinir.reserve(1L, 2));

        verify(depo, never()).saveAll(anyList());
    }

    @Test
    @DisplayName("Gönderilecek davet yoksa veritabanına gidilmez")
    void bosIstek() {
        sinir().reserve(1L, 0);

        verifyNoInteractions(depo);
    }
}
