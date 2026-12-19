package com.teamtime.unit;

import com.teamtime.dto.DashboardDataResponse;
import com.teamtime.repository.ProjectRepository;
import com.teamtime.repository.TaskRepository;
import com.teamtime.repository.TeamMemberRepository;
import com.teamtime.service.DashboardService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.ArgumentCaptor;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DashboardServiceTests {

    private static final Long KULLANICI_ID = 1L;

    @Mock
    private ProjectRepository projeDeposu;

    @Mock
    private TaskRepository gorevDeposu;

    @Mock
    private TeamMemberRepository uyeDeposu;

    @InjectMocks
    private DashboardService panoServisi;

    @Test
    @DisplayName("Repository sayıları yanıttaki doğru alanlara yerleşir")
    void sayilarDogruAlanlaraYerlesir() {
        // Hazırla
        when(projeDeposu.countAccessibleProjects(KULLANICI_ID)).thenReturn(11L);
        when(gorevDeposu.countAccessibleTasks(KULLANICI_ID)).thenReturn(22L);
        when(gorevDeposu.countAccessibleTasksByStatus(KULLANICI_ID, "TAMAMLANDI")).thenReturn(33L);
        when(gorevDeposu.countAccessibleTasksByStatus(KULLANICI_ID, "DEVAM_EDIYOR")).thenReturn(44L);
        when(uyeDeposu.countDistinctTeamsForUser(KULLANICI_ID)).thenReturn(55L);
        when(gorevDeposu.countAccessibleOverdueTasks(eq(KULLANICI_ID), any())).thenReturn(66L);
        when(gorevDeposu.countAccessibleDueTodayTasks(eq(KULLANICI_ID), any())).thenReturn(77L);
        when(gorevDeposu.countAccessibleUpcomingTasks(eq(KULLANICI_ID), any(), any())).thenReturn(88L);

        // Çalıştır
        DashboardDataResponse yanit = panoServisi.getDashboardData(KULLANICI_ID);

        // Kontrol et
        assertEquals(11L, yanit.getProjectCount());
        assertEquals(22L, yanit.getTaskCount());
        assertEquals(33L, yanit.getCompletedTaskCount());
        assertEquals(44L, yanit.getInProgressTaskCount());
        assertEquals(55L, yanit.getTeamCount());
        assertEquals(66L, yanit.getOverdueTaskCount());
        assertEquals(77L, yanit.getDueTodayTaskCount());
        assertEquals(88L, yanit.getUpcomingTaskCount());
    }

    @Test
    @DisplayName("Tamamlanan ve devam eden görevler doğru durumla sorgulanır")
    void gorevDurumlariylaSorgulanir() {
        // Hazırla
        String tamamlandi = "TAMAMLANDI";
        String devamEdiyor = "DEVAM_EDIYOR";

        // Çalıştır
        panoServisi.getDashboardData(KULLANICI_ID);

        // Kontrol et
        verify(gorevDeposu).countAccessibleTasksByStatus(KULLANICI_ID, tamamlandi);
        verify(gorevDeposu).countAccessibleTasksByStatus(KULLANICI_ID, devamEdiyor);
    }

    @Test
    @DisplayName("Yaklaşan görevler bugünden 7 gün sonrasına kadar sorgulanır")
    void yaklasanGorevlerYediGunlukAraliklaSorgulanir() {
        // Hazırla
        LocalDate oncekiGun = LocalDate.now();

        // Çalıştır
        panoServisi.getDashboardData(KULLANICI_ID);

        // Kontrol et
        LocalDate sonrakiGun = LocalDate.now();
        ArgumentCaptor<LocalDate> baslangic = ArgumentCaptor.forClass(LocalDate.class);
        ArgumentCaptor<LocalDate> bitis = ArgumentCaptor.forClass(LocalDate.class);
        verify(gorevDeposu).countAccessibleUpcomingTasks(eq(KULLANICI_ID), baslangic.capture(), bitis.capture());
        assertFalse(baslangic.getValue().isBefore(oncekiGun));
        assertFalse(baslangic.getValue().isAfter(sonrakiGun));
        assertEquals(baslangic.getValue().plusDays(7), bitis.getValue());
    }
}
