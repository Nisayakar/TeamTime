package com.teamtime.integration;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.context.TestPropertySource;

import com.teamtime.testsupport.IntegrationTest;

@IntegrationTest
@SpringBootTest
// Bilerek gerçek sunucu verilir: koruma en yüksek öncelikli test ayarını da ezmelidir.
@TestPropertySource(properties = {
        "spring.mail.host=smtp.gmail.com",
        "spring.mail.port=587",
        "spring.mail.password=sahte-sifre"
})
class MailKorumaTests {

    // Mock'lanmaz: uygulamanın gerçekte kullanacağı gönderici incelenir.
    @Autowired
    private JavaMailSenderImpl postaGonderici;

    @Test
    @DisplayName("Test ortamında posta göndericisi gerçek bir SMTP sunucusunu göstermez")
    void testlerGercekSmtpSunucusunaBaglanmaz() {
        // Kontrol et
        assertAll(
                () -> assertEquals("127.0.0.1", postaGonderici.getHost()),
                () -> assertEquals(1, postaGonderici.getPort()),
                () -> assertEquals("", postaGonderici.getPassword()));
    }
}
