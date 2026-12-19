package com.teamtime.unit;

import com.teamtime.service.SecureVerificationCodeGenerator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;

@ExtendWith(MockitoExtension.class)
class SecureVerificationCodeGeneratorTests {

    private final SecureVerificationCodeGenerator kodUretici = new SecureVerificationCodeGenerator();

    @Test
    @DisplayName("Üretilen kod 6 haneli ve sadece rakamdır")
    void kodAltiHaneliRakamlardanOlusur() {
        // Hazırla
        String beklenenBicim = "[0-9]{6}";
        List<String> kodlar = new ArrayList<>();

        // Çalıştır
        for (int i = 0; i < 1000; i++) {
            kodlar.add(kodUretici.generateSixDigitCode());
        }

        // Kontrol et
        kodlar.forEach(kod -> assertTrue(kod.matches(beklenenBicim), kod));
    }

    @Test
    @DisplayName("Art arda üretilen 100 kodun hepsi aynı değildir")
    void ardArdaUretilenKodlarHepAyniDegil() {
        // Hazırla
        Set<String> kodlar = new HashSet<>();

        // Çalıştır
        for (int i = 0; i < 100; i++) {
            kodlar.add(kodUretici.generateSixDigitCode());
        }

        // Kontrol et
        assertTrue(kodlar.size() > 1);
    }
}
