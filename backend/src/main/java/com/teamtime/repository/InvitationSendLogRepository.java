package com.teamtime.repository;

import com.teamtime.entity.InvitationSendLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;

public interface InvitationSendLogRepository extends JpaRepository<InvitationSendLog, Long> {

    /**
     * Aynı kullanıcının eşzamanlı davetlerini sıraya sokar. FOR NO KEY UPDATE: kullanıcıya yabancı anahtarla
     * bağlanan başka eklemeleri engellemez.
     */
    @Query(value = "SELECT id FROM users WHERE id = :userId FOR NO KEY UPDATE", nativeQuery = true)
    Long lockUser(@Param("userId") Long userId);

    long countByUserIdAndSentAtAfter(Long userId, Instant since);

    @Modifying
    @Query("DELETE FROM InvitationSendLog l WHERE l.userId = :userId AND l.sentAt <= :cutoff")
    void deleteOlderThan(@Param("userId") Long userId, @Param("cutoff") Instant cutoff);
}
