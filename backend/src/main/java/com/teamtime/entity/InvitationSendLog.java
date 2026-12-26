package com.teamtime.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Davet hız sınırının sayacı. team_invitations kullanılmaz: geri çekilen davet ve silinen takımın
 * davetleri oradan silindiği için sınır "davet et, geri çek" ile aşılabilirdi.
 */
@Entity
@Table(name = "invitation_send_log",
        indexes = @Index(name = "idx_invitation_send_log_user", columnList = "user_id, sent_at"))
public class InvitationSendLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "sent_at", nullable = false)
    private Instant sentAt;

    protected InvitationSendLog() {
    }

    public InvitationSendLog(Long userId, Instant sentAt) {
        this.userId = userId;
        this.sentAt = sentAt;
    }

    public Instant getSentAt() {
        return sentAt;
    }
}
