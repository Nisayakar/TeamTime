package com.teamtime.integration;

import com.teamtime.testsupport.IntegrationTest;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teamtime.entity.Team;
import com.teamtime.entity.TeamInvitationStatus;
import com.teamtime.entity.TeamMember;
import com.teamtime.entity.User;
import com.teamtime.repository.TeamInvitationRepository;
import com.teamtime.repository.TeamMemberRepository;
import com.teamtime.repository.TeamRepository;
import com.teamtime.repository.UserRepository;
import com.teamtime.security.JwtService;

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
class CiftUyelikTests {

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
    private TeamInvitationRepository davetDeposu;

    @MockitoBean
    private JavaMailSender postaGonderici;

    @Test
    @DisplayName("Bekleyen daveti olan kullanıcı yeniden davet edilip daveti iki kez kabul edince ikinci üyelik oluşmaz")
    void tekrarDavetVeTekrarKabulTekUyelikOlusturur() throws Exception {
        // Hazırla
        User sahip = kullaniciOlustur();
        User davetli = kullaniciOlustur();
        Team takim = new Team();
        takim.setName("Alfa");
        takim = takimDeposu.save(takim);
        Long takimId = takim.getId();
        uyeDeposu.save(new TeamMember(null, sahip, takim, "OWNER", LocalDateTime.now()));

        String davetAdresi = "/api/team-invitations/team/" + takimId;
        assertEquals(200, gonder(sahip, davetAdresi, Map.of("invitedUserId", davetli.getId())));
        assertEquals(200, gonder(sahip, davetAdresi, Map.of("invitedUserId", davetli.getId())));
        var bekleyenler = davetDeposu.findByInvitedUserIdAndStatus(davetli.getId(), TeamInvitationStatus.PENDING);
        assertEquals(1, bekleyenler.size(), "İkinci davet yeni kayıt açmamalı");
        String kabulAdresi = "/api/team-invitations/" + bekleyenler.get(0).getId() + "/accept";

        // Çalıştır
        int ilkKabul = gonder(davetli, kabulAdresi, Map.of());
        int ikinciKabul = gonder(davetli, kabulAdresi, Map.of());

        // Kontrol et
        long uyelikSayisi = uyeDeposu.findByTeamId(takimId).stream()
                .filter(uye -> uye.getUser().getId().equals(davetli.getId()))
                .count();
        MvcResult liste = mockMvc.perform(get("/api/teams/{id}/members", takimId)
                        .header("Authorization", "Bearer " + jwtServisi.generateToken(davetli)))
                .andReturn();

        assertAll(
                () -> assertEquals(200, ilkKabul),
                () -> assertEquals(409, ikinciKabul, "Cevaplanmış davet yeniden kabul edilememeli"),
                () -> assertEquals(1, uyelikSayisi, "Kullanıcının tek üyelik kaydı olmalı"),
                () -> assertEquals(200, liste.getResponse().getStatus(),
                        "Kullanıcı takım üyelerini listeleyebilmeli: " + liste.getResponse().getContentAsString()));
    }

    private User kullaniciOlustur() {
        String ek = UUID.randomUUID().toString().substring(0, 8);
        return kullaniciDeposu.save(new User(null, "Ali", "Kaya", "ad_" + ek, ek + "@ornek.com", "sifre"));
    }

    private int gonder(User kullanici, String adres, Map<String, Object> govde) throws Exception {
        return mockMvc.perform(post(adres)
                        .header("Authorization", "Bearer " + jwtServisi.generateToken(kullanici))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(nesneDonusturucu.writeValueAsString(govde)))
                .andReturn()
                .getResponse()
                .getStatus();
    }
}
