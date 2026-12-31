package com.teamtime.integration;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teamtime.entity.PasswordResetRequest;
import com.teamtime.entity.User;
import com.teamtime.repository.MailOutboxRepository;
import com.teamtime.service.MailOutboxService;
import com.teamtime.testsupport.GidenKutusu;
import com.teamtime.repository.PasswordResetRequestRepository;
import com.teamtime.repository.UserRepository;
import com.teamtime.testsupport.IntegrationTest;

/** Şifre sıfırlama kodu isteme yanıtları kayıtlı ve kayıtsız hesabı ayırt ettirmemeli. */
@IntegrationTest
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        "jwt.secret=test-jwt-secret-with-at-least-32-characters",
        "verification.code.secret=test-secret",
        "spring.mail.username=noreply@teamtime.test"
})
class SifreSifirlamaSizintiTests {

    private static final String ISTE = "/api/auth/password/request-code";
    private static final String YENIDEN = "/api/auth/password/resend-code";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper nesneDonusturucu;

    @Autowired
    private UserRepository kullaniciDeposu;

    @Autowired
    private PasswordResetRequestRepository sifirlamaDeposu;

    @Autowired
    private MailOutboxService gidenKutusu;

    @Autowired
    private MailOutboxRepository gidenKutusuDeposu;

    @MockitoBean
    private JavaMailSender postaGonderici;

    @Test
    @DisplayName("Art arda isteklerde kayıtlı ve kayıtsız e-posta aynı durum kodu ve mesaj dizisini alır")
    void ayniYanitDizisi() throws Exception {
        for (String adres : List.of(ISTE, YENIDEN)) {
            User kayitli = kullaniciOlustur();
            String kayitsiz = benzersiz() + "@ornek.com";

            List<String> kayitliYanitlar = ucKez(adres, kayitli.getEmail());
            List<String> kayitsizYanitlar = ucKez(adres, kayitsiz);

            // Yanıtlar dönene kadar SMTP'ye hiç gidilmemiş olmalı: süre hesabı ele verirdi
            verify(postaGonderici, never()).send(mektup(kayitli.getEmail()));
            GidenKutusu.bosalt(gidenKutusu);

            assertAll(adres,
                    () -> assertEquals(kayitsizYanitlar, kayitliYanitlar),
                    // Bekleme süresi korunur: kayıtlıya tek mail, kayıtsıza hiç
                    () -> verify(postaGonderici, times(1)).send(mektup(kayitli.getEmail())),
                    () -> verify(postaGonderici, never()).send(mektup(kayitsiz)),
                    () -> assertEquals(false, sifirlamaDeposu.findByEmail(kayitsiz).isPresent()));
        }
    }

    @Test
    @DisplayName("Hatalı deneme kilidi varken de yanıt aynı kalır ve yeni kod gönderilmez")
    void kilitliHesapAyniYanit() throws Exception {
        User kayitli = kullaniciOlustur();
        ucKez(ISTE, kayitli.getEmail());
        PasswordResetRequest istek = sifirlamaDeposu.findByEmail(kayitli.getEmail()).orElseThrow();
        istek.setFailedAttempts(5);
        istek.setLockedUntil(Instant.now().plusSeconds(600));
        istek.setResendAvailableAt(Instant.now().minusSeconds(1));
        sifirlamaDeposu.save(istek);

        GidenKutusu.bosalt(gidenKutusu);
        assertEquals(ucKez(ISTE, benzersiz() + "@ornek.com"), ucKez(ISTE, kayitli.getEmail()));
        GidenKutusu.bosalt(gidenKutusu);
        verify(postaGonderici, times(1)).send(mektup(kayitli.getEmail()));
    }

    @Test
    @DisplayName("Posta gönderilemese de yanıt aynıdır; mail giden kutusunda kalır ve sonra gönderilir")
    void postaHatasiSizdirmaz() throws Exception {
        User kayitli = kullaniciOlustur();
        doThrow(new MailSendException("kapali")).when(postaGonderici).send(any(SimpleMailMessage.class));

        assertEquals(ucKez(ISTE, benzersiz() + "@ornek.com"), ucKez(ISTE, kayitli.getEmail()));
        GidenKutusu.bosalt(gidenKutusu);
        verify(postaGonderici, times(1)).send(mektup(kayitli.getEmail()));

        doNothing().when(postaGonderici).send(any(SimpleMailMessage.class));
        GidenKutusu.siradakiniHemenDene(gidenKutusuDeposu);
        GidenKutusu.bosalt(gidenKutusu);
        verify(postaGonderici, times(2)).send(mektup(kayitli.getEmail()));
        assertEquals(0, gidenKutusuDeposu.count());
    }

    @Test
    @DisplayName("Kod doğrulama ve sıfırlamada kayıtlı ve kayıtsız e-posta aynı yanıt dizisini alır")
    void dogrulamaVeSifirlamaAyniYanit() throws Exception {
        User kayitli = kullaniciOlustur();
        String kayitsiz = benzersiz() + "@ornek.com";
        ucKez(ISTE, kayitli.getEmail());
        ucKez(ISTE, kayitsiz);

        // 5 yanlış denemenin ötesine geçilir
        List<String> kayitliDizi = kodDenemeleri(kayitli.getEmail());
        List<String> kayitsizDizi = kodDenemeleri(kayitsiz);

        assertEquals(kayitsizDizi, kayitliDizi);
    }

    @Test
    @DisplayName("Süresi dolmuş ya da doğrulanmamış istek, yanlış kodla kayıtsız e-postadan ayırt edilemez")
    void durumBilgisiKodsuzSizmaz() throws Exception {
        User dogrulanmamis = kullaniciOlustur();
        User suresiDolmus = kullaniciOlustur();
        ucKez(ISTE, dogrulanmamis.getEmail());
        ucKez(ISTE, suresiDolmus.getEmail());
        PasswordResetRequest istek = sifirlamaDeposu.findByEmail(suresiDolmus.getEmail()).orElseThrow();
        istek.setExpiresAt(Instant.now().minusSeconds(1));
        sifirlamaDeposu.save(istek);
        String kayitsiz = benzersiz() + "@ornek.com";

        for (String eposta : List.of(dogrulanmamis.getEmail(), suresiDolmus.getEmail())) {
            assertAll(eposta,
                    () -> assertEquals(dogrula(kayitsiz, "000000"), dogrula(eposta, "000000")),
                    () -> assertEquals(sifirla(kayitsiz, "000000"), sifirla(eposta, "000000")));
        }
    }

    // ---------------- yardımcılar ----------------

    private List<String> kodDenemeleri(String eposta) throws Exception {
        List<String> yanitlar = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            yanitlar.add(dogrula(eposta, "000000"));
        }
        for (int i = 0; i < 4; i++) {
            yanitlar.add(sifirla(eposta, "000000"));
        }
        yanitlar.add(dogrula(eposta, "000000"));
        return yanitlar;
    }

    private String dogrula(String eposta, String kod) throws Exception {
        return yanit("/api/auth/password/verify-code", java.util.Map.of("email", eposta, "code", kod));
    }

    private String sifirla(String eposta, String kod) throws Exception {
        return yanit("/api/auth/password/reset", java.util.Map.of("email", eposta, "code", kod,
                "newPassword", "yeniSifre123", "confirmPassword", "yeniSifre123"));
    }

    private static SimpleMailMessage mektup(String eposta) {
        return argThat((SimpleMailMessage m) -> m != null && m.getTo() != null && eposta.equals(m.getTo()[0]));
    }

    private List<String> ucKez(String adres, String eposta) throws Exception {
        List<String> yanitlar = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            yanitlar.add(yanit(adres, java.util.Map.of("email", eposta)));
        }
        return yanitlar;
    }

    private String yanit(String adres, java.util.Map<String, String> istek) throws Exception {
        var yanit = mockMvc.perform(post(adres)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(nesneDonusturucu.writeValueAsString(istek)))
                .andReturn().getResponse();
        String govde = yanit.getContentAsString(StandardCharsets.UTF_8);
        // Hata gövdelerindeki zaman damgası karşılaştırmayı bozmasın
        if (yanit.getStatus() >= 400) {
            govde = nesneDonusturucu.readTree(govde).path("message").asText();
        }
        return yanit.getStatus() + " " + govde;
    }

    private String benzersiz() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    private User kullaniciOlustur() {
        String ek = benzersiz();
        return kullaniciDeposu.save(new User(null, "Ali", "Kaya", "ad_" + ek, ek + "@ornek.com", "sifre"));
    }
}
