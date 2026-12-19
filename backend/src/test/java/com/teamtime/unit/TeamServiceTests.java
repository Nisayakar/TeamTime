package com.teamtime.unit;

import com.teamtime.dto.TeamRequest;
import com.teamtime.dto.TeamResponse;
import com.teamtime.entity.Team;
import com.teamtime.entity.TeamMember;
import com.teamtime.entity.TeamRole;
import com.teamtime.entity.User;
import com.teamtime.exception.ConflictException;
import com.teamtime.exception.ResourceNotFoundException;
import com.teamtime.repository.ProjectRepository;
import com.teamtime.repository.TeamInvitationRepository;
import com.teamtime.repository.TeamMemberRepository;
import com.teamtime.repository.TeamRepository;
import com.teamtime.repository.UserRepository;
import com.teamtime.service.TeamInvitationService;
import com.teamtime.service.TeamService;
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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TeamServiceTests {

    private static final Long KULLANICI_ID = 1L;
    private static final Long TAKIM_ID = 10L;

    @Mock
    private TeamRepository takimDeposu;

    @Mock
    private TeamMemberRepository uyeDeposu;

    @Mock
    private UserRepository kullaniciDeposu;

    @Mock
    private ProjectRepository projeDeposu;

    @Mock
    private TeamInvitationRepository davetDeposu;

    @Mock
    private TeamInvitationService davetServisi;

    @InjectMocks
    private TeamService takimServisi;

    @Test
    @DisplayName("Kullanıcı bulunamazsa takım oluşturulmaz")
    void kullaniciBulunamazsaTakimKaydedilmez() {
        // Hazırla
        when(kullaniciDeposu.findById(KULLANICI_ID)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> takimServisi.createTeam(istekOlustur(null), KULLANICI_ID));

        // Kontrol et
        verify(takimDeposu, never()).save(any());
    }

    @Test
    @DisplayName("Takım kaydedilir ve oluşturan kullanıcı OWNER olur")
    void olusturanKullaniciSahipOlur() {
        // Hazırla
        User olusturan = kullaniciHazirla();
        kayitHazirla();

        // Çalıştır
        takimServisi.createTeam(istekOlustur(null), KULLANICI_ID);

        // Kontrol et
        verify(takimDeposu).save(any(Team.class));
        ArgumentCaptor<TeamMember> uyeYakalayici = ArgumentCaptor.forClass(TeamMember.class);
        verify(uyeDeposu).save(uyeYakalayici.capture());
        assertEquals(TeamRole.OWNER.name(), uyeYakalayici.getValue().getRole());
        assertSame(olusturan, uyeYakalayici.getValue().getUser());
    }

    @Test
    @DisplayName("Üye listesi doluysa davetler oluşturulur")
    void uyeListesiDoluysaDavetGonderilir() {
        // Hazırla
        User olusturan = kullaniciHazirla();
        kayitHazirla();
        List<Long> uyeler = List.of(2L, 3L);

        // Çalıştır
        takimServisi.createTeam(istekOlustur(uyeler), KULLANICI_ID);

        // Kontrol et
        verify(davetServisi).createInvitations(any(Team.class), eq(olusturan), eq(uyeler));
    }

    @Test
    @DisplayName("Üye listesi boş veya null ise davet oluşturulmaz")
    void uyeListesiBosVeyaNullIseDavetGonderilmez() {
        // Hazırla
        kullaniciHazirla();
        kayitHazirla();

        // Çalıştır
        takimServisi.createTeam(istekOlustur(List.of()), KULLANICI_ID);
        takimServisi.createTeam(istekOlustur(null), KULLANICI_ID);

        // Kontrol et
        verifyNoInteractions(davetServisi);
    }

    @Test
    @DisplayName("Takım bulunamazsa güncelleme yapılamaz")
    void olmayanTakimGuncellenemez() {
        // Hazırla
        when(takimDeposu.findById(TAKIM_ID)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> takimServisi.updateTeam(TAKIM_ID, istekOlustur(null), KULLANICI_ID));

        // Kontrol et
        verify(takimDeposu, never()).save(any());
    }

    @Test
    @DisplayName("Takım üyesi olmayan kullanıcı güncelleyemez")
    void uyeOlmayanGuncelleyemez() {
        // Hazırla
        when(takimDeposu.findById(TAKIM_ID)).thenReturn(Optional.of(takimOlustur("Eski")));
        when(uyeDeposu.findByTeamIdAndUserId(TAKIM_ID, KULLANICI_ID)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> takimServisi.updateTeam(TAKIM_ID, istekOlustur(null), KULLANICI_ID));

        // Kontrol et
        verify(takimDeposu, never()).save(any());
    }

    @Test
    @DisplayName("MEMBER rolündeki kullanıcı güncelleyemez")
    void normalUyeGuncelleyemez() {
        // Hazırla
        uyelikHazirla(takimOlustur("Eski"), TeamRole.MEMBER);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> takimServisi.updateTeam(TAKIM_ID, istekOlustur(null), KULLANICI_ID));

        // Kontrol et
        verify(takimDeposu, never()).save(any());
    }

    @Test
    @DisplayName("OWNER takımı güncelleyebilir")
    void sahipGuncelleyebilir() {
        // Hazırla
        Team takim = takimOlustur("Eski");
        uyelikHazirla(takim, TeamRole.OWNER);
        when(takimDeposu.save(takim)).thenReturn(takim);

        // Çalıştır
        takimServisi.updateTeam(TAKIM_ID, istekOlustur(null), KULLANICI_ID);

        // Kontrol et
        assertEquals("Yeni Takım", takim.getName());
        assertEquals("Yeni açıklama", takim.getDescription());
        verify(takimDeposu).save(takim);
    }

    @Test
    @DisplayName("ADMIN takımı güncelleyebilir")
    void yoneticiGuncelleyebilir() {
        // Hazırla
        Team takim = takimOlustur("Eski");
        uyelikHazirla(takim, TeamRole.ADMIN);
        when(takimDeposu.save(takim)).thenReturn(takim);

        // Çalıştır
        takimServisi.updateTeam(TAKIM_ID, istekOlustur(null), KULLANICI_ID);

        // Kontrol et
        assertEquals("Yeni Takım", takim.getName());
        assertEquals("Yeni açıklama", takim.getDescription());
        verify(takimDeposu).save(takim);
    }

    @Test
    @DisplayName("ADMIN takımı silemez")
    void yoneticiSilemez() {
        // Hazırla
        uyelikHazirla(takimOlustur("Takım"), TeamRole.ADMIN);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> takimServisi.deleteTeam(TAKIM_ID, KULLANICI_ID));

        // Kontrol et
        verify(takimDeposu, never()).delete(any());
    }

    @Test
    @DisplayName("Projesi olan takım silinemez")
    void projesiOlanTakimSilinemez() {
        // Hazırla
        uyelikHazirla(takimOlustur("Takım"), TeamRole.OWNER);
        when(projeDeposu.existsByTeam_Id(TAKIM_ID)).thenReturn(true);

        // Çalıştır
        assertThrows(ConflictException.class,
                () -> takimServisi.deleteTeam(TAKIM_ID, KULLANICI_ID));

        // Kontrol et
        verify(takimDeposu, never()).delete(any());
    }

    @Test
    @DisplayName("OWNER silince davetler, üyelikler ve takım silinir")
    void sahipTakimiSilebilir() {
        // Hazırla
        Team takim = takimOlustur("Takım");
        uyelikHazirla(takim, TeamRole.OWNER);
        when(projeDeposu.existsByTeam_Id(TAKIM_ID)).thenReturn(false);

        // Çalıştır
        takimServisi.deleteTeam(TAKIM_ID, KULLANICI_ID);

        // Kontrol et
        verify(davetDeposu).deleteByTeamId(TAKIM_ID);
        verify(uyeDeposu).deleteByTeamId(TAKIM_ID);
        verify(takimDeposu).delete(takim);
    }

    @Test
    @DisplayName("Kullanıcının takımları doğru sayı ve adlarla döner")
    void kullanicininTakimlariDoner() {
        // Hazırla
        when(takimDeposu.findDistinctByMemberUserId(KULLANICI_ID))
                .thenReturn(List.of(takimOlustur("Alfa"), takimOlustur("Beta")));

        // Çalıştır
        List<TeamResponse> takimlar = takimServisi.getTeamsForUser(KULLANICI_ID);

        // Kontrol et
        assertEquals(2, takimlar.size());
        assertEquals("Alfa", takimlar.get(0).getName());
        assertEquals("Beta", takimlar.get(1).getName());
    }


    private User kullaniciHazirla() {
        User kullanici = new User();
        kullanici.setId(KULLANICI_ID);
        when(kullaniciDeposu.findById(KULLANICI_ID)).thenReturn(Optional.of(kullanici));
        return kullanici;
    }

    private void kayitHazirla() {
        when(takimDeposu.save(any(Team.class))).thenAnswer(cagri -> cagri.getArgument(0));
    }

    private void uyelikHazirla(Team takim, TeamRole rol) {
        TeamMember uyelik = new TeamMember();
        uyelik.setRole(rol.name());
        when(takimDeposu.findById(TAKIM_ID)).thenReturn(Optional.of(takim));
        when(uyeDeposu.findByTeamIdAndUserId(TAKIM_ID, KULLANICI_ID)).thenReturn(Optional.of(uyelik));
    }

    private Team takimOlustur(String ad) {
        Team takim = new Team();
        takim.setName(ad);
        takim.setDescription("Eski açıklama");
        return takim;
    }

    private TeamRequest istekOlustur(List<Long> uyeler) {
        TeamRequest istek = new TeamRequest();
        istek.setName("Yeni Takım");
        istek.setDescription("Yeni açıklama");
        istek.setMemberIds(uyeler);
        return istek;
    }
}
