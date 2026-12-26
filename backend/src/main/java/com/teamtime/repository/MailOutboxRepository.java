package com.teamtime.repository;

import com.teamtime.entity.MailOutbox;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface MailOutboxRepository extends JpaRepository<MailOutbox, Long> {

    /**
     * Sırası gelmiş tek kaydı kilitleyerek alır. SKIP LOCKED: başka bir örneğin o an gönderdiği kayıt
     * atlanır, böylece aynı mail iki kez gönderilmez.
     */
    @Query(value = "SELECT * FROM mail_outbox WHERE failed_at IS NULL AND next_attempt_at <= :now "
            + "AND expires_at > :now ORDER BY next_attempt_at, id LIMIT 1 FOR UPDATE SKIP LOCKED",
            nativeQuery = true)
    Optional<MailOutbox> lockNextDue(@Param("now") Instant now);

    @Modifying
    @Query("DELETE FROM MailOutbox m WHERE m.expiresAt <= :now")
    int deleteExpired(@Param("now") Instant now);

    @Modifying
    @Query("DELETE FROM MailOutbox m WHERE m.recipient = :recipient AND m.mailType = :mailType")
    int deleteByRecipientAndMailType(@Param("recipient") String recipient, @Param("mailType") String mailType);

    @Modifying
    @Query("DELETE FROM MailOutbox m WHERE m.recipient = :recipient")
    int deleteByRecipient(@Param("recipient") String recipient);
}
