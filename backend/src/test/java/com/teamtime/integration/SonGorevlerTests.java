package com.teamtime.integration;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teamtime.entity.Project;
import com.teamtime.entity.Task;
import com.teamtime.entity.Team;
import com.teamtime.entity.TeamMember;
import com.teamtime.entity.User;
import com.teamtime.repository.ProjectRepository;
import com.teamtime.repository.TaskRepository;
import com.teamtime.repository.TeamMemberRepository;
import com.teamtime.repository.TeamRepository;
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
        "spring.mail.username=noreply@teamtime.test"
})
class SonGorevlerTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper nesneDonusturucu;

    @Autowired
    private JwtService jwtServisi;

    @Autowired
    private UserRepository kullaniciDeposu;

    @Autowired
    private TeamRepository takimDeposu;

    @Autowired
    private TeamMemberRepository uyeDeposu;

    @Autowired
    private ProjectRepository projeDeposu;

    @Autowired
    private TaskRepository gorevDeposu;

    @MockitoBean
    private JavaMailSender postaGonderici;

    @Test
    @DisplayName("Son görevler kişisel proje görevlerini ve atanan takım görevlerini yeniden eskiye döndürür")
    void sonGorevlerYalnizErisilebilenGorevleriDondurur() throws Exception {
        // Hazırla
        User kullanici = kullaniciOlustur();
        User baskasi = kullaniciOlustur();
        Project kisisel = projeOlustur(kullanici, null);
        Project baskasinin = projeOlustur(baskasi, null);
        Team takim = takimDeposu.save(takimNesnesi());
        uyeDeposu.save(new TeamMember(null, baskasi, takim, "OWNER", LocalDateTime.now()));
        uyeDeposu.save(new TeamMember(null, kullanici, takim, "MEMBER", LocalDateTime.now()));
        Project takimProjesi = projeOlustur(baskasi, takim);
        Task kisiselGorev = gorevOlustur("Kisisel", kisisel, null);
        Task atananGorev = gorevOlustur("Atanan", takimProjesi, kullanici);
        gorevOlustur("Atanmamis", takimProjesi, null);
        gorevOlustur("Baskasinin", baskasinin, null);

        // Çalıştır
        MvcResult sonuc = mockMvc.perform(get("/api/tasks/recent")
                        .header("Authorization", "Bearer " + jwtServisi.generateToken(kullanici)))
                .andReturn();

        // Kontrol et
        JsonNode liste = nesneDonusturucu.readTree(sonuc.getResponse().getContentAsByteArray());
        assertEquals(200, sonuc.getResponse().getStatus());
        assertEquals(List.of(atananGorev.getId(), kisiselGorev.getId()),
                liste.findValues("id").stream().map(JsonNode::asLong).toList());
    }

    @Test
    @DisplayName("Token olmadan veya geçersiz token ile son görevler alınamaz")
    void sonGorevlerKimliksizAlinamaz() throws Exception {
        // Çalıştır
        int tokensiz = mockMvc.perform(get("/api/tasks/recent")).andReturn().getResponse().getStatus();
        int bozukToken = mockMvc.perform(get("/api/tasks/recent").header("Authorization", "Bearer bozuk-token"))
                .andReturn().getResponse().getStatus();

        // Kontrol et
        assertAll(
                () -> assertEquals(401, tokensiz),
                () -> assertEquals(401, bozukToken));
    }

    private User kullaniciOlustur() {
        String ek = UUID.randomUUID().toString().substring(0, 8);
        return kullaniciDeposu.save(new User(null, "Ali", "Kaya", "ad_" + ek, ek + "@ornek.com", "sifre"));
    }

    private Team takimNesnesi() {
        Team takim = new Team();
        takim.setName("Alfa");
        return takim;
    }

    private Project projeOlustur(User sahip, Team takim) {
        Project proje = new Project();
        proje.setProjectName("Proje");
        proje.setUser(sahip);
        proje.setTeam(takim);
        return projeDeposu.save(proje);
    }

    private Task gorevOlustur(String baslik, Project proje, User atanan) {
        Task gorev = new Task(null, baslik, "Aciklama", "BEKLIYOR", proje);
        gorev.setAssignedUser(atanan);
        return gorevDeposu.save(gorev);
    }
}
