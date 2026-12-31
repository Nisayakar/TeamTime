package com.teamtime.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teamtime.entity.User;
import com.teamtime.repository.TeamInvitationRepository;
import com.teamtime.repository.TeamRepository;
import com.teamtime.repository.UserRepository;
import com.teamtime.security.JwtService;
import com.teamtime.testsupport.IntegrationTest;

/** Kullanıcı başına davet hız sınırı. */
@IntegrationTest
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "app.invitations.limit.max=3",
        "app.invitations.limit.window=1h"
})
class DavetHizSiniriTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private UserRepository kullanicilar;

    @Autowired
    private TeamRepository takimlar;

    @Autowired
    private TeamInvitationRepository davetler;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private JavaMailSender postaGonderici;

    @Test
    @DisplayName("Sınır aşılınca 429 döner; başka kullanıcı etkilenmez, pencere geçince yeniden gönderilir")
    void sinirAsilinca429() throws Exception {
        User sahip = kullanici();
        long takim = takimKur(sahip, List.of());
        for (int i = 0; i < 3; i++) {
            assertThat(davetEt(sahip, takim, kullanici())).isEqualTo(200);
        }
        User dorduncu = kullanici();

        assertThat(davetEt(sahip, takim, dorduncu)).isEqualTo(429);

        User digerSahip = kullanici();
        assertThat(davetEt(digerSahip, takimKur(digerSahip, List.of()), dorduncu)).isEqualTo(200);
        jdbc.update("UPDATE invitation_send_log SET sent_at = sent_at - INTERVAL '61 minutes' WHERE user_id = ?",
                sahip.getId());
        assertThat(davetEt(sahip, takim, dorduncu)).isEqualTo(200);
    }

    @Test
    @DisplayName("Geri çekilen davet de sınırdan düşülmüş kalır")
    void geriCekmekSiniriSifirlamaz() throws Exception {
        User sahip = kullanici();
        long takim = takimKur(sahip, List.of());
        User davetli = kullanici();
        for (int i = 0; i < 3; i++) {
            assertThat(davetEt(sahip, takim, davetli)).isEqualTo(200);
            long davet = davetler.findAll().stream()
                    .filter(d -> d.getInvitedUser().getId().equals(davetli.getId()))
                    .findFirst().orElseThrow().getId();
            mockMvc.perform(delete("/api/team-invitations/{id}", davet)
                    .header(HttpHeaders.AUTHORIZATION, kimlik(sahip)));
        }

        assertThat(davetEt(sahip, takim, davetli)).isEqualTo(429);
    }

    @Test
    @DisplayName("Takım oluştururken toplu davet de sınıra tabidir; aşılırsa takım da oluşmaz")
    void topluDavetSiniraTabi() throws Exception {
        User sahip = kullanici();
        List<Long> dort = IntStream.range(0, 4).mapToObj(i -> kullanici().getId()).toList();
        long oncekiTakim = takimlar.count();
        long oncekiDavet = davetler.count();

        assertThat(takimIstegi(sahip, dort).getStatus()).isEqualTo(429);

        assertThat(takimlar.count()).isEqualTo(oncekiTakim);
        assertThat(davetler.count()).isEqualTo(oncekiDavet);
        assertThat(takimIstegi(sahip, dort.subList(0, 3)).getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("Eşzamanlı davetler sınırı aşamaz")
    void esZamanliDavetlerSiniriAsamaz() throws Exception {
        User sahip = kullanici();
        long takim = takimKur(sahip, List.of());
        List<CompletableFuture<Integer>> istekler = IntStream.range(0, 8).mapToObj(i -> kullanici()).toList().stream()
                .map(davetli -> CompletableFuture.supplyAsync(() -> {
                    try {
                        return davetEt(sahip, takim, davetli);
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                }))
                .toList();

        List<Integer> durumlar = istekler.stream().map(CompletableFuture::join).toList();

        assertThat(durumlar).filteredOn(d -> d == 200).hasSize(3);
        assertThat(durumlar).filteredOn(d -> d == 429).hasSize(5);
    }

    private User kullanici() {
        String ek = UUID.randomUUID().toString().substring(0, 8);
        return kullanicilar.save(new User(null, "Ali", "Kaya", "ad_" + ek, ek + "@ornek.com", "sifre"));
    }

    private String kimlik(User kullanici) {
        return "Bearer " + jwtService.generateToken(kullanici);
    }

    private org.springframework.mock.web.MockHttpServletResponse takimIstegi(User sahip, List<Long> uyeler)
            throws Exception {
        return mockMvc.perform(post("/api/teams")
                        .header(HttpHeaders.AUTHORIZATION, kimlik(sahip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("name", "Takım " + UUID.randomUUID(),
                                "description", "Sınır", "memberIds", uyeler))))
                .andReturn().getResponse();
    }

    private long takimKur(User sahip, List<Long> uyeler) throws Exception {
        return json.readTree(takimIstegi(sahip, uyeler).getContentAsString()).path("id").asLong();
    }

    private int davetEt(User davetEden, long takim, User davetli) throws Exception {
        return mockMvc.perform(post("/api/team-invitations/team/{takim}", takim)
                        .header(HttpHeaders.AUTHORIZATION, kimlik(davetEden))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("invitedUserId", davetli.getId()))))
                .andReturn().getResponse().getStatus();
    }
}
