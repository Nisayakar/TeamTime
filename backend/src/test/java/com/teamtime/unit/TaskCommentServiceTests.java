package com.teamtime.unit;

import com.teamtime.dto.TaskCommentResponse;
import com.teamtime.entity.Project;
import com.teamtime.entity.Task;
import com.teamtime.entity.TaskComment;
import com.teamtime.entity.User;
import com.teamtime.exception.ResourceNotFoundException;
import com.teamtime.repository.ProjectRepository;
import com.teamtime.repository.TaskCommentRepository;
import com.teamtime.repository.TaskRepository;
import com.teamtime.repository.UserRepository;
import com.teamtime.service.TaskCommentService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TaskCommentServiceTests {

    private static final Long GOREV_ID = 10L;
    private static final Long PROJE_ID = 20L;
    private static final Long YORUM_ID = 30L;
    private static final Long YAZAR_ID = 1L;
    private static final Long BASKA_KULLANICI_ID = 2L;

    @Mock
    private TaskCommentRepository yorumDeposu;

    @Mock
    private TaskRepository gorevDeposu;

    @Mock
    private ProjectRepository projeDeposu;

    @Mock
    private UserRepository kullaniciDeposu;

    @InjectMocks
    private TaskCommentService yorumServisi;

    @Test
    @DisplayName("Boş veya null yorum reddedilir ve hiçbir repository çağrılmaz")
    void bosVeyaNullYorumReddedilir() {
        // Hazırla
        String bosYorum = "   ";

        // Çalıştır
        assertThrows(IllegalArgumentException.class,
                () -> yorumServisi.createComment(GOREV_ID, bosYorum, YAZAR_ID));
        assertThrows(IllegalArgumentException.class,
                () -> yorumServisi.createComment(GOREV_ID, null, YAZAR_ID));

        // Kontrol et
        verifyNoInteractions(yorumDeposu, gorevDeposu, projeDeposu, kullaniciDeposu);
    }

    @Test
    @DisplayName("2000 karakterden uzun yorum reddedilir")
    void cokUzunYorumReddedilir() {
        // Hazırla
        String uzunYorum = "a".repeat(2001);

        // Çalıştır
        assertThrows(IllegalArgumentException.class,
                () -> yorumServisi.createComment(GOREV_ID, uzunYorum, YAZAR_ID));

        // Kontrol et
        verifyNoInteractions(yorumDeposu, gorevDeposu, projeDeposu, kullaniciDeposu);
    }

    @Test
    @DisplayName("Geçerli yorum baştaki ve sondaki boşluklar kırpılarak kaydedilir")
    void gecerliYorumKirpilarakKaydedilir() {
        // Hazırla
        Task gorev = gorevOlustur();
        erisimVer(gorev, YAZAR_ID);
        when(kullaniciDeposu.findById(YAZAR_ID)).thenReturn(Optional.of(kullaniciOlustur(YAZAR_ID)));
        when(yorumDeposu.save(any(TaskComment.class))).thenAnswer(cagri -> cagri.getArgument(0));

        // Çalıştır
        yorumServisi.createComment(GOREV_ID, "  Merhaba dünya  ", YAZAR_ID);

        // Kontrol et
        ArgumentCaptor<TaskComment> yorumYakalayici = ArgumentCaptor.forClass(TaskComment.class);
        verify(yorumDeposu).save(yorumYakalayici.capture());
        assertEquals("Merhaba dünya", yorumYakalayici.getValue().getContent());
    }

    @Test
    @DisplayName("Görev bulunamazsa yorum eklenemez")
    void gorevBulunamazsaHataFirlatir() {
        // Hazırla
        when(gorevDeposu.findById(GOREV_ID)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> yorumServisi.createComment(GOREV_ID, "Yorum", YAZAR_ID));

        // Kontrol et
        verify(yorumDeposu, never()).save(any());
    }

    @Test
    @DisplayName("Projeye erişimi olmayan kullanıcı yorum ekleyemez")
    void erisimiOlmayanYorumEkleyemez() {
        // Hazırla
        when(gorevDeposu.findById(GOREV_ID)).thenReturn(Optional.of(gorevOlustur()));
        when(projeDeposu.findAccessibleProjectById(PROJE_ID, BASKA_KULLANICI_ID)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> yorumServisi.createComment(GOREV_ID, "Yorum", BASKA_KULLANICI_ID));

        // Kontrol et
        verify(yorumDeposu, never()).save(any());
    }

    @Test
    @DisplayName("Olmayan yorum silinmek istenirse hata fırlatılır")
    void olmayanYorumSilinemez() {
        // Hazırla
        when(yorumDeposu.findById(YORUM_ID)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> yorumServisi.deleteComment(YORUM_ID, YAZAR_ID));

        // Kontrol et
        verify(yorumDeposu, never()).delete(any());
    }

    @Test
    @DisplayName("Kullanıcı başkasının yorumunu silemez")
    void baskasininYorumunuSilemez() {
        // Hazırla
        TaskComment yorum = yorumOlustur(YORUM_ID, "Yorum", kullaniciOlustur(YAZAR_ID));
        when(yorumDeposu.findById(YORUM_ID)).thenReturn(Optional.of(yorum));

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> yorumServisi.deleteComment(YORUM_ID, BASKA_KULLANICI_ID));

        // Kontrol et
        verify(yorumDeposu, never()).delete(any());
    }

    @Test
    @DisplayName("Kullanıcı kendi yorumunu silebilir")
    void kendiYorumunuSilebilir() {
        // Hazırla
        TaskComment yorum = yorumOlustur(YORUM_ID, "Yorum", kullaniciOlustur(YAZAR_ID));
        when(yorumDeposu.findById(YORUM_ID)).thenReturn(Optional.of(yorum));

        // Çalıştır
        yorumServisi.deleteComment(YORUM_ID, YAZAR_ID);

        // Kontrol et
        verify(yorumDeposu).delete(yorum);
    }

    @Test
    @DisplayName("Erişimi olan kullanıcıya yorumlar doğru sayı ve içerikle döner")
    void erisimiOlanYorumlariGorur() {
        // Hazırla
        erisimVer(gorevOlustur(), YAZAR_ID);
        User yazar = kullaniciOlustur(YAZAR_ID);
        when(yorumDeposu.findByTaskIdOrderByCreatedAtAsc(GOREV_ID)).thenReturn(List.of(
                yorumOlustur(31L, "İlk yorum", yazar),
                yorumOlustur(32L, "İkinci yorum", yazar)));

        // Çalıştır
        List<TaskCommentResponse> yorumlar = yorumServisi.getComments(GOREV_ID, YAZAR_ID);

        // Kontrol et
        assertEquals(2, yorumlar.size());
        assertEquals("İlk yorum", yorumlar.get(0).getContent());
        assertEquals("İkinci yorum", yorumlar.get(1).getContent());
        assertEquals(YAZAR_ID, yorumlar.get(0).getAuthorId());
    }

    private void erisimVer(Task gorev, Long kullaniciId) {
        when(gorevDeposu.findById(GOREV_ID)).thenReturn(Optional.of(gorev));
        when(projeDeposu.findAccessibleProjectById(PROJE_ID, kullaniciId))
                .thenReturn(Optional.of(gorev.getProject()));
    }

    private Task gorevOlustur() {
        Project proje = new Project();
        proje.setId(PROJE_ID);
        Task gorev = new Task();
        gorev.setId(GOREV_ID);
        gorev.setProject(proje);
        return gorev;
    }

    private User kullaniciOlustur(Long id) {
        User kullanici = new User();
        kullanici.setId(id);
        kullanici.setName("Ali");
        kullanici.setSurname("Yılmaz");
        kullanici.setUsername("aliyilmaz");
        return kullanici;
    }

    private TaskComment yorumOlustur(Long id, String icerik, User yazar) {
        TaskComment yorum = new TaskComment();
        yorum.setId(id);
        yorum.setTask(gorevOlustur());
        yorum.setAuthor(yazar);
        yorum.setContent(icerik);
        return yorum;
    }
}
