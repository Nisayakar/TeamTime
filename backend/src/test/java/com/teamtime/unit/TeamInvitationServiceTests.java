package com.teamtime.unit;

import com.teamtime.dto.TeamInvitationResponse;
import com.teamtime.entity.NotificationType;
import com.teamtime.entity.Team;
import com.teamtime.entity.TeamInvitation;
import com.teamtime.entity.TeamInvitationStatus;
import com.teamtime.entity.TeamMember;
import com.teamtime.entity.User;
import com.teamtime.exception.ConflictException;
import com.teamtime.exception.ResourceNotFoundException;
import com.teamtime.repository.TeamInvitationRepository;
import com.teamtime.repository.TeamMemberRepository;
import com.teamtime.repository.TeamRepository;
import com.teamtime.repository.UserRepository;
import com.teamtime.service.InvitationRateLimiter;
import com.teamtime.service.NotificationService;
import com.teamtime.service.TeamInvitationService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.ArgumentCaptor;
import org.springframework.security.access.AccessDeniedException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TeamInvitationServiceTests {


    private static final Long KULLANICI_ID = 1L;
    private static final Long HEDEF_ID = 2L;
    private static final Long TAKIM_ID = 10L;
    private static final Long DAVET_ID = 50L;
    private static final String TURKCE_LOCALE = "turkceLocale";

    @Mock
    private TeamInvitationRepository davetDeposu;

    @Mock
    private TeamMemberRepository uyeDeposu;

    @Mock
    private UserRepository kullaniciDeposu;

    @Mock
    private NotificationService bildirimServisi;

    @Mock
    private TeamRepository takimDeposu;

    @Mock
    private InvitationRateLimiter hizSiniri;

    @InjectMocks
    private TeamInvitationService davetServisi;

    private Locale eskiLocale;

    @BeforeEach
    void turkceLocaleAyarla(TestInfo testBilgisi) {
        eskiLocale = Locale.getDefault();
        if (testBilgisi.getTags().contains(TURKCE_LOCALE)) {
            Locale.setDefault(new Locale("tr", "TR"));
        }
    }

    @AfterEach
    void localeGeriYukle() {
        Locale.setDefault(eskiLocale);
    }

    @Test
    @DisplayName("createInvitations: boş veya null listede hiçbir şey yapılmaz")
    void bosListedeDavetOlusmaz() {
        // Hazırla
        Team takim = takimOlustur();
        User davetEden = kullaniciOlustur(KULLANICI_ID);

        // Çalıştır
        davetServisi.createInvitations(takim, davetEden, null);
        davetServisi.createInvitations(takim, davetEden, List.of());

        // Kontrol et
        verifyNoInteractions(davetDeposu, uyeDeposu, kullaniciDeposu, bildirimServisi);
    }

    @Test
    @DisplayName("createInvitations: kendine davet oluşturulmaz")
    void kendineDavetOlusmaz() {
        // Hazırla
        Team takim = takimOlustur();
        User davetEden = kullaniciOlustur(KULLANICI_ID);

        // Çalıştır
        davetServisi.createInvitations(takim, davetEden, List.of(KULLANICI_ID));

        // Kontrol et
        verifyNoInteractions(davetDeposu, uyeDeposu, kullaniciDeposu, bildirimServisi);
    }

    @Test
    @DisplayName("createInvitations: olmayan kullanıcı atlanır")
    void olmayanKullaniciyaDavetOlusmaz() {
        // Hazırla
        Team takim = takimOlustur();
        User davetEden = kullaniciOlustur(KULLANICI_ID);
        when(kullaniciDeposu.findById(HEDEF_ID)).thenReturn(Optional.empty());

        // Çalıştır
        davetServisi.createInvitations(takim, davetEden, List.of(HEDEF_ID));

        // Kontrol et
        verify(davetDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("createInvitations: zaten üye olana davet oluşturulmaz")
    void zatenUyeOlanaDavetOlusmaz() {
        // Hazırla
        Team takim = takimOlustur();
        User davetEden = kullaniciOlustur(KULLANICI_ID);
        kullaniciHazirla(HEDEF_ID);
        uyelikHazirla(HEDEF_ID, "MEMBER");

        // Çalıştır
        davetServisi.createInvitations(takim, davetEden, List.of(HEDEF_ID));

        // Kontrol et
        verify(davetDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("createInvitations: bekleyen daveti olana tekrar davet oluşturulmaz")
    void bekleyenDavetVarkenYenisiOlusmaz() {
        // Hazırla
        Team takim = takimOlustur();
        User davetEden = kullaniciOlustur(KULLANICI_ID);
        kullaniciHazirla(HEDEF_ID);
        uyeDegilHazirla(HEDEF_ID);
        bekleyenDavetHazirla(true);

        // Çalıştır
        davetServisi.createInvitations(takim, davetEden, List.of(HEDEF_ID));

        // Kontrol et
        verify(davetDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("createInvitations: yinelenen kimlik için tek davet ve tek bildirim oluşur")
    void tekrarEdenKimlikTekDavetOlusturur() {
        // Hazırla
        Team takim = takimOlustur();
        User davetEden = kullaniciOlustur(KULLANICI_ID);
        User davetli = davetEdilebilirHazirla();

        // Çalıştır
        davetServisi.createInvitations(takim, davetEden, List.of(HEDEF_ID, HEDEF_ID));

        // Kontrol et
        TeamInvitation davet = kaydedilenDavet();
        assertSame(takim, davet.getTeam());
        assertSame(davetli, davet.getInvitedUser());
        assertSame(davetEden, davet.getInvitedBy());
        assertEquals(TeamInvitationStatus.PENDING, davet.getStatus());
        davetBildirimiKontrolEt(davetli);
    }

    @Test
    @DisplayName("inviteUser: takım bulunamazsa hata fırlatır")
    void olmayanTakimaDavetGonderilemez() {
        // Hazırla
        when(takimDeposu.findById(TAKIM_ID)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> davetServisi.inviteUser(TAKIM_ID, KULLANICI_ID, HEDEF_ID));

        // Kontrol et
        verify(davetDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("inviteUser: davet eden bulunamazsa hata fırlatır")
    void davetEdenBulunamazsaHataVerir() {
        // Hazırla
        takimHazirla();
        when(kullaniciDeposu.findById(KULLANICI_ID)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> davetServisi.inviteUser(TAKIM_ID, KULLANICI_ID, HEDEF_ID));

        // Kontrol et
        verify(davetDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("inviteUser: takım üyesi olmayan davet gönderemez")
    void uyeOlmayanDavetGonderemez() {
        // Hazırla
        Team takim = takimHazirla();
        kullaniciHazirla(KULLANICI_ID);
        uyeDegilHazirla(KULLANICI_ID);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> davetServisi.inviteUser(TAKIM_ID, KULLANICI_ID, HEDEF_ID));

        // Kontrol et
        verify(davetDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("inviteUser: MEMBER davet gönderemez")
    void normalUyeDavetGonderemez() {
        // Hazırla
        Team takim = takimHazirla();
        kullaniciHazirla(KULLANICI_ID);
        uyelikHazirla(KULLANICI_ID, "MEMBER");

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> davetServisi.inviteUser(TAKIM_ID, KULLANICI_ID, HEDEF_ID));

        // Kontrol et
        verify(davetDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("inviteUser: OWNER davet gönderir ve bildirim oluşur")
    void sahipDavetGonderir() {
        // Hazırla
        Team takim = takimHazirla();
        kullaniciHazirla(KULLANICI_ID);
        uyelikHazirla(KULLANICI_ID, "OWNER");
        User davetli = davetEdilebilirHazirla();

        // Çalıştır
        davetServisi.inviteUser(TAKIM_ID, KULLANICI_ID, HEDEF_ID);

        // Kontrol et
        assertSame(davetli, kaydedilenDavet().getInvitedUser());
        davetBildirimiKontrolEt(davetli);
    }

    @Test
    @DisplayName("inviteUser: ADMIN davet gönderir ve bildirim oluşur")
    void yoneticiDavetGonderir() {
        // Hazırla
        Team takim = takimHazirla();
        kullaniciHazirla(KULLANICI_ID);
        uyelikHazirla(KULLANICI_ID, "ADMIN");
        User davetli = davetEdilebilirHazirla();

        // Çalıştır
        davetServisi.inviteUser(TAKIM_ID, KULLANICI_ID, HEDEF_ID);

        // Kontrol et
        assertSame(davetli, kaydedilenDavet().getInvitedUser());
        davetBildirimiKontrolEt(davetli);
    }

    @Test
    @DisplayName("acceptInvitation: davet bulunamazsa hata fırlatır")
    void olmayanDavetIcinKabulHataVerir() {
        // Hazırla
        when(davetDeposu.findById(DAVET_ID)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> davetServisi.acceptInvitation(DAVET_ID, HEDEF_ID));

        // Kontrol et
        verify(davetDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
        verifyNoInteractions(uyeDeposu);
    }

    @Test
    @DisplayName("acceptInvitation: davet edilmeyen kişi yanıtlayamaz")
    void baskasininDavetiIcinKabulReddedilir() {
        // Hazırla
        davetHazirla(TeamInvitationStatus.PENDING);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> davetServisi.acceptInvitation(DAVET_ID, KULLANICI_ID));

        // Kontrol et
        verify(davetDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
        verifyNoInteractions(uyeDeposu);
    }

    @Test
    @DisplayName("acceptInvitation: ACCEPTED durumundaki davet tekrar yanıtlanamaz")
    void kabulEdilmisDavetIcinKabulReddedilir() {
        // Hazırla
        davetHazirla(TeamInvitationStatus.ACCEPTED);

        // Çalıştır
        assertThrows(ConflictException.class,
                () -> davetServisi.acceptInvitation(DAVET_ID, HEDEF_ID));

        // Kontrol et
        verify(davetDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
        verifyNoInteractions(uyeDeposu);
    }

    @Test
    @DisplayName("acceptInvitation: REJECTED durumundaki davet tekrar yanıtlanamaz")
    void reddedilmisDavetIcinKabulReddedilir() {
        // Hazırla
        davetHazirla(TeamInvitationStatus.REJECTED);

        // Çalıştır
        assertThrows(ConflictException.class,
                () -> davetServisi.acceptInvitation(DAVET_ID, HEDEF_ID));

        // Kontrol et
        verify(davetDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
        verifyNoInteractions(uyeDeposu);
    }

    @Test
    @DisplayName("acceptInvitation: davet edilen yanıtlar, takım sahibine bildirim gider")
    void davetEdilenKisiKabulEder() {
        // Hazırla
        TeamInvitation davet = davetHazirla(TeamInvitationStatus.PENDING);
        TeamMember sahip = uyelik(KULLANICI_ID, "OWNER");
        when(uyeDeposu.findFirstByTeamIdAndRole(TAKIM_ID, "OWNER")).thenReturn(Optional.of(sahip));

        // Çalıştır
        davetServisi.acceptInvitation(DAVET_ID, HEDEF_ID);

        // Kontrol et
        assertEquals(TeamInvitationStatus.ACCEPTED, davet.getStatus());
        assertNotNull(davet.getRespondedAt());
        verify(davetDeposu).save(davet);
        verify(bildirimServisi).notifyTeamInvitationAccepted(
                sahip.getUser(), davet.getInvitedUser(), davet.getTeam());
        ArgumentCaptor<TeamMember> yakalayici = ArgumentCaptor.forClass(TeamMember.class);
        verify(uyeDeposu).save(yakalayici.capture());
        assertEquals("MEMBER", yakalayici.getValue().getRole());
        assertSame(davet.getInvitedUser(), yakalayici.getValue().getUser());
        assertSame(davet.getTeam(), yakalayici.getValue().getTeam());
    }

    @Test
    @DisplayName("acceptInvitation: zaten üye olan için ikinci üyelik oluşmaz, davet kabul edilir")
    void zatenUyeOlanKabulEdinceIkinciUyelikOlusmaz() {
        // Hazırla
        TeamInvitation davet = davetHazirla(TeamInvitationStatus.PENDING);
        uyelikHazirla(HEDEF_ID, "MEMBER");
        TeamMember sahip = uyelik(KULLANICI_ID, "OWNER");
        when(uyeDeposu.findFirstByTeamIdAndRole(TAKIM_ID, "OWNER")).thenReturn(Optional.of(sahip));

        // Çalıştır
        davetServisi.acceptInvitation(DAVET_ID, HEDEF_ID);

        // Kontrol et
        assertEquals(TeamInvitationStatus.ACCEPTED, davet.getStatus());
        verify(davetDeposu).save(davet);
        verify(uyeDeposu, never()).save(any());
        verify(bildirimServisi).notifyTeamInvitationAccepted(
                sahip.getUser(), davet.getInvitedUser(), davet.getTeam());
    }

    @Test
    @DisplayName("acceptInvitation: takım sahibi bulunamazsa bildirim gönderilmez")
    void sahipYoksaKabulBildirimsizTamamlanir() {
        // Hazırla
        TeamInvitation davet = davetHazirla(TeamInvitationStatus.PENDING);

        // Çalıştır
        davetServisi.acceptInvitation(DAVET_ID, HEDEF_ID);

        // Kontrol et
        assertEquals(TeamInvitationStatus.ACCEPTED, davet.getStatus());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("rejectInvitation: davet bulunamazsa hata fırlatır")
    void olmayanDavetIcinRedHataVerir() {
        // Hazırla
        when(davetDeposu.findById(DAVET_ID)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> davetServisi.rejectInvitation(DAVET_ID, HEDEF_ID));

        // Kontrol et
        verify(davetDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
        verifyNoInteractions(uyeDeposu);
    }

    @Test
    @DisplayName("rejectInvitation: davet edilmeyen kişi yanıtlayamaz")
    void baskasininDavetiIcinRedReddedilir() {
        // Hazırla
        davetHazirla(TeamInvitationStatus.PENDING);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> davetServisi.rejectInvitation(DAVET_ID, KULLANICI_ID));

        // Kontrol et
        verify(davetDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
        verifyNoInteractions(uyeDeposu);
    }

    @Test
    @DisplayName("rejectInvitation: ACCEPTED durumundaki davet tekrar yanıtlanamaz")
    void kabulEdilmisDavetIcinRedReddedilir() {
        // Hazırla
        davetHazirla(TeamInvitationStatus.ACCEPTED);

        // Çalıştır
        assertThrows(ConflictException.class,
                () -> davetServisi.rejectInvitation(DAVET_ID, HEDEF_ID));

        // Kontrol et
        verify(davetDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
        verifyNoInteractions(uyeDeposu);
    }

    @Test
    @DisplayName("rejectInvitation: REJECTED durumundaki davet tekrar yanıtlanamaz")
    void reddedilmisDavetIcinRedReddedilir() {
        // Hazırla
        davetHazirla(TeamInvitationStatus.REJECTED);

        // Çalıştır
        assertThrows(ConflictException.class,
                () -> davetServisi.rejectInvitation(DAVET_ID, HEDEF_ID));

        // Kontrol et
        verify(davetDeposu, never()).save(any());
        verifyNoInteractions(bildirimServisi);
        verifyNoInteractions(uyeDeposu);
    }

    @Test
    @DisplayName("rejectInvitation: davet edilen yanıtlar, takım sahibine bildirim gider")
    void davetEdilenKisiRedEder() {
        // Hazırla
        TeamInvitation davet = davetHazirla(TeamInvitationStatus.PENDING);
        TeamMember sahip = uyelik(KULLANICI_ID, "OWNER");
        when(uyeDeposu.findFirstByTeamIdAndRole(TAKIM_ID, "OWNER")).thenReturn(Optional.of(sahip));

        // Çalıştır
        davetServisi.rejectInvitation(DAVET_ID, HEDEF_ID);

        // Kontrol et
        assertEquals(TeamInvitationStatus.REJECTED, davet.getStatus());
        assertNotNull(davet.getRespondedAt());
        verify(davetDeposu).save(davet);
        verify(bildirimServisi).notifyTeamInvitationRejected(
                sahip.getUser(), davet.getInvitedUser(), davet.getTeam());
        verify(uyeDeposu, never()).save(any());
    }

    @Test
    @DisplayName("rejectInvitation: takım sahibi bulunamazsa bildirim gönderilmez")
    void sahipYoksaRedBildirimsizTamamlanir() {
        // Hazırla
        TeamInvitation davet = davetHazirla(TeamInvitationStatus.PENDING);

        // Çalıştır
        davetServisi.rejectInvitation(DAVET_ID, HEDEF_ID);

        // Kontrol et
        assertEquals(TeamInvitationStatus.REJECTED, davet.getStatus());
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("getPendingInvitations: kullanıcının bekleyen davetleri döner")
    void bekleyenDavetlerimListelenir() {
        // Hazırla
        when(davetDeposu.findByInvitedUserIdAndStatus(HEDEF_ID, TeamInvitationStatus.PENDING))
                .thenReturn(List.of(davetOlustur(TeamInvitationStatus.PENDING), davetOlustur(TeamInvitationStatus.PENDING)));

        // Çalıştır
        List<TeamInvitationResponse> yanitlar = davetServisi.getPendingInvitations(HEDEF_ID);

        // Kontrol et
        assertEquals(2, yanitlar.size());
        assertEquals("Takım", yanitlar.get(0).getTeamName());
        assertEquals("Ali Kaya", yanitlar.get(0).getInviterName());
        assertEquals("alikaya", yanitlar.get(0).getInvitedUsername());
    }

    @Test
    @DisplayName("revokeInvitation: davet bulunamazsa hata fırlatır")
    void olmayanDavetGeriCekilemez() {
        // Hazırla
        when(davetDeposu.findById(DAVET_ID)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> davetServisi.revokeInvitation(DAVET_ID, KULLANICI_ID));

        // Kontrol et
        verify(davetDeposu, never()).delete(any(TeamInvitation.class));
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("revokeInvitation: yanıtlanmış davet geri çekilemez")
    void yanitlanmisDavetGeriCekilemez() {
        // Hazırla
        davetHazirla(TeamInvitationStatus.ACCEPTED);

        // Çalıştır
        assertThrows(ConflictException.class,
                () -> davetServisi.revokeInvitation(DAVET_ID, KULLANICI_ID));

        // Kontrol et
        verify(davetDeposu, never()).delete(any(TeamInvitation.class));
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("revokeInvitation: üye olmayan geri çekemez")
    void uyeOlmayanDavetGeriCekemez() {
        // Hazırla
        davetHazirla(TeamInvitationStatus.PENDING);
        uyeDegilHazirla(KULLANICI_ID);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> davetServisi.revokeInvitation(DAVET_ID, KULLANICI_ID));

        // Kontrol et
        verify(davetDeposu, never()).delete(any(TeamInvitation.class));
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("revokeInvitation: MEMBER geri çekemez")
    void normalUyeDavetGeriCekemez() {
        // Hazırla
        davetHazirla(TeamInvitationStatus.PENDING);
        uyelikHazirla(KULLANICI_ID, "MEMBER");

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> davetServisi.revokeInvitation(DAVET_ID, KULLANICI_ID));

        // Kontrol et
        verify(davetDeposu, never()).delete(any(TeamInvitation.class));
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("revokeInvitation: rolü boş olan üye geri çekemez")
    void rolsuzUyeDavetGeriCekemez() {
        // Hazırla
        davetHazirla(TeamInvitationStatus.PENDING);
        uyelikHazirla(KULLANICI_ID, null);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> davetServisi.revokeInvitation(DAVET_ID, KULLANICI_ID));

        // Kontrol et
        verify(davetDeposu, never()).delete(any(TeamInvitation.class));
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("revokeInvitation: davet edilen (henüz üye değil) geri çekemez")
    void davetEdilenKisiDavetiGeriCekemez() {
        // Hazırla
        davetHazirla(TeamInvitationStatus.PENDING);
        uyeDegilHazirla(HEDEF_ID);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> davetServisi.revokeInvitation(DAVET_ID, HEDEF_ID));

        // Kontrol et
        verify(davetDeposu, never()).delete(any(TeamInvitation.class));
        verifyNoInteractions(bildirimServisi);
    }

    @Test
    @DisplayName("revokeInvitation: OWNER daveti siler ve bildirimi temizler")
    void sahipDavetiGeriCeker() {
        // Hazırla
        TeamInvitation davet = davetHazirla(TeamInvitationStatus.PENDING);
        uyelikHazirla(KULLANICI_ID, "OWNER");

        // Çalıştır
        davetServisi.revokeInvitation(DAVET_ID, KULLANICI_ID);

        // Kontrol et
        verify(davetDeposu).delete(davet);
        verify(bildirimServisi).cleanupPendingInvitationNotification(HEDEF_ID, TAKIM_ID);
    }

    @Test
    @DisplayName("revokeInvitation: ADMIN daveti siler ve bildirimi temizler")
    void yoneticiDavetiGeriCeker() {
        // Hazırla
        TeamInvitation davet = davetHazirla(TeamInvitationStatus.PENDING);
        uyelikHazirla(KULLANICI_ID, "ADMIN");

        // Çalıştır
        davetServisi.revokeInvitation(DAVET_ID, KULLANICI_ID);

        // Kontrol et
        verify(davetDeposu).delete(davet);
        verify(bildirimServisi).cleanupPendingInvitationNotification(HEDEF_ID, TAKIM_ID);
    }

    @Test
    @DisplayName("getTeamPendingInvitations: takım bulunamazsa hata fırlatır")
    void olmayanTakiminDavetleriGorulemez() {
        // Hazırla
        when(takimDeposu.existsById(TAKIM_ID)).thenReturn(false);

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> davetServisi.getTeamPendingInvitations(TAKIM_ID, KULLANICI_ID));

        // Kontrol et
        verifyNoInteractions(davetDeposu);
    }

    @Test
    @DisplayName("getTeamPendingInvitations: üye olmayan göremez")
    void uyeOlmayanTakimDavetleriniGoremez() {
        // Hazırla
        when(takimDeposu.existsById(TAKIM_ID)).thenReturn(true);
        uyeDegilHazirla(KULLANICI_ID);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> davetServisi.getTeamPendingInvitations(TAKIM_ID, KULLANICI_ID));

        // Kontrol et
        verifyNoInteractions(davetDeposu);
    }

    @Test
    @DisplayName("getTeamPendingInvitations: MEMBER göremez")
    void normalUyeTakimDavetleriniGoremez() {
        // Hazırla
        when(takimDeposu.existsById(TAKIM_ID)).thenReturn(true);
        uyelikHazirla(KULLANICI_ID, "MEMBER");

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> davetServisi.getTeamPendingInvitations(TAKIM_ID, KULLANICI_ID));

        // Kontrol et
        verifyNoInteractions(davetDeposu);
    }

    @Test
    @DisplayName("getTeamPendingInvitations: rolü boş olan üye göremez")
    void rolsuzUyeTakimDavetleriniGoremez() {
        // Hazırla
        when(takimDeposu.existsById(TAKIM_ID)).thenReturn(true);
        uyelikHazirla(KULLANICI_ID, null);

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> davetServisi.getTeamPendingInvitations(TAKIM_ID, KULLANICI_ID));

        // Kontrol et
        verifyNoInteractions(davetDeposu);
    }

    @Test
    @DisplayName("getTeamPendingInvitations: OWNER bekleyen davetleri görür")
    void sahipTakimDavetleriniGorur() {
        // Hazırla
        when(takimDeposu.existsById(TAKIM_ID)).thenReturn(true);
        uyelikHazirla(KULLANICI_ID, "OWNER");
        when(davetDeposu.findByTeamIdAndStatus(TAKIM_ID, TeamInvitationStatus.PENDING))
                .thenReturn(List.of(davetOlustur(TeamInvitationStatus.PENDING)));

        // Çalıştır
        List<TeamInvitationResponse> yanitlar = davetServisi.getTeamPendingInvitations(TAKIM_ID, KULLANICI_ID);

        // Kontrol et
        assertEquals(1, yanitlar.size());
        assertEquals("Ali Kaya", yanitlar.get(0).getInvitedUserFullName());
    }

    @Test
    @DisplayName("getTeamPendingInvitations: ADMIN bekleyen davetleri görür")
    void yoneticiTakimDavetleriniGorur() {
        // Hazırla
        when(takimDeposu.existsById(TAKIM_ID)).thenReturn(true);
        uyelikHazirla(KULLANICI_ID, "ADMIN");
        when(davetDeposu.findByTeamIdAndStatus(TAKIM_ID, TeamInvitationStatus.PENDING))
                .thenReturn(List.of(davetOlustur(TeamInvitationStatus.PENDING)));

        // Çalıştır
        List<TeamInvitationResponse> yanitlar = davetServisi.getTeamPendingInvitations(TAKIM_ID, KULLANICI_ID);

        // Kontrol et
        assertEquals(1, yanitlar.size());
        assertEquals("Ali Kaya", yanitlar.get(0).getInvitedUserFullName());
    }


    @Test
    @Tag(TURKCE_LOCALE)
    @DisplayName("revokeInvitation: Türkçe locale'de rolü küçük harfli admin olan üye daveti geri çeker")
    void kucukHarfliYoneticiDavetiGeriCeker() {
        // Hazırla
        TeamInvitation davet = davetHazirla(TeamInvitationStatus.PENDING);
        uyelikHazirla(KULLANICI_ID, "admin");

        // Çalıştır
        davetServisi.revokeInvitation(DAVET_ID, KULLANICI_ID);

        // Kontrol et
        verify(davetDeposu).delete(davet);
        verify(bildirimServisi).cleanupPendingInvitationNotification(HEDEF_ID, TAKIM_ID);
    }

    @Test
    @Tag(TURKCE_LOCALE)
    @DisplayName("getTeamPendingInvitations: Türkçe locale'de rolü küçük harfli admin olan üye davetleri görür")
    void kucukHarfliYoneticiTakimDavetleriniGorur() {
        // Hazırla
        when(takimDeposu.existsById(TAKIM_ID)).thenReturn(true);
        uyelikHazirla(KULLANICI_ID, "admin");
        when(davetDeposu.findByTeamIdAndStatus(TAKIM_ID, TeamInvitationStatus.PENDING))
                .thenReturn(List.of(davetOlustur(TeamInvitationStatus.PENDING)));

        // Çalıştır
        List<TeamInvitationResponse> yanitlar = davetServisi.getTeamPendingInvitations(TAKIM_ID, KULLANICI_ID);

        // Kontrol et
        assertEquals(1, yanitlar.size());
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

    private User kullaniciHazirla(Long id) {
        User kullanici = kullaniciOlustur(id);
        when(kullaniciDeposu.findById(id)).thenReturn(Optional.of(kullanici));
        return kullanici;
    }

    private void bekleyenDavetHazirla(boolean varMi) {
        when(davetDeposu.existsByTeamIdAndInvitedUserIdAndStatus(TAKIM_ID, HEDEF_ID, TeamInvitationStatus.PENDING))
                .thenReturn(varMi);
    }

    private User davetEdilebilirHazirla() {
        User davetli = kullaniciHazirla(HEDEF_ID);
        uyeDegilHazirla(HEDEF_ID);
        bekleyenDavetHazirla(false);
        return davetli;
    }

    private TeamInvitation kaydedilenDavet() {
        ArgumentCaptor<TeamInvitation> yakalayici = ArgumentCaptor.forClass(TeamInvitation.class);
        verify(davetDeposu).save(yakalayici.capture());
        return yakalayici.getValue();
    }

    private void davetBildirimiKontrolEt(User davetli) {
        verify(bildirimServisi).createNotification(
                davetli,
                "Takım daveti",
                "Ali Kaya, sizi Takım takımına davet etti.",
                NotificationType.TEAM_INVITATION,
                TAKIM_ID,
                "TEAM");
    }

    private TeamInvitation davetOlustur(TeamInvitationStatus durum) {
        TeamInvitation davet = new TeamInvitation();
        davet.setId(DAVET_ID);
        davet.setTeam(takimOlustur());
        davet.setInvitedBy(kullaniciOlustur(KULLANICI_ID));
        davet.setInvitedUser(kullaniciOlustur(HEDEF_ID));
        davet.setStatus(durum);
        return davet;
    }

    private TeamInvitation davetHazirla(TeamInvitationStatus durum) {
        TeamInvitation davet = davetOlustur(durum);
        when(davetDeposu.findById(DAVET_ID)).thenReturn(Optional.of(davet));
        return davet;
    }
}
