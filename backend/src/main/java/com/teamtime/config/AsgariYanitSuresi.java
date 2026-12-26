package com.teamtime.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.function.Supplier;

/**
 * Şifre sıfırlama kodu isteme yanıtlarını sabit bir asgari süreye tamamlar. Mail giden kutusuna yazılsa da
 * kayıtlı hesap için veritabanına yazılıp commit edilir, kayıtsız hesap için yalnızca bir sorgu çalışır;
 * bu birkaç milisaniyelik fark ölçülebiliyordu. Bekleme, servis transaction'ı bittikten sonra yapılır:
 * veritabanı bağlantısı tutulmaz. Süre, işin yük altındaki süresinden belirgin biçimde büyük olmalıdır.
 */
@Component
public class AsgariYanitSuresi {

    private final Duration sure;

    public AsgariYanitSuresi(@Value("${app.security.password-reset.min-response-time:200ms}") Duration sure) {
        this.sure = sure;
    }

    public <T> T tamamla(Supplier<T> is) {
        long bitis = System.nanoTime() + sure.toNanos();
        try {
            return is.get();
        } finally {
            bekle(bitis - System.nanoTime());
        }
    }

    private static void bekle(long nanos) {
        if (nanos <= 0) {
            return;
        }
        try {
            Thread.sleep(Duration.ofNanos(nanos));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
