package com.teamtime.integration;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import java.time.LocalDate;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teamtime.entity.Project;
import com.teamtime.entity.User;
import com.teamtime.repository.ProjectRepository;
import com.teamtime.repository.UserRepository;
import com.teamtime.security.JwtService;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:proje-tarih;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        "jwt.secret=test-jwt-secret-with-at-least-32-characters",
        "verification.code.secret=test-secret",
        "spring.mail.username=noreply@teamtime.test"
})
class ProjeTarihTests {

    private static final LocalDate BASLANGIC = LocalDate.of(2027, 3, 10);
    private static final LocalDate BITIS = LocalDate.of(2027, 3, 20);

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

    @MockBean
    private JavaMailSender postaGonderici;

    @Test
    @DisplayName("Yalnızca bitiş tarihi gönderilen güncelleme başlangıçtan önceki bir tarihi kabul etmez")
    void baslangictanOnceyeBitisTarihiGuncellenemez() throws Exception {
        // Hazırla
        User kullanici = kullaniciDeposu.save(
                new User(null, "Ali", "Kaya", "tarih_kullanici", "tarih@ornek.com", "sifre"));
        assertEquals(200, gonder(post("/api/projects"), kullanici, Map.of(
                "projectName", "Tarih projesi",
                "startDate", BASLANGIC.toString(),
                "endDate", BITIS.toString())));
        Long projeId = projeDeposu.findAll().get(0).getId();

        // Çalıştır: projectName zorunlu alan olduğu için gönderilir, tarihlerden yalnızca endDate vardır.
        int durum = gonder(put("/api/projects/{id}", projeId), kullanici, Map.of(
                "projectName", "Tarih projesi",
                "endDate", "2027-03-01"));

        // Kontrol et
        Project proje = projeDeposu.findById(projeId).orElseThrow();
        assertAll(
                () -> assertEquals(400, durum, "Güncelleme reddedilmeli"),
                () -> assertEquals(BASLANGIC, proje.getStartDate(), "Başlangıç tarihi değişmemeli"),
                () -> assertEquals(BITIS, proje.getEndDate(), "Bitiş tarihi değişmemeli"));
    }

    private int gonder(MockHttpServletRequestBuilder istek, User kullanici, Map<String, String> govde)
            throws Exception {
        return mockMvc.perform(istek
                        .header("Authorization", "Bearer " + jwtServisi.generateToken(kullanici))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(nesneDonusturucu.writeValueAsString(govde)))
                .andReturn()
                .getResponse()
                .getStatus();
    }
}
