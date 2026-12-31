package com.teamtime.integration;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teamtime.entity.PendingRegistration;
import com.teamtime.entity.User;
import com.teamtime.repository.PendingRegistrationRepository;
import com.teamtime.repository.UserRepository;
import com.teamtime.security.JwtService;
import com.teamtime.testsupport.IntegrationTest;

@IntegrationTest
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        "jwt.secret=test-jwt-secret-with-at-least-32-characters",
        "verification.code.secret=test-secret",
        "spring.mail.username=noreply@teamtime.test",
        // Test dosyaları geliştirme ortamının yükleme klasörüne yazılmasın
        "app.upload.profile-images-dir=target/test-yuklemeler/profil"
})
class KullaniciUcNoktaTests {

    private static final Path YUKLEME_KLASORU = Path.of("target/test-yuklemeler/profil");
    private static final String FOTOGRAF_ADRESI = "/api/media/profile-images/";
    private static final byte[] PNG = {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D, 0x49, 0x48, 0x44, 0x52
    };

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper nesneDonusturucu;

    @Autowired
    private JwtService jwtServisi;

    @Autowired
    private UserRepository kullaniciDeposu;

    @Autowired
    private PendingRegistrationRepository bekleyenKayitDeposu;

    @MockitoBean
    private JavaMailSender postaGonderici;

    // ---------------- kullanıcı arama ----------------

    @Test
    @DisplayName("Arama eşleşen kullanıcıları, tam kullanıcı adı eşleşmesi başta olacak şekilde döndürür")
    void aramaTamEslesmeyiBasaAlir() throws Exception {
        // Hazırla
        User arayan = kullaniciOlustur("arayan_kisi");
        kullaniciOlustur("zeynep_devam");
        User tamEslesen = kullaniciOlustur("zeynep");
        kullaniciOlustur("baska_biri");

        // Çalıştır
        MvcResult sonuc = gonder(arayan, get("/api/users/search").param("query", "  @ZEYNEP "));

        // Kontrol et
        JsonNode liste = govde(sonuc);
        assertAll(
                () -> assertEquals(200, durum(sonuc)),
                () -> assertEquals(2, liste.size()),
                () -> assertEquals(tamEslesen.getId(), liste.get(0).get("id").asLong()),
                () -> assertEquals("zeynep_devam", liste.get(1).get("username").asText()),
                () -> assertFalse(liste.get(0).has("password"), "Şifre alanı dönmemeli"));
    }

    @Test
    @DisplayName("Arama en fazla on kullanıcı döndürür, boş sorgu boş liste döndürür")
    void aramaSonucuSinirlidir() throws Exception {
        // Hazırla
        User arayan = kullaniciOlustur("sinir_arayan");
        for (int i = 0; i < 12; i++) {
            kullaniciOlustur("kalabalik_" + i);
        }

        // Çalıştır
        MvcResult kalabalik = gonder(arayan, get("/api/users/search").param("query", "kalabalik"));
        MvcResult bos = gonder(arayan, get("/api/users/search").param("query", "   "));

        // Kontrol et
        assertAll(
                () -> assertEquals(200, durum(kalabalik)),
                () -> assertEquals(10, govde(kalabalik).size()),
                () -> assertEquals(200, durum(bos)),
                () -> assertEquals(0, govde(bos).size()));
    }

    @Test
    @DisplayName("E-posta yalnızca tam adresle eşleşir ve yanıtta e-posta dönmez")
    void epostaYalnizTamAdresleBulunur() throws Exception {
        // Hazırla
        User arayan = kullaniciOlustur("eposta_arayan");
        User hedef = kullaniciOlustur("gizli_hedef");
        hedef.setEmail("cok.gizli.adres@sirket.example");
        kullaniciDeposu.save(hedef);

        // Çalıştır
        MvcResult parca = gonder(arayan, get("/api/users/search").param("query", "cok.gizli"));
        MvcResult alanAdi = gonder(arayan, get("/api/users/search").param("query", "@sirket.example"));
        MvcResult tam = gonder(arayan, get("/api/users/search").param("query", " Cok.Gizli.Adres@SIRKET.example "));
        MvcResult adParcasi = gonder(arayan, get("/api/users/search").param("query", "gizli_he"));

        // Kontrol et
        assertAll(
                () -> assertEquals(0, govde(parca).size(), "parça e-posta"),
                () -> assertEquals(0, govde(alanAdi).size(), "alan adı"),
                () -> assertEquals(1, govde(tam).size(), "tam e-posta"),
                () -> assertEquals(hedef.getId(), govde(tam).path(0).path("id").asLong()),
                () -> assertFalse(govde(tam).path(0).has("email"), "E-posta alanı dönmemeli"),
                () -> assertEquals(1, govde(adParcasi).size(), "kullanıcı adında parça arama"));
    }

    @Test
    @DisplayName("İki karakterden kısa sorgu ve joker karakterler kimseyi listelemez")
    void kisaVeJokerSorguBosDoner() throws Exception {
        // Hazırla
        User arayan = kullaniciOlustur("kisa_arayan");
        kullaniciOlustur("kisa_hedef");

        // Çalıştır ve kontrol et
        for (String sorgu : new String[] {"@", " @ ", "@k", "k", "@ @", "%", "%%", "__", "@%_"}) {
            MvcResult sonuc = gonder(arayan, get("/api/users/search").param("query", sorgu));
            assertAll(sorgu,
                    () -> assertEquals(200, durum(sonuc)),
                    () -> assertEquals(0, govde(sonuc).size()));
        }
    }

    @Test
    @DisplayName("Token olmadan veya sorgu parametresi olmadan arama yapılamaz")
    void gecersizAramaReddedilir() throws Exception {
        // Hazırla
        User arayan = kullaniciOlustur("eksik_arayan");

        // Çalıştır
        MvcResult tokensiz = gonder(null, get("/api/users/search").param("query", "ali"));
        MvcResult parametresiz = gonder(arayan, get("/api/users/search"));

        // Kontrol et
        assertAll(
                () -> assertEquals(401, durum(tokensiz)),
                () -> assertEquals(400, durum(parametresiz)));
    }

    // ---------------- kullanıcı adı uygunluğu ----------------

    @Test
    @DisplayName("Giriş yapmadan boşta olan ve alınmış kullanıcı adları doğru bildirilir")
    void kullaniciAdiUygunluguAnonimSorgulanabilir() throws Exception {
        // Hazırla
        kullaniciOlustur("dolu_ad");
        PendingRegistration bekleyen = new PendingRegistration();
        bekleyen.setFirstName("Ali");
        bekleyen.setLastName("Kaya");
        bekleyen.setUsername("bekleyen_ad");
        bekleyen.setEmail("bekleyen@ornek.com");
        bekleyen.setEncodedPassword("ozet");
        bekleyen.setVerificationCodeHash("ozet");
        bekleyen.setExpiresAt(Instant.now().plusSeconds(600));
        bekleyen.setResendAvailableAt(Instant.now().plusSeconds(60));
        bekleyenKayitDeposu.save(bekleyen);

        // Çalıştır ve Kontrol et
        assertAll(
                () -> assertTrue(uygunMu(null, "bos_ad")),
                () -> assertFalse(uygunMu(null, "DOLU_AD")),
                () -> assertFalse(uygunMu(null, "bekleyen_ad")),
                () -> assertFalse(uygunMu(null, "ab")),
                () -> assertFalse(uygunMu(null, "gecersiz ad!")));
    }

    @Test
    @DisplayName("Kullanıcının kendi adı kendisi için uygun, başkası için dolu sayılır")
    void kendiKullaniciAdiUygunSayilir() throws Exception {
        // Hazırla
        User sahibi = kullaniciOlustur("kendi_adim");
        User baskasi = kullaniciOlustur("diger_kisi");

        // Çalıştır ve Kontrol et
        assertAll(
                () -> assertTrue(uygunMu(sahibi, "kendi_adim")),
                () -> assertFalse(uygunMu(baskasi, "kendi_adim")));
    }

    @Test
    @DisplayName("Kullanıcı adı parametresi eksikse 400, token geçersizse 401 döner")
    void gecersizUygunlukSorgusuReddedilir() throws Exception {
        // Çalıştır
        MvcResult parametresiz = gonder(null, get("/api/users/username-availability"));
        MvcResult bozukToken = gonder(null, get("/api/users/username-availability")
                .param("username", "bos_ad")
                .header("Authorization", "Bearer bozuk-token"));

        // Kontrol et
        assertAll(
                () -> assertEquals(400, durum(parametresiz)),
                () -> assertEquals(401, durum(bozukToken)));
    }

    // ---------------- profil fotoğrafı ----------------

    @Test
    @DisplayName("Yüklenen profil fotoğrafı saklanır ve adresinden okunabilir")
    void profilFotografiYuklenebilir() throws Exception {
        // Hazırla
        User kullanici = kullaniciOlustur("foto_yukleyen");

        // Çalıştır
        MvcResult sonuc = fotografYukle(kullanici, "resim.png", PNG);

        // Kontrol et
        assertEquals(200, durum(sonuc));
        String adres = govde(sonuc).get("profileImageUrl").asText();
        String dosyaAdi = kayitliDosyaAdi(kullanici);
        MvcResult okuma = gonder(null, get(adres));
        assertAll(
                () -> assertEquals(FOTOGRAF_ADRESI + dosyaAdi, adres),
                () -> assertTrue(dosyaAdi.endsWith(".png")),
                () -> assertArrayEquals(PNG, Files.readAllBytes(YUKLEME_KLASORU.resolve(dosyaAdi))),
                () -> assertEquals(200, durum(okuma)),
                () -> assertArrayEquals(PNG, okuma.getResponse().getContentAsByteArray()));
    }

    @Test
    @DisplayName("Yeni fotoğraf yüklenince eski dosya silinir")
    void yeniFotografEskisininYeriniAlir() throws Exception {
        // Hazırla
        User kullanici = kullaniciOlustur("foto_degistiren");
        assertEquals(200, durum(fotografYukle(kullanici, "ilk.png", PNG)));
        String ilkDosya = kayitliDosyaAdi(kullanici);

        // Çalıştır
        MvcResult sonuc = fotografYukle(kullanici, "ikinci.png", PNG);

        // Kontrol et
        String ikinciDosya = kayitliDosyaAdi(kullanici);
        assertAll(
                () -> assertEquals(200, durum(sonuc)),
                () -> assertFalse(Files.exists(YUKLEME_KLASORU.resolve(ilkDosya))),
                () -> assertTrue(Files.exists(YUKLEME_KLASORU.resolve(ikinciDosya))));
    }

    @Test
    @DisplayName("Resim olmayan veya boş dosya profil fotoğrafı olarak kabul edilmez")
    void gecersizDosyaYuklenemez() throws Exception {
        // Hazırla
        User kullanici = kullaniciOlustur("foto_gecersiz");

        // Çalıştır
        MvcResult metin = fotografYukle(kullanici, "sahte.png",
                "bu bir resim degildir".getBytes(StandardCharsets.UTF_8));
        MvcResult bos = fotografYukle(kullanici, "bos.png", new byte[0]);
        MvcResult tokensiz = fotografYukle(null, "resim.png", PNG);

        // Kontrol et
        assertAll(
                () -> assertEquals(400, durum(metin)),
                () -> assertEquals(400, durum(bos)),
                () -> assertEquals(401, durum(tokensiz)),
                () -> assertNull(kayitliDosyaAdi(kullanici)));
    }

    @Test
    @DisplayName("Profil fotoğrafı kaldırılınca dosya silinir, fotoğraf yokken istek yine başarılı olur")
    void profilFotografiKaldirilabilir() throws Exception {
        // Hazırla
        User kullanici = kullaniciOlustur("foto_kaldiran");
        assertEquals(200, durum(fotografYukle(kullanici, "resim.png", PNG)));
        String dosyaAdi = kayitliDosyaAdi(kullanici);

        // Çalıştır
        MvcResult ilk = gonder(kullanici, delete("/api/profile/avatar"));
        MvcResult tekrar = gonder(kullanici, delete("/api/profile/avatar"));

        // Kontrol et
        assertAll(
                () -> assertEquals(200, durum(ilk)),
                () -> assertTrue(govde(ilk).get("profileImageUrl").isNull()),
                () -> assertEquals(200, durum(tekrar)),
                () -> assertNull(kayitliDosyaAdi(kullanici)),
                () -> assertFalse(Files.exists(YUKLEME_KLASORU.resolve(dosyaAdi))));
    }

    @Test
    @DisplayName("Token olmadan profil fotoğrafı kaldırılamaz")
    void profilFotografiTokenOlmadanKaldirilamaz() throws Exception {
        // Hazırla
        User kullanici = kullaniciOlustur("foto_korunan");
        assertEquals(200, durum(fotografYukle(kullanici, "resim.png", PNG)));

        // Çalıştır
        MvcResult sonuc = gonder(null, delete("/api/profile/avatar"));

        // Kontrol et
        assertAll(
                () -> assertEquals(401, durum(sonuc)),
                () -> assertTrue(Files.exists(YUKLEME_KLASORU.resolve(kayitliDosyaAdi(kullanici)))));
    }

    // ---------------- yardımcılar ----------------

    private User kullaniciOlustur(String kullaniciAdi) {
        String ek = UUID.randomUUID().toString().substring(0, 8);
        return kullaniciDeposu.save(new User(null, "Ali", "Kaya", kullaniciAdi, ek + "@ornek.com", "sifre"));
    }

    private String kayitliDosyaAdi(User kullanici) {
        return kullaniciDeposu.findById(kullanici.getId()).orElseThrow().getProfileImagePath();
    }

    private boolean uygunMu(User kullanici, String kullaniciAdi) throws Exception {
        MvcResult sonuc = gonder(kullanici, get("/api/users/username-availability").param("username", kullaniciAdi));
        assertEquals(200, durum(sonuc));
        return govde(sonuc).get("available").asBoolean();
    }

    private MvcResult fotografYukle(User kullanici, String dosyaAdi, byte[] icerik) throws Exception {
        return gonder(kullanici, multipart("/api/profile/avatar")
                .file(new MockMultipartFile("file", dosyaAdi, "image/png", icerik)));
    }

    private MvcResult gonder(User kullanici, MockHttpServletRequestBuilder istek) throws Exception {
        if (kullanici != null) {
            istek.header("Authorization", "Bearer " + jwtServisi.generateToken(kullanici));
        }
        return mockMvc.perform(istek).andReturn();
    }

    private int durum(MvcResult sonuc) {
        return sonuc.getResponse().getStatus();
    }

    private JsonNode govde(MvcResult sonuc) throws IOException {
        return nesneDonusturucu.readTree(sonuc.getResponse().getContentAsByteArray());
    }
}
