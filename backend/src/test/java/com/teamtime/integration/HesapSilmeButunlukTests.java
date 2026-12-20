package com.teamtime.integration;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teamtime.entity.Project;
import com.teamtime.entity.Task;
import com.teamtime.entity.TaskAttachment;
import com.teamtime.entity.Team;
import com.teamtime.entity.TeamInvitationStatus;
import com.teamtime.entity.TeamMember;
import com.teamtime.entity.User;
import com.teamtime.repository.ProjectRepository;
import com.teamtime.repository.TaskAttachmentRepository;
import com.teamtime.repository.TaskCommentRepository;
import com.teamtime.repository.TaskRepository;
import com.teamtime.repository.TeamInvitationRepository;
import com.teamtime.repository.TeamMemberRepository;
import com.teamtime.repository.TeamRepository;
import com.teamtime.repository.UserRepository;
import com.teamtime.security.JwtService;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:hesap-silme-butunluk;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        "jwt.secret=test-jwt-secret-with-at-least-32-characters",
        "verification.code.secret=test-secret",
        "spring.mail.username=noreply@teamtime.test",
        "app.upload.dir=target/test-uploads/hesap-silme",
        "app.upload.profile-images-dir=target/test-uploads/hesap-silme-profil"
})
class HesapSilmeButunlukTests {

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

    @Autowired
    private ProjectRepository projeDeposu;

    @Autowired
    private TaskRepository gorevDeposu;

    @Autowired
    private TaskCommentRepository yorumDeposu;

    @Autowired
    private TaskAttachmentRepository ekDeposu;

    @MockBean
    private JavaMailSender postaGonderici;

    // ---------------- tüm bağlı kayıtlar birlikte ----------------

    @Test
    @DisplayName("Tüm bağlı kayıtları olan kullanıcı hesabını silebilir ve diğer veriler korunur")
    void tumBagliKayitlarlaHesapSilinir() throws Exception {
        // Hazırla
        Ortam ortam = ortamOlustur();
        User silinecek = ortam.silinecek();
        Long gorevId = ortam.gorevId();

        gorevAta(ortam.sahip(), gorevId, silinecek);
        basarili(yetkili(post("/api/tasks/{id}/assignment/accept", gorevId), silinecek));
        yorumYaz(silinecek, gorevId, "Silinecek kullanicinin yorumu");
        yorumYaz(ortam.sahip(), gorevId, "Sahibin yorumu");

        User davetli = kullaniciOlustur();
        davetGonder(silinecek, ortam.takim(), davetli);
        User baskaSahip = kullaniciOlustur();
        davetGonder(baskaSahip, takimOlustur(baskaSahip), silinecek);

        TaskAttachment ek = kisiselGoreveEkYukle(silinecek);

        // Çalıştır
        int durum = hesabiSil(silinecek);

        // Kontrol et
        assertEquals(204, durum, "Hesap silme başarılı olmalı");
        Task takimGorevi = gorevDeposu.findById(gorevId).orElseThrow();
        assertAll(
                () -> assertFalse(kullaniciDeposu.existsById(silinecek.getId()), "Kullanıcı silinmeli"),
                () -> assertNull(takimGorevi.getAssignedUser(), "Takım görevindeki atama kaldırılmalı"),
                () -> assertFalse(ekDeposu.existsById(ek.getId()), "Kişisel görevin eki silinmeli"),
                () -> assertTrue(kullaniciDeposu.existsById(ortam.sahip().getId()), "Sahip korunmalı"),
                () -> assertTrue(kullaniciDeposu.existsById(davetli.getId()), "Davetli korunmalı"),
                () -> assertTrue(projeDeposu.existsById(takimGorevi.getProject().getId()), "Takım projesi korunmalı"),
                () -> assertTrue(yorumDeposu.findByTaskIdOrderByCreatedAtAsc(gorevId).stream()
                        .anyMatch(yorum -> yorum.getContent().equals("Sahibin yorumu")), "Sahibin yorumu korunmalı"));
    }

    // ---------------- her bağlantı ayrı ayrı ----------------

    @Test
    @DisplayName("Ayrı: takım görevine yorum yazmış kullanıcı hesabını silebilir")
    void yalnizYorumuOlanKullaniciSilinir() throws Exception {
        // Hazırla
        Ortam ortam = ortamOlustur();
        yorumYaz(ortam.silinecek(), ortam.gorevId(), "Yorum");

        // Çalıştır
        int durum = hesabiSil(ortam.silinecek());

        // Kontrol et
        silindiginiKontrolEt(durum, ortam.silinecek());
    }

    @Test
    @DisplayName("Ayrı: davet göndermiş kullanıcı hesabını silebilir")
    void yalnizDavetGondermisKullaniciSilinir() throws Exception {
        // Hazırla
        Ortam ortam = ortamOlustur();
        davetGonder(ortam.silinecek(), ortam.takim(), kullaniciOlustur());

        // Çalıştır
        int durum = hesabiSil(ortam.silinecek());

        // Kontrol et
        silindiginiKontrolEt(durum, ortam.silinecek());
    }

    @Test
    @DisplayName("Ayrı: davet almış kullanıcı hesabını silebilir")
    void yalnizDavetAlmisKullaniciSilinir() throws Exception {
        // Hazırla
        User silinecek = kullaniciOlustur();
        User sahip = kullaniciOlustur();
        davetGonder(sahip, takimOlustur(sahip), silinecek);

        // Çalıştır
        int durum = hesabiSil(silinecek);

        // Kontrol et
        silindiginiKontrolEt(durum, silinecek);
    }

    @Test
    @DisplayName("Ayrı: yalnızca atama geçmişi kalan kullanıcı hesabını silebilir")
    void yalnizAtamaGecmisiOlanKullaniciSilinir() throws Exception {
        // Hazırla
        Ortam ortam = ortamOlustur();
        gorevAta(ortam.sahip(), ortam.gorevId(), ortam.silinecek());
        basarili(yetkili(delete("/api/tasks/{id}/assignee", ortam.gorevId()), ortam.sahip()));

        // Çalıştır
        int durum = hesabiSil(ortam.silinecek());

        // Kontrol et
        silindiginiKontrolEt(durum, ortam.silinecek());
    }

    @Test
    @DisplayName("Ayrı: takım görevine atanmış (geçmişsiz) kullanıcı silinince atama kaldırılır")
    void yalnizGoreveAtanmisKullaniciSilinir() throws Exception {
        // Hazırla
        Ortam ortam = ortamOlustur();
        Task gorev = gorevDeposu.findById(ortam.gorevId()).orElseThrow();
        gorev.setAssignedUser(ortam.silinecek());
        gorevDeposu.save(gorev);

        // Çalıştır
        int durum = hesabiSil(ortam.silinecek());

        // Kontrol et
        silindiginiKontrolEt(durum, ortam.silinecek());
        assertNull(gorevDeposu.findById(ortam.gorevId()).orElseThrow().getAssignedUser());
    }

    @Test
    @DisplayName("Ayrı: bekleyen daveti olan boş takımın tek sahibi hesabını silebilir")
    void davetliBosTakiminSahibiSilinir() throws Exception {
        // Hazırla
        User sahip = kullaniciOlustur();
        davetGonder(sahip, takimOlustur(sahip), kullaniciOlustur());

        // Çalıştır
        int durum = hesabiSil(sahip);

        // Kontrol et
        silindiginiKontrolEt(durum, sahip);
    }

    @Test
    @DisplayName("Ayrı: kişisel görevin ek dosyası hesap silinince diskten de silinir")
    void kisiselGorevEkiDisktenSilinir() throws Exception {
        // Hazırla
        User silinecek = kullaniciOlustur();
        TaskAttachment ek = kisiselGoreveEkYukle(silinecek);
        Path dosya = Path.of(ek.getFilePath());
        assertTrue(Files.exists(dosya));

        // Çalıştır
        int durum = hesabiSil(silinecek);

        // Kontrol et
        silindiginiKontrolEt(durum, silinecek);
        assertAll(
                () -> assertFalse(ekDeposu.existsById(ek.getId()), "Ek kaydı silinmeli"),
                () -> assertFalse(Files.exists(dosya), "Ek dosyası diskte kalmamalı"));
    }

    // ---------------- yardımcılar ----------------

    private record Ortam(User sahip, User silinecek, Team takim, Long gorevId) {
    }

    // Sahip ve silinecek yönetici üyeli bir takım, takım projesi ve görevi oluşturur.
    private Ortam ortamOlustur() {
        User sahip = kullaniciOlustur();
        User silinecek = kullaniciOlustur();
        Team takim = takimOlustur(sahip);
        uyeDeposu.save(new TeamMember(null, silinecek, takim, "ADMIN", LocalDateTime.now()));

        Project proje = projeOlustur(sahip, takim);
        Task gorev = gorevDeposu.save(new Task(null, "Takim gorevi", null, "BEKLIYOR", proje));
        return new Ortam(sahip, silinecek, takim, gorev.getId());
    }

    private User kullaniciOlustur() {
        String ek = UUID.randomUUID().toString().substring(0, 8);
        return kullaniciDeposu.save(new User(null, "Ali", "Kaya", "ad_" + ek, ek + "@ornek.com", "sifre"));
    }

    private Team takimOlustur(User sahip) {
        Team takim = new Team();
        takim.setName("Takim");
        takim = takimDeposu.save(takim);
        uyeDeposu.save(new TeamMember(null, sahip, takim, "OWNER", LocalDateTime.now()));
        return takim;
    }

    private Project projeOlustur(User sahip, Team takim) {
        Project proje = new Project();
        proje.setProjectName("Proje");
        proje.setUser(sahip);
        proje.setTeam(takim);
        return projeDeposu.save(proje);
    }

    private MockHttpServletRequestBuilder yetkili(MockHttpServletRequestBuilder istek, User kullanici) {
        return istek.header("Authorization", "Bearer " + jwtServisi.generateToken(kullanici));
    }

    private void basarili(MockHttpServletRequestBuilder istek) throws Exception {
        int durum = mockMvc.perform(istek).andReturn().getResponse().getStatus();
        assertEquals(2, durum / 100, "Hazırlık isteği başarısız: " + durum);
    }

    private MockHttpServletRequestBuilder govdeli(MockHttpServletRequestBuilder istek, Map<String, Object> govde)
            throws Exception {
        return istek.contentType(MediaType.APPLICATION_JSON)
                .content(nesneDonusturucu.writeValueAsString(govde));
    }

    private void gorevAta(User yonetici, Long gorevId, User atanan) throws Exception {
        basarili(yetkili(govdeli(put("/api/tasks/{id}/assignee", gorevId),
                Map.of("userId", atanan.getId())), yonetici));
    }

    private void yorumYaz(User yazar, Long gorevId, String icerik) throws Exception {
        basarili(yetkili(govdeli(post("/api/tasks/{id}/comments", gorevId),
                Map.of("content", icerik)), yazar));
    }

    private void davetGonder(User davetEden, Team takim, User davetli) throws Exception {
        basarili(yetkili(govdeli(post("/api/team-invitations/team/{id}", takim.getId()),
                Map.of("invitedUserId", davetli.getId())), davetEden));
        assertTrue(davetDeposu.existsByTeamIdAndInvitedUserIdAndStatus(
                takim.getId(), davetli.getId(), TeamInvitationStatus.PENDING));
    }

    private TaskAttachment kisiselGoreveEkYukle(User sahip) throws Exception {
        Project proje = projeOlustur(sahip, null);
        Task gorev = gorevDeposu.save(new Task(null, "Kisisel gorev", null, "BEKLIYOR", proje));
        MockMultipartFile dosya = new MockMultipartFile(
                "file", "resim.png", "image/png", HexFormat.of().parseHex("89504E470D0A1A0A00000000"));
        basarili(yetkili(multipart("/api/tasks/{id}/attachments", gorev.getId()).file(dosya), sahip));
        return ekDeposu.findByTaskId(gorev.getId()).get(0);
    }

    private int hesabiSil(User kullanici) throws Exception {
        return mockMvc.perform(yetkili(delete("/api/profile"), kullanici))
                .andReturn()
                .getResponse()
                .getStatus();
    }

    private void silindiginiKontrolEt(int durum, User kullanici) {
        assertEquals(204, durum, "Hesap silme başarılı olmalı");
        assertFalse(kullaniciDeposu.existsById(kullanici.getId()), "Kullanıcı silinmeli");
    }
}
