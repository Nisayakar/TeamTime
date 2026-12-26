package com.teamtime.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Giden kutusunu birkaç saniyede bir boşaltır. Testlerde kapalıdır. */
@Component
@ConditionalOnProperty(name = "app.mail.outbox.scheduler-enabled", havingValue = "true", matchIfMissing = true)
public class MailOutboxScheduler {

    private final MailOutboxService outboxService;

    public MailOutboxScheduler(MailOutboxService outboxService) {
        this.outboxService = outboxService;
    }

    @Scheduled(fixedDelayString = "${app.mail.outbox.poll-ms:3000}")
    public void flush() {
        outboxService.processDue();
    }
}
