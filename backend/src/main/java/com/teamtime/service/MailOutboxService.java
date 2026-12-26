package com.teamtime.service;

import com.teamtime.entity.MailOutbox;
import com.teamtime.entity.MailType;
import com.teamtime.repository.MailOutboxRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;

/**
 * Giden mail kutusu. Kayıt, isteğin transaction'ında yazılır; SMTP'ye istek sırasında gidilmez, böylece
 * yanıt süresi hesabın var olup olmadığını belli etmez. Loglara alıcı ve içerik (kod) yazılmaz.
 */
@Service
public class MailOutboxService {

    public static final int MAX_ATTEMPTS = 5;
    static final Duration FIRST_RETRY_DELAY = Duration.ofSeconds(5);
    private static final int BATCH_SIZE = 20;
    private static final int MAX_ERROR_LENGTH = 255;

    private static final Logger LOGGER = LoggerFactory.getLogger(MailOutboxService.class);

    private final MailOutboxRepository repository;
    private final EmailVerificationMailService mailService;
    private final TransactionTemplate transaction;

    public MailOutboxService(MailOutboxRepository repository, EmailVerificationMailService mailService,
                             PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.mailService = mailService;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /** Çağıranın transaction'ı geri alınırsa mail de gönderilmez. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueuePasswordResetCode(String recipient, String code, Instant expiresAt) {
        // Yeni kod eskisini geçersiz kılar: bekleyen eski mail sonradan gelip kafa karıştırmasın
        repository.deleteByRecipientAndMailType(recipient, MailType.PASSWORD_RESET_CODE.name());
        repository.save(new MailOutbox(recipient, MailType.PASSWORD_RESET_CODE, code, expiresAt));
    }

    @Transactional
    public void discard(String recipient) {
        repository.deleteByRecipient(recipient);
    }

    /**
     * Sırası gelen mailleri gönderir, süresi dolanları siler. Her kayıt kendi transaction'ında işlenir;
     * gönderimle silme arasında uygulama kapanırsa mail yeniden gönderilebilir (en az bir kez teslim).
     *
     * @return denenen kayıt sayısı
     */
    public int processDue() {
        transaction.executeWithoutResult(status -> repository.deleteExpired(Instant.now()));
        int processed = 0;
        while (processed < BATCH_SIZE && Boolean.TRUE.equals(transaction.execute(status -> processNext()))) {
            processed++;
        }
        return processed;
    }

    private boolean processNext() {
        MailOutbox mail = repository.lockNextDue(Instant.now()).orElse(null);
        if (mail == null) {
            return false;
        }
        try {
            send(mail);
            repository.delete(mail);
        } catch (RuntimeException exception) {
            recordFailure(mail, exception);
        }
        return true;
    }

    private void send(MailOutbox mail) {
        switch (mail.getMailType()) {
            case PASSWORD_RESET_CODE -> mailService.sendPasswordResetCode(mail.getRecipient(), mail.getContent());
        }
    }

    private void recordFailure(MailOutbox mail, RuntimeException exception) {
        int attempts = mail.getAttempts() + 1;
        String error = describe(exception);
        mail.setAttempts(attempts);
        mail.setLastError(error);
        if (attempts >= MAX_ATTEMPTS) {
            mail.setFailedAt(Instant.now());
            LOGGER.error("Mail gönderilemedi, vazgeçildi: outboxId={}, deneme={}, hata={}",
                    mail.getId(), attempts, error);
        } else {
            mail.setNextAttemptAt(Instant.now().plus(FIRST_RETRY_DELAY.multipliedBy(1L << (attempts - 1))));
            LOGGER.warn("Mail gönderilemedi, yeniden denenecek: outboxId={}, deneme={}, hata={}",
                    mail.getId(), attempts, error);
        }
        repository.save(mail);
    }

    /** Yalnızca hata sınıfları: sunucu mesajları alıcıyı ya da mail içeriğini taşıyabilir. */
    private static String describe(RuntimeException exception) {
        Throwable root = NestedExceptionUtils.getMostSpecificCause(exception);
        String text = exception.getClass().getSimpleName()
                + (root == exception ? "" : ": " + root.getClass().getSimpleName());
        return text.length() <= MAX_ERROR_LENGTH ? text : text.substring(0, MAX_ERROR_LENGTH);
    }
}
