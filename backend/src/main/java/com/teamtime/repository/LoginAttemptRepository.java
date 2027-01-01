package com.teamtime.repository;

import com.teamtime.entity.LoginAttempt;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LoginAttemptRepository extends JpaRepository<LoginAttempt, String> {

    /**
     * Satırı yoksa oluşturur ve transaction sonuna kadar kilitler. Tek komut olduğu için aynı adrese gelen
     * eşzamanlı istekler benzersizlik hatası almaz, sıraya girer.
     */
    @Modifying
    @Query(value = "INSERT INTO login_attempts (email_hash, failed_attempts) VALUES (:emailHash, 0) "
            + "ON CONFLICT (email_hash) DO UPDATE SET email_hash = EXCLUDED.email_hash", nativeQuery = true)
    void insertOrLock(@Param("emailHash") String emailHash);

    @Modifying
    @Query("DELETE FROM LoginAttempt a WHERE a.emailHash = :emailHash")
    void deleteByEmailHash(@Param("emailHash") String emailHash);
}
