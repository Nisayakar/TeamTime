package com.teamtime.integration;

import com.teamtime.testsupport.IntegrationTest;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teamtime.entity.PasswordResetRequest;
import com.teamtime.entity.PendingRegistration;
import com.teamtime.entity.User;
import com.teamtime.repository.MailOutboxRepository;
import com.teamtime.repository.PasswordResetRequestRepository;
import com.teamtime.repository.PendingRegistrationRepository;
import com.teamtime.repository.UserRepository;
import com.teamtime.service.MailOutboxService;
import com.teamtime.service.VerificationCodeGenerator;
import com.teamtime.testsupport.GidenKutusu;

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
class SifreSifirlamaGuvenlikTests {

    private static final String ILK_KOD = "111111";
    private static final String YENI_KOD = "222222";
    private static final String YANLIS_KOD = "999999";
    private static final String ESKI_SIFRE = "eskiSifre123";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper nesneDonusturucu;

    @Autowired
    private UserRepository kullaniciDeposu;

    @Autowired
    private PasswordResetRequestRepository sifirlamaDeposu;

    @Autowired
    private PendingRegistrationRepository bekleyenKayitDeposu;

    @Autowired
    private PasswordEncoder sifreleyici;

    @Autowired
    private MailOutboxService gidenKutusu;

    @Autowired
    private MailOutboxRepository gidenKutusuDeposu;

    @MockitoBean
    private VerificationCodeGenerator kodUretici;

    @MockitoBean
    private JavaMailSender postaGonderici;

    /** Önceki testten kalan bekleyen mail, gönderim sayılarını bozmasın. */
    @BeforeEach
    void gidenKutusunuTemizle() {
        gidenKutusuDeposu.deleteAll();
    }

    // ---------------- şifre sıfırlama ----------------

    @Test
    @DisplayName("a) Kod gönderilmeden yalnızca e-posta ile şifre sıfırlanamaz")
    void yalnizEpostaIleSifreSifirlanamaz() throws Exception {
        // Hazırla
        kodlariHazirla();
        User kullanici = kullaniciOlustur();
        assertEquals(200, sifirlamaKoduIste(kullanici.getEmail()));
        assertEquals(200, sifirlamaKoduDogrula(kullanici.getEmail(), ILK_KOD));

        // Çalıştır
        int durum = gonder("/api/auth/password/reset", Map.of(
                "email", kullanici.getEmail(),
                "newPassword", "saldirganSifresi1",
                "confirmPassword", "saldirganSifresi1"));

        // Kontrol et
        String kayitliSifre = kullaniciDeposu.findById(kullanici.getId()).orElseThrow().getPassword();
        assertAll(
                () -> assertEquals(4, durum / 100, "Kodsuz sıfırlama isteği reddedilmeli, dönen durum: " + durum),
                () -> assertEquals(true, sifreleyici.matches(ESKI_SIFRE, kayitliSifre), "Şifre değişmemeli"));
    }

    @Test
    @DisplayName("b) Şifre sıfırlama kodu art arda istenirse ikinci istekte yeni kod gönderilmez")
    void sifirlamaKoduBeklemeSuresiUygulanir() throws Exception {
        // Hazırla
        kodlariHazirla();
        User kullanici = kullaniciOlustur();
        assertEquals(200, sifirlamaKoduIste(kullanici.getEmail()));

        // Çalıştır
        int durum = sifirlamaKoduIste(kullanici.getEmail());

        // Kontrol et
        GidenKutusu.bosalt(gidenKutusu);
        assertAll(
                // 429 dönmek kayıtsız e-postadan ayırt ettirirdi; koruma "mail gönderilmez" ile sağlanır
                () -> assertEquals(200, durum, "Yanıt kayıtsız e-postayla aynı olmalı"),
                () -> verify(postaGonderici, times(1)).send(any(SimpleMailMessage.class)));
    }

    @Test
    @DisplayName("c) Yeni şifre sıfırlama kodu istemek hatalı deneme sayacını sıfırlamaz")
    void yeniSifirlamaKoduSayaciSifirlamaz() throws Exception {
        // Hazırla
        kodlariHazirla();
        User kullanici = kullaniciOlustur();
        sifirlamaSinirinaUlas(kullanici.getEmail());

        // Çalıştır
        sifirlamaKoduIste(kullanici.getEmail());

        // Kontrol et
        sifirlamaEngeliniKontrolEt(kullanici.getEmail());
    }

    @Test
    @DisplayName("c) Şifre sıfırlama kodunu yeniden göndermek hatalı deneme sayacını sıfırlamaz")
    void sifirlamaKodunuYenidenGondermekSayaciSifirlamaz() throws Exception {
        // Hazırla
        kodlariHazirla();
        User kullanici = kullaniciOlustur();
        sifirlamaSinirinaUlas(kullanici.getEmail());

        // Çalıştır
        gonder("/api/auth/password/resend-code", Map.of("email", kullanici.getEmail()));

        // Kontrol et
        sifirlamaEngeliniKontrolEt(kullanici.getEmail());
    }

    // ---------------- kayıt ----------------

    @Test
    @DisplayName("d/b) Aynı bilgilerle art arda kayıt kodu istenirse ikinci istek bekleme süresi hatası verir")
    void kayitKoduAyniKullaniciAdiylaBeklemeSuresiUygulanir() throws Exception {
        // Hazırla
        kodlariHazirla();
        String ek = benzersiz();
        assertEquals(200, kayitKoduIste(ek + "@ornek.com", "ad_" + ek));

        // Çalıştır
        int durum = kayitKoduIste(ek + "@ornek.com", "ad_" + ek);

        // Kontrol et
        assertAll(
                () -> verify(postaGonderici, times(1)).send(any(SimpleMailMessage.class)),
                () -> assertEquals(429, durum, "İkinci istek bekleme süresi hatası vermeli"));
    }

    @Test
    @DisplayName("d/b) Kullanıcı adını değiştirerek kayıt kodu bekleme süresi aşılamaz")
    void kayitKoduFarkliKullaniciAdiylaBeklemeSuresiAsilamaz() throws Exception {
        // Hazırla
        kodlariHazirla();
        String ek = benzersiz();
        assertEquals(200, kayitKoduIste(ek + "@ornek.com", "ad_" + ek));

        // Çalıştır
        int durum = kayitKoduIste(ek + "@ornek.com", "baska_" + ek);

        // Kontrol et
        assertAll(
                () -> assertEquals(429, durum, "İkinci istek bekleme süresi hatası vermeli"),
                () -> verify(postaGonderici, times(1)).send(any(SimpleMailMessage.class)));
    }

    @Test
    @DisplayName("d/c) Aynı bilgilerle yeni kayıt kodu istemek hatalı deneme sayacını sıfırlamaz")
    void kayitKoduAyniKullaniciAdiylaSayaciSifirlamaz() throws Exception {
        // Hazırla
        kodlariHazirla();
        String ek = benzersiz();
        String eposta = ek + "@ornek.com";
        kayitSinirinaUlas(eposta, "ad_" + ek);

        // Çalıştır
        kayitKoduIste(eposta, "ad_" + ek);

        // Kontrol et
        kayitEngeliniKontrolEt(eposta);
    }

    @Test
    @DisplayName("d/c) Kullanıcı adını değiştirerek yeni kayıt kodu istemek sayacı sıfırlamaz")
    void kayitKoduFarkliKullaniciAdiylaSayaciSifirlamaz() throws Exception {
        // Hazırla
        kodlariHazirla();
        String ek = benzersiz();
        String eposta = ek + "@ornek.com";
        kayitSinirinaUlas(eposta, "ad_" + ek);

        // Çalıştır
        kayitKoduIste(eposta, "baska_" + ek);

        // Kontrol et
        kayitEngeliniKontrolEt(eposta);
    }

    @Test
    @DisplayName("d/c) Kayıt kodunu yeniden göndermek hatalı deneme sayacını sıfırlamaz")
    void kayitKodunuYenidenGondermekSayaciSifirlamaz() throws Exception {
        // Hazırla
        kodlariHazirla();
        String ek = benzersiz();
        String eposta = ek + "@ornek.com";
        kayitSinirinaUlas(eposta, "ad_" + ek);

        // Çalıştır
        gonder("/api/auth/register/resend-code", Map.of("email", eposta));

        // Kontrol et
        kayitEngeliniKontrolEt(eposta);
    }

    // ---------------- uç noktalar ----------------

    @Test
    @DisplayName("Doğrulanmış kodla şifre sıfırlanır ve yeni şifreyle giriş yapılır")
    void dogrulanmisKodlaSifreSifirlanir() throws Exception {
        // Hazırla
        kodlariHazirla();
        User kullanici = kullaniciOlustur();
        assertEquals(200, sifirlamaKoduIste(kullanici.getEmail()));
        assertEquals(200, sifirlamaKoduDogrula(kullanici.getEmail(), ILK_KOD));

        // Çalıştır
        int durum = sifreSifirla(kullanici.getEmail(), "yeniSifre123", "yeniSifre123", ILK_KOD);

        // Kontrol et
        assertAll(
                () -> assertEquals(200, durum),
                () -> assertEquals(200, gonder("/api/login",
                        Map.of("email", kullanici.getEmail(), "password", "yeniSifre123"))),
                () -> assertEquals(401, gonder("/api/login",
                        Map.of("email", kullanici.getEmail(), "password", ESKI_SIFRE))));
    }

    @Test
    @DisplayName("Yanlış kod, uyuşmayan veya kısa şifre ile sıfırlama reddedilir")
    void gecersizGirdiyleSifreSifirlanamaz() throws Exception {
        // Hazırla
        kodlariHazirla();
        User kullanici = kullaniciOlustur();
        String eposta = kullanici.getEmail();
        assertEquals(200, sifirlamaKoduIste(eposta));
        assertEquals(200, sifirlamaKoduDogrula(eposta, ILK_KOD));

        // Çalıştır
        int yanlisKod = sifreSifirla(eposta, "yeniSifre123", "yeniSifre123", YANLIS_KOD);
        int uyusmayan = sifreSifirla(eposta, "yeniSifre123", "baskaSifre123", ILK_KOD);
        int kisa = sifreSifirla(eposta, "123", "123", ILK_KOD);

        // Kontrol et
        String kayitliSifre = kullaniciDeposu.findById(kullanici.getId()).orElseThrow().getPassword();
        assertAll(
                () -> assertEquals(400, yanlisKod),
                () -> assertEquals(400, uyusmayan),
                () -> assertEquals(400, kisa),
                () -> assertTrue(sifreleyici.matches(ESKI_SIFRE, kayitliSifre), "Şifre değişmemeli"));
    }

    @Test
    @DisplayName("Bekleme süresi dolunca sıfırlama kodu yeniden gönderilir")
    void sifirlamaKoduYenidenGonderilir() throws Exception {
        // Hazırla
        kodlariHazirla();
        User kullanici = kullaniciOlustur();
        String eposta = kullanici.getEmail();
        assertEquals(200, sifirlamaKoduIste(eposta));
        PasswordResetRequest istek = sifirlamaDeposu.findByEmail(eposta).orElseThrow();
        istek.setResendAvailableAt(Instant.now().minusSeconds(1));
        sifirlamaDeposu.save(istek);
        GidenKutusu.bosalt(gidenKutusu);

        // Çalıştır
        int durum = gonder("/api/auth/password/resend-code", Map.of("email", eposta));

        GidenKutusu.bosalt(gidenKutusu);

        // Kontrol et
        assertAll(
                () -> assertEquals(200, durum),
                () -> verify(postaGonderici, times(2)).send(any(SimpleMailMessage.class)),
                () -> assertEquals(400, sifirlamaKoduDogrula(eposta, ILK_KOD), "Eski kod geçersiz olmalı"),
                () -> assertEquals(200, sifirlamaKoduDogrula(eposta, YENI_KOD)));
    }

    @Test
    @DisplayName("Kayıtsız e-postaya sıfırlama kodu gönderilmez, geçersiz e-posta reddedilir")
    void sifirlamaKoduYenidenGondermeKayitsizVeGecersizEposta() throws Exception {
        // Çalıştır
        int kayitsiz = gonder("/api/auth/password/resend-code", Map.of("email", benzersiz() + "@ornek.com"));
        int gecersiz = gonder("/api/auth/password/resend-code", Map.of("email", "eposta-degil"));

        // Kontrol et
        GidenKutusu.bosalt(gidenKutusu);
        assertAll(
                () -> assertEquals(200, kayitsiz),
                () -> assertEquals(400, gecersiz),
                () -> verify(postaGonderici, never()).send(any(SimpleMailMessage.class)));
    }

    @Test
    @DisplayName("Bekleme süresi dolunca kayıt kodu yeniden gönderilir")
    void kayitKoduYenidenGonderilir() throws Exception {
        // Hazırla
        kodlariHazirla();
        String ek = benzersiz();
        String eposta = ek + "@ornek.com";
        assertEquals(200, kayitKoduIste(eposta, "ad_" + ek));
        PendingRegistration kayit = bekleyenKayitDeposu.findByEmail(eposta).orElseThrow();
        kayit.setResendAvailableAt(Instant.now().minusSeconds(1));
        bekleyenKayitDeposu.save(kayit);

        // Çalıştır
        int durum = gonder("/api/auth/register/resend-code", Map.of("email", eposta));

        // Kontrol et
        assertAll(
                () -> assertEquals(200, durum),
                () -> verify(postaGonderici, times(2)).send(any(SimpleMailMessage.class)),
                () -> assertEquals(400, kayitKoduDogrula(eposta, ILK_KOD), "Eski kod geçersiz olmalı"),
                () -> assertEquals(200, kayitKoduDogrula(eposta, YENI_KOD)));
    }

    @Test
    @DisplayName("Kayıt kodu yeniden gönderme; kayıtsız, hesabı olan ve geçersiz e-postayı reddeder")
    void kayitKoduYenidenGondermeGecersizDurumlar() throws Exception {
        // Hazırla
        User kullanici = kullaniciOlustur();

        // Çalıştır
        int bekleyenKaydiOlmayan = gonder("/api/auth/register/resend-code",
                Map.of("email", benzersiz() + "@ornek.com"));
        int hesabiOlan = gonder("/api/auth/register/resend-code", Map.of("email", kullanici.getEmail()));
        int gecersiz = gonder("/api/auth/register/resend-code", Map.of("email", "eposta-degil"));

        // Kontrol et
        assertAll(
                () -> assertEquals(400, bekleyenKaydiOlmayan),
                () -> assertEquals(409, hesabiOlan),
                () -> assertEquals(400, gecersiz),
                () -> verify(postaGonderici, never()).send(any(SimpleMailMessage.class)));
    }

    // ---------------- yardımcılar ----------------

    private void kodlariHazirla() {
        when(kodUretici.generateSixDigitCode()).thenReturn(ILK_KOD, YENI_KOD);
    }

    private String benzersiz() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    private User kullaniciOlustur() {
        String ek = benzersiz();
        return kullaniciDeposu.save(new User(null, "Ali", "Kaya", "ad_" + ek, ek + "@ornek.com",
                sifreleyici.encode(ESKI_SIFRE)));
    }

    private int gonder(String adres, Map<String, String> govde) throws Exception {
        return mockMvc.perform(post(adres)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(nesneDonusturucu.writeValueAsString(govde)))
                .andReturn()
                .getResponse()
                .getStatus();
    }

    private int sifirlamaKoduIste(String eposta) throws Exception {
        return gonder("/api/auth/password/request-code", Map.of("email", eposta));
    }

    private int sifirlamaKoduDogrula(String eposta, String kod) throws Exception {
        return gonder("/api/auth/password/verify-code", Map.of("email", eposta, "code", kod));
    }

    private int sifreSifirla(String eposta, String sifre, String tekrar, String kod) throws Exception {
        return gonder("/api/auth/password/reset",
                Map.of("email", eposta, "newPassword", sifre, "confirmPassword", tekrar, "code", kod));
    }

    private int kayitKoduIste(String eposta, String kullaniciAdi) throws Exception {
        return gonder("/api/auth/register/request-code", Map.of(
                "firstName", "Ali",
                "lastName", "Kaya",
                "username", kullaniciAdi,
                "email", eposta,
                "password", "parola123"));
    }

    private int kayitKoduDogrula(String eposta, String kod) throws Exception {
        return gonder("/api/auth/register/verify", Map.of("email", eposta, "code", kod));
    }

    // Beş yanlış deneme yapar ve bekleme süresini geçmiş gösterir.
    private void sifirlamaSinirinaUlas(String eposta) throws Exception {
        assertEquals(200, sifirlamaKoduIste(eposta));
        for (int i = 0; i < 5; i++) {
            assertEquals(400, sifirlamaKoduDogrula(eposta, YANLIS_KOD));
        }
        // Sınır dolunca doğru kod da reddedilir; kayıtsız e-postadan ayırt edilmesin diye 429 değil 400
        assertEquals(400, sifirlamaKoduDogrula(eposta, ILK_KOD));

        PasswordResetRequest istek = sifirlamaDeposu.findByEmail(eposta).orElseThrow();
        istek.setResendAvailableAt(Instant.now().minusSeconds(1));
        sifirlamaDeposu.save(istek);
    }

    private void sifirlamaEngeliniKontrolEt(String eposta) throws Exception {
        int yeniKodla = sifirlamaKoduDogrula(eposta, YENI_KOD);
        int ilkKodla = sifirlamaKoduDogrula(eposta, ILK_KOD);
        boolean dogrulandi = sifirlamaDeposu.findByEmail(eposta).orElseThrow().isVerified();

        assertAll(
                () -> assertEquals(400, yeniKodla, "Yeni kodla doğrulama da engellenmeli"),
                () -> assertEquals(400, ilkKodla, "Eski kodla doğrulama da engellenmeli"),
                () -> assertFalse(dogrulandi, "İstek doğrulanmış sayılmamalı"));
    }

    private void kayitSinirinaUlas(String eposta, String kullaniciAdi) throws Exception {
        assertEquals(200, kayitKoduIste(eposta, kullaniciAdi));
        for (int i = 0; i < 5; i++) {
            assertEquals(400, kayitKoduDogrula(eposta, YANLIS_KOD));
        }
        assertEquals(429, kayitKoduDogrula(eposta, ILK_KOD));

        PendingRegistration kayit = bekleyenKayitDeposu.findByEmail(eposta).orElseThrow();
        kayit.setResendAvailableAt(Instant.now().minusSeconds(1));
        bekleyenKayitDeposu.save(kayit);
    }

    private void kayitEngeliniKontrolEt(String eposta) throws Exception {
        int durum = kayitKoduDogrula(eposta, YENI_KOD);
        boolean hesapOlustu = kullaniciDeposu.existsByEmailIgnoreCase(eposta);

        assertAll(
                () -> assertEquals(429, durum, "Yeni kodla doğrulama da engellenmeli"),
                () -> assertFalse(hesapOlustu, "Hesap oluşmamalı"));
    }
}
