package com.teamtime.unit.entity;

import com.teamtime.entity.TeamRole;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TeamRoleTests {

    private Locale eskiLocale;

    @BeforeEach
    void turkceLocaleAyarla() {
        eskiLocale = Locale.getDefault();
        Locale.setDefault(new Locale("tr", "TR"));
    }

    @AfterEach
    void localeGeriYukle() {
        Locale.setDefault(eskiLocale);
    }

    @ParameterizedTest
    @CsvSource({
            "admin,ADMIN",
            "owner,OWNER",
            "' member ',MEMBER"
    })
    @DisplayName("from: Türkçe locale altında küçük harfli rol doğru enum'a çevrilir")
    void kucukHarfliRolDogruEnumaCevrilir(String deger, TeamRole beklenen) {
        // Hazırla
        String rol = deger;

        // Çalıştır
        TeamRole sonuc = TeamRole.from(rol);

        // Kontrol et
        assertEquals(beklenen, sonuc);
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL", "''", "'   '"}, nullValues = "NULL")
    @DisplayName("from: null veya boş değer MEMBER döndürür")
    void bosRolUyeOlur(String deger) {
        // Hazırla
        String rol = deger;

        // Çalıştır
        TeamRole sonuc = TeamRole.from(rol);

        // Kontrol et
        assertEquals(TeamRole.MEMBER, sonuc);
    }
}
