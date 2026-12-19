package com.teamtime.unit;

import com.teamtime.dto.TaskAssignmentHistoryResponse;
import com.teamtime.dto.TaskRequest;
import com.teamtime.dto.TaskResponse;
import com.teamtime.entity.AssignmentStatus;
import com.teamtime.entity.Project;
import com.teamtime.entity.Task;
import com.teamtime.entity.TaskAssignmentHistory;
import com.teamtime.entity.TaskAssignmentHistoryEventType;
import com.teamtime.entity.TaskPriority;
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
import com.teamtime.repository.UserRepository;
import com.teamtime.service.NotificationService;
import com.teamtime.service.TaskAttachmentService;
import com.teamtime.service.TaskService;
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
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TaskServiceTests {


    private static final Long KULLANICI_ID = 1L;
    private static final Long HEDEF_ID = 2L;
    private static final Long TAKIM_ID = 10L;
    private static final Long PROJE_ID = 20L;
    private static final Long GOREV_ID = 30L;
    private static final LocalDate BUGUN = LocalDate.now();

    @Mock
    private TaskRepository gorevDeposu;

    @Mock
    private ProjectRepository projeDeposu;

    @Mock
    private TeamMemberRepository uyeDeposu;

    @Mock
    private NotificationService bildirimServisi;

    @Mock
    private UserRepository kullaniciDeposu;

    @Mock
    private TaskAssignmentHistoryRepository gecmisDeposu;

    @Mock
    private TaskCommentRepository yorumDeposu;

    @Mock
    private TaskAttachmentService ekServisi;

    @InjectMocks
    private TaskService gorevServisi;

    @Test
    @DisplayName("createTask: proje bulunamazsa hata fırlatır")
    void olmayanProjedeGorevOlusturulamaz() {
        // Hazırla
        when(projeDeposu.findById(PROJE_ID)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> gorevServisi.createTask(istekOlustur("BEKLIYOR", BUGUN), PROJE_ID, KULLANICI_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("createTask: kişisel projede görev varsayılan değerlerle oluşturulur, bildirim gönderilmez")
    void kisiselProjedeGorevOlusturulur() {
        // Hazırla
        projeHazirla(kisiselProje(KULLANICI_ID));
        kayitHazirla();
        TaskRequest istek = istekOlustur(null, null);
        istek.setTitle("  Başlık  ");

        // Çalıştır
        TaskResponse yanit = gorevServisi.createTask(istek, PROJE_ID, KULLANICI_ID);

        // Kontrol et
        assertEquals("Başlık", yanit.getTitle());
        assertEquals("BEKLIYOR", yanit.getStatus());
        assertEquals(TaskPriority.MEDIUM, yanit.getPriority());
        assertEquals(PROJE_ID, yanit.getProjectId());
        assertNull(yanit.getCompletedAt());
        assertFalse(yanit.isOverdue());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("createTask: boş durum BEKLIYOR olur, verilen öncelik korunur")
    void bosDurumBekliyorSayilir() {
        // Hazırla
        projeHazirla(kisiselProje(KULLANICI_ID));
        kayitHazirla();
        TaskRequest istek = istekOlustur("  ", BUGUN);
        istek.setPriority(TaskPriority.HIGH);

        // Çalıştır
        TaskResponse yanit = gorevServisi.createTask(istek, PROJE_ID, KULLANICI_ID);

        // Kontrol et
        assertEquals("BEKLIYOR", yanit.getStatus());
        assertEquals(TaskPriority.HIGH, yanit.getPriority());
    }

    @Test
    @DisplayName("createTask: TAMAMLANDI durumunda tamamlanma zamanı atanır")
    void tamamlanmisOlusturulanGorevinBitisZamaniOlur() {
        // Hazırla
        projeHazirla(kisiselProje(KULLANICI_ID));
        kayitHazirla();

        // Çalıştır
        TaskResponse yanit = gorevServisi.createTask(istekOlustur("TAMAMLANDI", BUGUN), PROJE_ID, KULLANICI_ID);

        // Kontrol et
        assertNotNull(yanit.getCompletedAt());
    }

    @Test
    @DisplayName("createTask: OWNER takım projesinde görev oluşturur ve bildirim gönderilir")
    void sahipTakimGoreviOlusturur() {
        // Hazırla
        Project proje = takimProjesi();
        projeHazirla(proje);
        kayitHazirla();
        rolHazirla(KULLANICI_ID, TeamRole.OWNER);

        // Çalıştır
        gorevServisi.createTask(istekOlustur("BEKLIYOR", BUGUN), PROJE_ID, KULLANICI_ID);

        // Kontrol et
        verify(bildirimServisi).notifyTeamTaskCreated(proje.getTeam(), GOREV_ID, "Başlık", KULLANICI_ID);
    }

    @Test
    @DisplayName("createTask: ADMIN takım projesinde görev oluşturur ve bildirim gönderilir")
    void yoneticiTakimGoreviOlusturur() {
        // Hazırla
        Project proje = takimProjesi();
        projeHazirla(proje);
        kayitHazirla();
        rolHazirla(KULLANICI_ID, TeamRole.ADMIN);

        // Çalıştır
        gorevServisi.createTask(istekOlustur("BEKLIYOR", BUGUN), PROJE_ID, KULLANICI_ID);

        // Kontrol et
        verify(bildirimServisi).notifyTeamTaskCreated(proje.getTeam(), GOREV_ID, "Başlık", KULLANICI_ID);
    }

    @Test
    @DisplayName("createTask: MEMBER görev oluşturamaz")
    void normalUyeGorevOlusturamaz() {
        // Hazırla
        projeHazirla(takimProjesi());
        rolHazirla(KULLANICI_ID, TeamRole.MEMBER);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> gorevServisi.createTask(istekOlustur("BEKLIYOR", BUGUN), PROJE_ID, KULLANICI_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("createTask: takım üyesi olmayan görev oluşturamaz")
    void uyeOlmayanGorevOlusturamaz() {
        // Hazırla
        projeHazirla(takimProjesi());
        uyeDegilHazirla(KULLANICI_ID);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> gorevServisi.createTask(istekOlustur("BEKLIYOR", BUGUN), PROJE_ID, KULLANICI_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("createTask: başkasının kişisel projesinde görev oluşturulamaz")
    void baskasininProjesindeGorevOlusturulamaz() {
        // Hazırla
        projeHazirla(kisiselProje(HEDEF_ID));

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> gorevServisi.createTask(istekOlustur("BEKLIYOR", BUGUN), PROJE_ID, KULLANICI_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("createTask: geçersiz görev durumu reddedilir")
    void gecersizDurumlaGorevOlusturulamaz() {
        // Hazırla
        projeHazirla(kisiselProje(KULLANICI_ID));

        // Çalıştır
        assertThrows(IllegalArgumentException.class,
                () -> gorevServisi.createTask(istekOlustur("IPTAL", BUGUN), PROJE_ID, KULLANICI_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("createTask: geçmiş son tarih reddedilir")
    void gecmisTarihliGorevOlusturulamaz() {
        // Hazırla
        projeHazirla(kisiselProje(KULLANICI_ID));

        // Çalıştır
        assertThrows(IllegalArgumentException.class,
                () -> gorevServisi.createTask(istekOlustur("BEKLIYOR", BUGUN.minusDays(1)), PROJE_ID, KULLANICI_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("getTasksByProject: proje bulunamazsa hata fırlatır")
    void olmayanProjeninGorevleriListelenemez() {
        // Hazırla
        when(projeDeposu.findById(PROJE_ID)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> gorevServisi.getTasksByProject(PROJE_ID, KULLANICI_ID));

        // Kontrol et
        verifyNoInteractions(gorevDeposu);
    }

    @Test
    @DisplayName("getTasksByProject: kişisel proje sahibi görevleri görür")
    void kisiselProjeSahibiGorevleriGorur() {
        // Hazırla
        Project proje = kisiselProje(KULLANICI_ID);
        projeHazirla(proje);
        when(gorevDeposu.findByProjectId(PROJE_ID)).thenReturn(List.of(gorevOlustur(proje), gorevOlustur(proje)));

        // Çalıştır
        List<TaskResponse> yanitlar = gorevServisi.getTasksByProject(PROJE_ID, KULLANICI_ID);

        // Kontrol et
        assertEquals(2, yanitlar.size());
    }

    @Test
    @DisplayName("getTasksByProject: başkasının kişisel projesi görülemez")
    void baskasininProjeGorevleriGorulemez() {
        // Hazırla
        projeHazirla(kisiselProje(HEDEF_ID));

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> gorevServisi.getTasksByProject(PROJE_ID, KULLANICI_ID));

        // Kontrol et
        verifyNoInteractions(gorevDeposu);
    }

    @Test
    @DisplayName("getTasksByProject: OWNER takım görevlerini görür")
    void sahipTakimGorevleriniGorur() {
        // Hazırla
        Project proje = takimProjesi();
        projeHazirla(proje);
        rolHazirla(KULLANICI_ID, TeamRole.OWNER);
        when(gorevDeposu.findByProjectId(PROJE_ID)).thenReturn(List.of(gorevOlustur(proje)));

        // Çalıştır
        List<TaskResponse> yanitlar = gorevServisi.getTasksByProject(PROJE_ID, KULLANICI_ID);

        // Kontrol et
        assertEquals(1, yanitlar.size());
    }

    @Test
    @DisplayName("getTasksByProject: ADMIN takım görevlerini görür")
    void yoneticiTakimGorevleriniGorur() {
        // Hazırla
        Project proje = takimProjesi();
        projeHazirla(proje);
        rolHazirla(KULLANICI_ID, TeamRole.ADMIN);
        when(gorevDeposu.findByProjectId(PROJE_ID)).thenReturn(List.of(gorevOlustur(proje)));

        // Çalıştır
        List<TaskResponse> yanitlar = gorevServisi.getTasksByProject(PROJE_ID, KULLANICI_ID);

        // Kontrol et
        assertEquals(1, yanitlar.size());
    }

    @Test
    @DisplayName("getTasksByProject: MEMBER takım görevlerini görür")
    void normalUyeTakimGorevleriniGorur() {
        // Hazırla
        Project proje = takimProjesi();
        projeHazirla(proje);
        rolHazirla(KULLANICI_ID, TeamRole.MEMBER);
        when(gorevDeposu.findByProjectId(PROJE_ID)).thenReturn(List.of(gorevOlustur(proje)));

        // Çalıştır
        List<TaskResponse> yanitlar = gorevServisi.getTasksByProject(PROJE_ID, KULLANICI_ID);

        // Kontrol et
        assertEquals(1, yanitlar.size());
    }

    @Test
    @DisplayName("getTasksByProject: takım üyesi olmayan göremez")
    void uyeOlmayanTakimGorevleriniGoremez() {
        // Hazırla
        projeHazirla(takimProjesi());
        uyeDegilHazirla(KULLANICI_ID);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> gorevServisi.getTasksByProject(PROJE_ID, KULLANICI_ID));

        // Kontrol et
        verifyNoInteractions(gorevDeposu);
    }

    @Test
    @DisplayName("getRecentTasks: kullanıcının erişebildiği görevler döner; gecikme doğru hesaplanır")
    void sonGorevlerKullaniciyaGoreSorgulanir() {
        // Hazırla
        Project proje = kisiselProje(KULLANICI_ID);
        Task geciken = gorevOlustur(proje);
        geciken.setDueDate(BUGUN.minusDays(1));
        Task biten = gorevOlustur(proje);
        biten.setDueDate(BUGUN.minusDays(1));
        biten.setStatus("TAMAMLANDI");
        when(gorevDeposu.findAccessibleTasksOrderByIdDesc(KULLANICI_ID)).thenReturn(List.of(geciken, biten));

        // Çalıştır
        List<TaskResponse> yanitlar = gorevServisi.getRecentTasks(KULLANICI_ID);

        // Kontrol et
        assertEquals(2, yanitlar.size());
        assertTrue(yanitlar.get(0).isOverdue());
        assertFalse(yanitlar.get(1).isOverdue());
    }

    @Test
    @DisplayName("getUpcomingTasks: 7 günlük aralık ve 5 kayıt sınırıyla sorgulanır")
    void yaklasanGorevlerYediGunVeBesKayitlaSorgulanir() {
        // Hazırla
        Project proje = kisiselProje(KULLANICI_ID);
        when(gorevDeposu.findUpcomingAccessibleTasks(eq(KULLANICI_ID), any(), any(), eq(PageRequest.of(0, 5))))
                .thenReturn(List.of(gorevOlustur(proje), gorevOlustur(proje), gorevOlustur(proje)));

        // Çalıştır
        List<TaskResponse> yanitlar = gorevServisi.getUpcomingTasks(KULLANICI_ID);

        // Kontrol et
        assertEquals(3, yanitlar.size());
        ArgumentCaptor<LocalDate> baslangic = ArgumentCaptor.forClass(LocalDate.class);
        ArgumentCaptor<LocalDate> bitis = ArgumentCaptor.forClass(LocalDate.class);
        verify(gorevDeposu).findUpcomingAccessibleTasks(eq(KULLANICI_ID), baslangic.capture(), bitis.capture(), any());
        assertEquals(baslangic.getValue().plusDays(7), bitis.getValue());
    }

    @Test
    @DisplayName("getTasksAssignedToMe: yalnızca kullanıcıya atanmış sorgusu kullanılır")
    void banaAtananGorevlerDoner() {
        // Hazırla
        Project proje = takimProjesi();
        when(gorevDeposu.findTasksAssignedToUser(HEDEF_ID)).thenReturn(List.of(atanmisGorev(proje), atanmisGorev(proje)));

        // Çalıştır
        List<TaskResponse> yanitlar = gorevServisi.getTasksAssignedToMe(HEDEF_ID);

        // Kontrol et
        assertEquals(2, yanitlar.size());
        assertEquals(HEDEF_ID, yanitlar.get(0).getAssignedUserId());
        assertEquals("Ayşe Demir", yanitlar.get(0).getAssignedUserName());
    }

    @Test
    @DisplayName("updateTask: görev bulunamazsa hata fırlatır")
    void olmayanGorevGuncellenemez() {
        // Hazırla
        when(gorevDeposu.findById(GOREV_ID)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> gorevServisi.updateTask(GOREV_ID, istekOlustur("DEVAM_EDIYOR", BUGUN), KULLANICI_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("updateTask: proje sahibi görevi günceller, bildirim gönderilmez")
    void kisiselGorevGuncellenir() {
        // Hazırla
        Task gorev = gorevHazirla(gorevOlustur(kisiselProje(KULLANICI_ID)));
        gorev.setStatus("TAMAMLANDI");
        gorev.setCompletedAt(LocalDateTime.now());
        kayitHazirla();

        // Çalıştır
        gorevServisi.updateTask(GOREV_ID, istekOlustur("DEVAM_EDIYOR", BUGUN), KULLANICI_ID);

        // Kontrol et
        assertEquals("Başlık", gorev.getTitle());
        assertEquals("Açıklama", gorev.getDescription());
        assertEquals("DEVAM_EDIYOR", gorev.getStatus());
        assertEquals(BUGUN, gorev.getDueDate());
        assertNull(gorev.getCompletedAt());
        verify(gorevDeposu).save(gorev);
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("updateTask: zaten tamamlanmış görevin tamamlanma zamanı değişmez")
    void tamamlanmaZamaniKorunur() {
        // Hazırla
        Task gorev = gorevHazirla(gorevOlustur(kisiselProje(KULLANICI_ID)));
        LocalDateTime ilkZaman = LocalDateTime.of(2026, 1, 1, 12, 0);
        gorev.setCompletedAt(ilkZaman);
        kayitHazirla();

        // Çalıştır
        gorevServisi.updateTask(GOREV_ID, istekOlustur("TAMAMLANDI", BUGUN), KULLANICI_ID);

        // Kontrol et
        assertEquals(ilkZaman, gorev.getCompletedAt());
    }

    @Test
    @DisplayName("updateTask: OWNER takım görevini günceller")
    void sahipTakimGorevineGunceller() {
        // Hazırla
        Task gorev = gorevHazirla(gorevOlustur(takimProjesi()));
        rolHazirla(KULLANICI_ID, TeamRole.OWNER);
        kayitHazirla();

        // Çalıştır
        gorevServisi.updateTask(GOREV_ID, istekOlustur("DEVAM_EDIYOR", BUGUN), KULLANICI_ID);

        // Kontrol et
        assertEquals("DEVAM_EDIYOR", gorev.getStatus());
        verify(gorevDeposu).save(gorev);
    }

    @Test
    @DisplayName("updateTask: ADMIN takım görevini günceller")
    void yoneticiTakimGorevineGunceller() {
        // Hazırla
        Task gorev = gorevHazirla(gorevOlustur(takimProjesi()));
        rolHazirla(KULLANICI_ID, TeamRole.ADMIN);
        kayitHazirla();

        // Çalıştır
        gorevServisi.updateTask(GOREV_ID, istekOlustur("DEVAM_EDIYOR", BUGUN), KULLANICI_ID);

        // Kontrol et
        assertEquals("DEVAM_EDIYOR", gorev.getStatus());
        verify(gorevDeposu).save(gorev);
    }

    @Test
    @DisplayName("updateTask: MEMBER güncelleyemez")
    void normalUyeGorevGuncelleyemez() {
        // Hazırla
        gorevHazirla(gorevOlustur(takimProjesi()));
        rolHazirla(KULLANICI_ID, TeamRole.MEMBER);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> gorevServisi.updateTask(GOREV_ID, istekOlustur("DEVAM_EDIYOR", BUGUN), KULLANICI_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("updateTask: üye olmayan güncelleyemez")
    void uyeOlmayanGorevGuncelleyemez() {
        // Hazırla
        gorevHazirla(gorevOlustur(takimProjesi()));
        uyeDegilHazirla(KULLANICI_ID);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> gorevServisi.updateTask(GOREV_ID, istekOlustur("DEVAM_EDIYOR", BUGUN), KULLANICI_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("updateTask: başkasının kişisel görevi güncellenemez")
    void baskasininGoreviGuncellenemez() {
        // Hazırla
        gorevHazirla(gorevOlustur(kisiselProje(HEDEF_ID)));

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> gorevServisi.updateTask(GOREV_ID, istekOlustur("DEVAM_EDIYOR", BUGUN), KULLANICI_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("updateTask: geçersiz görev durumu reddedilir")
    void gecersizDurumaGuncellenemez() {
        // Hazırla
        gorevHazirla(gorevOlustur(kisiselProje(KULLANICI_ID)));

        // Çalıştır
        assertThrows(IllegalArgumentException.class,
                () -> gorevServisi.updateTask(GOREV_ID, istekOlustur("IPTAL", BUGUN), KULLANICI_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("updateTask: geçmiş son tarih kabul edilir (kontrol yalnızca yeni görevde)")
    void guncellemedeGecmisTarihKabulEdilir() {
        // Hazırla
        Task gorev = gorevHazirla(gorevOlustur(kisiselProje(KULLANICI_ID)));
        LocalDate dun = BUGUN.minusDays(1);
        kayitHazirla();

        // Çalıştır
        TaskResponse yanit = gorevServisi.updateTask(GOREV_ID, istekOlustur("BEKLIYOR", dun), KULLANICI_ID);

        // Kontrol et
        assertEquals(dun, gorev.getDueDate());
        assertTrue(yanit.isOverdue());
    }

    @Test
    @DisplayName("deleteTask: görev bulunamazsa hata fırlatır")
    void olmayanGorevSilinemez() {
        // Hazırla
        when(gorevDeposu.findById(GOREV_ID)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> gorevServisi.deleteTask(GOREV_ID, KULLANICI_ID));

        // Kontrol et
        verifyNoInteractions(ekServisi, yorumDeposu, gecmisDeposu, bildirimServisi);
        verify(gorevDeposu, never()).delete(any(Task.class));
    }

    @Test
    @DisplayName("deleteTask: proje sahibi görevi bağlı kayıtlarıyla siler")
    void kisiselGorevBagliKayitlarlaSilinir() {
        // Hazırla
        Task gorev = gorevHazirla(gorevOlustur(kisiselProje(KULLANICI_ID)));

        // Çalıştır
        gorevServisi.deleteTask(GOREV_ID, KULLANICI_ID);

        // Kontrol et
        verify(ekServisi).deleteAttachmentsForTask(GOREV_ID);
        verify(yorumDeposu).deleteByTaskId(GOREV_ID);
        verify(gecmisDeposu).deleteByTaskId(GOREV_ID);
        verify(gorevDeposu).delete(gorev);
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("deleteTask: OWNER takım görevini siler")
    void sahipTakimGoreviniSiler() {
        // Hazırla
        Task gorev = gorevHazirla(gorevOlustur(takimProjesi()));
        rolHazirla(KULLANICI_ID, TeamRole.OWNER);

        // Çalıştır
        gorevServisi.deleteTask(GOREV_ID, KULLANICI_ID);

        // Kontrol et
        verify(ekServisi).deleteAttachmentsForTask(GOREV_ID);
        verify(yorumDeposu).deleteByTaskId(GOREV_ID);
        verify(gecmisDeposu).deleteByTaskId(GOREV_ID);
        verify(gorevDeposu).delete(gorev);
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("deleteTask: ADMIN takım görevini siler")
    void yoneticiTakimGoreviniSiler() {
        // Hazırla
        Task gorev = gorevHazirla(gorevOlustur(takimProjesi()));
        rolHazirla(KULLANICI_ID, TeamRole.ADMIN);

        // Çalıştır
        gorevServisi.deleteTask(GOREV_ID, KULLANICI_ID);

        // Kontrol et
        verify(ekServisi).deleteAttachmentsForTask(GOREV_ID);
        verify(yorumDeposu).deleteByTaskId(GOREV_ID);
        verify(gecmisDeposu).deleteByTaskId(GOREV_ID);
        verify(gorevDeposu).delete(gorev);
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("deleteTask: MEMBER silemez")
    void normalUyeGorevSilemez() {
        // Hazırla
        gorevHazirla(gorevOlustur(takimProjesi()));
        rolHazirla(KULLANICI_ID, TeamRole.MEMBER);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> gorevServisi.deleteTask(GOREV_ID, KULLANICI_ID));

        // Kontrol et
        verifyNoInteractions(ekServisi, yorumDeposu, gecmisDeposu, bildirimServisi);
        verify(gorevDeposu, never()).delete(any(Task.class));
    }

    @Test
    @DisplayName("deleteTask: üye olmayan silemez")
    void uyeOlmayanGorevSilemez() {
        // Hazırla
        gorevHazirla(gorevOlustur(takimProjesi()));
        uyeDegilHazirla(KULLANICI_ID);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> gorevServisi.deleteTask(GOREV_ID, KULLANICI_ID));

        // Kontrol et
        verifyNoInteractions(ekServisi, yorumDeposu, gecmisDeposu, bildirimServisi);
        verify(gorevDeposu, never()).delete(any(Task.class));
    }

    @Test
    @DisplayName("deleteTask: başkasının kişisel görevi silinemez")
    void baskasininGoreviSilinemez() {
        // Hazırla
        gorevHazirla(gorevOlustur(kisiselProje(HEDEF_ID)));

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> gorevServisi.deleteTask(GOREV_ID, KULLANICI_ID));

        // Kontrol et
        verifyNoInteractions(ekServisi, yorumDeposu, gecmisDeposu, bildirimServisi);
        verify(gorevDeposu, never()).delete(any(Task.class));
    }

    @Test
    @DisplayName("assignTask: görev bulunamazsa hata fırlatır")
    void olmayanGorevdeAtamaReddedilir() {
        // Hazırla
        when(gorevDeposu.findById(GOREV_ID)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> gorevServisi.assignTask(GOREV_ID, HEDEF_ID, KULLANICI_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("assignTask: kişisel projede yapılamaz")
    void kisiselProjedeAtamaReddedilir() {
        // Hazırla
        gorevHazirla(gorevOlustur(kisiselProje(KULLANICI_ID)));

        // Çalıştır
        assertThrows(IllegalArgumentException.class,
                () -> gorevServisi.assignTask(GOREV_ID, HEDEF_ID, KULLANICI_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("assignTask: MEMBER yapamaz")
    void normalUyeIcinAtamaReddedilir() {
        // Hazırla
        gorevHazirla(gorevOlustur(takimProjesi()));
        rolHazirla(KULLANICI_ID, TeamRole.MEMBER);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> gorevServisi.assignTask(GOREV_ID, HEDEF_ID, KULLANICI_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("assignTask: üye olmayan yapamaz")
    void uyeOlmayanIcinAtamaReddedilir() {
        // Hazırla
        gorevHazirla(gorevOlustur(takimProjesi()));
        uyeDegilHazirla(KULLANICI_ID);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> gorevServisi.assignTask(GOREV_ID, HEDEF_ID, KULLANICI_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("removeTaskAssignee: görev bulunamazsa hata fırlatır")
    void olmayanGorevdeKaldirmaReddedilir() {
        // Hazırla
        when(gorevDeposu.findById(GOREV_ID)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> gorevServisi.removeTaskAssignee(GOREV_ID, KULLANICI_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("removeTaskAssignee: kişisel projede yapılamaz")
    void kisiselProjedeKaldirmaReddedilir() {
        // Hazırla
        gorevHazirla(gorevOlustur(kisiselProje(KULLANICI_ID)));

        // Çalıştır
        assertThrows(IllegalArgumentException.class,
                () -> gorevServisi.removeTaskAssignee(GOREV_ID, KULLANICI_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("removeTaskAssignee: MEMBER yapamaz")
    void normalUyeIcinKaldirmaReddedilir() {
        // Hazırla
        gorevHazirla(gorevOlustur(takimProjesi()));
        rolHazirla(KULLANICI_ID, TeamRole.MEMBER);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> gorevServisi.removeTaskAssignee(GOREV_ID, KULLANICI_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("removeTaskAssignee: üye olmayan yapamaz")
    void uyeOlmayanIcinKaldirmaReddedilir() {
        // Hazırla
        gorevHazirla(gorevOlustur(takimProjesi()));
        uyeDegilHazirla(KULLANICI_ID);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> gorevServisi.removeTaskAssignee(GOREV_ID, KULLANICI_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("assignTask: takım üyesi olmayana atama yapılamaz")
    void takimDisindakiKisiyeAtamaYapilamaz() {
        // Hazırla
        gorevHazirla(gorevOlustur(takimProjesi()));
        rolHazirla(KULLANICI_ID, TeamRole.OWNER);
        uyeDegilHazirla(HEDEF_ID);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> gorevServisi.assignTask(GOREV_ID, HEDEF_ID, KULLANICI_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("assignTask: OWNER atar, durum PENDING olur ve bildirim gönderilir")
    void sahipBaskasinaAtamaYapar() {
        // Hazırla
        Task gorev = gorevHazirla(gorevOlustur(takimProjesi()));
        gorev.setRejectionReason("eski");
        rolHazirla(KULLANICI_ID, TeamRole.OWNER);
        User hedef = uyeHazirla(HEDEF_ID, TeamRole.MEMBER);
        kayitHazirla();

        // Çalıştır
        gorevServisi.assignTask(GOREV_ID, HEDEF_ID, KULLANICI_ID);

        // Kontrol et
        assertSame(hedef, gorev.getAssignedUser());
        assertEquals(AssignmentStatus.PENDING, gorev.getAssignmentStatus());
        assertNull(gorev.getRejectionReason());
        assertNull(gorev.getRespondedAt());
        assertNotNull(gorev.getAssignedAt());
        assertEquals(List.of(TaskAssignmentHistoryEventType.ASSIGNED), olayTurleri(1));
        verify(bildirimServisi).notifyTaskAssigned(hedef, gorev.getProject().getTeam(), GOREV_ID, "Görev");
    }

    @Test
    @DisplayName("assignTask: ADMIN atar, durum PENDING olur ve bildirim gönderilir")
    void yoneticiBaskasinaAtamaYapar() {
        // Hazırla
        Task gorev = gorevHazirla(gorevOlustur(takimProjesi()));
        gorev.setRejectionReason("eski");
        rolHazirla(KULLANICI_ID, TeamRole.ADMIN);
        User hedef = uyeHazirla(HEDEF_ID, TeamRole.MEMBER);
        kayitHazirla();

        // Çalıştır
        gorevServisi.assignTask(GOREV_ID, HEDEF_ID, KULLANICI_ID);

        // Kontrol et
        assertSame(hedef, gorev.getAssignedUser());
        assertEquals(AssignmentStatus.PENDING, gorev.getAssignmentStatus());
        assertNull(gorev.getRejectionReason());
        assertNull(gorev.getRespondedAt());
        assertNotNull(gorev.getAssignedAt());
        assertEquals(List.of(TaskAssignmentHistoryEventType.ASSIGNED), olayTurleri(1));
        verify(bildirimServisi).notifyTaskAssigned(hedef, gorev.getProject().getTeam(), GOREV_ID, "Görev");
    }

    @Test
    @DisplayName("assignTask: ataması olan görev REASSIGNED olarak kaydedilir")
    void yenidenAtamaGecmiseYazilir() {
        // Hazırla
        gorevHazirla(atanmisGorev(takimProjesi()));
        rolHazirla(KULLANICI_ID, TeamRole.OWNER);
        uyeHazirla(3L, TeamRole.MEMBER);
        kayitHazirla();

        // Çalıştır
        gorevServisi.assignTask(GOREV_ID, 3L, KULLANICI_ID);

        // Kontrol et
        assertEquals(List.of(TaskAssignmentHistoryEventType.REASSIGNED), olayTurleri(1));
    }

    @Test
    @DisplayName("assignTask: kendine atama doğrudan ACCEPTED olur, bildirim gönderilmez")
    void kendineAtamaDogrudanKabulEdilir() {
        // Hazırla
        Task gorev = gorevHazirla(gorevOlustur(takimProjesi()));
        uyeHazirla(KULLANICI_ID, TeamRole.OWNER);
        kayitHazirla();

        // Çalıştır
        gorevServisi.assignTask(GOREV_ID, KULLANICI_ID, KULLANICI_ID);

        // Kontrol et
        assertEquals(AssignmentStatus.ACCEPTED, gorev.getAssignmentStatus());
        assertNotNull(gorev.getRespondedAt());
        assertEquals(List.of(TaskAssignmentHistoryEventType.ASSIGNED, TaskAssignmentHistoryEventType.ACCEPTED), olayTurleri(2));
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("removeTaskAssignee: OWNER atamayı kaldırır, geçmişe yazılır")
    void sahipAtamayiKaldirir() {
        // Hazırla
        Task gorev = gorevHazirla(atanmisGorev(takimProjesi()));
        rolHazirla(KULLANICI_ID, TeamRole.OWNER);
        kayitHazirla();

        // Çalıştır
        gorevServisi.removeTaskAssignee(GOREV_ID, KULLANICI_ID);

        // Kontrol et
        atamaTemizlendiKontrolEt(gorev);
        assertEquals(List.of(TaskAssignmentHistoryEventType.UNASSIGNED), olayTurleri(1));
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("removeTaskAssignee: ADMIN atamayı kaldırır, geçmişe yazılır")
    void yoneticiAtamayiKaldirir() {
        // Hazırla
        Task gorev = gorevHazirla(atanmisGorev(takimProjesi()));
        rolHazirla(KULLANICI_ID, TeamRole.ADMIN);
        kayitHazirla();

        // Çalıştır
        gorevServisi.removeTaskAssignee(GOREV_ID, KULLANICI_ID);

        // Kontrol et
        atamaTemizlendiKontrolEt(gorev);
        assertEquals(List.of(TaskAssignmentHistoryEventType.UNASSIGNED), olayTurleri(1));
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("acceptAssignment: atanan kişi kabul eder ve bildirim gönderilir")
    void atananKisiGoreviKabulEder() {
        // Hazırla
        Task gorev = gorevHazirla(atanmisGorev(takimProjesi()));
        uyeHazirla(HEDEF_ID, TeamRole.MEMBER);
        kayitHazirla();

        // Çalıştır
        gorevServisi.acceptAssignment(GOREV_ID, HEDEF_ID);

        // Kontrol et
        assertEquals(AssignmentStatus.ACCEPTED, gorev.getAssignmentStatus());
        assertNotNull(gorev.getRespondedAt());
        assertEquals(List.of(TaskAssignmentHistoryEventType.ACCEPTED), olayTurleri(1));
        verify(bildirimServisi).notifyTaskAssignmentAccepted(
                gorev.getProject().getTeam(), GOREV_ID, "Görev", "Ayşe Demir", HEDEF_ID);
    }

    @Test
    @DisplayName("rejectAssignment: mazeret kırpılarak kaydedilir ve bildirim gönderilir")
    void atananKisiMazeretleReddeder() {
        // Hazırla
        Task gorev = gorevHazirla(atanmisGorev(takimProjesi()));
        uyeHazirla(HEDEF_ID, TeamRole.MEMBER);
        kayitHazirla();

        // Çalıştır
        gorevServisi.rejectAssignment(GOREV_ID, "  Müsait değilim  ", HEDEF_ID);

        // Kontrol et
        assertEquals(AssignmentStatus.REJECTED, gorev.getAssignmentStatus());
        assertEquals("Müsait değilim", gorev.getRejectionReason());
        assertEquals(List.of(TaskAssignmentHistoryEventType.REJECTED), olayTurleri(1));
        verify(bildirimServisi).notifyTaskAssignmentRejected(
                gorev.getProject().getTeam(), GOREV_ID, "Görev", "Ayşe Demir", "Müsait değilim", HEDEF_ID);
    }

    @Test
    @DisplayName("acceptAssignment: görev bulunamazsa hata fırlatır")
    void olmayanGorevdeKabulYapilamaz() {
        // Hazırla
        when(gorevDeposu.findById(GOREV_ID)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> gorevServisi.acceptAssignment(GOREV_ID, HEDEF_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("acceptAssignment: kişisel projede yapılamaz")
    void kisiselGorevdeKabulYapilamaz() {
        // Hazırla
        gorevHazirla(gorevOlustur(kisiselProje(HEDEF_ID)));

        // Çalıştır
        assertThrows(IllegalArgumentException.class,
                () -> gorevServisi.acceptAssignment(GOREV_ID, HEDEF_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("acceptAssignment: atanmamış görev reddedilir")
    void atanmamisGorevdeKabulYapilamaz() {
        // Hazırla
        gorevHazirla(gorevOlustur(takimProjesi()));

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> gorevServisi.acceptAssignment(GOREV_ID, HEDEF_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("acceptAssignment: başkasına atanmış görev reddedilir")
    void baskasininGorevindeKabulYapilamaz() {
        // Hazırla
        gorevHazirla(atanmisGorev(takimProjesi()));

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> gorevServisi.acceptAssignment(GOREV_ID, KULLANICI_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("acceptAssignment: takımdan ayrılan atanan yapamaz")
    void takimdanAyrilanIcinKabulYapilamaz() {
        // Hazırla
        gorevHazirla(atanmisGorev(takimProjesi()));
        uyeDegilHazirla(HEDEF_ID);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> gorevServisi.acceptAssignment(GOREV_ID, HEDEF_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("acceptAssignment: yanıt beklemeyen atama ConflictException verir")
    void yanitBeklemeyenGorevdeKabulYapilamaz() {
        // Hazırla
        Task gorev = gorevHazirla(atanmisGorev(takimProjesi()));
        gorev.setAssignmentStatus(AssignmentStatus.ACCEPTED);
        uyeHazirla(HEDEF_ID, TeamRole.MEMBER);

        // Çalıştır
        assertThrows(ConflictException.class,
                () -> gorevServisi.acceptAssignment(GOREV_ID, HEDEF_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("rejectAssignment: görev bulunamazsa hata fırlatır")
    void olmayanGorevdeRedYapilamaz() {
        // Hazırla
        when(gorevDeposu.findById(GOREV_ID)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> gorevServisi.rejectAssignment(GOREV_ID, "Müsait değilim", HEDEF_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("rejectAssignment: kişisel projede yapılamaz")
    void kisiselGorevdeRedYapilamaz() {
        // Hazırla
        gorevHazirla(gorevOlustur(kisiselProje(HEDEF_ID)));

        // Çalıştır
        assertThrows(IllegalArgumentException.class,
                () -> gorevServisi.rejectAssignment(GOREV_ID, "Müsait değilim", HEDEF_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("rejectAssignment: atanmamış görev reddedilir")
    void atanmamisGorevdeRedYapilamaz() {
        // Hazırla
        gorevHazirla(gorevOlustur(takimProjesi()));

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> gorevServisi.rejectAssignment(GOREV_ID, "Müsait değilim", HEDEF_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("rejectAssignment: başkasına atanmış görev reddedilir")
    void baskasininGorevindeRedYapilamaz() {
        // Hazırla
        gorevHazirla(atanmisGorev(takimProjesi()));

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> gorevServisi.rejectAssignment(GOREV_ID, "Müsait değilim", KULLANICI_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("rejectAssignment: takımdan ayrılan atanan yapamaz")
    void takimdanAyrilanIcinRedYapilamaz() {
        // Hazırla
        gorevHazirla(atanmisGorev(takimProjesi()));
        uyeDegilHazirla(HEDEF_ID);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> gorevServisi.rejectAssignment(GOREV_ID, "Müsait değilim", HEDEF_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("rejectAssignment: yanıt beklemeyen atama ConflictException verir")
    void yanitBeklemeyenGorevdeRedYapilamaz() {
        // Hazırla
        Task gorev = gorevHazirla(atanmisGorev(takimProjesi()));
        gorev.setAssignmentStatus(AssignmentStatus.ACCEPTED);
        uyeHazirla(HEDEF_ID, TeamRole.MEMBER);

        // Çalıştır
        assertThrows(ConflictException.class,
                () -> gorevServisi.rejectAssignment(GOREV_ID, "Müsait değilim", HEDEF_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("rejectAssignment: boş veya null mazeret reddedilir")
    void bosMazeretReddedilir() {
        // Hazırla
        gorevHazirla(atanmisGorev(takimProjesi()));

        // Çalıştır
        assertThrows(IllegalArgumentException.class,
                () -> gorevServisi.rejectAssignment(GOREV_ID, "   ", HEDEF_ID));
        assertThrows(IllegalArgumentException.class,
                () -> gorevServisi.rejectAssignment(GOREV_ID, null, HEDEF_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("rejectAssignment: 500 karakterden uzun mazeret reddedilir")
    void cokUzunMazeretReddedilir() {
        // Hazırla
        gorevHazirla(atanmisGorev(takimProjesi()));

        // Çalıştır
        assertThrows(IllegalArgumentException.class,
                () -> gorevServisi.rejectAssignment(GOREV_ID, "a".repeat(501), HEDEF_ID));

        // Kontrol et
        verify(gorevDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("cleanupTasksForRemovedMember: çıkarılan üyenin atamaları kaldırılır")
    void cikarilanUyeninAtamalariTemizlenir() {
        // Hazırla
        Project proje = takimProjesi();
        Task ilk = atanmisGorev(proje);
        Task ikinci = atanmisGorev(proje);
        when(projeDeposu.findByTeam_Id(TAKIM_ID)).thenReturn(List.of(proje));
        when(gorevDeposu.findByProjectIdInAndAssignedUserId(List.of(PROJE_ID), HEDEF_ID)).thenReturn(List.of(ilk, ikinci));

        // Çalıştır
        gorevServisi.cleanupTasksForRemovedMember(TAKIM_ID, HEDEF_ID);

        // Kontrol et
        atamaTemizlendiKontrolEt(ilk);
        atamaTemizlendiKontrolEt(ikinci);
        assertEquals(List.of(TaskAssignmentHistoryEventType.UNASSIGNED, TaskAssignmentHistoryEventType.UNASSIGNED), olayTurleri(2));
        verify(gorevDeposu).saveAll(List.of(ilk, ikinci));
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("cleanupTasksForRemovedMember: takımın projesi yoksa hiçbir şey yapılmaz")
    void projesiOlmayanTakimdaTemizlikYapilmaz() {
        // Hazırla
        when(projeDeposu.findByTeam_Id(TAKIM_ID)).thenReturn(List.of());

        // Çalıştır
        gorevServisi.cleanupTasksForRemovedMember(TAKIM_ID, HEDEF_ID);

        // Kontrol et
        verifyNoInteractions(gorevDeposu, gecmisDeposu, bildirimServisi);
    }

    @Test
    @DisplayName("getTaskAssignmentHistory: kişisel proje sahibi geçmişi görür")
    void kisiselProjeSahibiGecmisiGorur() {
        // Hazırla
        Task gorev = gorevHazirla(gorevOlustur(kisiselProje(KULLANICI_ID)));
        TaskAssignmentHistory dolu = gecmisOlustur(gorev, kullaniciOlustur(KULLANICI_ID), kullaniciOlustur(HEDEF_ID));
        TaskAssignmentHistory sistem = gecmisOlustur(gorev, null, null);
        when(gecmisDeposu.findByTaskIdOrderByCreatedAtDesc(GOREV_ID)).thenReturn(List.of(dolu, sistem));

        // Çalıştır
        List<TaskAssignmentHistoryResponse> gecmis = gorevServisi.getTaskAssignmentHistory(GOREV_ID, KULLANICI_ID);

        // Kontrol et
        assertEquals(2, gecmis.size());
        assertEquals("Ayşe Demir", gecmis.get(0).getAssignedToName());
        assertEquals("Sistem", gecmis.get(1).getAssignedByName());
        assertNull(gecmis.get(1).getAssignedToName());
    }

    @Test
    @DisplayName("getTaskAssignmentHistory: MEMBER geçmişi görür")
    void normalUyeGecmisiGorur() {
        // Hazırla
        Task gorev = gorevHazirla(gorevOlustur(takimProjesi()));
        rolHazirla(KULLANICI_ID, TeamRole.MEMBER);
        TaskAssignmentHistory dolu = gecmisOlustur(gorev, kullaniciOlustur(KULLANICI_ID), kullaniciOlustur(HEDEF_ID));
        TaskAssignmentHistory sistem = gecmisOlustur(gorev, null, null);
        when(gecmisDeposu.findByTaskIdOrderByCreatedAtDesc(GOREV_ID)).thenReturn(List.of(dolu, sistem));

        // Çalıştır
        List<TaskAssignmentHistoryResponse> gecmis = gorevServisi.getTaskAssignmentHistory(GOREV_ID, KULLANICI_ID);

        // Kontrol et
        assertEquals(2, gecmis.size());
        assertEquals("Ayşe Demir", gecmis.get(0).getAssignedToName());
        assertEquals("Sistem", gecmis.get(1).getAssignedByName());
        assertNull(gecmis.get(1).getAssignedToName());
    }

    @Test
    @DisplayName("getTaskAssignmentHistory: görev bulunamazsa hata fırlatır")
    void olmayanGorevinGecmisiGorulemez() {
        // Hazırla
        when(gorevDeposu.findById(GOREV_ID)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> gorevServisi.getTaskAssignmentHistory(GOREV_ID, KULLANICI_ID));

        // Kontrol et
        verifyNoInteractions(gecmisDeposu);
    }

    @Test
    @DisplayName("getTaskAssignmentHistory: başkasının kişisel görevi görülemez")
    void baskasininGorevGecmisiGorulemez() {
        // Hazırla
        gorevHazirla(gorevOlustur(kisiselProje(HEDEF_ID)));

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> gorevServisi.getTaskAssignmentHistory(GOREV_ID, KULLANICI_ID));

        // Kontrol et
        verifyNoInteractions(gecmisDeposu);
    }

    @Test
    @DisplayName("getTaskAssignmentHistory: üye olmayan göremez")
    void uyeOlmayanGecmisiGoremez() {
        // Hazırla
        gorevHazirla(gorevOlustur(takimProjesi()));
        uyeDegilHazirla(KULLANICI_ID);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> gorevServisi.getTaskAssignmentHistory(GOREV_ID, KULLANICI_ID));

        // Kontrol et
        verifyNoInteractions(gecmisDeposu);
    }


    private User kullaniciOlustur(Long id) {
        User kullanici = new User();
        kullanici.setId(id);
        kullanici.setName("Ayşe");
        kullanici.setSurname("Demir");
        return kullanici;
    }

    private Project kisiselProje(Long sahipId) {
        Project proje = new Project();
        proje.setId(PROJE_ID);
        proje.setUser(kullaniciOlustur(sahipId));
        return proje;
    }

    private Project takimProjesi() {
        Team takim = new Team();
        takim.setId(TAKIM_ID);
        Project proje = kisiselProje(KULLANICI_ID);
        proje.setTeam(takim);
        return proje;
    }

    private Task gorevOlustur(Project proje) {
        Task gorev = new Task();
        gorev.setId(GOREV_ID);
        gorev.setTitle("Görev");
        gorev.setStatus("BEKLIYOR");
        gorev.setProject(proje);
        return gorev;
    }

    private Task atanmisGorev(Project proje) {
        Task gorev = gorevOlustur(proje);
        gorev.setAssignedUser(kullaniciOlustur(HEDEF_ID));
        gorev.setAssignmentStatus(AssignmentStatus.PENDING);
        gorev.setAssignedAt(LocalDateTime.now());
        return gorev;
    }

    private TaskRequest istekOlustur(String durum, LocalDate sonTarih) {
        TaskRequest istek = new TaskRequest();
        istek.setTitle("Başlık");
        istek.setDescription("Açıklama");
        istek.setStatus(durum);
        istek.setDueDate(sonTarih);
        return istek;
    }

    private void projeHazirla(Project proje) {
        when(projeDeposu.findById(PROJE_ID)).thenReturn(Optional.of(proje));
    }

    private Task gorevHazirla(Task gorev) {
        when(gorevDeposu.findById(GOREV_ID)).thenReturn(Optional.of(gorev));
        return gorev;
    }

    private void kayitHazirla() {
        when(gorevDeposu.save(any(Task.class))).thenAnswer(cagri -> {
            Task gorev = cagri.getArgument(0);
            gorev.setId(GOREV_ID);
            return gorev;
        });
    }

    private void rolHazirla(Long kullaniciId, TeamRole rol) {
        uyeHazirla(kullaniciId, rol);
    }

    private User uyeHazirla(Long kullaniciId, TeamRole rol) {
        User kullanici = kullaniciOlustur(kullaniciId);
        TeamMember uyelik = new TeamMember();
        uyelik.setUser(kullanici);
        uyelik.setRole(rol.name());
        when(uyeDeposu.findByTeamIdAndUserId(TAKIM_ID, kullaniciId)).thenReturn(Optional.of(uyelik));
        return kullanici;
    }

    private void uyeDegilHazirla(Long kullaniciId) {
        when(uyeDeposu.findByTeamIdAndUserId(TAKIM_ID, kullaniciId)).thenReturn(Optional.empty());
    }

    private List<TaskAssignmentHistoryEventType> olayTurleri(int adet) {
        ArgumentCaptor<TaskAssignmentHistory> yakalayici = ArgumentCaptor.forClass(TaskAssignmentHistory.class);
        verify(gecmisDeposu, times(adet)).save(yakalayici.capture());
        return yakalayici.getAllValues().stream().map(TaskAssignmentHistory::getEventType).toList();
    }

    private void atamaTemizlendiKontrolEt(Task gorev) {
        assertNull(gorev.getAssignedUser());
        assertEquals(AssignmentStatus.UNASSIGNED, gorev.getAssignmentStatus());
        assertNull(gorev.getAssignedAt());
        assertNull(gorev.getRespondedAt());
        assertNull(gorev.getRejectionReason());
    }

    private TaskAssignmentHistory gecmisOlustur(Task gorev, User atayan, User atanan) {
        TaskAssignmentHistory gecmis = new TaskAssignmentHistory();
        gecmis.setTask(gorev);
        gecmis.setAssignedBy(atayan);
        gecmis.setAssignedTo(atanan);
        gecmis.setEventType(TaskAssignmentHistoryEventType.ASSIGNED);
        return gecmis;
    }
}
