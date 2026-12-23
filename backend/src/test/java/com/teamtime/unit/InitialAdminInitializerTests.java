package com.teamtime.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.teamtime.entity.SystemRole;
import com.teamtime.entity.User;
import com.teamtime.repository.UserRepository;
import com.teamtime.service.InitialAdminInitializer;

@ExtendWith(MockitoExtension.class)
class InitialAdminInitializerTests {

    private static final String EPOSTA = "yonetici@ornek.com";
    private static final String KULLANICI_ADI = "yonetici";
    private static final String SIFRE = "gizli-sifre-123";

    @Mock
    private UserRepository kullaniciDeposu;

    @Mock
    private PasswordEncoder sifreleyici;

    @ParameterizedTest
    @CsvSource(value = {
            "NULL,NULL,NULL",
            "'','',''",
            "'  ','  ','  '",
            "yonetici@ornek.com,NULL,NULL",
            "yonetici@ornek.com,yonetici,NULL",
            "NULL,yonetici,gizli",
            "yonetici@ornek.com,'  ',gizli"
    }, nullValues = "NULL")
    @DisplayName("ADMIN_* değişkenlerinin hepsi tanımlı değilse hiçbir şey yapılmaz")
    void eksikDegiskenlerdeHicbirSeyYapilmaz(String eposta, String kullaniciAdi, String sifre) {
        // Hazırla
        InitialAdminInitializer baslatici = baslatici(eposta, kullaniciAdi, sifre);

        // Çalıştır
        baslatici.run();

        // Kontrol et
        verifyNoInteractions(kullaniciDeposu, sifreleyici);
    }

    @Test
    @DisplayName("kullanıcı yoksa ADMIN olarak, şifresi özetlenmiş biçimde oluşturulur")
    void kullaniciYoksaYoneticiOlusturur() {
        // Hazırla
        when(kullaniciDeposu.findByEmailIgnoreCase(EPOSTA)).thenReturn(Optional.empty());
        when(kullaniciDeposu.existsByUsernameIgnoreCase(KULLANICI_ADI)).thenReturn(false);
        when(sifreleyici.encode(SIFRE)).thenReturn("ozetlenmis");
        when(kullaniciDeposu.save(any(User.class))).thenAnswer(cagri -> cagri.getArgument(0));

        // Çalıştır
        baslatici(" " + EPOSTA + " ", KULLANICI_ADI, SIFRE).run();

        // Kontrol et
        ArgumentCaptor<User> kaydedilen = ArgumentCaptor.forClass(User.class);
        verify(kullaniciDeposu).save(kaydedilen.capture());
        User yonetici = kaydedilen.getValue();
        assertEquals(EPOSTA, yonetici.getEmail());
        assertEquals(KULLANICI_ADI, yonetici.getUsername());
        assertEquals("ozetlenmis", yonetici.getPassword());
        assertEquals(SystemRole.ADMIN, yonetici.getSystemRole());
        assertFalse(yonetici.isBlocked());
    }

    @Test
    @DisplayName("kullanıcı varsa ADMIN yapılır, engeli kalkar ve şifresine dokunulmaz")
    void mevcutKullaniciyiYoneticiYapar() {
        // Hazırla
        User mevcut = new User(5L, "Ali", "Veli", "ali", EPOSTA, "eski-ozet");
        mevcut.setBlocked(true);
        when(kullaniciDeposu.findByEmailIgnoreCase(EPOSTA)).thenReturn(Optional.of(mevcut));

        // Çalıştır
        baslatici(EPOSTA, KULLANICI_ADI, SIFRE).run();

        // Kontrol et
        assertEquals(SystemRole.ADMIN, mevcut.getSystemRole());
        assertFalse(mevcut.isBlocked());
        assertEquals("eski-ozet", mevcut.getPassword());
        verify(kullaniciDeposu).save(mevcut);
        verifyNoInteractions(sifreleyici);
    }

    @Test
    @DisplayName("kullanıcı adı başkasına aitse yönetici oluşturulmaz ve uygulama düşmez")
    void kullaniciAdiAlinmissaOlusturmaz() {
        // Hazırla
        when(kullaniciDeposu.findByEmailIgnoreCase(EPOSTA)).thenReturn(Optional.empty());
        when(kullaniciDeposu.existsByUsernameIgnoreCase(KULLANICI_ADI)).thenReturn(true);

        // Çalıştır
        baslatici(EPOSTA, KULLANICI_ADI, SIFRE).run();

        // Kontrol et
        verify(kullaniciDeposu, never()).save(any());
    }

    @Test
    @DisplayName("veritabanı hatası uygulamanın açılmasını engellemez")
    void hataUygulamayiDusurmez() {
        // Hazırla
        when(kullaniciDeposu.findByEmailIgnoreCase(EPOSTA)).thenThrow(new IllegalStateException("veritabanı yok"));

        // Çalıştır ve kontrol et (istisna dışarı sızmamalı)
        baslatici(EPOSTA, KULLANICI_ADI, SIFRE).run();
    }

    private InitialAdminInitializer baslatici(String eposta, String kullaniciAdi, String sifre) {
        return new InitialAdminInitializer(kullaniciDeposu, sifreleyici, eposta, kullaniciAdi, sifre);
    }
}
