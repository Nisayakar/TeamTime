package com.teamtime.service;

import com.teamtime.entity.InvitationSendLog;
import com.teamtime.exception.InvitationLimitExceededException;
import com.teamtime.repository.InvitationSendLogRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.stream.IntStream;

/** Bir kullanıcının kayan bir zaman penceresinde gönderebileceği davet sayısını sınırlar. */
@Component
public class InvitationRateLimiter {

    private final InvitationSendLogRepository repository;
    private final int maxPerWindow;
    private final Duration window;

    public InvitationRateLimiter(InvitationSendLogRepository repository,
                                 @Value("${app.invitations.limit.max:30}") int maxPerWindow,
                                 @Value("${app.invitations.limit.window:1h}") Duration window) {
        this.repository = repository;
        this.maxPerWindow = maxPerWindow;
        this.window = window;
    }

    /** İstenen davetlerin tamamı sınıra sığmıyorsa hiçbiri gönderilmez (429). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void reserve(Long userId, int count) {
        if (count == 0) {
            return;
        }
        repository.lockUser(userId);
        Instant now = Instant.now();
        Instant cutoff = now.minus(window);
        repository.deleteOlderThan(userId, cutoff);
        if (repository.countByUserIdAndSentAtAfter(userId, cutoff) + count > maxPerWindow) {
            throw new InvitationLimitExceededException(
                    "Davet gönderme sınırına ulaştınız. Lütfen daha sonra tekrar deneyin.");
        }
        repository.saveAll(IntStream.range(0, count).mapToObj(i -> new InvitationSendLog(userId, now)).toList());
    }
}
