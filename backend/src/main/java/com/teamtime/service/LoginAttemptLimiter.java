package com.teamtime.service;

import com.teamtime.entity.LoginAttempt;
import com.teamtime.exception.TooManyVerificationAttemptsException;
import com.teamtime.repository.LoginAttemptRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;

/**
 * Bir e-posta adresine art arda yapılan hatalı girişleri sınırlar. Hesabın var olup olmadığına bakmaz:
 * kayıtlı ve kayıtsız adres aynı sayılır, aynı yanıtı alır.
 */
@Component
public class LoginAttemptLimiter {

    private final LoginAttemptRepository repository;
    private final VerificationCodeHashService hashService;
    private final int maxFailedAttempts;
    private final Duration lockDuration;

    public LoginAttemptLimiter(LoginAttemptRepository repository,
                               VerificationCodeHashService hashService,
                               @Value("${app.security.login.max-failed-attempts:5}") int maxFailedAttempts,
                               @Value("${app.security.login.lock-duration:15m}") Duration lockDuration) {
        this.repository = repository;
        this.hashService = hashService;
        this.maxFailedAttempts = maxFailedAttempts;
        this.lockDuration = lockDuration;
    }

    /**
     * Şifre karşılaştırılmadan önce çağrılır ve denemeyi baştan hatalı sayar; doğru şifrede {@link #reset}
     * sayacı siler. Karşılaştırmadan sonra sayılsaydı eşzamanlı istekler sınırı aşabilirdi.
     * Kilitliyken 429 döner ve kilit süresi uzamaz.
     */
    @Transactional
    public void registerAttempt(String email) {
        String key = key(email);
        repository.insertOrLock(key);
        LoginAttempt attempt = repository.findById(key).orElseThrow();

        if (attempt.getFailedAttempts() >= maxFailedAttempts) {
            if (attempt.getLockedUntil() != null && attempt.getLockedUntil().isAfter(Instant.now())) {
                throw new TooManyVerificationAttemptsException(lockedMessage());
            }
            attempt.setFailedAttempts(0);
            attempt.setLockedUntil(null);
        }

        attempt.setFailedAttempts(attempt.getFailedAttempts() + 1);
        if (attempt.getFailedAttempts() >= maxFailedAttempts) {
            attempt.setLockedUntil(Instant.now().plus(lockDuration));
        }
        repository.save(attempt);
    }

    @Transactional
    public void reset(String email) {
        repository.deleteByEmailHash(key(email));
    }

    private String lockedMessage() {
        long minutes = Math.max(1, lockDuration.plusSeconds(59).toMinutes());
        return "Çok fazla hatalı deneme. Lütfen " + minutes + " dakika sonra tekrar deneyin.";
    }

    /**
     * Önce büyük sonra küçük harfe çevrilir: veritabanı adresleri upper() ile eşleştirdiği için "ı" ile "i"
     * aynı hesaba gider; yalnızca küçültmek her yazım için ayrı sayaç açardı.
     */
    private String key(String email) {
        String normalized = email.trim().toUpperCase(Locale.ROOT).toLowerCase(Locale.ROOT);
        return hashService.hash(normalized, "login");
    }
}
