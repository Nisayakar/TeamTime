package com.teamtime.unit;

import com.teamtime.service.MailOutboxScheduler;
import com.teamtime.service.MailOutboxService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class MailOutboxSchedulerTests {

    @Mock
    private MailOutboxService outboxService;

    @InjectMocks
    private MailOutboxScheduler scheduler;

    @Test
    @DisplayName("Zamanlayıcı her çalıştığında vadesi gelen giden kutusu kayıtları işlenir")
    void flushVadesiGelenKayitlariIsler() {
        // Çalıştır
        scheduler.flush();

        // Kontrol et
        verify(outboxService).processDue();
    }
}
