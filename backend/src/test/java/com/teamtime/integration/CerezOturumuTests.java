package com.teamtime.integration;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teamtime.entity.SystemRole;
import com.teamtime.entity.User;
import com.teamtime.repository.UserRepository;
import com.teamtime.testsupport.IntegrationTest;

import jakarta.servlet.http.Cookie;

/** HttpOnly oturum çerezi, CSRF koruması, çıkış ve Bearer uyumu; gerçek güvenlik zinciriyle. */
@IntegrationTest
@SpringBootTest
@AutoConfigureMockMvc
class CerezOturumuTests {

    private static final String OTURUM = "teamtime_token";
    private static final String CSRF_CEREZI = "XSRF-TOKEN";
    private static final String CSRF_BASLIGI = "X-XSRF-TOKEN";
    private static final String CSRF_MESAJI = "CSRF doğrulaması başarısız. Sayfayı yenileyip tekrar deneyin.";

    /** Testler aynı veritabanını paylaşır: her test kendi hesabıyla çalışır. */
    private final String eposta = "cerez-" + UUID.randomUUID() + "@ornek.com";
    /** Her koşuda rastgele: depoda sabit parola tutulmaz. */
    private final String sifre = UUID.randomUUID().toString();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper nesneDonusturucu;

    @Autowired
    private UserRepository kullaniciDeposu;

    @Autowired
    private PasswordEncoder sifreleyici;

    private User kullanici;

    @BeforeEach
    void kullaniciHazirla() {
        kullanici = kullaniciDeposu.save(new User(null, "Ayşe", "Demir", eposta, sifreleyici.encode(sifre)));
    }

    private record Oturum(Cookie token, Cookie csrf) {
    }

    private MockHttpServletResponse girisYaniti() throws Exception {
        return mockMvc.perform(post("/api/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(nesneDonusturucu.writeValueAsString(Map.of("email", eposta, "password", sifre))))
                .andExpect(status().isOk())
                .andReturn().getResponse();
    }

    private Oturum girisYap() throws Exception {
        MockHttpServletResponse yanit = girisYaniti();
        return new Oturum(yanit.getCookie(OTURUM), yanit.getCookie(CSRF_CEREZI));
    }

    /** Tarayıcıdaki arayüzün yaptığı: iki çerez birlikte gider, CSRF değeri ayrıca başlıkta. */
    private static MockHttpServletRequestBuilder tarayicidan(MockHttpServletRequestBuilder istek, Oturum oturum) {
        return istek.cookie(oturum.token(), oturum.csrf()).header(CSRF_BASLIGI, oturum.csrf().getValue());
    }

    private static MockHttpServletRequestBuilder takimIstegi() {
        return post("/api/teams").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Takım\",\"description\":\"a\",\"memberIds\":[]}");
    }

    private static String setCookie(MockHttpServletResponse yanit, String ad) {
        return yanit.getHeaders(HttpHeaders.SET_COOKIE).stream()
                .filter(deger -> deger.startsWith(ad + "="))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Set-Cookie yok: " + ad));
    }

    @Test
    @DisplayName("giriş token'ı HttpOnly, SameSite=Strict, Path=/api, 24 saatlik çerezle verir; gövdede token yoktur")
    void girisCerezOznitelikleri() throws Exception {
        MockHttpServletResponse yanit = girisYaniti();

        String cerez = setCookie(yanit, OTURUM);
        Map<?, ?> govde = nesneDonusturucu.readValue(yanit.getContentAsByteArray(), Map.class);
        String token = yanit.getCookie(OTURUM).getValue();
        assertAll(
                () -> assertTrue(cerez.contains("; HttpOnly"), cerez),
                () -> assertTrue(cerez.contains("; SameSite=Strict"), cerez),
                () -> assertTrue(cerez.contains("; Path=/api"), cerez),
                () -> assertTrue(cerez.contains("; Max-Age=86400"), cerez),
                () -> assertFalse(cerez.contains("Secure"), "varsayılan yerel HTTP: " + cerez),
                () -> assertFalse(govde.containsKey("token")),
                () -> assertFalse(yanit.getContentAsString().contains(token)),
                () -> assertEquals(kullanici.getId().intValue(), govde.get("id")),
                () -> assertEquals("Ayşe", govde.get("name")),
                () -> assertEquals("USER", govde.get("systemRole")));
    }

    @Test
    @DisplayName("XSRF-TOKEN çerezi JavaScript'ten okunabilir ve SameSite=Strict taşır")
    void csrfCereziOkunabilir() throws Exception {
        Cookie cerez = girisYaniti().getCookie(CSRF_CEREZI);

        assertFalse(cerez.isHttpOnly());
        // MockMvc, servlet çerezinin SameSite özniteliğini Set-Cookie metnine yazmaz; öznitelikten okunur
        assertEquals("Strict", cerez.getAttribute("SameSite"));
        assertEquals("/", cerez.getPath());
    }

    @Test
    @DisplayName("çerezle kimlik doğrulanır")
    void cerezleKimlikDogrulama() throws Exception {
        Oturum oturum = girisYap();

        mockMvc.perform(get("/api/profile").cookie(oturum.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(eposta));
    }

    @Test
    @DisplayName("Bearer başlığı çalışmaya devam eder ve CSRF'den muaftır")
    void bearerCalisirVeCsrfIstemez() throws Exception {
        String baslik = "Bearer " + girisYap().token().getValue();

        mockMvc.perform(get("/api/profile").header(HttpHeaders.AUTHORIZATION, baslik))
                .andExpect(status().isOk());
        mockMvc.perform(takimIstegi().header(HttpHeaders.AUTHORIZATION, baslik))
                .andExpect(status().is2xxSuccessful());
    }

    @ParameterizedTest
    @CsvSource({"POST,/api/teams", "PUT,/api/profile", "DELETE,/api/profile", "PATCH,/api/profile", "POST,/api/logout"})
    @DisplayName("CSRF başlığı olmayan çerezli değişiklik isteği Türkçe mesajla 403 alır")
    void csrfBasligiOlmayanCerezliIstekReddedilir(String metot, String yol) throws Exception {
        Oturum oturum = girisYap();

        mockMvc.perform(request(HttpMethod.valueOf(metot), yol).cookie(oturum.token(), oturum.csrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(CSRF_MESAJI));
        assertTrue(kullaniciDeposu.findById(kullanici.getId()).isPresent(), "istek işlenmemiş olmalı");
    }

    @Test
    @DisplayName("yanlış CSRF değeri ya da çereze eklenen Bearer başlığı korumayı aşamaz")
    void yanlisCsrfVeyaBearerEklemekAsamaz() throws Exception {
        Oturum oturum = girisYap();

        mockMvc.perform(takimIstegi().cookie(oturum.token(), oturum.csrf()).header(CSRF_BASLIGI, "uydurma"))
                .andExpect(status().isForbidden());
        mockMvc.perform(takimIstegi().cookie(oturum.token()).header(HttpHeaders.AUTHORIZATION, "Bearer uydurma"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("CSRF başlıklı çerezli istek geçer; XSRF-TOKEN sonraki istekte de geçerlidir")
    void csrfBaslikliIstekGecer() throws Exception {
        Oturum oturum = girisYap();

        MockHttpServletResponse ilk = mockMvc.perform(tarayicidan(takimIstegi(), oturum))
                .andExpect(status().is2xxSuccessful())
                .andReturn().getResponse();
        // Durumsuz oturumda token her istekte yenilenmemeli (arayüz aynı değeri kullanmaya devam eder)
        assertEquals(List.of(), ilk.getHeaders(HttpHeaders.SET_COOKIE));
        mockMvc.perform(tarayicidan(takimIstegi(), oturum)).andExpect(status().is2xxSuccessful());
    }

    @Test
    @DisplayName("süresi geçmiş ya da bozuk çerez korumalı uçta 401 alır ama açık uçları kilitlemez")
    void bozukCerez() throws Exception {
        Cookie bozuk = new Cookie(OTURUM, "bozuk");

        mockMvc.perform(get("/api/profile").cookie(bozuk))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid or expired token"));
        mockMvc.perform(post("/api/login").cookie(bozuk).contentType(MediaType.APPLICATION_JSON)
                        .content(nesneDonusturucu.writeValueAsString(Map.of("email", eposta, "password", sifre))))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/users/username-availability").param("username", "yeni_ad").cookie(bozuk))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("giriş, kayıt ve şifre sıfırlama uçları eski oturum çerezi varken CSRF istemez")
    void oturumKullanmayanUclarCsrfIstemez() throws Exception {
        Cookie eski = girisYap().token();

        for (String yol : List.of("/api/login", "/api/register", "/api/auth/register/request-code",
                "/api/auth/password/request-code")) {
            int durum = mockMvc.perform(post(yol).cookie(eski).contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andReturn().getResponse().getStatus();
            assertEquals(400, durum, yol + " doğrulama hatasına ulaşmalı");
        }
    }

    @Test
    @DisplayName("çıkış çerezi Max-Age=0 ile siler")
    void cikisCereziSiler() throws Exception {
        MockHttpServletResponse yanit = mockMvc.perform(tarayicidan(post("/api/logout"), girisYap()))
                .andExpect(status().isNoContent())
                .andReturn().getResponse();

        String cerez = setCookie(yanit, OTURUM);
        assertTrue(cerez.startsWith(OTURUM + "=;"), cerez);
        assertTrue(cerez.contains("Max-Age=0"), cerez);
        assertTrue(cerez.contains("Path=/api"), cerez);
    }

    @Test
    @DisplayName("kimliği doğrulanmamış çıkış çağrısı da 204 döner")
    void kimliksizCikis() throws Exception {
        mockMvc.perform(post("/api/logout")).andExpect(status().isNoContent());

        Oturum oturum = girisYap();
        mockMvc.perform(tarayicidan(post("/api/logout"), new Oturum(new Cookie(OTURUM, "bozuk"), oturum.csrf())))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("engellenen kullanıcı çerezle de erişemez ama çıkış yapabilir")
    void engellenenKullaniciCerezleErisemez() throws Exception {
        Oturum oturum = girisYap();
        kullanici.setBlocked(true);
        kullaniciDeposu.save(kullanici);

        mockMvc.perform(get("/api/profile").cookie(oturum.token()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value(containsString("engellenmiştir")));
        mockMvc.perform(tarayicidan(takimIstegi(), oturum))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(tarayicidan(post("/api/logout"), oturum))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("rol değişikliği aynı çerezle anında yansır")
    void rolDegisikligiYansir() throws Exception {
        Cookie token = girisYap().token();
        mockMvc.perform(get("/api/admin/stats").cookie(token)).andExpect(status().isForbidden());

        kullanici.setSystemRole(SystemRole.ADMIN);
        kullaniciDeposu.save(kullanici);

        mockMvc.perform(get("/api/admin/stats").cookie(token)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("hesap silinince çerez temizlenir ve eski token reddedilir")
    void hesapSilmeCereziTemizler() throws Exception {
        Oturum oturum = girisYap();

        MockHttpServletResponse yanit = mockMvc.perform(tarayicidan(delete("/api/profile"), oturum))
                .andExpect(status().isNoContent())
                .andReturn().getResponse();

        assertNotNull(yanit.getCookie(OTURUM));
        assertEquals(0, yanit.getCookie(OTURUM).getMaxAge());
        mockMvc.perform(get("/api/profile").cookie(oturum.token())).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("geliştirme kaynağı için CORS ön isteği kimlik bilgisine ve X-XSRF-TOKEN başlığına izin verir")
    void corsOnIstegi() throws Exception {
        mockMvc.perform(options("/api/teams")
                        .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "content-type,x-xsrf-token"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5173"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS, containsString("x-xsrf-token")));
    }
}
