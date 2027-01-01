package com.teamtime.integration;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teamtime.entity.LoginAttempt;
import com.teamtime.entity.PasswordResetRequest;
import com.teamtime.entity.User;
import com.teamtime.repository.LoginAttemptRepository;
import com.teamtime.repository.PasswordResetRequestRepository;
import com.teamtime.repository.UserRepository;
import com.teamtime.service.VerificationCodeGenerator;
import com.teamtime.testsupport.IntegrationTest;

/** POST /api/login: art arda 5 hatalı denemeden sonra adres 15 dakika kilitlenir. */
@IntegrationTest
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        "jwt.secret=test-jwt-secret-with-at-least-32-characters",
        "verification.code.secret=test-secret"
})
class GirisKilidiTests {

    private static final String KILIT_MESAJI = "Çok fazla hatalı deneme. Lütfen 15 dakika sonra tekrar deneyin.";

    /** Her koşuda rastgele: depoda sabit parola tutulmaz. */
    private final String dogruSifre = UUID.randomUUID().toString();
    private final String yanlisSifre = UUID.randomUUID().toString();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper nesneDonusturucu;

    @Autowired
    private UserRepository kullaniciDeposu;

    @Autowired
    private LoginAttemptRepository denemeDeposu;

    @Autowired
    private PasswordResetRequestRepository sifirlamaDeposu;

    @Autowired
    private PasswordEncoder sifreleyici;

    @MockitoBean
    private VerificationCodeGenerator kodUretici;

    @BeforeEach
    void sayaclariTemizle() {
        denemeDeposu.deleteAll();
    }

    @Test
    @DisplayName("Beş hatalı denemeden sonra 429; kayıtlı ve kayıtsız e-posta aynı yanıt dizisini alır")
    void besHataliDenemedenSonraKilit() throws Exception {
        List<String> kayitli = kez(6, kullaniciOlustur().getEmail(), yanlisSifre);
        List<String> kayitsiz = kez(6, yeniEposta(), yanlisSifre);

        List<String> beklenen = new ArrayList<>(Collections.nCopies(5, "401 Email veya şifre hatalı"));
        beklenen.add("429 " + KILIT_MESAJI);
        assertAll(
                () -> assertEquals(beklenen, kayitli),
                () -> assertEquals(beklenen, kayitsiz));
    }

    @Test
    @DisplayName("Kilitliyken doğru şifre de reddedilir")
    void kilitliykenDogruSifreReddedilir() throws Exception {
        String eposta = kullaniciOlustur().getEmail();
        kez(5, eposta, yanlisSifre);

        assertEquals("429 " + KILIT_MESAJI, giris(eposta, dogruSifre));
    }

    @Test
    @DisplayName("Kilit süresi dolunca giriş açılır")
    void sureDolunceGirisAcilir() throws Exception {
        String eposta = kullaniciOlustur().getEmail();
        kez(5, eposta, yanlisSifre);
        LoginAttempt kayit = denemeDeposu.findAll().get(0);
        kayit.setLockedUntil(Instant.now().minusSeconds(1));
        denemeDeposu.save(kayit);

        assertEquals("200", giris(eposta, dogruSifre));
        assertEquals(0, denemeDeposu.count());
    }

    @Test
    @DisplayName("Başarılı giriş sayacı sıfırlar")
    void basariliGirisSayaciSifirlar() throws Exception {
        String eposta = kullaniciOlustur().getEmail();
        kez(4, eposta, yanlisSifre);
        assertEquals("200", giris(eposta, dogruSifre));
        kez(4, eposta, yanlisSifre);

        assertEquals("200", giris(eposta, dogruSifre));
    }

    @Test
    @DisplayName("Büyük/küçük harf ve baş/son boşluk farkı aynı sayaca sayılır")
    void yazimFarkiAyniSayac() throws Exception {
        String eposta = kullaniciOlustur().getEmail();
        for (String yazim : List.of(eposta, eposta.toUpperCase(Locale.ROOT), "  " + eposta, eposta + "  ",
                " " + eposta.toUpperCase(Locale.ROOT) + " ")) {
            giris(yazim, yanlisSifre);
        }

        assertEquals("429 " + KILIT_MESAJI, giris(eposta, dogruSifre));
    }

    @Test
    @DisplayName("Eşzamanlı denemeler sınırı aşamaz ve 5xx döndürmez")
    void eszamanliDenemelerSiniriAsamaz() throws Exception {
        for (String eposta : List.of(kullaniciOlustur().getEmail(), yeniEposta())) {
            Callable<String> deneme = () -> giris(eposta, yanlisSifre);
            List<String> yanitlar = new ArrayList<>();
            try (var havuz = Executors.newFixedThreadPool(10)) {
                for (Future<String> yanit : havuz.invokeAll(Collections.nCopies(20, deneme))) {
                    yanitlar.add(yanit.get());
                }
            }

            assertAll(eposta,
                    () -> assertEquals(5, Collections.frequency(yanitlar, "401 Email veya şifre hatalı")),
                    () -> assertEquals(15, Collections.frequency(yanitlar, "429 " + KILIT_MESAJI)));
        }
    }

    @Test
    @DisplayName("Sütuna sığmayacak kadar uzun e-posta da 5xx döndürmez ve sayılır")
    void cokUzunEpostaSayilir() throws Exception {
        String uzun = "a".repeat(5000) + "@ornek.com";
        kez(5, uzun, yanlisSifre);

        assertEquals("429 " + KILIT_MESAJI, giris(uzun, yanlisSifre));
    }

    @Test
    @DisplayName("Engelli kullanıcı doğru şifreyle her seferinde 403 alır")
    void engelliKullaniciDavranisiDegismez() throws Exception {
        User engelli = kullaniciOlustur();
        engelli.setBlocked(true);
        kullaniciDeposu.save(engelli);

        for (String yanit : kez(7, engelli.getEmail(), dogruSifre)) {
            assertEquals("403", yanit.substring(0, 3), yanit);
        }
    }

    @Test
    @DisplayName("Şifre sıfırlanınca kilit kalkar ve yeni şifreyle hemen girilir")
    void sifreSifirlamaKilidiKaldirir() throws Exception {
        String eposta = kullaniciOlustur().getEmail();
        String yeniSifre = UUID.randomUUID().toString();
        kez(5, eposta, yanlisSifre);
        assertEquals("429 " + KILIT_MESAJI, giris(eposta, dogruSifre));
        sifirlamaKodunuDogrula(eposta);

        assertEquals(200, sifirla(eposta, "123456", yeniSifre));

        assertEquals("200", giris(eposta, yeniSifre));
    }

    @Test
    @DisplayName("Yanlış ya da süresi geçmiş kodla sıfırlama başarısız olur ve kilit kalkmaz")
    void basarisizSifirlamaKilidiKaldirmaz() throws Exception {
        String eposta = kullaniciOlustur().getEmail();
        String yeniSifre = UUID.randomUUID().toString();
        kez(5, eposta, yanlisSifre);
        sifirlamaKodunuDogrula(eposta);

        assertEquals(400, sifirla(eposta, "000000", yeniSifre));
        PasswordResetRequest istek = sifirlamaDeposu.findByEmail(eposta).orElseThrow();
        istek.setExpiresAt(Instant.now().minusSeconds(1));
        sifirlamaDeposu.save(istek);
        assertEquals(400, sifirla(eposta, "123456", yeniSifre));

        assertEquals("429 " + KILIT_MESAJI, giris(eposta, dogruSifre));
    }

    private void sifirlamaKodunuDogrula(String eposta) throws Exception {
        when(kodUretici.generateSixDigitCode()).thenReturn("123456");
        assertEquals(200, gonder("/api/auth/password/request-code", Map.of("email", eposta)));
        assertEquals(200, gonder("/api/auth/password/verify-code", Map.of("email", eposta, "code", "123456")));
    }

    private int sifirla(String eposta, String kod, String sifre) throws Exception {
        return gonder("/api/auth/password/reset",
                Map.of("email", eposta, "code", kod, "newPassword", sifre, "confirmPassword", sifre));
    }

    private int gonder(String adres, Map<String, String> govde) throws Exception {
        return mockMvc.perform(post(adres).contentType(MediaType.APPLICATION_JSON)
                        .content(nesneDonusturucu.writeValueAsString(govde)))
                .andReturn().getResponse().getStatus();
    }

    private List<String> kez(int adet, String eposta, String sifre) throws Exception {
        List<String> yanitlar = new ArrayList<>();
        for (int i = 0; i < adet; i++) {
            yanitlar.add(giris(eposta, sifre));
        }
        return yanitlar;
    }

    /** Başarılıysa durum kodu, değilse durum kodu ve mesaj. */
    private String giris(String eposta, String sifre) throws Exception {
        MockHttpServletResponse yanit = mockMvc.perform(post("/api/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(nesneDonusturucu.writeValueAsString(Map.of("email", eposta, "password", sifre))))
                .andReturn().getResponse();
        if (yanit.getStatus() == 200) {
            return "200";
        }
        return yanit.getStatus() + " " + nesneDonusturucu
                .readTree(yanit.getContentAsString(StandardCharsets.UTF_8)).path("message").asText();
    }

    private User kullaniciOlustur() {
        String ek = UUID.randomUUID().toString().substring(0, 8);
        User kullanici = new User();
        kullanici.setName("Kilit");
        kullanici.setSurname("Testi");
        kullanici.setUsername("kilit_" + ek);
        kullanici.setEmail(yeniEposta());
        kullanici.setPassword(sifreleyici.encode(dogruSifre));
        return kullaniciDeposu.save(kullanici);
    }

    private static String yeniEposta() {
        return UUID.randomUUID().toString().substring(0, 8) + "@ornek.com";
    }
}
