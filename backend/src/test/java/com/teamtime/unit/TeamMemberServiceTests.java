package com.teamtime.unit;

import com.teamtime.dto.AddTeamMemberRequest;
import com.teamtime.dto.TeamMemberResponse;
import com.teamtime.entity.Team;
import com.teamtime.entity.TeamMember;
import com.teamtime.entity.User;
import com.teamtime.exception.ConflictException;
import com.teamtime.exception.ResourceNotFoundException;
import com.teamtime.entity.TeamInvitationStatus;
import com.teamtime.repository.TeamInvitationRepository;
import com.teamtime.repository.TeamMemberRepository;
import com.teamtime.repository.TeamRepository;
import com.teamtime.repository.UserRepository;
import com.teamtime.service.NotificationService;
import com.teamtime.service.TaskService;
import com.teamtime.service.TeamMemberService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.InOrder;
import org.springframework.security.access.AccessDeniedException;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TeamMemberServiceTests {


    private static final Long KULLANICI_ID = 1L;
    private static final Long HEDEF_ID = 2L;
    private static final Long TAKIM_ID = 10L;

    @Mock
    private TeamMemberRepository uyeDeposu;

    @Mock
    private TeamRepository takimDeposu;

    @Mock
    private UserRepository kullaniciDeposu;

    @Mock
    private NotificationService bildirimServisi;

    @Mock
    private TaskService gorevServisi;

    @Mock
    private TeamInvitationRepository davetDeposu;

    @InjectMocks
    private TeamMemberService uyeServisi;

    @Test
    @DisplayName("addMember: takım bulunamazsa hata fırlatır")
    void olmayanTakimaUyeEklenemez() {
        // Hazırla
        when(takimDeposu.findById(TAKIM_ID)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> uyeServisi.addMember(TAKIM_ID, new AddTeamMemberRequest(HEDEF_ID, "MEMBER"), KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).save(any());
        verify(uyeDeposu, never()).delete(any(TeamMember.class));
        verifyNoInteractions(bildirimServisi, gorevServisi);
    }

    @Test
    @DisplayName("addMember: takım üyesi olmayan ekleyemez")
    void uyeOlmayanEkleyemez() {
        // Hazırla
        takimHazirla();
        uyeDegilHazirla(KULLANICI_ID);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> uyeServisi.addMember(TAKIM_ID, new AddTeamMemberRequest(HEDEF_ID, "MEMBER"), KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).save(any());
        verify(uyeDeposu, never()).delete(any(TeamMember.class));
        verifyNoInteractions(bildirimServisi, gorevServisi);
    }

    @Test
    @DisplayName("addMember: MEMBER üye ekleyemez")
    void normalUyeEkleyemez() {
        // Hazırla
        takimHazirla();
        uyelikHazirla(KULLANICI_ID, "MEMBER");

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> uyeServisi.addMember(TAKIM_ID, new AddTeamMemberRequest(HEDEF_ID, "MEMBER"), KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).save(any());
        verify(uyeDeposu, never()).delete(any(TeamMember.class));
        verifyNoInteractions(bildirimServisi, gorevServisi);
    }

    @Test
    @DisplayName("addMember: kullanıcı bulunamazsa hata fırlatır")
    void olmayanKullaniciEklenemez() {
        // Hazırla
        takimHazirla();
        uyelikHazirla(KULLANICI_ID, "OWNER");
        when(kullaniciDeposu.findById(HEDEF_ID)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> uyeServisi.addMember(TAKIM_ID, new AddTeamMemberRequest(HEDEF_ID, "MEMBER"), KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).save(any());
        verify(uyeDeposu, never()).delete(any(TeamMember.class));
        verifyNoInteractions(bildirimServisi, gorevServisi);
    }

    @Test
    @DisplayName("addMember: zaten takımda olan tekrar eklenemez")
    void zatenUyeOlanEklenemez() {
        // Hazırla
        takimHazirla();
        uyelikHazirla(KULLANICI_ID, "OWNER");
        kullaniciHazirla();
        uyelikHazirla(HEDEF_ID, "MEMBER");

        // Çalıştır
        assertThrows(ConflictException.class,
                () -> uyeServisi.addMember(TAKIM_ID, new AddTeamMemberRequest(HEDEF_ID, "MEMBER"), KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).save(any());
        verify(uyeDeposu, never()).delete(any(TeamMember.class));
        verifyNoInteractions(bildirimServisi, gorevServisi);
    }

    @Test
    @DisplayName("addMember: OWNER rolü ekleme isteğiyle atanamaz")
    void sahipRoluAtanamaz() {
        // Hazırla
        takimHazirla();
        uyelikHazirla(KULLANICI_ID, "OWNER");
        kullaniciHazirla();
        uyeDegilHazirla(HEDEF_ID);

        // Çalıştır
        assertThrows(ConflictException.class,
                () -> uyeServisi.addMember(TAKIM_ID, new AddTeamMemberRequest(HEDEF_ID, "OWNER"), KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).save(any());
        verify(uyeDeposu, never()).delete(any(TeamMember.class));
        verifyNoInteractions(bildirimServisi, gorevServisi);
    }

    @Test
    @DisplayName("addMember: ADMIN, ADMIN rolüyle üye ekleyemez")
    void yoneticiYoneticiAtayamaz() {
        // Hazırla
        takimHazirla();
        uyelikHazirla(KULLANICI_ID, "ADMIN");
        kullaniciHazirla();
        uyeDegilHazirla(HEDEF_ID);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> uyeServisi.addMember(TAKIM_ID, new AddTeamMemberRequest(HEDEF_ID, "ADMIN"), KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).save(any());
        verify(uyeDeposu, never()).delete(any(TeamMember.class));
        verifyNoInteractions(bildirimServisi, gorevServisi);
    }

    @Test
    @DisplayName("addMember: geçersiz rol reddedilir")
    void gecersizRolReddedilir() {
        // Hazırla
        takimHazirla();
        uyelikHazirla(KULLANICI_ID, "OWNER");
        kullaniciHazirla();
        uyeDegilHazirla(HEDEF_ID);

        // Çalıştır
        assertThrows(IllegalArgumentException.class,
                () -> uyeServisi.addMember(TAKIM_ID, new AddTeamMemberRequest(HEDEF_ID, "PATRON"), KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).save(any());
        verify(uyeDeposu, never()).delete(any(TeamMember.class));
        verifyNoInteractions(bildirimServisi, gorevServisi);
    }

    @Test
    @DisplayName("addMember: OWNER, ADMIN rolüyle üye ekler ve bildirim gönderilir")
    void sahipYoneticiEkler() {
        // Hazırla
        Team takim = takimHazirla();
        uyelikHazirla(KULLANICI_ID, "OWNER");
        User hedef = kullaniciHazirla();
        uyeDegilHazirla(HEDEF_ID);
        kayitHazirla();

        // Çalıştır
        TeamMemberResponse yanit = uyeServisi.addMember(TAKIM_ID, new AddTeamMemberRequest(HEDEF_ID, "ADMIN"), KULLANICI_ID);

        // Kontrol et
        assertEquals("ADMIN", yanit.getRole());
        assertEquals(HEDEF_ID, yanit.getUserId());
        assertNull(yanit.getUserEmail());
        verify(uyeDeposu).save(any(TeamMember.class));
        verify(bildirimServisi).notifyTeamMemberAdded(hedef, takim, "ADMIN");
    }

    @Test
    @DisplayName("addMember: OWNER, MEMBER rolüyle üye ekler ve bildirim gönderilir")
    void sahipUyeEkler() {
        // Hazırla
        Team takim = takimHazirla();
        uyelikHazirla(KULLANICI_ID, "OWNER");
        User hedef = kullaniciHazirla();
        uyeDegilHazirla(HEDEF_ID);
        kayitHazirla();

        // Çalıştır
        TeamMemberResponse yanit = uyeServisi.addMember(TAKIM_ID, new AddTeamMemberRequest(HEDEF_ID, "MEMBER"), KULLANICI_ID);

        // Kontrol et
        assertEquals("MEMBER", yanit.getRole());
        assertEquals(HEDEF_ID, yanit.getUserId());
        assertNull(yanit.getUserEmail());
        verify(uyeDeposu).save(any(TeamMember.class));
        verify(bildirimServisi).notifyTeamMemberAdded(hedef, takim, "MEMBER");
    }

    @Test
    @DisplayName("addMember: ADMIN, MEMBER rolüyle üye ekler ve bildirim gönderilir")
    void yoneticiUyeEkler() {
        // Hazırla
        Team takim = takimHazirla();
        uyelikHazirla(KULLANICI_ID, "ADMIN");
        User hedef = kullaniciHazirla();
        uyeDegilHazirla(HEDEF_ID);
        kayitHazirla();

        // Çalıştır
        TeamMemberResponse yanit = uyeServisi.addMember(TAKIM_ID, new AddTeamMemberRequest(HEDEF_ID, "MEMBER"), KULLANICI_ID);

        // Kontrol et
        assertEquals("MEMBER", yanit.getRole());
        assertEquals(HEDEF_ID, yanit.getUserId());
        assertNull(yanit.getUserEmail());
        verify(uyeDeposu).save(any(TeamMember.class));
        verify(bildirimServisi).notifyTeamMemberAdded(hedef, takim, "MEMBER");
    }

    @Test
    @DisplayName("removeMember: takım üyesi olmayan çıkaramaz")
    void uyeOlmayanCikaramaz() {
        // Hazırla
        uyeDegilHazirla(KULLANICI_ID);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> uyeServisi.removeMember(TAKIM_ID, HEDEF_ID, KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).save(any());
        verify(uyeDeposu, never()).delete(any(TeamMember.class));
        verifyNoInteractions(bildirimServisi, gorevServisi);
    }

    @Test
    @DisplayName("removeMember: MEMBER üye çıkaramaz")
    void normalUyeCikaramaz() {
        // Hazırla
        uyelikHazirla(KULLANICI_ID, "MEMBER");

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> uyeServisi.removeMember(TAKIM_ID, HEDEF_ID, KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).save(any());
        verify(uyeDeposu, never()).delete(any(TeamMember.class));
        verifyNoInteractions(bildirimServisi, gorevServisi);
    }

    @Test
    @DisplayName("removeMember: hedef takımda değilse hata fırlatır")
    void takimdaOlmayanCikarilamaz() {
        // Hazırla
        uyelikHazirla(KULLANICI_ID, "OWNER");
        uyeDegilHazirla(HEDEF_ID);

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> uyeServisi.removeMember(TAKIM_ID, HEDEF_ID, KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).save(any());
        verify(uyeDeposu, never()).delete(any(TeamMember.class));
        verifyNoInteractions(bildirimServisi, gorevServisi);
    }

    @Test
    @DisplayName("removeMember: OWNER, OWNER tarafından çıkarılamaz")
    void sahipSahibiTarafindanCikarilamaz() {
        // Hazırla
        uyelikHazirla(KULLANICI_ID, "OWNER");
        uyelikHazirla(HEDEF_ID, "OWNER");

        // Çalıştır
        assertThrows(ConflictException.class,
                () -> uyeServisi.removeMember(TAKIM_ID, HEDEF_ID, KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).save(any());
        verify(uyeDeposu, never()).delete(any(TeamMember.class));
        verifyNoInteractions(bildirimServisi, gorevServisi);
    }

    @Test
    @DisplayName("removeMember: OWNER, ADMIN tarafından çıkarılamaz")
    void sahipYoneticiTarafindanCikarilamaz() {
        // Hazırla
        uyelikHazirla(KULLANICI_ID, "ADMIN");
        uyelikHazirla(HEDEF_ID, "OWNER");

        // Çalıştır
        assertThrows(ConflictException.class,
                () -> uyeServisi.removeMember(TAKIM_ID, HEDEF_ID, KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).save(any());
        verify(uyeDeposu, never()).delete(any(TeamMember.class));
        verifyNoInteractions(bildirimServisi, gorevServisi);
    }

    @Test
    @DisplayName("removeMember: ADMIN başka bir ADMIN'i çıkaramaz")
    void yoneticiYoneticiyiCikaramaz() {
        // Hazırla
        uyelikHazirla(KULLANICI_ID, "ADMIN");
        uyelikHazirla(HEDEF_ID, "ADMIN");

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> uyeServisi.removeMember(TAKIM_ID, HEDEF_ID, KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).save(any());
        verify(uyeDeposu, never()).delete(any(TeamMember.class));
        verifyNoInteractions(bildirimServisi, gorevServisi);
    }

    @Test
    @DisplayName("removeMember: OWNER, ADMIN çıkarır; görevler temizlenir ve bildirim gönderilir")
    void sahipYoneticiyiCikarir() {
        // Hazırla
        uyelikHazirla(KULLANICI_ID, "OWNER");
        TeamMember hedef = uyelikHazirla(HEDEF_ID, "ADMIN");

        // Çalıştır
        uyeServisi.removeMember(TAKIM_ID, HEDEF_ID, KULLANICI_ID);

        // Kontrol et
        InOrder sira = inOrder(gorevServisi, bildirimServisi, uyeDeposu);
        sira.verify(gorevServisi).cleanupTasksForRemovedMember(TAKIM_ID, HEDEF_ID);
        sira.verify(bildirimServisi).notifyTeamMemberRemoved(hedef.getUser(), hedef.getTeam());
        sira.verify(uyeDeposu).delete(hedef);
    }

    @Test
    @DisplayName("removeMember: OWNER, MEMBER çıkarır; görevler temizlenir ve bildirim gönderilir")
    void sahipUyeyiCikarir() {
        // Hazırla
        uyelikHazirla(KULLANICI_ID, "OWNER");
        TeamMember hedef = uyelikHazirla(HEDEF_ID, "MEMBER");

        // Çalıştır
        uyeServisi.removeMember(TAKIM_ID, HEDEF_ID, KULLANICI_ID);

        // Kontrol et
        InOrder sira = inOrder(gorevServisi, bildirimServisi, uyeDeposu);
        sira.verify(gorevServisi).cleanupTasksForRemovedMember(TAKIM_ID, HEDEF_ID);
        sira.verify(bildirimServisi).notifyTeamMemberRemoved(hedef.getUser(), hedef.getTeam());
        sira.verify(uyeDeposu).delete(hedef);
    }

    @Test
    @DisplayName("removeMember: ADMIN, MEMBER çıkarır; görevler temizlenir ve bildirim gönderilir")
    void yoneticiUyeyiCikarir() {
        // Hazırla
        uyelikHazirla(KULLANICI_ID, "ADMIN");
        TeamMember hedef = uyelikHazirla(HEDEF_ID, "MEMBER");

        // Çalıştır
        uyeServisi.removeMember(TAKIM_ID, HEDEF_ID, KULLANICI_ID);

        // Kontrol et
        InOrder sira = inOrder(gorevServisi, bildirimServisi, uyeDeposu);
        sira.verify(gorevServisi).cleanupTasksForRemovedMember(TAKIM_ID, HEDEF_ID);
        sira.verify(bildirimServisi).notifyTeamMemberRemoved(hedef.getUser(), hedef.getTeam());
        sira.verify(uyeDeposu).delete(hedef);
    }

    @Test
    @DisplayName("leaveTeam: takım üyesi olmayan ayrılamaz")
    void uyeOlmayanAyrilamaz() {
        // Hazırla
        uyeDegilHazirla(KULLANICI_ID);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> uyeServisi.leaveTeam(TAKIM_ID, KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).save(any());
        verify(uyeDeposu, never()).delete(any(TeamMember.class));
        verifyNoInteractions(bildirimServisi, gorevServisi);
    }

    @Test
    @DisplayName("leaveTeam: OWNER sahipliği devretmeden ayrılamaz")
    void sahipDevretmedenAyrilamaz() {
        // Hazırla
        uyelikHazirla(KULLANICI_ID, "OWNER");

        // Çalıştır
        assertThrows(ConflictException.class,
                () -> uyeServisi.leaveTeam(TAKIM_ID, KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).save(any());
        verify(uyeDeposu, never()).delete(any(TeamMember.class));
        verifyNoInteractions(bildirimServisi, gorevServisi);
    }

    @Test
    @DisplayName("leaveTeam: ADMIN ayrılır ve görev atamaları temizlenir")
    void yoneticiTakimdanAyrilir() {
        // Hazırla
        TeamMember uyelik = uyelikHazirla(KULLANICI_ID, "ADMIN");

        // Çalıştır
        uyeServisi.leaveTeam(TAKIM_ID, KULLANICI_ID);

        // Kontrol et
        verify(gorevServisi).cleanupTasksForRemovedMember(TAKIM_ID, KULLANICI_ID);
        verify(uyeDeposu).delete(uyelik);
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("leaveTeam: MEMBER ayrılır ve görev atamaları temizlenir")
    void normalUyeTakimdanAyrilir() {
        // Hazırla
        TeamMember uyelik = uyelikHazirla(KULLANICI_ID, "MEMBER");

        // Çalıştır
        uyeServisi.leaveTeam(TAKIM_ID, KULLANICI_ID);

        // Kontrol et
        verify(gorevServisi).cleanupTasksForRemovedMember(TAKIM_ID, KULLANICI_ID);
        verify(uyeDeposu).delete(uyelik);
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("transferOwnership: takım üyesi olmayan devredemez")
    void uyeOlmayanSahiplikDevredemez() {
        // Hazırla
        when(uyeDeposu.findByTeamIdForWrite(TAKIM_ID)).thenReturn(List.of(uyelik(HEDEF_ID, "ADMIN")));

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> uyeServisi.transferOwnership(TAKIM_ID, HEDEF_ID, KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).saveAll(any());
    }

    @Test
    @DisplayName("transferOwnership: ADMIN sahiplik devredemez")
    void yoneticiSahiplikDevredemez() {
        // Hazırla
        when(uyeDeposu.findByTeamIdForWrite(TAKIM_ID)).thenReturn(List.of(
                uyelik(KULLANICI_ID, "ADMIN"), uyelik(HEDEF_ID, "ADMIN")));

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> uyeServisi.transferOwnership(TAKIM_ID, HEDEF_ID, KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).saveAll(any());
    }

    @Test
    @DisplayName("transferOwnership: MEMBER sahiplik devredemez")
    void normalUyeSahiplikDevredemez() {
        // Hazırla
        when(uyeDeposu.findByTeamIdForWrite(TAKIM_ID)).thenReturn(List.of(
                uyelik(KULLANICI_ID, "MEMBER"), uyelik(HEDEF_ID, "ADMIN")));

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> uyeServisi.transferOwnership(TAKIM_ID, HEDEF_ID, KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).saveAll(any());
    }

    @Test
    @DisplayName("transferOwnership: sahip kendine devredemez")
    void sahiplikKendineDevredilemez() {
        // Hazırla
        when(uyeDeposu.findByTeamIdForWrite(TAKIM_ID)).thenReturn(List.of(
                uyelik(KULLANICI_ID, "OWNER"), uyelik(HEDEF_ID, "ADMIN")));

        // Çalıştır
        assertThrows(ConflictException.class,
                () -> uyeServisi.transferOwnership(TAKIM_ID, KULLANICI_ID, KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).saveAll(any());
    }

    @Test
    @DisplayName("transferOwnership: hedef takım üyesi değilse hata fırlatır")
    void uyeOlmayanaDevredilemez() {
        // Hazırla
        when(uyeDeposu.findByTeamIdForWrite(TAKIM_ID)).thenReturn(List.of(uyelik(KULLANICI_ID, "OWNER")));

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> uyeServisi.transferOwnership(TAKIM_ID, HEDEF_ID, KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).saveAll(any());
    }

    @Test
    @DisplayName("transferOwnership: sahiplik MEMBER'a devredilemez")
    void normalUyeyeDevredilemez() {
        // Hazırla
        when(uyeDeposu.findByTeamIdForWrite(TAKIM_ID)).thenReturn(List.of(
                uyelik(KULLANICI_ID, "OWNER"), uyelik(HEDEF_ID, "MEMBER")));

        // Çalıştır
        assertThrows(ConflictException.class,
                () -> uyeServisi.transferOwnership(TAKIM_ID, HEDEF_ID, KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).saveAll(any());
    }

    @Test
    @DisplayName("transferOwnership: hedef OWNER, eski sahip ADMIN olur")
    void sahiplikYoneticiyeDevredilir() {
        // Hazırla
        TeamMember eski = uyelik(KULLANICI_ID, "OWNER");
        TeamMember yeni = uyelik(HEDEF_ID, "ADMIN");
        TeamMember diger = uyelik(3L, "MEMBER");
        when(uyeDeposu.findByTeamIdForWrite(TAKIM_ID)).thenReturn(List.of(eski, yeni, diger));
        when(uyeDeposu.saveAll(any())).thenAnswer(cagri -> cagri.getArgument(0));

        // Çalıştır
        List<TeamMemberResponse> yanitlar = uyeServisi.transferOwnership(TAKIM_ID, HEDEF_ID, KULLANICI_ID);

        // Kontrol et
        assertEquals("ADMIN", eski.getRole());
        assertEquals("OWNER", yeni.getRole());
        assertEquals("MEMBER", diger.getRole());
        assertEquals(3, yanitlar.size());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("getTeamMembers: OWNER üyeleri e-postalarıyla görür")
    void sahipUyeListesiniGorur() {
        // Hazırla
        uyelikHazirla(KULLANICI_ID, "OWNER");
        when(uyeDeposu.findByTeamId(TAKIM_ID)).thenReturn(List.of(uyelik(HEDEF_ID, "MEMBER")));

        // Çalıştır
        List<TeamMemberResponse> yanitlar = uyeServisi.getTeamMembers(TAKIM_ID, KULLANICI_ID);

        // Kontrol et
        assertEquals(1, yanitlar.size());
        assertEquals("ali@ornek.com", yanitlar.get(0).getUserEmail());
    }

    @Test
    @DisplayName("getTeamMembers: ADMIN üyeleri e-postalarıyla görür")
    void yoneticiUyeListesiniGorur() {
        // Hazırla
        uyelikHazirla(KULLANICI_ID, "ADMIN");
        when(uyeDeposu.findByTeamId(TAKIM_ID)).thenReturn(List.of(uyelik(HEDEF_ID, "MEMBER")));

        // Çalıştır
        List<TeamMemberResponse> yanitlar = uyeServisi.getTeamMembers(TAKIM_ID, KULLANICI_ID);

        // Kontrol et
        assertEquals(1, yanitlar.size());
        assertEquals("ali@ornek.com", yanitlar.get(0).getUserEmail());
    }

    @Test
    @DisplayName("getTeamMembers: MEMBER üyeleri e-postalarıyla görür")
    void normalUyeUyeListesiniGorur() {
        // Hazırla
        uyelikHazirla(KULLANICI_ID, "MEMBER");
        when(uyeDeposu.findByTeamId(TAKIM_ID)).thenReturn(List.of(uyelik(HEDEF_ID, "MEMBER")));

        // Çalıştır
        List<TeamMemberResponse> yanitlar = uyeServisi.getTeamMembers(TAKIM_ID, KULLANICI_ID);

        // Kontrol et
        assertEquals(1, yanitlar.size());
        assertEquals("ali@ornek.com", yanitlar.get(0).getUserEmail());
    }

    @Test
    @DisplayName("getTeamMembers: üye olmayan göremez")
    void uyeOlmayanListeyiGoremez() {
        // Hazırla
        uyeDegilHazirla(KULLANICI_ID);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> uyeServisi.getTeamMembers(TAKIM_ID, KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).findByTeamId(any());
    }

    @Test
    @DisplayName("getUserTeams: kullanıcı kendi takımlarını e-posta olmadan görür")
    void kullaniciKendiTakimlariniGorur() {
        // Hazırla
        when(uyeDeposu.findByUserId(KULLANICI_ID)).thenReturn(List.of(uyelik(KULLANICI_ID, "OWNER")));

        // Çalıştır
        List<TeamMemberResponse> yanitlar = uyeServisi.getUserTeams(KULLANICI_ID, KULLANICI_ID);

        // Kontrol et
        assertEquals(1, yanitlar.size());
        assertEquals("Takım", yanitlar.get(0).getTeamName());
        assertNull(yanitlar.get(0).getUserEmail());
    }

    @Test
    @DisplayName("getUserTeams: başkasının takımları görülemez")
    void baskasininTakimlariGorulemez() {
        // Hazırla
        Long digerKullanici = HEDEF_ID;

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> uyeServisi.getUserTeams(digerKullanici, KULLANICI_ID));

        // Kontrol et
        verifyNoInteractions(uyeDeposu);
    }

    @Test
    @DisplayName("promoteToAdmin: üye olmayan yapamaz")
    void uyeOlmayanIcinYukseltmeReddedilir() {
        // Hazırla
        uyeDegilHazirla(KULLANICI_ID);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> uyeServisi.promoteToAdmin(TAKIM_ID, HEDEF_ID, KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).save(any());
        verify(uyeDeposu, never()).delete(any(TeamMember.class));
        verifyNoInteractions(bildirimServisi, gorevServisi);
    }

    @Test
    @DisplayName("promoteToAdmin: ADMIN yapamaz")
    void yoneticiIcinYukseltmeReddedilir() {
        // Hazırla
        uyelikHazirla(KULLANICI_ID, "ADMIN");

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> uyeServisi.promoteToAdmin(TAKIM_ID, HEDEF_ID, KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).save(any());
        verify(uyeDeposu, never()).delete(any(TeamMember.class));
        verifyNoInteractions(bildirimServisi, gorevServisi);
    }

    @Test
    @DisplayName("promoteToAdmin: MEMBER yapamaz")
    void normalUyeIcinYukseltmeReddedilir() {
        // Hazırla
        uyelikHazirla(KULLANICI_ID, "MEMBER");

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> uyeServisi.promoteToAdmin(TAKIM_ID, HEDEF_ID, KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).save(any());
        verify(uyeDeposu, never()).delete(any(TeamMember.class));
        verifyNoInteractions(bildirimServisi, gorevServisi);
    }

    @Test
    @DisplayName("promoteToAdmin: hedef takım üyesi değilse hata fırlatır")
    void hedefUyeDegilseYukseltmeReddedilir() {
        // Hazırla
        uyelikHazirla(KULLANICI_ID, "OWNER");
        uyeDegilHazirla(HEDEF_ID);

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> uyeServisi.promoteToAdmin(TAKIM_ID, HEDEF_ID, KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).save(any());
        verify(uyeDeposu, never()).delete(any(TeamMember.class));
        verifyNoInteractions(bildirimServisi, gorevServisi);
    }

    @Test
    @DisplayName("promoteToAdmin: hedef OWNER ise reddedilir")
    void hedefOwnerYukseltmeReddedilir() {
        // Hazırla
        uyelikHazirla(KULLANICI_ID, "OWNER");
        uyelikHazirla(HEDEF_ID, "OWNER");

        // Çalıştır
        assertThrows(ConflictException.class,
                () -> uyeServisi.promoteToAdmin(TAKIM_ID, HEDEF_ID, KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).save(any());
        verify(uyeDeposu, never()).delete(any(TeamMember.class));
        verifyNoInteractions(bildirimServisi, gorevServisi);
    }

    @Test
    @DisplayName("promoteToAdmin: hedef ADMIN ise reddedilir")
    void hedefAdminYukseltmeReddedilir() {
        // Hazırla
        uyelikHazirla(KULLANICI_ID, "OWNER");
        uyelikHazirla(HEDEF_ID, "ADMIN");

        // Çalıştır
        assertThrows(ConflictException.class,
                () -> uyeServisi.promoteToAdmin(TAKIM_ID, HEDEF_ID, KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).save(any());
        verify(uyeDeposu, never()).delete(any(TeamMember.class));
        verifyNoInteractions(bildirimServisi, gorevServisi);
    }

    @Test
    @DisplayName("promoteToAdmin: OWNER, MEMBER üyeyi ADMIN yapar")
    void sahipYukseltmeYapar() {
        // Hazırla
        uyelikHazirla(KULLANICI_ID, "OWNER");
        TeamMember hedef = uyelikHazirla(HEDEF_ID, "MEMBER");
        kayitHazirla();

        // Çalıştır
        TeamMemberResponse yanit = uyeServisi.promoteToAdmin(TAKIM_ID, HEDEF_ID, KULLANICI_ID);

        // Kontrol et
        assertEquals("ADMIN", hedef.getRole());
        assertEquals("ADMIN", yanit.getRole());
        verify(uyeDeposu).save(hedef);
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("demoteToMember: üye olmayan yapamaz")
    void uyeOlmayanIcinDusurmeReddedilir() {
        // Hazırla
        uyeDegilHazirla(KULLANICI_ID);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> uyeServisi.demoteToMember(TAKIM_ID, HEDEF_ID, KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).save(any());
        verify(uyeDeposu, never()).delete(any(TeamMember.class));
        verifyNoInteractions(bildirimServisi, gorevServisi);
    }

    @Test
    @DisplayName("demoteToMember: ADMIN yapamaz")
    void yoneticiIcinDusurmeReddedilir() {
        // Hazırla
        uyelikHazirla(KULLANICI_ID, "ADMIN");

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> uyeServisi.demoteToMember(TAKIM_ID, HEDEF_ID, KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).save(any());
        verify(uyeDeposu, never()).delete(any(TeamMember.class));
        verifyNoInteractions(bildirimServisi, gorevServisi);
    }

    @Test
    @DisplayName("demoteToMember: MEMBER yapamaz")
    void normalUyeIcinDusurmeReddedilir() {
        // Hazırla
        uyelikHazirla(KULLANICI_ID, "MEMBER");

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> uyeServisi.demoteToMember(TAKIM_ID, HEDEF_ID, KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).save(any());
        verify(uyeDeposu, never()).delete(any(TeamMember.class));
        verifyNoInteractions(bildirimServisi, gorevServisi);
    }

    @Test
    @DisplayName("demoteToMember: hedef takım üyesi değilse hata fırlatır")
    void hedefUyeDegilseDusurmeReddedilir() {
        // Hazırla
        uyelikHazirla(KULLANICI_ID, "OWNER");
        uyeDegilHazirla(HEDEF_ID);

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> uyeServisi.demoteToMember(TAKIM_ID, HEDEF_ID, KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).save(any());
        verify(uyeDeposu, never()).delete(any(TeamMember.class));
        verifyNoInteractions(bildirimServisi, gorevServisi);
    }

    @Test
    @DisplayName("demoteToMember: hedef OWNER ise reddedilir")
    void hedefOwnerDusurmeReddedilir() {
        // Hazırla
        uyelikHazirla(KULLANICI_ID, "OWNER");
        uyelikHazirla(HEDEF_ID, "OWNER");

        // Çalıştır
        assertThrows(ConflictException.class,
                () -> uyeServisi.demoteToMember(TAKIM_ID, HEDEF_ID, KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).save(any());
        verify(uyeDeposu, never()).delete(any(TeamMember.class));
        verifyNoInteractions(bildirimServisi, gorevServisi);
    }

    @Test
    @DisplayName("demoteToMember: hedef MEMBER ise reddedilir")
    void hedefMemberDusurmeReddedilir() {
        // Hazırla
        uyelikHazirla(KULLANICI_ID, "OWNER");
        uyelikHazirla(HEDEF_ID, "MEMBER");

        // Çalıştır
        assertThrows(ConflictException.class,
                () -> uyeServisi.demoteToMember(TAKIM_ID, HEDEF_ID, KULLANICI_ID));

        // Kontrol et
        verify(uyeDeposu, never()).save(any());
        verify(uyeDeposu, never()).delete(any(TeamMember.class));
        verifyNoInteractions(bildirimServisi, gorevServisi);
    }

    @Test
    @DisplayName("demoteToMember: OWNER, ADMIN üyeyi MEMBER yapar")
    void sahipDusurmeYapar() {
        // Hazırla
        uyelikHazirla(KULLANICI_ID, "OWNER");
        TeamMember hedef = uyelikHazirla(HEDEF_ID, "ADMIN");
        kayitHazirla();

        // Çalıştır
        TeamMemberResponse yanit = uyeServisi.demoteToMember(TAKIM_ID, HEDEF_ID, KULLANICI_ID);

        // Kontrol et
        assertEquals("MEMBER", hedef.getRole());
        assertEquals("MEMBER", yanit.getRole());
        verify(uyeDeposu).save(hedef);
        verifyNoInteractions(bildirimServisi);
    }


    @Test
    @DisplayName("addMember: bekleyen davet silinir ve davet bildirimi temizlenir")
    void dogrudanEklemeBekleyenDavetiSiler() {
        // Hazırla
        takimHazirla();
        uyelikHazirla(KULLANICI_ID, "OWNER");
        kullaniciHazirla();
        uyeDegilHazirla(HEDEF_ID);
        kayitHazirla();
        when(davetDeposu.deleteByTeamIdAndInvitedUserIdAndStatus(TAKIM_ID, HEDEF_ID, TeamInvitationStatus.PENDING))
                .thenReturn(1L);

        // Çalıştır
        uyeServisi.addMember(TAKIM_ID, new AddTeamMemberRequest(HEDEF_ID, "MEMBER"), KULLANICI_ID);

        // Kontrol et
        verify(davetDeposu).deleteByTeamIdAndInvitedUserIdAndStatus(TAKIM_ID, HEDEF_ID, TeamInvitationStatus.PENDING);
        verify(bildirimServisi).cleanupPendingInvitationNotification(HEDEF_ID, TAKIM_ID);
    }

    @Test
    @DisplayName("addMember: bekleyen davet yoksa bildirim temizliği yapılmaz")
    void bekleyenDavetYoksaBildirimTemizlenmez() {
        // Hazırla
        takimHazirla();
        uyelikHazirla(KULLANICI_ID, "OWNER");
        kullaniciHazirla();
        uyeDegilHazirla(HEDEF_ID);
        kayitHazirla();

        // Çalıştır
        uyeServisi.addMember(TAKIM_ID, new AddTeamMemberRequest(HEDEF_ID, "MEMBER"), KULLANICI_ID);

        // Kontrol et
        verify(bildirimServisi, never()).cleanupPendingInvitationNotification(HEDEF_ID, TAKIM_ID);
    }

    private User kullaniciOlustur(Long id) {
        User kullanici = new User();
        kullanici.setId(id);
        kullanici.setName("Ali");
        kullanici.setSurname("Kaya");
        kullanici.setUsername("alikaya");
        kullanici.setEmail("ali@ornek.com");
        return kullanici;
    }

    private Team takimOlustur() {
        Team takim = new Team();
        takim.setId(TAKIM_ID);
        takim.setName("Takım");
        return takim;
    }

    private TeamMember uyelik(Long kullaniciId, String rol) {
        return new TeamMember(kullaniciId + 100, kullaniciOlustur(kullaniciId), takimOlustur(), rol, null);
    }

    private TeamMember uyelikHazirla(Long kullaniciId, String rol) {
        TeamMember uyelik = uyelik(kullaniciId, rol);
        when(uyeDeposu.findByTeamIdAndUserId(TAKIM_ID, kullaniciId)).thenReturn(Optional.of(uyelik));
        return uyelik;
    }

    private void uyeDegilHazirla(Long kullaniciId) {
        when(uyeDeposu.findByTeamIdAndUserId(TAKIM_ID, kullaniciId)).thenReturn(Optional.empty());
    }

    private Team takimHazirla() {
        Team takim = takimOlustur();
        when(takimDeposu.findById(TAKIM_ID)).thenReturn(Optional.of(takim));
        return takim;
    }

    private User kullaniciHazirla() {
        User kullanici = kullaniciOlustur(HEDEF_ID);
        when(kullaniciDeposu.findById(HEDEF_ID)).thenReturn(Optional.of(kullanici));
        return kullanici;
    }

    private void kayitHazirla() {
        when(uyeDeposu.save(any(TeamMember.class))).thenAnswer(cagri -> cagri.getArgument(0));
    }
}
