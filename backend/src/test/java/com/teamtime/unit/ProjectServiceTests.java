package com.teamtime.unit;

import com.teamtime.dto.ProjectRequest;
import com.teamtime.dto.ProjectResponse;
import com.teamtime.entity.Project;
import com.teamtime.entity.Task;
import com.teamtime.entity.Team;
import com.teamtime.entity.TeamMember;
import com.teamtime.entity.TeamRole;
import com.teamtime.entity.User;
import com.teamtime.exception.ConflictException;
import com.teamtime.exception.ResourceNotFoundException;
import com.teamtime.repository.ProjectRepository;
import com.teamtime.repository.TaskAssignmentHistoryRepository;
import com.teamtime.repository.TaskCommentRepository;
import com.teamtime.repository.TaskRepository;
import com.teamtime.repository.TeamMemberRepository;
import com.teamtime.repository.TeamRepository;
import com.teamtime.repository.UserRepository;
import com.teamtime.service.NotificationService;
import com.teamtime.service.ProjectService;
import com.teamtime.service.TaskAttachmentService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProjectServiceTests {


    private static final Long KULLANICI_ID = 1L;
    private static final Long BASKA_KULLANICI_ID = 2L;
    private static final Long TAKIM_ID = 10L;
    private static final Long PROJE_ID = 20L;
    private static final LocalDate ESKI_BASLANGIC = LocalDate.of(2026, 1, 1);
    private static final LocalDate ESKI_BITIS = LocalDate.of(2026, 2, 1);
    private static final LocalDate YENI_BASLANGIC = LocalDate.of(2026, 3, 1);
    private static final LocalDate YENI_BITIS = LocalDate.of(2026, 4, 1);

    @Mock
    private ProjectRepository projeDeposu;

    @Mock
    private TaskRepository gorevDeposu;

    @Mock
    private UserRepository kullaniciDeposu;

    @Mock
    private TeamRepository takimDeposu;

    @Mock
    private TeamMemberRepository uyeDeposu;

    @Mock
    private NotificationService bildirimServisi;

    @Mock
    private TaskAttachmentService ekServisi;

    @Mock
    private TaskCommentRepository yorumDeposu;

    @Mock
    private TaskAssignmentHistoryRepository gecmisDeposu;

    @InjectMocks
    private ProjectService projeServisi;

    @Test
    @DisplayName("createProject: kullanıcı bulunamazsa hata fırlatır")
    void olmayanKullaniciProjeOlusturamaz() {
        // Hazırla
        when(kullaniciDeposu.findById(KULLANICI_ID)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> projeServisi.createProject(istekOlustur(null), KULLANICI_ID));

        // Kontrol et
        verify(projeDeposu, never()).save(any());
    }

    @Test
    @DisplayName("createProject: takım verilmezse kişisel proje oluşturulur")
    void kisiselProjeOlusturulur() {
        // Hazırla
        User kullanici = kullaniciHazirla();
        kayitHazirla();

        // Çalıştır
        projeServisi.createProject(istekOlustur(null), KULLANICI_ID);

        // Kontrol et
        Project proje = kaydedilenProje();
        assertNull(proje.getTeam());
        assertSame(kullanici, proje.getUser());
        assertEquals("Yeni Proje", proje.getProjectName());
        assertEquals("Yeni açıklama", proje.getDescription());
        assertEquals(YENI_BASLANGIC, proje.getStartDate());
        assertEquals(YENI_BITIS, proje.getEndDate());
        verifyNoInteractions(bildirimServisi, uyeDeposu, takimDeposu);
    }

    @Test
    @DisplayName("createProject: OWNER takım projesi oluşturur ve bildirim gönderilir")
    void sahipTakimProjesiOlusturur() {
        // Hazırla
        kullaniciHazirla();
        kayitHazirla();
        Team takim = takimOlustur();
        when(takimDeposu.findById(TAKIM_ID)).thenReturn(Optional.of(takim));
        rolHazirla(TeamRole.OWNER);

        // Çalıştır
        projeServisi.createProject(istekOlustur(TAKIM_ID), KULLANICI_ID);

        // Kontrol et
        assertSame(takim, kaydedilenProje().getTeam());
        verify(bildirimServisi).notifyTeamProjectCreated(takim, PROJE_ID, "Yeni Proje", KULLANICI_ID);
    }

    @Test
    @DisplayName("createProject: ADMIN takım projesi oluşturur ve bildirim gönderilir")
    void yoneticiTakimProjesiOlusturur() {
        // Hazırla
        kullaniciHazirla();
        kayitHazirla();
        Team takim = takimOlustur();
        when(takimDeposu.findById(TAKIM_ID)).thenReturn(Optional.of(takim));
        rolHazirla(TeamRole.ADMIN);

        // Çalıştır
        projeServisi.createProject(istekOlustur(TAKIM_ID), KULLANICI_ID);

        // Kontrol et
        assertSame(takim, kaydedilenProje().getTeam());
        verify(bildirimServisi).notifyTeamProjectCreated(takim, PROJE_ID, "Yeni Proje", KULLANICI_ID);
    }

    @Test
    @DisplayName("createProject: takım bulunamazsa hata fırlatır")
    void olmayanTakimaProjeOlusturulamaz() {
        // Hazırla
        kullaniciHazirla();
        when(takimDeposu.findById(TAKIM_ID)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> projeServisi.createProject(istekOlustur(TAKIM_ID), KULLANICI_ID));

        // Kontrol et
        verify(projeDeposu, never()).save(any());
    }

    @Test
    @DisplayName("createProject: MEMBER takım projesi oluşturamaz")
    void normalUyeTakimProjesiOlusturamaz() {
        // Hazırla
        kullaniciHazirla();
        when(takimDeposu.findById(TAKIM_ID)).thenReturn(Optional.of(takimOlustur()));
        rolHazirla(TeamRole.MEMBER);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> projeServisi.createProject(istekOlustur(TAKIM_ID), KULLANICI_ID));

        // Kontrol et
        verify(projeDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("createProject: takım üyesi olmayan proje oluşturamaz")
    void uyeOlmayanTakimProjesiOlusturamaz() {
        // Hazırla
        kullaniciHazirla();
        when(takimDeposu.findById(TAKIM_ID)).thenReturn(Optional.of(takimOlustur()));
        uyeDegilHazirla();

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> projeServisi.createProject(istekOlustur(TAKIM_ID), KULLANICI_ID));

        // Kontrol et
        verify(projeDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("updateProject: proje bulunamazsa hata fırlatır")
    void olmayanProjeGuncellenemez() {
        // Hazırla
        when(projeDeposu.findById(PROJE_ID)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> projeServisi.updateProject(PROJE_ID, istekOlustur(null), KULLANICI_ID));

        // Kontrol et
        verify(projeDeposu, never()).save(any());
    }

    @Test
    @DisplayName("updateProject: kişisel proje sahibi dolu alanları günceller")
    void doluAlanlarGuncellenir() {
        // Hazırla
        Project proje = projeBulHazirla(kisiselProje(KULLANICI_ID));

        // Çalıştır
        projeServisi.updateProject(PROJE_ID, istekOlustur(null), KULLANICI_ID);

        // Kontrol et
        assertEquals("Yeni Proje", proje.getProjectName());
        assertEquals("Yeni açıklama", proje.getDescription());
        assertEquals(YENI_BASLANGIC, proje.getStartDate());
        assertEquals(YENI_BITIS, proje.getEndDate());
        verify(projeDeposu).save(proje);
    }

    @Test
    @DisplayName("updateProject: null gelen alanlar eski değerini korur")
    void bosAlanlarEskiDegeriKorur() {
        // Hazırla
        Project proje = projeBulHazirla(kisiselProje(KULLANICI_ID));
        ProjectRequest bosIstek = new ProjectRequest();

        // Çalıştır
        projeServisi.updateProject(PROJE_ID, bosIstek, KULLANICI_ID);

        // Kontrol et
        assertEquals("Eski Proje", proje.getProjectName());
        assertEquals("Eski açıklama", proje.getDescription());
        assertEquals(ESKI_BASLANGIC, proje.getStartDate());
        assertEquals(ESKI_BITIS, proje.getEndDate());
        verify(projeDeposu).save(proje);
    }

    @Test
    @DisplayName("updateProject: başkasının kişisel projesi güncellenemez")
    void baskasininKisiselProjesiGuncellenemez() {
        // Hazırla
        projeBulHazirla(kisiselProje(BASKA_KULLANICI_ID));

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> projeServisi.updateProject(PROJE_ID, istekOlustur(null), KULLANICI_ID));

        // Kontrol et
        verify(projeDeposu, never()).save(any());
    }

    @Test
    @DisplayName("updateProject: OWNER takım projesini aynı teamId ile günceller")
    void sahipTakimProjesiniGunceller() {
        // Hazırla
        Project proje = projeBulHazirla(takimProjesi());
        rolHazirla(TeamRole.OWNER);

        // Çalıştır
        projeServisi.updateProject(PROJE_ID, istekOlustur(TAKIM_ID), KULLANICI_ID);

        // Kontrol et
        assertEquals("Yeni Proje", proje.getProjectName());
        verify(projeDeposu).save(proje);
    }

    @Test
    @DisplayName("updateProject: ADMIN takım projesini aynı teamId ile günceller")
    void yoneticiTakimProjesiniGunceller() {
        // Hazırla
        Project proje = projeBulHazirla(takimProjesi());
        rolHazirla(TeamRole.ADMIN);

        // Çalıştır
        projeServisi.updateProject(PROJE_ID, istekOlustur(TAKIM_ID), KULLANICI_ID);

        // Kontrol et
        assertEquals("Yeni Proje", proje.getProjectName());
        verify(projeDeposu).save(proje);
    }

    @Test
    @DisplayName("updateProject: MEMBER takım projesini güncelleyemez")
    void normalUyeTakimProjesiniGuncelleyemez() {
        // Hazırla
        projeBulHazirla(takimProjesi());
        rolHazirla(TeamRole.MEMBER);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> projeServisi.updateProject(PROJE_ID, istekOlustur(null), KULLANICI_ID));

        // Kontrol et
        verify(projeDeposu, never()).save(any());
    }

    @Test
    @DisplayName("updateProject: takım üyesi olmayan güncelleyemez")
    void uyeOlmayanTakimProjesiniGuncelleyemez() {
        // Hazırla
        projeBulHazirla(takimProjesi());
        uyeDegilHazirla();

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> projeServisi.updateProject(PROJE_ID, istekOlustur(null), KULLANICI_ID));

        // Kontrol et
        verify(projeDeposu, never()).save(any());
    }

    @Test
    @DisplayName("updateProject: takım projesinin takımı değiştirilemez")
    void takimProjesininTakimiDegistirilemez() {
        // Hazırla
        projeBulHazirla(takimProjesi());
        rolHazirla(TeamRole.OWNER);

        // Çalıştır
        assertThrows(ConflictException.class,
                () -> projeServisi.updateProject(PROJE_ID, istekOlustur(99L), KULLANICI_ID));

        // Kontrol et
        verify(projeDeposu, never()).save(any());
    }

    @Test
    @DisplayName("updateProject: kişisel projeye sonradan takım bağlanamaz")
    void kisiselProjeTakimaTasinamaz() {
        // Hazırla
        projeBulHazirla(kisiselProje(KULLANICI_ID));

        // Çalıştır
        assertThrows(ConflictException.class,
                () -> projeServisi.updateProject(PROJE_ID, istekOlustur(TAKIM_ID), KULLANICI_ID));

        // Kontrol et
        verify(projeDeposu, never()).save(any());
    }

    @Test
    @DisplayName("deleteProject: proje bulunamazsa hata fırlatır")
    void olmayanProjeSilinemez() {
        // Hazırla
        when(projeDeposu.findById(PROJE_ID)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> projeServisi.deleteProject(PROJE_ID, KULLANICI_ID));

        // Kontrol et
        verify(projeDeposu, never()).deleteById(any());
        verify(gorevDeposu, never()).deleteByProjectId(any());
    }

    @Test
    @DisplayName("deleteProject: kişisel proje sahibi projeyi bağlı kayıtlarıyla siler")
    void kisiselProjeBagliKayitlariylaSilinir() {
        // Hazırla
        projeBulHazirla(kisiselProje(KULLANICI_ID));
        when(gorevDeposu.findByProjectId(PROJE_ID)).thenReturn(List.of(gorevOlustur(100L, "BEKLIYOR")));

        // Çalıştır
        projeServisi.deleteProject(PROJE_ID, KULLANICI_ID);

        // Kontrol et
        verify(ekServisi).deleteAttachmentsForTask(100L);
        verify(yorumDeposu).deleteByTaskId(100L);
        verify(gecmisDeposu).deleteByTaskId(100L);
        verify(gorevDeposu).deleteByProjectId(PROJE_ID);
        verify(projeDeposu).deleteById(PROJE_ID);
    }

    @Test
    @DisplayName("deleteProject: başkasının kişisel projesi silinemez")
    void baskasininKisiselProjesiSilinemez() {
        // Hazırla
        projeBulHazirla(kisiselProje(BASKA_KULLANICI_ID));

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> projeServisi.deleteProject(PROJE_ID, KULLANICI_ID));

        // Kontrol et
        verify(projeDeposu, never()).deleteById(any());
        verify(gorevDeposu, never()).deleteByProjectId(any());
    }

    @Test
    @DisplayName("deleteProject: OWNER takım projesini silebilir")
    void sahipTakimProjesiniSilebilir() {
        // Hazırla
        projeBulHazirla(takimProjesi());
        rolHazirla(TeamRole.OWNER);

        // Çalıştır
        projeServisi.deleteProject(PROJE_ID, KULLANICI_ID);

        // Kontrol et
        verify(projeDeposu).deleteById(PROJE_ID);
    }

    @Test
    @DisplayName("deleteProject: ADMIN takım projesini silemez")
    void yoneticiTakimProjesiniSilemez() {
        // Hazırla
        projeBulHazirla(takimProjesi());
        rolHazirla(TeamRole.ADMIN);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> projeServisi.deleteProject(PROJE_ID, KULLANICI_ID));

        // Kontrol et
        verify(projeDeposu, never()).deleteById(any());
        verify(gorevDeposu, never()).deleteByProjectId(any());
    }

    @Test
    @DisplayName("deleteProject: MEMBER takım projesini silemez")
    void normalUyeTakimProjesiniSilemez() {
        // Hazırla
        projeBulHazirla(takimProjesi());
        rolHazirla(TeamRole.MEMBER);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> projeServisi.deleteProject(PROJE_ID, KULLANICI_ID));

        // Kontrol et
        verify(projeDeposu, never()).deleteById(any());
        verify(gorevDeposu, never()).deleteByProjectId(any());
    }

    @Test
    @DisplayName("deleteProject: takım üyesi olmayan silemez")
    void uyeOlmayanTakimProjesiniSilemez() {
        // Hazırla
        projeBulHazirla(takimProjesi());
        uyeDegilHazirla();

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> projeServisi.deleteProject(PROJE_ID, KULLANICI_ID));

        // Kontrol et
        verify(projeDeposu, never()).deleteById(any());
        verify(gorevDeposu, never()).deleteByProjectId(any());
    }

    @Test
    @DisplayName("getProject: erişimi olan projeyi görür")
    void erisimiOlanProjeyiGorur() {
        // Hazırla
        when(projeDeposu.findAccessibleProjectById(PROJE_ID, KULLANICI_ID))
                .thenReturn(Optional.of(kisiselProje(KULLANICI_ID)));

        // Çalıştır
        ProjectResponse yanit = projeServisi.getProject(PROJE_ID, KULLANICI_ID);

        // Kontrol et
        assertEquals(PROJE_ID, yanit.getId());
        assertEquals("Eski Proje", yanit.getProjectName());
    }

    @Test
    @DisplayName("getProject: erişimi olmayan hata alır")
    void erisimiOlmayanProjeyiGoremez() {
        // Hazırla
        when(projeDeposu.findAccessibleProjectById(PROJE_ID, KULLANICI_ID)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> projeServisi.getProject(PROJE_ID, KULLANICI_ID));

        // Kontrol et
        verifyNoInteractions(gorevDeposu);
    }

    @Test
    @DisplayName("getAllProjects: erişilebilen tüm projeler döner")
    void tumProjelerDoner() {
        // Hazırla
        when(projeDeposu.findAccessibleProjects(KULLANICI_ID))
                .thenReturn(List.of(kisiselProje(KULLANICI_ID), takimProjesi()));

        // Çalıştır
        List<ProjectResponse> yanitlar = projeServisi.getAllProjects(KULLANICI_ID);

        // Kontrol et
        assertEquals(2, yanitlar.size());
    }

    @Test
    @DisplayName("getRecentProjects: en fazla 5 kayıt istenir ve gelen projeler döner")
    void sonProjelerBesKayitlaSinirlanir() {
        // Hazırla
        when(projeDeposu.findRecentAccessibleProjects(KULLANICI_ID, PageRequest.of(0, 5)))
                .thenReturn(List.of(kisiselProje(KULLANICI_ID), takimProjesi(), kisiselProje(KULLANICI_ID)));

        // Çalıştır
        List<ProjectResponse> yanitlar = projeServisi.getRecentProjects(KULLANICI_ID);

        // Kontrol et
        assertEquals(3, yanitlar.size());
    }

    @Test
    @DisplayName("toResponse: görevsiz kişisel projede ilerleme 0 olur")
    void gorevsizProjeninIlerlemesiSifirdir() {
        // Hazırla
        Project proje = kisiselProje(KULLANICI_ID);
        when(gorevDeposu.findByProjectId(PROJE_ID)).thenReturn(List.of());

        // Çalıştır
        ProjectResponse yanit = projeServisi.toResponse(proje);

        // Kontrol et
        assertEquals(0, yanit.getProgress());
        assertFalse(yanit.isTeamProject());
        assertNull(yanit.getTeamId());
        assertNull(yanit.getTeamName());
        assertEquals("Eski açıklama", yanit.getDescription());
        assertEquals(ESKI_BASLANGIC, yanit.getStartDate());
        assertEquals(ESKI_BITIS, yanit.getEndDate());
    }

    @Test
    @DisplayName("toResponse: üç görevin ikisi tamamsa ilerleme 67 olur")
    void gorevliProjeninIlerlemesiHesaplanir() {
        // Hazırla
        Project proje = takimProjesi();
        when(gorevDeposu.findByProjectId(PROJE_ID)).thenReturn(List.of(
                gorevOlustur(1L, "TAMAMLANDI"), gorevOlustur(2L, "TAMAMLANDI"), gorevOlustur(3L, "DEVAM_EDIYOR")));

        // Çalıştır
        ProjectResponse yanit = projeServisi.toResponse(proje);

        // Kontrol et
        assertEquals(67, yanit.getProgress());
        assertTrue(yanit.isTeamProject());
        assertEquals(TAKIM_ID, yanit.getTeamId());
        assertEquals("Takım", yanit.getTeamName());
    }


    private User kullaniciOlustur(Long id) {
        User kullanici = new User();
        kullanici.setId(id);
        return kullanici;
    }

    private User kullaniciHazirla() {
        User kullanici = kullaniciOlustur(KULLANICI_ID);
        when(kullaniciDeposu.findById(KULLANICI_ID)).thenReturn(Optional.of(kullanici));
        return kullanici;
    }

    private void kayitHazirla() {
        when(projeDeposu.save(any(Project.class))).thenAnswer(cagri -> {
            Project proje = cagri.getArgument(0);
            proje.setId(PROJE_ID);
            return proje;
        });
    }

    private Project kaydedilenProje() {
        ArgumentCaptor<Project> yakalayici = ArgumentCaptor.forClass(Project.class);
        verify(projeDeposu).save(yakalayici.capture());
        return yakalayici.getValue();
    }

    private void rolHazirla(TeamRole rol) {
        TeamMember uyelik = new TeamMember();
        uyelik.setRole(rol.name());
        when(uyeDeposu.findByTeamIdAndUserId(TAKIM_ID, KULLANICI_ID)).thenReturn(Optional.of(uyelik));
    }

    private void uyeDegilHazirla() {
        when(uyeDeposu.findByTeamIdAndUserId(TAKIM_ID, KULLANICI_ID)).thenReturn(Optional.empty());
    }

    private Project projeBulHazirla(Project proje) {
        when(projeDeposu.findById(PROJE_ID)).thenReturn(Optional.of(proje));
        return proje;
    }

    private Team takimOlustur() {
        Team takim = new Team();
        takim.setId(TAKIM_ID);
        takim.setName("Takım");
        return takim;
    }

    private Project kisiselProje(Long sahipId) {
        Project proje = new Project(PROJE_ID, "Eski Proje", "Eski açıklama", ESKI_BASLANGIC, ESKI_BITIS);
        proje.setUser(kullaniciOlustur(sahipId));
        return proje;
    }

    private Project takimProjesi() {
        Project proje = kisiselProje(BASKA_KULLANICI_ID);
        proje.setTeam(takimOlustur());
        return proje;
    }

    private Task gorevOlustur(Long id, String durum) {
        Task gorev = new Task();
        gorev.setId(id);
        gorev.setStatus(durum);
        return gorev;
    }

    private ProjectRequest istekOlustur(Long takimId) {
        return new ProjectRequest("Yeni Proje", "Yeni açıklama", takimId, YENI_BASLANGIC, YENI_BITIS);
    }
}
