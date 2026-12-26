package com.teamtime.testsupport;

import java.time.Instant;

import com.teamtime.entity.MailOutbox;
import com.teamtime.repository.MailOutboxRepository;
import com.teamtime.service.MailOutboxService;

/** Testlerde zamanlanmış gönderici kapalıdır; giden kutusu bununla elle boşaltılır. */
public final class GidenKutusu {

    private GidenKutusu() {
    }

    /** Sırası gelen mailleri çağıran iş parçacığında gönderir. */
    public static void bosalt(MailOutboxService servis) {
        servis.processDue();
    }

    /** Yeniden deneme beklemesini geçmiş gösterir. */
    public static void siradakiniHemenDene(MailOutboxRepository depo) {
        for (MailOutbox mail : depo.findAll()) {
            mail.setNextAttemptAt(Instant.now().minusSeconds(1));
            depo.save(mail);
        }
    }
}
