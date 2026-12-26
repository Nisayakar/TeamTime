package com.teamtime.unit.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.teamtime.config.AsgariYanitSuresi;

class AsgariYanitSuresiTests {

    private final AsgariYanitSuresi asgari = new AsgariYanitSuresi(Duration.ofMillis(100));

    @Test
    @DisplayName("Hızlı iş asgari süreye tamamlanır ve sonucu döner")
    void hizliIsTamamlanir() {
        long bas = System.nanoTime();

        assertEquals("tamam", asgari.tamamla(() -> "tamam"));

        assertTrue(System.nanoTime() - bas >= Duration.ofMillis(100).toNanos());
    }

    @Test
    @DisplayName("Hata fırlatan iş de aynı süreden önce dönmez")
    void hataDaBekletilir() {
        long bas = System.nanoTime();

        assertThrows(IllegalStateException.class, () -> asgari.tamamla(() -> {
            throw new IllegalStateException();
        }));

        assertTrue(System.nanoTime() - bas >= Duration.ofMillis(100).toNanos());
    }

    @Test
    @DisplayName("Süreyi aşan iş ek olarak bekletilmez")
    void yavasIsBekletilmez() {
        AsgariYanitSuresi sifir = new AsgariYanitSuresi(Duration.ZERO);
        long bas = System.nanoTime();

        sifir.tamamla(() -> 1);

        assertTrue(System.nanoTime() - bas < Duration.ofMillis(100).toNanos());
    }
}
