package com.teamtime.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import com.teamtime.dto.AdminPageResponse;
import com.teamtime.dto.AdminStatsResponse;
import com.teamtime.dto.AdminTeamResponse;
import com.teamtime.dto.AdminUserResponse;
import com.teamtime.entity.SystemRole;
import com.teamtime.entity.User;
import com.teamtime.exception.ConflictException;
import com.teamtime.exception.ResourceNotFoundException;
import com.teamtime.repository.ProjectRepository;
import com.teamtime.repository.TaskRepository;
import com.teamtime.repository.TeamRepository;
import com.teamtime.repository.UserRepository;
import com.teamtime.service.AdminService;

@ExtendWith(MockitoExtension.class)
class AdminServiceTests {

    private static final Long YONETICI_ID = 1L;
    private static final Long HEDEF_ID = 2L;

    @Mock
    private UserRepository kullaniciDeposu;

    @Mock
    private TeamRepository takimDeposu;

    @Mock
    private ProjectRepository projeDeposu;

    @Mock
    private TaskRepository gorevDeposu;

    @InjectMocks
    private AdminService yoneticiServisi;

    @Test
    @DisplayName("istatistikler: sayılar ilgili depolardan toplanır")
    void istatistikleriToplar() {
        // Hazırla
        when(kullaniciDeposu.count()).thenReturn(10L);
        when(kullaniciDeposu.countByBlockedTrue()).thenReturn(2L);
        when(takimDeposu.count()).thenReturn(3L);
        when(projeDeposu.count()).thenReturn(4L);
        when(gorevDeposu.count()).thenReturn(5L);

        // Çalıştır
        AdminStatsResponse yanit = yoneticiServisi.getStats();

        // Kontrol et
        assertEquals(new AdminStatsResponse(10, 2, 3, 4, 5), yanit);
    }

    @Test
    @DisplayName("kullanıcı listesi: arama kırpılır, sayfa ve boyut sınırlanır, şifre dönmez")
    void kullaniciListesiniAramaVeSayfalamaylaDoner() {
        // Hazırla
        User kullanici = kullanici(HEDEF_ID, SystemRole.USER, false);
        Page<User> sayfa = new PageImpl<>(List.of(kullanici), PageRequest.of(0, 100), 1);
        when(kullaniciDeposu.searchForAdmin(any(), any())).thenReturn(sayfa);

        // Çalıştır
        AdminPageResponse<AdminUserResponse> yanit = yoneticiServisi.searchUsers("  ali  ", -3, 5000);

        // Kontrol et
        ArgumentCaptor<Pageable> sayfaBilgisi = ArgumentCaptor.forClass(Pageable.class);
        verify(kullaniciDeposu).searchForAdmin(org.mockito.ArgumentMatchers.eq("ali"), sayfaBilgisi.capture());
        assertEquals(0, sayfaBilgisi.getValue().getPageNumber());
        assertEquals(100, sayfaBilgisi.getValue().getPageSize());
        assertEquals(1, yanit.content().size());
        assertEquals("ali2@ornek.com", yanit.content().get(0).email());
        assertEquals(1, yanit.totalElements());
        assertTrue(yanit.last());
        // Yanıt tipinde şifre alanı hiç yoktur
        assertTrue(java.util.Arrays.stream(AdminUserResponse.class.getRecordComponents())
                .noneMatch(alan -> alan.getName().toLowerCase().contains("password")));
    }

    @Test
    @DisplayName("kullanıcı listesi: arama boşsa tümü aranır, boyut geçersizse varsayılan 20 olur")
    void bosAramaVeGecersizBoyutVarsayilanlariKullanir() {
        // Hazırla
        when(kullaniciDeposu.searchForAdmin(any(), any())).thenReturn(Page.empty());

        // Çalıştır
        yoneticiServisi.searchUsers(null, 2, 0);

        // Kontrol et
        ArgumentCaptor<Pageable> sayfaBilgisi = ArgumentCaptor.forClass(Pageable.class);
        verify(kullaniciDeposu).searchForAdmin(org.mockito.ArgumentMatchers.eq(""), sayfaBilgisi.capture());
        assertEquals(2, sayfaBilgisi.getValue().getPageNumber());
        assertEquals(20, sayfaBilgisi.getValue().getPageSize());
    }

    @Test
    @DisplayName("takımlara genel bakış: depodan gelen özet sayfalanarak döner")
    void takimGenelBakisiniDoner() {
        // Hazırla
        AdminTeamResponse takim = new AdminTeamResponse(7L, "Takım", null, 1L, "Ali Veli", "aliveli", 3, 2);
        when(takimDeposu.findAdminOverview(any())).thenReturn(new PageImpl<>(List.of(takim)));

        // Çalıştır
        AdminPageResponse<AdminTeamResponse> yanit = yoneticiServisi.getTeams(0, 10);

        // Kontrol et
        assertEquals(List.of(takim), yanit.content());
        assertEquals(1, yanit.totalElements());
    }

    @Test
    @DisplayName("engelleme: hedef kullanıcı engellenir ve kaydedilir")
    void kullaniciyiEngeller() {
        // Hazırla
        User hedef = kullanici(HEDEF_ID, SystemRole.USER, false);
        when(kullaniciDeposu.findById(HEDEF_ID)).thenReturn(Optional.of(hedef));
        when(kullaniciDeposu.save(hedef)).thenReturn(hedef);

        // Çalıştır
        AdminUserResponse yanit = yoneticiServisi.blockUser(HEDEF_ID, YONETICI_ID);

        // Kontrol et
        assertTrue(hedef.isBlocked());
        assertTrue(yanit.blocked());
        verify(kullaniciDeposu).save(hedef);
    }

    @Test
    @DisplayName("engelleme: yönetici kendini engelleyemez")
    void kendiniEngelleyemez() {
        // Hazırla
        User kendisi = kullanici(YONETICI_ID, SystemRole.ADMIN, false);
        when(kullaniciDeposu.findById(YONETICI_ID)).thenReturn(Optional.of(kendisi));

        // Çalıştır
        ConflictException hata = assertThrows(ConflictException.class,
                () -> yoneticiServisi.blockUser(YONETICI_ID, YONETICI_ID));

        // Kontrol et
        assertEquals("Kendi hesabınızı engelleyemezsiniz.", hata.getMessage());
        assertFalse(kendisi.isBlocked());
        verify(kullaniciDeposu, never()).save(any());
    }

    @Test
    @DisplayName("engelleme: olmayan kullanıcı için kaynak bulunamadı hatası verilir")
    void olmayanKullaniciyiEngelleyemez() {
        // Hazırla
        when(kullaniciDeposu.findById(99L)).thenReturn(Optional.empty());

        // Çalıştır ve kontrol et
        assertThrows(ResourceNotFoundException.class, () -> yoneticiServisi.blockUser(99L, YONETICI_ID));
        verify(kullaniciDeposu, never()).save(any());
    }

    @Test
    @DisplayName("engel kaldırma: kullanıcının engeli kalkar")
    void engeliKaldirir() {
        // Hazırla
        User hedef = kullanici(HEDEF_ID, SystemRole.USER, true);
        when(kullaniciDeposu.findById(HEDEF_ID)).thenReturn(Optional.of(hedef));
        when(kullaniciDeposu.save(hedef)).thenReturn(hedef);

        // Çalıştır
        AdminUserResponse yanit = yoneticiServisi.unblockUser(HEDEF_ID);

        // Kontrol et
        assertFalse(hedef.isBlocked());
        assertFalse(yanit.blocked());
    }

    @Test
    @DisplayName("engel kaldırma: olmayan kullanıcı için kaynak bulunamadı hatası verilir")
    void olmayanKullanicininEngeliKaldirilamaz() {
        // Hazırla
        when(kullaniciDeposu.findById(99L)).thenReturn(Optional.empty());

        // Çalıştır ve kontrol et
        assertThrows(ResourceNotFoundException.class, () -> yoneticiServisi.unblockUser(99L));
    }

    @Test
    @DisplayName("rol değiştirme: USER kullanıcı ADMIN yapılabilir")
    void kullaniciyiYoneticiYapar() {
        // Hazırla
        User hedef = kullanici(HEDEF_ID, SystemRole.USER, false);
        when(kullaniciDeposu.findById(HEDEF_ID)).thenReturn(Optional.of(hedef));
        when(kullaniciDeposu.save(hedef)).thenReturn(hedef);

        // Çalıştır
        AdminUserResponse yanit = yoneticiServisi.updateRole(HEDEF_ID, SystemRole.ADMIN, YONETICI_ID);

        // Kontrol et
        assertEquals(SystemRole.ADMIN, hedef.getSystemRole());
        assertEquals(SystemRole.ADMIN, yanit.systemRole());
    }

    @Test
    @DisplayName("rol değiştirme: başka bir yönetici USER yapılabilir (en az iki yönetici varken)")
    void digerYoneticiyiUserYapar() {
        // Hazırla
        User hedef = kullanici(HEDEF_ID, SystemRole.ADMIN, false);
        when(kullaniciDeposu.findById(HEDEF_ID)).thenReturn(Optional.of(hedef));
        when(kullaniciDeposu.countBySystemRole(SystemRole.ADMIN)).thenReturn(2L);
        when(kullaniciDeposu.save(hedef)).thenReturn(hedef);

        // Çalıştır
        yoneticiServisi.updateRole(HEDEF_ID, SystemRole.USER, YONETICI_ID);

        // Kontrol et
        assertEquals(SystemRole.USER, hedef.getSystemRole());
    }

    @Test
    @DisplayName("rol değiştirme: son yönetici USER yapılamaz")
    void sonYoneticiUserYapilamaz() {
        // Hazırla
        User hedef = kullanici(HEDEF_ID, SystemRole.ADMIN, false);
        when(kullaniciDeposu.findById(HEDEF_ID)).thenReturn(Optional.of(hedef));
        when(kullaniciDeposu.countBySystemRole(SystemRole.ADMIN)).thenReturn(1L);

        // Çalıştır
        ConflictException hata = assertThrows(ConflictException.class,
                () -> yoneticiServisi.updateRole(HEDEF_ID, SystemRole.USER, YONETICI_ID));

        // Kontrol et
        assertTrue(hata.getMessage().contains("Son yönetici"));
        assertEquals(SystemRole.ADMIN, hedef.getSystemRole());
        verify(kullaniciDeposu, never()).save(any());
    }

    @Test
    @DisplayName("rol değiştirme: yönetici kendi yönetici rolünü kaldıramaz")
    void kendiYoneticiRolunuKaldiramaz() {
        // Hazırla
        User kendisi = kullanici(YONETICI_ID, SystemRole.ADMIN, false);
        when(kullaniciDeposu.findById(YONETICI_ID)).thenReturn(Optional.of(kendisi));
        when(kullaniciDeposu.countBySystemRole(SystemRole.ADMIN)).thenReturn(3L);

        // Çalıştır
        ConflictException hata = assertThrows(ConflictException.class,
                () -> yoneticiServisi.updateRole(YONETICI_ID, SystemRole.USER, YONETICI_ID));

        // Kontrol et
        assertEquals("Kendi yönetici rolünüzü kaldıramazsınız.", hata.getMessage());
        assertEquals(SystemRole.ADMIN, kendisi.getSystemRole());
        verify(kullaniciDeposu, never()).save(any());
    }

    @Test
    @DisplayName("rol değiştirme: olmayan kullanıcı için kaynak bulunamadı hatası verilir")
    void olmayanKullanicininRoluDegistirilemez() {
        // Hazırla
        when(kullaniciDeposu.findById(99L)).thenReturn(Optional.empty());

        // Çalıştır ve kontrol et
        assertThrows(ResourceNotFoundException.class,
                () -> yoneticiServisi.updateRole(99L, SystemRole.ADMIN, YONETICI_ID));
    }

    private User kullanici(Long id, SystemRole rol, boolean engelli) {
        User kullanici = new User(id, "Ali", "Veli", "ali" + id + "@ornek.com", "gizli-sifre");
        kullanici.setSystemRole(rol);
        kullanici.setBlocked(engelli);
        return kullanici;
    }
}
