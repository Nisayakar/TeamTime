package com.teamtime.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Gönderilmeyi bekleyen mail (transactional outbox). İçerikte doğrulama kodu bulunur: gönderilen kayıt
 * hemen, gönderilemeyen kayıt kodun süresi dolunca silinir. toString bilerek yazılmamıştır.
 */
@Entity
@Table(name = "mail_outbox")
public class MailOutbox {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String recipient;

    /** {@link MailType} adı. Enum eşlemesi kullanılmaz: yeni tür eklemek kısıt migration'ı gerektirmesin. */
    @Column(name = "mail_type", nullable = false, length = 40)
    private String mailType;

    @Column(nullable = false)
    private String content;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "last_error")
    private String lastError;

    /** Doluysa deneme hakkı bitmiştir; kayıt yeniden gönderilmez. */
    @Column(name = "failed_at")
    private Instant failedAt;

    protected MailOutbox() {
    }

    public MailOutbox(String recipient, MailType mailType, String content, Instant expiresAt) {
        this.recipient = recipient;
        this.mailType = mailType.name();
        this.content = content;
        this.createdAt = Instant.now();
        this.nextAttemptAt = this.createdAt;
        this.expiresAt = expiresAt;
    }

    public Long getId() {
        return id;
    }

    public String getRecipient() {
        return recipient;
    }

    public MailType getMailType() {
        return MailType.valueOf(mailType);
    }

    public String getContent() {
        return content;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }

    public Instant getNextAttemptAt() {
        return nextAttemptAt;
    }

    public void setNextAttemptAt(Instant nextAttemptAt) {
        this.nextAttemptAt = nextAttemptAt;
    }

    public int getAttempts() {
        return attempts;
    }

    public void setAttempts(int attempts) {
        this.attempts = attempts;
    }

    public String getLastError() {
        return lastError;
    }

    public void setLastError(String lastError) {
        this.lastError = lastError;
    }

    public Instant getFailedAt() {
        return failedAt;
    }

    public void setFailedAt(Instant failedAt) {
        this.failedAt = failedAt;
    }
}
