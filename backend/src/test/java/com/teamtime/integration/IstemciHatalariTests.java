package com.teamtime.integration;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.LinkedHashMap;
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
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teamtime.entity.Project;
import com.teamtime.entity.SystemRole;
import com.teamtime.entity.Task;
import com.teamtime.entity.User;
import com.teamtime.repository.ProjectRepository;
import com.teamtime.repository.TaskRepository;
import com.teamtime.repository.UserRepository;
import com.teamtime.security.JwtService;
import com.teamtime.testsupport.IntegrationTest;

/** Keşif testlerinin bulduğu, 500 dönen istemci hataları. */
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
class IstemciHatalariTests {

    private static final String NUL = "a\u0000b";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper nesneDonusturucu;

    @Autowired
    private JwtService jwtServisi;

    @Autowired
    private UserRepository kullaniciDeposu;

    @Autowired
    private ProjectRepository projeDeposu;

    @Autowired
    private TaskRepository gorevDeposu;

    @MockitoBean
    private JavaMailSender postaGonderici;

    private User kullanici;
    private Task gorev;

    @BeforeEach
    void hazirla() {
        kullanici = kullaniciOlustur(SystemRole.USER);
        Project proje = new Project();
        proje.setProjectName("Proje");
        proje.setUser(kullanici);
        projeDeposu.save(proje);
        Task yeni = new Task();
        yeni.setTitle("Görev");
        yeni.setStatus("BEKLIYOR");
        yeni.setProject(proje);
        yeni.setCreatedAt(LocalDateTime.now());
        gorev = gorevDeposu.save(yeni);
    }

    // ---------------- a) içerik tipi ve multipart ----------------

    @Test
    @DisplayName("a) Yanlış içerik tipi 415 döner")
    void yanlisIcerikTipi() throws Exception {
        int giris = durum(post("/api/login").contentType(MediaType.TEXT_PLAIN).content("metin"));
        int profil = durum(yetkili(put("/api/profile")).contentType(MediaType.TEXT_PLAIN).content("metin"));

        assertAll(
                () -> assertEquals(415, giris),
                () -> assertEquals(415, profil));
    }

    @Test
    @DisplayName("a) Multipart olmayan istek ve eksik \"file\" parçası 400 döner")
    void eksikDosya() throws Exception {
        MockMultipartFile yanlisAlan = new MockMultipartFile("yanlis_alan", "a.png", "image/png", new byte[] {1});
        for (String adres : new String[] {"/api/profile/avatar", "/api/tasks/" + gorev.getId() + "/attachments"}) {
            int govdesiz = durum(yetkili(post(adres)));
            int json = durum(yetkili(post(adres)).contentType(MediaType.APPLICATION_JSON).content("{}"));
            int parcasiz = durum(yetkili(multipart(adres).file(yanlisAlan)));

            assertAll(adres,
                    () -> assertEquals(400, govdesiz),
                    () -> assertEquals(400, json),
                    () -> assertEquals(400, parcasiz));
        }
    }

    // ---------------- b) NUL ve uzunluk ----------------

    @Test
    @DisplayName("b) JSON gövdesinde NUL karakteri 400 döner")
    void nulKarakteriGovdede() throws Exception {
        int kayit = gonder("/api/auth/register/request-code", kayitGovdesi("firstName", NUL));
        int giris = gonder("/api/login", Map.of("email", NUL, "password", "parola123"));
        int proje = durum(json(yetkili(post("/api/projects")), Map.of("projectName", NUL)));
        int yorum = durum(json(yetkili(post("/api/tasks/" + gorev.getId() + "/comments")), Map.of("content", NUL)));
        int takim = durum(json(yetkili(post("/api/teams")), Map.of("name", NUL)));

        assertAll(
                () -> assertEquals(400, kayit),
                () -> assertEquals(400, giris),
                () -> assertEquals(400, proje),
                () -> assertEquals(400, yorum),
                () -> assertEquals(400, takim));
    }

    @Test
    @DisplayName("b) Sorgu parametresinde NUL karakteri 400 döner")
    void nulKarakteriSorguda() throws Exception {
        int arama = durum(yetkili(get("/api/users/search").param("query", NUL)));
        int musaitlik = durum(get("/api/users/username-availability").param("username", NUL));

        assertAll(
                () -> assertEquals(400, arama),
                () -> assertEquals(400, musaitlik));
    }

    @Test
    @DisplayName("b) Sütun sınırını aşan metinler 400 döner")
    void cokUzunDegerler() throws Exception {
        String uzun = "a".repeat(256);
        String uzunEposta = "a@" + ("b".repeat(60) + ".").repeat(4) + "ornek.test";

        int ad = gonder("/api/auth/register/request-code", kayitGovdesi("firstName", uzun));
        int soyad = gonder("/api/auth/register/request-code", kayitGovdesi("lastName", uzun));
        int eposta = gonder("/api/register", Map.of("name", "Ali", "surname", "Kaya",
                "username", "uzun_eposta", "email", uzunEposta, "password", "parola123"));
        int profilAdi = durum(json(yetkili(put("/api/profile")),
                Map.of("name", uzun, "surname", "Kaya", "username", kullanici.getUsername())));
        int profilKullaniciAdi = durum(json(yetkili(put("/api/profile")),
                Map.of("name", "Ali", "surname", "Kaya", "username", uzun)));
        int epostaDegisimi = durum(json(yetkili(post("/api/profile/email/request-code")),
                Map.of("email", uzunEposta)));
        int ekAdi = durum(yetkili(multipart("/api/tasks/" + gorev.getId() + "/attachments")
                .file(new MockMultipartFile("file", "a".repeat(300) + ".pdf", "application/pdf",
                        "%PDF-1.4 icerik".getBytes()))));

        assertAll(
                () -> assertEquals(400, ad, "ad"),
                () -> assertEquals(400, soyad, "soyad"),
                () -> assertEquals(400, eposta, "e-posta"),
                () -> assertEquals(400, profilAdi, "profil adı"),
                () -> assertEquals(400, profilKullaniciAdi, "kullanıcı adı"),
                () -> assertEquals(400, epostaDegisimi, "e-posta değişimi"),
                () -> assertEquals(400, ekAdi, "ek dosya adı"));
    }

    @Test
    @DisplayName("b) Görev açıklaması ilan edilen 1000 karakter sınırına kadar kaydedilir, üstü 400 döner")
    void gorevAciklamasiSiniri() throws Exception {
        String adres = "/api/tasks/" + gorev.getId();

        int sinirda = durum(json(yetkili(put(adres)), Map.of("title", "Görev", "description", "a".repeat(1000))));
        int asan = durum(json(yetkili(put(adres)), Map.of("title", "Görev", "description", "a".repeat(1001))));

        assertAll(
                () -> assertEquals(200, sinirda),
                () -> assertEquals(400, asan));
    }

    // ---------------- c) sayfalama ----------------

    @Test
    @DisplayName("c) Aşırı büyük ya da negatif page/size 500 üretmez")
    void asiriSayfaDegerleri() throws Exception {
        User admin = kullaniciOlustur(SystemRole.ADMIN);
        String token = "Bearer " + jwtServisi.generateToken(admin);
        for (String adres : new String[] {"/api/admin/users", "/api/admin/teams"}) {
            int buyukSayfa = durum(get(adres + "?page=2147483647").header("Authorization", token));
            int buyukIkisi = durum(get(adres + "?page=2147483647&size=2147483647").header("Authorization", token));
            int negatif = durum(get(adres + "?page=-1&size=-1").header("Authorization", token));

            assertAll(adres,
                    () -> assertEquals(200, buyukSayfa),
                    () -> assertEquals(200, buyukIkisi),
                    () -> assertEquals(200, negatif));
        }
        int bildirim = durum(yetkili(get("/api/notifications?page=2147483647")));
        assertEquals(400, bildirim);
    }

    // ---------------- d) memberIds ----------------

    @Test
    @DisplayName("d) Takım oluştururken memberIds içinde null 400 döner")
    void memberIdsIcindeNull() throws Exception {
        int durum = durum(json(yetkili(post("/api/teams")),
                Map.of("name", "Takım", "memberIds", Arrays.asList((Long) null))));

        assertEquals(400, durum);
    }

    // ---------------- yardımcılar ----------------

    private User kullaniciOlustur(SystemRole rol) {
        String ek = UUID.randomUUID().toString().substring(0, 8);
        User yeni = new User(null, "Ali", "Kaya", "ad_" + ek, ek + "@ornek.com", "sifre");
        yeni.setSystemRole(rol);
        return kullaniciDeposu.save(yeni);
    }

    private Map<String, Object> kayitGovdesi(String alan, String deger) {
        String ek = UUID.randomUUID().toString().substring(0, 8);
        Map<String, Object> govde = new LinkedHashMap<>(Map.of("firstName", "Ali", "lastName", "Kaya",
                "username", "k_" + ek, "email", ek + "@ornek.com", "password", "parola123"));
        govde.put(alan, deger);
        return govde;
    }

    private MockHttpServletRequestBuilder yetkili(MockHttpServletRequestBuilder istek) {
        return istek.header("Authorization", "Bearer " + jwtServisi.generateToken(kullanici));
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder istek, Object govde) throws Exception {
        return istek.contentType(MediaType.APPLICATION_JSON).content(nesneDonusturucu.writeValueAsString(govde));
    }

    private int gonder(String adres, Object govde) throws Exception {
        return durum(json(post(adres), govde));
    }

    private int durum(MockHttpServletRequestBuilder istek) throws Exception {
        return mockMvc.perform(istek).andReturn().getResponse().getStatus();
    }
}
