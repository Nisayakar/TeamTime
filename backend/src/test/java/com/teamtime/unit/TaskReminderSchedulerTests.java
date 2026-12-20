package com.teamtime.unit;

import com.teamtime.entity.AssignmentStatus;
import com.teamtime.entity.NotificationType;
import com.teamtime.entity.Task;
import com.teamtime.entity.User;
import com.teamtime.repository.NotificationRepository;
import com.teamtime.repository.TaskRepository;
import com.teamtime.service.NotificationService;
import com.teamtime.service.TaskReminderScheduler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TaskReminderSchedulerTests {

    private static final Long KULLANICI_ID = 1L;
    private static final Long GOREV_ID = 20L;

    @Mock
    private TaskRepository gorevDeposu;

    @Mock
    private NotificationRepository bildirimDeposu;

    @Mock
    private NotificationService bildirimServisi;

    @InjectMocks
    private TaskReminderScheduler hatirlatici;

    @Test
    @DisplayName("sendTaskReminders: yarın bitecek görev için atanana yaklaşan tarih bildirimi gider")
    void yarinBitecekGorevBildirilir() {
        // Hazırla
        Task gorev = gorevHazirla(LocalDate.now().plusDays(1));

        // Çalıştır
        hatirlatici.sendTaskReminders();

        // Kontrol et
        verify(bildirimServisi).notifyTaskDueSoon(gorev.getAssignedUser(), GOREV_ID, "Rapor");
        verifyNoMoreInteractions(bildirimServisi);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 30})
    @DisplayName("sendTaskReminders: gecikmiş görev için atanana gecikme bildirimi gider")
    void gecikmisGorevBildirilir(int gun) {
        // Hazırla
        Task gorev = gorevHazirla(LocalDate.now().minusDays(gun));

        // Çalıştır
        hatirlatici.sendTaskReminders();

        // Kontrol et
        verify(bildirimServisi).notifyTaskOverdue(gorev.getAssignedUser(), GOREV_ID, "Rapor");
        verifyNoMoreInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("sendTaskReminders: yaklaşan tarih bildirimi daha önce gittiyse tekrarlanmaz")
    void yaklasanBildirimTekrarlanmaz() {
        // Hazırla
        gorevHazirla(LocalDate.now().plusDays(1));
        oncedenBildirildi(NotificationType.DUE_SOON);

        // Çalıştır
        hatirlatici.sendTaskReminders();

        // Kontrol et
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("sendTaskReminders: gecikme bildirimi daha önce gittiyse tekrarlanmaz")
    void gecikmeBildirimiTekrarlanmaz() {
        // Hazırla
        gorevHazirla(LocalDate.now().minusDays(1));
        oncedenBildirildi(NotificationType.OVERDUE);

        // Çalıştır
        hatirlatici.sendTaskReminders();

        // Kontrol et
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("sendTaskReminders: iki gün ve sonrası tarihli görev için bildirim gitmez")
    void ileriTarihliGorevBildirilmez() {
        // Hazırla
        Task gorev = gorevOlustur(LocalDate.now().plusDays(2));

        // Çalıştır
        calistir(gorev);

        // Kontrol et
        verifyNoInteractions(bildirimServisi, bildirimDeposu);
    }

    @Test
    @DisplayName("sendTaskReminders: tamamlanmış görev için bildirim gitmez")
    void tamamlanmisGorevBildirilmez() {
        // Hazırla
        Task gorev = gorevOlustur(LocalDate.now().minusDays(1));
        gorev.setStatus("TAMAMLANDI");

        // Çalıştır
        calistir(gorev);

        // Kontrol et
        verifyNoInteractions(bildirimServisi, bildirimDeposu);
    }

    @Test
    @DisplayName("sendTaskReminders: bitiş tarihi olmayan görev için bildirim gitmez")
    void tarihsizGorevBildirilmez() {
        // Hazırla
        Task gorev = gorevOlustur(null);

        // Çalıştır
        calistir(gorev);

        // Kontrol et
        verifyNoInteractions(bildirimServisi, bildirimDeposu);
    }

    @Test
    @DisplayName("sendTaskReminders: atanmamış görev için bildirim gitmez")
    void atanmamisGorevBildirilmez() {
        // Hazırla
        Task gorev = gorevOlustur(LocalDate.now().minusDays(1));
        gorev.setAssignedUser(null);

        // Çalıştır
        calistir(gorev);

        // Kontrol et
        verifyNoInteractions(bildirimServisi, bildirimDeposu);
    }

    @ParameterizedTest
    @EnumSource(value = AssignmentStatus.class, names = "ACCEPTED", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("sendTaskReminders: kabul edilmemiş atama (reddedilmiş, bekleyen) için bildirim gitmez")
    void kabulEdilmemisGorevBildirilmez(AssignmentStatus durum) {
        // Hazırla
        Task gorev = gorevOlustur(LocalDate.now().minusDays(1));
        gorev.setAssignmentStatus(durum);

        // Çalıştır
        calistir(gorev);

        // Kontrol et
        verifyNoInteractions(bildirimServisi, bildirimDeposu);
    }

    private void calistir(Task gorev) {
        when(gorevDeposu.findAll()).thenReturn(List.of(gorev));
        hatirlatici.sendTaskReminders();
    }

    private Task gorevHazirla(LocalDate bitis) {
        Task gorev = gorevOlustur(bitis);
        when(gorevDeposu.findAll()).thenReturn(List.of(gorev));
        return gorev;
    }

    private Task gorevOlustur(LocalDate bitis) {
        Task gorev = new Task(GOREV_ID, "Rapor", null, "YAPILACAK", null);
        gorev.setDueDate(bitis);
        gorev.setAssignedUser(new User(KULLANICI_ID, "Ali", "Kaya", "alikaya", "ali@ornek.com", "parola"));
        gorev.setAssignmentStatus(AssignmentStatus.ACCEPTED);
        return gorev;
    }

    private void oncedenBildirildi(NotificationType tur) {
        when(bildirimDeposu.existsByRecipientIdAndTypeAndRelatedEntityId(KULLANICI_ID, tur, GOREV_ID))
                .thenReturn(true);
    }
}
