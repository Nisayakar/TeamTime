package com.teamtime.integration;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teamtime.entity.Team;
import com.teamtime.entity.TeamInvitation;
import com.teamtime.entity.TeamInvitationStatus;
import com.teamtime.entity.TeamMember;
import com.teamtime.entity.User;
import com.teamtime.repository.TeamInvitationRepository;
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
class TakimDavetUcNoktaTests {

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

    // ---------------- davetlerim ----------------

    @Test
    @DisplayName("Kullanıcı yalnızca kendisine ait bekleyen davetleri görür")
    void davetlerimYalnizKendiBekleyenDavetleriniDondurur() throws Exception {
        // Hazırla
        User sahip = kullaniciOlustur();
        User davetli = kullaniciOlustur();
        User baskaDavetli = kullaniciOlustur();
        Team takim = takimOlustur(sahip);
        TeamInvitation bekleyen = davetOlustur(takim, sahip, davetli, TeamInvitationStatus.PENDING);
        davetOlustur(takimOlustur(sahip), sahip, davetli, TeamInvitationStatus.REJECTED);
        davetOlustur(takim, sahip, baskaDavetli, TeamInvitationStatus.PENDING);

        // Çalıştır
        MvcResult sonuc = gonder(davetli, get("/api/team-invitations"));

        // Kontrol et
        JsonNode liste = govde(sonuc);
        assertAll(
                () -> assertEquals(200, durum(sonuc)),
                () -> assertEquals(1, liste.size()),
                () -> assertEquals(bekleyen.getId(), liste.get(0).get("invitationId").asLong()),
                () -> assertEquals(takim.getName(), liste.get(0).get("teamName").asText()),
                () -> assertEquals(davetli.getUsername(), liste.get(0).get("invitedUsername").asText()),
                () -> assertEquals("PENDING", liste.get(0).get("status").asText()));
    }

    @Test
    @DisplayName("Token olmadan davet listesi alınamaz")
    void davetlerimTokenOlmadanAlinamaz() throws Exception {
        // Çalıştır
        MvcResult sonuc = gonder(null, get("/api/team-invitations"));

        // Kontrol et
        assertEquals(401, durum(sonuc));
    }

    // ---------------- daveti reddetme ----------------

    @Test
    @DisplayName("Davetli daveti reddedince davet kapanır ve üyelik oluşmaz")
    void davetliDavetiReddedebilir() throws Exception {
        // Hazırla
        User sahip = kullaniciOlustur();
        User davetli = kullaniciOlustur();
        Team takim = takimOlustur(sahip);
        TeamInvitation davet = davetOlustur(takim, sahip, davetli, TeamInvitationStatus.PENDING);

        // Çalıştır
        MvcResult sonuc = gonder(davetli, post("/api/team-invitations/{id}/reject", davet.getId()));

        // Kontrol et
        assertAll(
                () -> assertEquals(200, durum(sonuc)),
                () -> assertEquals(TeamInvitationStatus.REJECTED, davetDurumu(davet)),
                () -> assertFalse(uyeMi(takim, davetli), "Reddeden kullanıcı üye olmamalı"));
    }

    @Test
    @DisplayName("Başkasına ait davet reddedilemez")
    void baskasininDavetiReddedilemez() throws Exception {
        // Hazırla
        User sahip = kullaniciOlustur();
        User davetli = kullaniciOlustur();
        User yabanci = kullaniciOlustur();
        TeamInvitation davet = davetOlustur(takimOlustur(sahip), sahip, davetli, TeamInvitationStatus.PENDING);

        // Çalıştır
        MvcResult sonuc = gonder(yabanci, post("/api/team-invitations/{id}/reject", davet.getId()));

        // Kontrol et
        assertAll(
                () -> assertEquals(403, durum(sonuc)),
                () -> assertEquals(TeamInvitationStatus.PENDING, davetDurumu(davet)));
    }

    @Test
    @DisplayName("Olmayan davet 404, cevaplanmış davet 409 döndürür")
    void gecersizDavetReddedilemez() throws Exception {
        // Hazırla
        User sahip = kullaniciOlustur();
        User davetli = kullaniciOlustur();
        TeamInvitation kabulEdilmis =
                davetOlustur(takimOlustur(sahip), sahip, davetli, TeamInvitationStatus.ACCEPTED);

        // Çalıştır
        MvcResult olmayan = gonder(davetli, post("/api/team-invitations/{id}/reject", 999999L));
        MvcResult cevaplanmis = gonder(davetli, post("/api/team-invitations/{id}/reject", kabulEdilmis.getId()));

        // Kontrol et
        assertAll(
                () -> assertEquals(404, durum(olmayan)),
                () -> assertEquals(409, durum(cevaplanmis)),
                () -> assertEquals(TeamInvitationStatus.ACCEPTED, davetDurumu(kabulEdilmis)));
    }

    @Test
    @DisplayName("Token olmadan davet reddedilemez")
    void davetTokenOlmadanReddedilemez() throws Exception {
        // Hazırla
        User sahip = kullaniciOlustur();
        TeamInvitation davet =
                davetOlustur(takimOlustur(sahip), sahip, kullaniciOlustur(), TeamInvitationStatus.PENDING);

        // Çalıştır
        MvcResult sonuc = gonder(null, post("/api/team-invitations/{id}/reject", davet.getId()));

        // Kontrol et
        assertAll(
                () -> assertEquals(401, durum(sonuc)),
                () -> assertEquals(TeamInvitationStatus.PENDING, davetDurumu(davet)));
    }

    // ---------------- daveti geri çekme ----------------

    @Test
    @DisplayName("Takım sahibi ve yöneticisi bekleyen daveti geri çekebilir")
    void sahipVeYoneticiDavetiGeriCekebilir() throws Exception {
        // Hazırla
        User sahip = kullaniciOlustur();
        User yonetici = kullaniciOlustur();
        Team takim = takimOlustur(sahip);
        uyeEkle(takim, yonetici, "ADMIN");
        TeamInvitation ilk = davetOlustur(takim, sahip, kullaniciOlustur(), TeamInvitationStatus.PENDING);
        TeamInvitation ikinci = davetOlustur(takim, sahip, kullaniciOlustur(), TeamInvitationStatus.PENDING);

        // Çalıştır
        MvcResult sahipSonucu = gonder(sahip, delete("/api/team-invitations/{id}", ilk.getId()));
        MvcResult yoneticiSonucu = gonder(yonetici, delete("/api/team-invitations/{id}", ikinci.getId()));

        // Kontrol et
        assertAll(
                () -> assertEquals(200, durum(sahipSonucu)),
                () -> assertEquals(200, durum(yoneticiSonucu)),
                () -> assertFalse(davetDeposu.existsById(ilk.getId())),
                () -> assertFalse(davetDeposu.existsById(ikinci.getId())));
    }

    @Test
    @DisplayName("Sıradan üye, davetli ve takım dışı kullanıcı daveti geri çekemez")
    void yetkisizKullaniciDavetiGeriCekemez() throws Exception {
        // Hazırla
        User sahip = kullaniciOlustur();
        User uye = kullaniciOlustur();
        User davetli = kullaniciOlustur();
        User yabanci = kullaniciOlustur();
        Team takim = takimOlustur(sahip);
        uyeEkle(takim, uye, "MEMBER");
        TeamInvitation davet = davetOlustur(takim, sahip, davetli, TeamInvitationStatus.PENDING);

        // Çalıştır
        MvcResult uyeSonucu = gonder(uye, delete("/api/team-invitations/{id}", davet.getId()));
        MvcResult davetliSonucu = gonder(davetli, delete("/api/team-invitations/{id}", davet.getId()));
        MvcResult yabanciSonucu = gonder(yabanci, delete("/api/team-invitations/{id}", davet.getId()));
        MvcResult tokensizSonuc = gonder(null, delete("/api/team-invitations/{id}", davet.getId()));

        // Kontrol et
        assertAll(
                () -> assertEquals(403, durum(uyeSonucu)),
                () -> assertEquals(403, durum(davetliSonucu)),
                () -> assertEquals(403, durum(yabanciSonucu)),
                () -> assertEquals(401, durum(tokensizSonuc)),
                () -> assertTrue(davetDeposu.existsById(davet.getId()), "Davet silinmemeli"));
    }

    @Test
    @DisplayName("Olmayan davet geri çekilemez, cevaplanmış davet silinmez")
    void gecersizDavetGeriCekilemez() throws Exception {
        // Hazırla
        User sahip = kullaniciOlustur();
        TeamInvitation reddedilmis =
                davetOlustur(takimOlustur(sahip), sahip, kullaniciOlustur(), TeamInvitationStatus.REJECTED);

        // Çalıştır
        MvcResult olmayan = gonder(sahip, delete("/api/team-invitations/{id}", 999999L));
        MvcResult cevaplanmis = gonder(sahip, delete("/api/team-invitations/{id}", reddedilmis.getId()));

        // Kontrol et
        assertAll(
                () -> assertEquals(404, durum(olmayan)),
                () -> assertEquals(409, durum(cevaplanmis)),
                () -> assertTrue(davetDeposu.existsById(reddedilmis.getId())));
    }

    // ---------------- takımın davetleri ----------------

    @Test
    @DisplayName("Takım sahibi takımın yalnızca bekleyen davetlerini listeler")
    void sahipTakiminBekleyenDavetleriniListeler() throws Exception {
        // Hazırla
        User sahip = kullaniciOlustur();
        Team takim = takimOlustur(sahip);
        TeamInvitation bekleyen = davetOlustur(takim, sahip, kullaniciOlustur(), TeamInvitationStatus.PENDING);
        davetOlustur(takim, sahip, kullaniciOlustur(), TeamInvitationStatus.REJECTED);
        davetOlustur(takimOlustur(sahip), sahip, kullaniciOlustur(), TeamInvitationStatus.PENDING);

        // Çalıştır
        MvcResult sonuc = gonder(sahip, get("/api/team-invitations/team/{teamId}", takim.getId()));

        // Kontrol et
        JsonNode liste = govde(sonuc);
        assertAll(
                () -> assertEquals(200, durum(sonuc)),
                () -> assertEquals(1, liste.size()),
                () -> assertEquals(bekleyen.getId(), liste.get(0).get("invitationId").asLong()));
    }

    @Test
    @DisplayName("Takımın davetlerini sıradan üye ve takım dışı kullanıcı göremez")
    void yetkisizKullaniciTakimDavetleriniGoremez() throws Exception {
        // Hazırla
        User sahip = kullaniciOlustur();
        User uye = kullaniciOlustur();
        User yabanci = kullaniciOlustur();
        Team takim = takimOlustur(sahip);
        uyeEkle(takim, uye, "MEMBER");
        davetOlustur(takim, sahip, kullaniciOlustur(), TeamInvitationStatus.PENDING);

        // Çalıştır
        MvcResult uyeSonucu = gonder(uye, get("/api/team-invitations/team/{teamId}", takim.getId()));
        MvcResult yabanciSonucu = gonder(yabanci, get("/api/team-invitations/team/{teamId}", takim.getId()));
        MvcResult tokensizSonuc = gonder(null, get("/api/team-invitations/team/{teamId}", takim.getId()));
        MvcResult olmayanTakim = gonder(sahip, get("/api/team-invitations/team/{teamId}", 999999L));

        // Kontrol et
        assertAll(
                () -> assertEquals(403, durum(uyeSonucu)),
                () -> assertEquals(403, durum(yabanciSonucu)),
                () -> assertEquals(401, durum(tokensizSonuc)),
                () -> assertEquals(404, durum(olmayanTakim)));
    }

    // ---------------- kaldırılan doğrudan üye ekleme ----------------

    @Test
    @DisplayName("Kaldırılan POST /api/teams/{teamId}/members ucu 405 döner ve kimseyi takıma eklemez")
    void dogrudanUyeEklemeUcuYok() throws Exception {
        // Hazırla
        User sahip = kullaniciOlustur();
        User hedef = kullaniciOlustur();
        Team takim = takimOlustur(sahip);

        // Çalıştır
        MvcResult sonuc = gonder(sahip, post("/api/teams/{teamId}/members", takim.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"userId\": %d, \"role\": \"MEMBER\"}".formatted(hedef.getId())));

        // Kontrol et
        assertAll(
                () -> assertEquals(405, durum(sonuc)),
                () -> assertTrue(uyeDeposu.findByTeamIdAndUserId(takim.getId(), hedef.getId()).isEmpty()));
    }

    // ---------------- yardımcılar ----------------

    private User kullaniciOlustur() {
        String ek = UUID.randomUUID().toString().substring(0, 8);
        return kullaniciDeposu.save(new User(null, "Ali", "Kaya", "ad_" + ek, ek + "@ornek.com", "sifre"));
    }

    private Team takimOlustur(User sahip) {
        Team takim = new Team();
        takim.setName("Takim " + UUID.randomUUID().toString().substring(0, 8));
        takim = takimDeposu.save(takim);
        uyeEkle(takim, sahip, "OWNER");
        return takim;
    }

    private void uyeEkle(Team takim, User kullanici, String rol) {
        uyeDeposu.save(new TeamMember(null, kullanici, takim, rol, LocalDateTime.now()));
    }

    private TeamInvitation davetOlustur(Team takim, User davetEden, User davetli, TeamInvitationStatus durum) {
        TeamInvitation davet = new TeamInvitation();
        davet.setTeam(takim);
        davet.setInvitedBy(davetEden);
        davet.setInvitedUser(davetli);
        davet.setStatus(durum);
        return davetDeposu.save(davet);
    }

    private TeamInvitationStatus davetDurumu(TeamInvitation davet) {
        return davetDeposu.findById(davet.getId()).orElseThrow().getStatus();
    }

    private boolean uyeMi(Team takim, User kullanici) {
        List<TeamMember> uyeler = uyeDeposu.findByTeamId(takim.getId());
        return uyeler.stream().anyMatch(uye -> uye.getUser().getId().equals(kullanici.getId()));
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

    private JsonNode govde(MvcResult sonuc) throws Exception {
        return nesneDonusturucu.readTree(sonuc.getResponse().getContentAsByteArray());
    }
}
