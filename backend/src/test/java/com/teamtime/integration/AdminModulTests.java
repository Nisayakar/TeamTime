package com.teamtime.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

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
import com.teamtime.entity.Project;
import com.teamtime.entity.SystemRole;
import com.teamtime.entity.Task;
import com.teamtime.entity.Team;
import com.teamtime.entity.TeamMember;
import com.teamtime.entity.TeamRole;
import com.teamtime.entity.User;
import com.teamtime.repository.NotificationRepository;
import com.teamtime.repository.PendingRegistrationRepository;
import com.teamtime.repository.ProjectRepository;
import com.teamtime.repository.TaskRepository;
import com.teamtime.repository.TeamMemberRepository;
import com.teamtime.repository.TeamRepository;
import com.teamtime.repository.UserRepository;
import com.teamtime.security.JwtService;
import com.teamtime.service.VerificationCodeGenerator;
import com.teamtime.testsupport.IntegrationTest;

@IntegrationTest
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.jpa.show-sql=false",
        "jwt.secret=test-jwt-secret-with-at-least-32-characters",
        "verification.code.secret=test-secret",
        "spring.mail.username=noreply@teamtime.test"
})
class AdminModulTests {

    private static final String AUTHORIZATION = "Authorization";
    private static final String SIFRE = "parola123";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TeamRepository teamRepository;

    @Autowired
    private TeamMemberRepository teamMemberRepository;

    @Autowired
    private ProjectRepository projectRepository;

    @Autowired
    private TaskRepository taskRepository;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private PendingRegistrationRepository pendingRegistrationRepository;

    @MockitoBean
    private VerificationCodeGenerator verificationCodeGenerator;

    @MockitoBean
    private JavaMailSender javaMailSender;

    private User yonetici;
    private User kullanici;

    @BeforeEach
    void hazirla() {
        notificationRepository.deleteAll();
        taskRepository.deleteAll();
        projectRepository.deleteAll();
        teamMemberRepository.deleteAll();
        teamRepository.deleteAll();
        pendingRegistrationRepository.deleteAll();
        userRepository.deleteAll();
        reset(verificationCodeGenerator, javaMailSender);
        when(verificationCodeGenerator.generateSixDigitCode()).thenReturn("123456");
        doNothing().when(javaMailSender).send(any(SimpleMailMessage.class));

        yonetici = kullaniciKaydet("yonetici", "yonetici@ornek.com", SystemRole.ADMIN);
        kullanici = kullaniciKaydet("kullanici", "kullanici@ornek.com", SystemRole.USER);
    }

    // ---------------- yetki ----------------

    @Test
    @DisplayName("USER rolündeki kullanıcı tüm /api/admin uçlarında 403 alır")
    void userRolundekiKullaniciAdminUclarindaYasaklanir() throws Exception {
        // Hazırla
        String belirtec = bearer(kullanici);

        // Çalıştır ve kontrol et
        mockMvc.perform(get("/api/admin/stats").header(AUTHORIZATION, belirtec))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
        mockMvc.perform(get("/api/admin/users").header(AUTHORIZATION, belirtec))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/teams").header(AUTHORIZATION, belirtec))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/admin/users/{id}/block", yonetici.getId()).header(AUTHORIZATION, belirtec))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/admin/users/{id}/unblock", yonetici.getId()).header(AUTHORIZATION, belirtec))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/admin/users/{id}/role", kullanici.getId())
                        .header(AUTHORIZATION, belirtec)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isForbidden());

        assertThat(userRepository.findById(kullanici.getId()).orElseThrow().getSystemRole()).isEqualTo(SystemRole.USER);
    }

    @Test
    @DisplayName("token göndermeyen istek /api/admin uçlarında 401 alır")
    void tokensizIstekAdminUclarindaReddedilir() throws Exception {
        mockMvc.perform(get("/api/admin/stats"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("ADMIN rolündeki kullanıcı admin uçlarında 200 alır")
    void adminRolundekiKullaniciAdminUclarinaErisir() throws Exception {
        // Hazırla
        String belirtec = bearer(yonetici);

        // Çalıştır ve kontrol et
        mockMvc.perform(get("/api/admin/stats").header(AUTHORIZATION, belirtec))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/users").header(AUTHORIZATION, belirtec))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/teams").header(AUTHORIZATION, belirtec))
                .andExpect(status().isOk());
    }

    // ---------------- istatistik, liste, takımlar ----------------

    @Test
    @DisplayName("istatistikler kullanıcı, engelli kullanıcı, takım, proje ve görev sayılarını döner")
    void istatistikleriDoner() throws Exception {
        // Hazırla
        engelle(kullanici);
        Team takim = takimOlustur("Takım A", yonetici);
        Project proje = projeOlustur("Proje A", yonetici, takim);
        gorevOlustur("Görev A", proje);
        gorevOlustur("Görev B", proje);

        // Çalıştır ve kontrol et
        mockMvc.perform(get("/api/admin/stats").header(AUTHORIZATION, bearer(yonetici)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userCount").value(2))
                .andExpect(jsonPath("$.blockedUserCount").value(1))
                .andExpect(jsonPath("$.teamCount").value(1))
                .andExpect(jsonPath("$.projectCount").value(1))
                .andExpect(jsonPath("$.taskCount").value(2));
    }

    @Test
    @DisplayName("kullanıcı listesi ada, kullanıcı adına veya e-postaya göre aranır, sayfalanır ve şifre dönmez")
    void kullaniciListesiAranirVeSayfalanir() throws Exception {
        // Hazırla
        kullaniciKaydet("mehmet", "mehmet@ornek.com", SystemRole.USER);
        String belirtec = bearer(yonetici);

        // Çalıştır ve kontrol et
        mockMvc.perform(get("/api/admin/users").param("size", "2").header(AUTHORIZATION, belirtec))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.last").value(false));

        mockMvc.perform(get("/api/admin/users").param("search", "MEHMET").header(AUTHORIZATION, belirtec))
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].username").value("mehmet"));

        mockMvc.perform(get("/api/admin/users").param("search", "kullanici@ornek").header(AUTHORIZATION, belirtec))
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].email").value("kullanici@ornek.com"));

        String govde = mockMvc.perform(get("/api/admin/users").header(AUTHORIZATION, belirtec))
                .andReturn().getResponse().getContentAsString();
        assertThat(govde).doesNotContain("password").doesNotContain("Password").doesNotContain("$2a$");
    }

    @Test
    @DisplayName("takımlara genel bakış takım adı, sahibi, üye sayısı ve proje sayısını döner")
    void takimGenelBakisiniDoner() throws Exception {
        // Hazırla
        Team takim = takimOlustur("Çekirdek Takım", kullanici);
        uyeEkle(takim, yonetici, TeamRole.MEMBER);
        projeOlustur("Proje 1", kullanici, takim);
        projeOlustur("Proje 2", kullanici, takim);

        // Çalıştır ve kontrol et
        mockMvc.perform(get("/api/admin/teams").header(AUTHORIZATION, bearer(yonetici)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].name").value("Çekirdek Takım"))
                .andExpect(jsonPath("$.content[0].ownerUsername").value("kullanici"))
                .andExpect(jsonPath("$.content[0].ownerName").value("Ad kullanici Soyad"))
                .andExpect(jsonPath("$.content[0].memberCount").value(2))
                .andExpect(jsonPath("$.content[0].projectCount").value(2));
    }

    // ---------------- engelleme ----------------

    @Test
    @DisplayName("engellenen kullanıcının mevcut token'ı 401 alır, tekrar giriş yapamaz; engel kalkınca girebilir")
    void engellenenKullaniciErisimiKaybeder() throws Exception {
        // Hazırla
        String eskiBelirtec = bearer(kullanici);
        mockMvc.perform(get("/api/dashboard").header(AUTHORIZATION, eskiBelirtec))
                .andExpect(status().isOk());

        // Çalıştır: yönetici engeller
        mockMvc.perform(put("/api/admin/users/{id}/block", kullanici.getId()).header(AUTHORIZATION, bearer(yonetici)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.blocked").value(true));

        // Kontrol et: eski token reddedilir, giriş yapılamaz
        mockMvc.perform(get("/api/dashboard").header(AUTHORIZATION, eskiBelirtec))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value(containsString("engellenmiştir")));
        girisYap("kullanici@ornek.com", SIFRE)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(containsString("engellenmiştir")));

        // Çalıştır: engel kalkar
        mockMvc.perform(put("/api/admin/users/{id}/unblock", kullanici.getId()).header(AUTHORIZATION, bearer(yonetici)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.blocked").value(false));

        // Kontrol et: giriş yapabilir, eski token da yeniden çalışır
        girisYap("kullanici@ornek.com", SIFRE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").doesNotExist())
                .andExpect(cookie().exists("teamtime_token"))
                .andExpect(jsonPath("$.systemRole").value("USER"));
        mockMvc.perform(get("/api/dashboard").header(AUTHORIZATION, eskiBelirtec))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("engelli kullanıcı yanlış şifreyle girerse engel durumu açık edilmez")
    void engelliKullaniciYanlisSifreyleSadeceGecersizBilgiAlir() throws Exception {
        // Hazırla
        engelle(kullanici);

        // Çalıştır ve kontrol et
        girisYap("kullanici@ornek.com", "yanlis-sifre")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Email veya şifre hatalı"));
    }

    @Test
    @DisplayName("yönetici kendini engelleyemez")
    void yoneticiKendiniEngelleyemez() throws Exception {
        mockMvc.perform(put("/api/admin/users/{id}/block", yonetici.getId()).header(AUTHORIZATION, bearer(yonetici)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Kendi hesabınızı engelleyemezsiniz."));

        assertThat(userRepository.findById(yonetici.getId()).orElseThrow().isBlocked()).isFalse();
    }

    @Test
    @DisplayName("olmayan kullanıcı için engelleme, engel kaldırma ve rol değiştirme 404 döner")
    void olmayanKullaniciIcin404Doner() throws Exception {
        String belirtec = bearer(yonetici);

        mockMvc.perform(put("/api/admin/users/{id}/block", 9999).header(AUTHORIZATION, belirtec))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/admin/users/{id}/unblock", 9999).header(AUTHORIZATION, belirtec))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/admin/users/{id}/role", 9999)
                        .header(AUTHORIZATION, belirtec)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isNotFound());
    }

    // ---------------- rol değiştirme ----------------

    @Test
    @DisplayName("kullanıcı ADMIN yapılınca yeni yetkisi hemen geçerli olur, yönetici başka yöneticiyi USER yapabilir")
    void rolDegisikligiHemenYansir() throws Exception {
        // Hazırla
        String kullaniciBelirteci = bearer(kullanici);
        mockMvc.perform(get("/api/admin/stats").header(AUTHORIZATION, kullaniciBelirteci))
                .andExpect(status().isForbidden());

        // Çalıştır: USER -> ADMIN
        mockMvc.perform(put("/api/admin/users/{id}/role", kullanici.getId())
                        .header(AUTHORIZATION, bearer(yonetici))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.systemRole").value("ADMIN"));

        // Kontrol et: aynı token artık admin uçlarına girer
        mockMvc.perform(get("/api/admin/stats").header(AUTHORIZATION, kullaniciBelirteci))
                .andExpect(status().isOk());
        girisYap("kullanici@ornek.com", SIFRE)
                .andExpect(jsonPath("$.systemRole").value("ADMIN"));

        // Çalıştır: iki yönetici varken ilki ikincisini USER yapar
        mockMvc.perform(put("/api/admin/users/{id}/role", kullanici.getId())
                        .header(AUTHORIZATION, bearer(yonetici))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"USER\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.systemRole").value("USER"));
        mockMvc.perform(get("/api/admin/stats").header(AUTHORIZATION, kullaniciBelirteci))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("son yönetici USER yapılamaz")
    void sonYoneticiUserYapilamaz() throws Exception {
        mockMvc.perform(put("/api/admin/users/{id}/role", yonetici.getId())
                        .header(AUTHORIZATION, bearer(yonetici))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"USER\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("Son yönetici")));

        assertThat(userRepository.findById(yonetici.getId()).orElseThrow().getSystemRole()).isEqualTo(SystemRole.ADMIN);
    }

    @Test
    @DisplayName("birden fazla yönetici olsa da yönetici kendi rolünü kaldıramaz")
    void yoneticiKendiRolunuKaldiramaz() throws Exception {
        // Hazırla
        kullaniciKaydet("ikinci", "ikinci@ornek.com", SystemRole.ADMIN);

        // Çalıştır ve kontrol et
        mockMvc.perform(put("/api/admin/users/{id}/role", yonetici.getId())
                        .header(AUTHORIZATION, bearer(yonetici))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"USER\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Kendi yönetici rolünüzü kaldıramazsınız."));
    }

    @Test
    @DisplayName("geçersiz rol değeri 400 döner")
    void gecersizRolDegeriReddedilir() throws Exception {
        mockMvc.perform(put("/api/admin/users/{id}/role", kullanici.getId())
                        .header(AUTHORIZATION, bearer(yonetici))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"SUPERUSER\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/admin/users/{id}/role", kullanici.getId())
                        .header(AUTHORIZATION, bearer(yonetici))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    // ---------------- kayıt ----------------

    @Test
    @DisplayName("kayıt isteğine rol alanı eklense bile yeni kullanıcı USER ve engelsiz olur")
    void kayitIstegindekiRolYoksayilir() throws Exception {
        // Hazırla
        Map<String, Object> istek = Map.of(
                "firstName", "Yeni",
                "lastName", "Kullanıcı",
                "username", "yeni.kullanici",
                "email", "yeni@ornek.com",
                "password", SIFRE,
                "systemRole", "ADMIN",
                "role", "ADMIN",
                "blocked", true);

        // Çalıştır
        mockMvc.perform(post("/api/auth/register/request-code")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(istek)))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/auth/register/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"yeni@ornek.com\",\"code\":\"123456\"}"))
                .andExpect(status().isOk());

        // Kontrol et
        User yeni = userRepository.findByEmailIgnoreCase("yeni@ornek.com").orElseThrow();
        assertThat(yeni.getSystemRole()).isEqualTo(SystemRole.USER);
        assertThat(yeni.isBlocked()).isFalse();
        mockMvc.perform(get("/api/admin/stats").header(AUTHORIZATION, bearer(yeni)))
                .andExpect(status().isForbidden());
        girisYap("yeni@ornek.com", SIFRE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.systemRole").value("USER"));
    }

    @Test
    @DisplayName("veritabanında rolü ve engel durumu boş kalan kayıt USER ve engelsiz sayılır")
    void bosRolVeEngelDurumuVarsayilanlariKullanir() throws Exception {
        // Hazırla: eski kayıtları taklit etmek için sütunlar doğrudan NULL yapılır
        User eski = kullaniciKaydet("eski", "eski@ornek.com", SystemRole.USER);
        jdbcTemplateSifirla(eski.getId());

        // Çalıştır ve kontrol et
        girisYap("eski@ornek.com", SIFRE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.systemRole").value("USER"));
        mockMvc.perform(get("/api/dashboard").header(AUTHORIZATION, bearer(eski)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/users").param("search", "eski").header(AUTHORIZATION, bearer(yonetici)))
                .andExpect(jsonPath("$.content[0].systemRole").value("USER"))
                .andExpect(jsonPath("$.content[0].blocked").value(false));
    }

    // ---------------- yardımcılar ----------------

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    private void jdbcTemplateSifirla(Long kullaniciId) {
        jdbcTemplate.update("UPDATE users SET system_role = NULL, blocked = NULL WHERE id = ?", kullaniciId);
    }

    private org.springframework.test.web.servlet.ResultActions girisYap(String eposta, String sifre) throws Exception {
        return mockMvc.perform(post("/api/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", eposta, "password", sifre))));
    }

    private User kullaniciKaydet(String kullaniciAdi, String eposta, SystemRole rol) {
        User yeni = new User(null, "Ad " + kullaniciAdi, "Soyad", kullaniciAdi, eposta, passwordEncoder.encode(SIFRE));
        yeni.setSystemRole(rol);
        return userRepository.save(yeni);
    }

    private void engelle(User hedef) {
        User guncel = userRepository.findById(hedef.getId()).orElseThrow();
        guncel.setBlocked(true);
        userRepository.save(guncel);
    }

    private Team takimOlustur(String ad, User sahip) {
        Team takim = new Team();
        takim.setName(ad);
        takim = teamRepository.save(takim);
        uyeEkle(takim, sahip, TeamRole.OWNER);
        return takim;
    }

    private void uyeEkle(Team takim, User kullanici, TeamRole rol) {
        teamMemberRepository.save(new TeamMember(null, kullanici, takim, rol.name(), java.time.LocalDateTime.now()));
    }

    private Project projeOlustur(String ad, User sahip, Team takim) {
        Project proje = new Project();
        proje.setProjectName(ad);
        proje.setUser(sahip);
        proje.setTeam(takim);
        return projectRepository.save(proje);
    }

    private Task gorevOlustur(String baslik, Project proje) {
        Task gorev = new Task(null, baslik, null, "BEKLIYOR", proje);
        return taskRepository.save(gorev);
    }

    private String bearer(User kullanici) {
        return "Bearer " + jwtService.generateToken(kullanici);
    }
}
