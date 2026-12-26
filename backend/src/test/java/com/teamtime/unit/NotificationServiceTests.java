package com.teamtime.unit;

import com.teamtime.dto.NotificationPageResponse;
import com.teamtime.dto.NotificationResponse;
import com.teamtime.entity.Notification;
import com.teamtime.entity.NotificationType;
import com.teamtime.entity.Team;
import com.teamtime.entity.TeamMember;
import com.teamtime.entity.User;
import com.teamtime.event.NotificationEvent;
import com.teamtime.exception.ResourceNotFoundException;
import com.teamtime.repository.NotificationRepository;
import com.teamtime.repository.TaskRepository;
import com.teamtime.repository.TeamMemberRepository;
import com.teamtime.repository.UserRepository;
import com.teamtime.service.NotificationService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTests {

    private static final Long KULLANICI_ID = 1L;
    private static final Long HEDEF_ID = 2L;
    private static final Long UCUNCU_ID = 3L;
    private static final Long TAKIM_ID = 10L;
    private static final Long GOREV_ID = 20L;
    private static final Long PROJE_ID = 30L;
    private static final Long BILDIRIM_ID = 40L;
    private static final String TURKCE_LOCALE = "turkceLocale";

    @Mock
    private NotificationRepository bildirimDeposu;

    @Mock
    private UserRepository kullaniciDeposu;

    @Mock
    private TeamMemberRepository uyeDeposu;

    @Mock
    private TaskRepository gorevDeposu;

    @Mock
    private ApplicationEventPublisher olayYayinlayici;

    @InjectMocks
    private NotificationService bildirimServisi;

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

    // ---------------- createNotification ----------------

    @Test
    @DisplayName("createNotification: tüm alanlar kaydedilir ve olay yayınlanır")
    void bildirimKaydedilirVeOlayYayinlanir() {
        // Hazırla
        User alici = kullaniciOlustur(HEDEF_ID);
        kaydetmeyiHazirla();

        // Çalıştır
        Notification sonuc = bildirimServisi.createNotification(
                alici, "Baslik", "Mesaj", NotificationType.DUE_SOON, GOREV_ID, "TASK");

        // Kontrol et
        Notification kaydedilen = tekKayit();
        assertSame(kaydedilen, sonuc);
        bildirimiKontrolEt(kaydedilen, alici, "Baslik", "Mesaj", NotificationType.DUE_SOON, GOREV_ID, "TASK");
        assertFalse(kaydedilen.isRead());

        ArgumentCaptor<NotificationEvent> olay = ArgumentCaptor.forClass(NotificationEvent.class);
        verify(olayYayinlayici).publishEvent(olay.capture());
        assertSame(sonuc, olay.getValue().getNotification());
        assertSame(bildirimServisi, olay.getValue().getSource());
    }

    // ---------------- takım üyeliği ----------------

    @ParameterizedTest
    @CsvSource(value = {
            "OWNER,Sahip",
            "' admin ',Yönetici",
            "MEMBER,Üye",
            "Misafir,Misafir",
            "NULL,Üye"
    }, nullValues = "NULL")
    @Tag(TURKCE_LOCALE)
    @DisplayName("notifyTeamMemberAdded: eklenen üyeye rol etiketiyle bildirim kaydedilir")
    void uyeEklenmeBildirimiRolEtiketiIcerir(String rol, String etiket) {
        // Hazırla
        User alici = kullaniciOlustur(HEDEF_ID);
        kaydetmeyiHazirla();

        // Çalıştır
        bildirimServisi.notifyTeamMemberAdded(alici, takimOlustur(), rol);

        // Kontrol et
        bildirimiKontrolEt(tekKayit(), alici, "Takıma Eklendiniz",
                "Alfa takımına " + etiket + " rolüyle eklendiniz.",
                NotificationType.TEAM_MEMBER_ADDED, TAKIM_ID, "TEAM");
    }

    @Test
    @DisplayName("notifyTeamMemberRemoved: çıkarılan üyeye bildirim kaydedilir")
    void uyeCikarilmaBildirimiKaydedilir() {
        // Hazırla
        User alici = kullaniciOlustur(HEDEF_ID);
        kaydetmeyiHazirla();

        // Çalıştır
        bildirimServisi.notifyTeamMemberRemoved(alici, takimOlustur());

        // Kontrol et
        bildirimiKontrolEt(tekKayit(), alici, "Takımdan Çıkarıldınız", "Alfa takımından çıkarıldınız.",
                NotificationType.TEAM_MEMBER_REMOVED, TAKIM_ID, "TEAM");
    }

    // ---------------- proje ve görev oluşturma ----------------

    @Test
    @DisplayName("notifyTeamProjectCreated: oluşturan hariç tüm üyelere bildirim gider")
    void projeBildirimiOlusturanHaricUyelereGider() {
        // Hazırla
        TeamMember olusturan = uyeOlustur(KULLANICI_ID, "OWNER");
        TeamMember uye = uyeOlustur(HEDEF_ID, "MEMBER");
        TeamMember yonetici = uyeOlustur(UCUNCU_ID, "ADMIN");
        when(uyeDeposu.findByTeamId(TAKIM_ID)).thenReturn(List.of(olusturan, uye, yonetici));
        kaydetmeyiHazirla();

        // Çalıştır
        bildirimServisi.notifyTeamProjectCreated(takimOlustur(), PROJE_ID, "Beta", KULLANICI_ID);

        // Kontrol et
        List<Notification> kayitlar = kayitlar(2);
        bildirimiKontrolEt(kayitlar.get(0), uye.getUser(), "Yeni takım projesi oluşturuldu",
                "Alfa takımında Beta projesi oluşturuldu.",
                NotificationType.TEAM_PROJECT_CREATED, PROJE_ID, "PROJECT");
        assertSame(yonetici.getUser(), kayitlar.get(1).getRecipient());
    }

    @Test
    @DisplayName("notifyTeamProjectCreated: tek üye oluşturan ise bildirim kaydedilmez")
    void projeBildirimiYalnizOlusturanVarsaGitmez() {
        // Hazırla
        TeamMember olusturan = uyeOlustur(KULLANICI_ID, "OWNER");
        when(uyeDeposu.findByTeamId(TAKIM_ID)).thenReturn(List.of(olusturan));

        // Çalıştır
        bildirimServisi.notifyTeamProjectCreated(takimOlustur(), PROJE_ID, "Beta", KULLANICI_ID);

        // Kontrol et
        verifyNoInteractions(bildirimDeposu, olayYayinlayici);
    }

    @Test
    @DisplayName("notifyTeamTaskCreated: oluşturan hariç üyelere bildirim gider")
    void gorevOlusturmaBildirimiOlusturanHaricUyelereGider() {
        // Hazırla
        TeamMember olusturan = uyeOlustur(KULLANICI_ID, "OWNER");
        TeamMember uye = uyeOlustur(HEDEF_ID, "MEMBER");
        when(uyeDeposu.findByTeamId(TAKIM_ID)).thenReturn(List.of(olusturan, uye));
        kaydetmeyiHazirla();

        // Çalıştır
        bildirimServisi.notifyTeamTaskCreated(takimOlustur(), GOREV_ID, "Rapor", KULLANICI_ID);

        // Kontrol et
        bildirimiKontrolEt(tekKayit(), uye.getUser(), "Yeni takım görevi oluşturuldu",
                "Alfa takımında Rapor görevi oluşturuldu.",
                NotificationType.TEAM_TASK_CREATED, GOREV_ID, "TASK");
    }

    @Test
    @DisplayName("notifyTaskAssigned: atanan kullanıcıya bildirim kaydedilir")
    void gorevAtamaBildirimiAtananaGider() {
        // Hazırla
        User alici = kullaniciOlustur(HEDEF_ID);
        kaydetmeyiHazirla();

        // Çalıştır
        bildirimServisi.notifyTaskAssigned(alici, takimOlustur(), GOREV_ID, "Rapor");

        // Kontrol et
        bildirimiKontrolEt(tekKayit(), alici, "Yeni Görev: Rapor", "Alfa takımında size bir görev atandı.",
                NotificationType.TASK_ASSIGNED, GOREV_ID, "TASK");
    }

    // ---------------- atama yanıtı ----------------

    @Test
    @Tag(TURKCE_LOCALE)
    @DisplayName("notifyTaskAssignmentAccepted: yalnızca yanıtlayan dışındaki sahip ve yöneticilere gider")
    void kabulBildirimiYalnizYoneticilereGider() {
        // Hazırla
        TeamMember yanitlayan = uyeOlustur(KULLANICI_ID, "ADMIN");
        TeamMember sahip = uyeOlustur(HEDEF_ID, " owner ");
        TeamMember yonetici = uyeOlustur(UCUNCU_ID, "ADMIN");
        TeamMember uye = uyeOlustur(4L, "MEMBER");
        TeamMember rolsuz = uyeOlustur(5L, null);
        when(uyeDeposu.findByTeamId(TAKIM_ID)).thenReturn(List.of(yanitlayan, sahip, yonetici, uye, rolsuz));
        kaydetmeyiHazirla();

        // Çalıştır
        bildirimServisi.notifyTaskAssignmentAccepted(takimOlustur(), GOREV_ID, "Rapor", "Ali Veli", KULLANICI_ID);

        // Kontrol et
        List<Notification> kayitlar = kayitlar(2);
        bildirimiKontrolEt(kayitlar.get(0), sahip.getUser(), "Görev kabul edildi",
                "Ali Veli, Rapor görevini kabul etti.",
                NotificationType.TASK_ASSIGNMENT_ACCEPTED, GOREV_ID, "TASK");
        assertSame(yonetici.getUser(), kayitlar.get(1).getRecipient());
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL", "''", "'   '"}, nullValues = "NULL")
    @DisplayName("notifyTaskAssignmentRejected: mazeret yoksa mesaja mazeret eklenmez")
    void redBildirimiMazeretsizOlur(String mazeret) {
        // Hazırla
        TeamMember sahip = uyeOlustur(HEDEF_ID, "OWNER");
        when(uyeDeposu.findByTeamId(TAKIM_ID)).thenReturn(List.of(sahip));
        kaydetmeyiHazirla();

        // Çalıştır
        bildirimServisi.notifyTaskAssignmentRejected(
                takimOlustur(), GOREV_ID, "Rapor", "Ali Veli", mazeret, KULLANICI_ID);

        // Kontrol et
        bildirimiKontrolEt(tekKayit(), sahip.getUser(), "Görev reddedildi",
                "Ali Veli, Rapor görevini reddetti.",
                NotificationType.TASK_ASSIGNMENT_REJECTED, GOREV_ID, "TASK");
    }

    @ParameterizedTest
    @ValueSource(ints = {5, 100})
    @DisplayName("notifyTaskAssignmentRejected: 100 karaktere kadar mazeret aynen eklenir")
    void redBildirimiKisaMazeretiAynenEkler(int uzunluk) {
        // Hazırla
        String mazeret = "a".repeat(uzunluk);
        when(uyeDeposu.findByTeamId(TAKIM_ID)).thenReturn(List.of(uyeOlustur(HEDEF_ID, "OWNER")));
        kaydetmeyiHazirla();

        // Çalıştır
        bildirimServisi.notifyTaskAssignmentRejected(
                takimOlustur(), GOREV_ID, "Rapor", "Ali Veli", mazeret, KULLANICI_ID);

        // Kontrol et
        assertEquals("Ali Veli, Rapor görevini reddetti. Mazeret: " + mazeret, tekKayit().getMessage());
    }

    @Test
    @DisplayName("notifyTaskAssignmentRejected: 100 karakteri aşan mazeret kısaltılır")
    void redBildirimiUzunMazeretiKisaltir() {
        // Hazırla
        when(uyeDeposu.findByTeamId(TAKIM_ID)).thenReturn(List.of(uyeOlustur(HEDEF_ID, "OWNER")));
        kaydetmeyiHazirla();

        // Çalıştır
        bildirimServisi.notifyTaskAssignmentRejected(
                takimOlustur(), GOREV_ID, "Rapor", "Ali Veli", "a".repeat(101), KULLANICI_ID);

        // Kontrol et
        assertEquals("Ali Veli, Rapor görevini reddetti. Mazeret: " + "a".repeat(97) + "...",
                tekKayit().getMessage());
    }

    @Test
    @DisplayName("notifyTaskAssignmentRejected: yanıtlayan tek yönetici ise kendisine bildirim gitmez")
    void redBildirimiYanitlayanaGitmez() {
        // Hazırla
        when(uyeDeposu.findByTeamId(TAKIM_ID)).thenReturn(List.of(uyeOlustur(KULLANICI_ID, "OWNER")));

        // Çalıştır
        bildirimServisi.notifyTaskAssignmentRejected(
                takimOlustur(), GOREV_ID, "Rapor", "Ali Veli", null, KULLANICI_ID);

        // Kontrol et
        verifyNoInteractions(bildirimDeposu, olayYayinlayici);
    }

    @Test
    @Tag(TURKCE_LOCALE)
    @DisplayName("notifyTaskAssignment: Türkçe locale'de rolü küçük harfli admin olan yönetici kabul ve red bildirimi alır")
    void kucukHarfliYoneticiKabulVeRedBildirimiAlir() {
        // Hazırla
        TeamMember yonetici = uyeOlustur(HEDEF_ID, "admin");
        when(uyeDeposu.findByTeamId(TAKIM_ID)).thenReturn(List.of(yonetici));
        kaydetmeyiHazirla();

        // Çalıştır
        bildirimServisi.notifyTaskAssignmentAccepted(takimOlustur(), GOREV_ID, "Rapor", "Ali Veli", KULLANICI_ID);
        bildirimServisi.notifyTaskAssignmentRejected(
                takimOlustur(), GOREV_ID, "Rapor", "Ali Veli", null, KULLANICI_ID);

        // Kontrol et
        List<Notification> kayitlar = kayitlar(2);
        assertSame(yonetici.getUser(), kayitlar.get(0).getRecipient());
        assertEquals(NotificationType.TASK_ASSIGNMENT_ACCEPTED, kayitlar.get(0).getType());
        assertSame(yonetici.getUser(), kayitlar.get(1).getRecipient());
        assertEquals(NotificationType.TASK_ASSIGNMENT_REJECTED, kayitlar.get(1).getType());
    }

    // ---------------- hatırlatmalar ----------------

    @Test
    @DisplayName("notifyTaskDueSoon: atanan kullanıcıya yaklaşan tarih bildirimi kaydedilir")
    void yaklasanTarihBildirimiKaydedilir() {
        // Hazırla
        User alici = kullaniciOlustur(HEDEF_ID);
        kaydetmeyiHazirla();

        // Çalıştır
        bildirimServisi.notifyTaskDueSoon(alici, GOREV_ID, "Rapor");

        // Kontrol et
        bildirimiKontrolEt(tekKayit(), alici, "Görev Bitiş Tarihi Yaklaşıyor",
                "'Rapor' görevinin bitiş tarihine 24 saatten az kaldı.",
                NotificationType.DUE_SOON, GOREV_ID, "TASK");
    }

    @Test
    @DisplayName("notifyTaskOverdue: atanan kullanıcıya gecikme bildirimi kaydedilir")
    void gecikmeBildirimiKaydedilir() {
        // Hazırla
        User alici = kullaniciOlustur(HEDEF_ID);
        kaydetmeyiHazirla();

        // Çalıştır
        bildirimServisi.notifyTaskOverdue(alici, GOREV_ID, "Rapor");

        // Kontrol et
        bildirimiKontrolEt(tekKayit(), alici, "Görev Gecikti", "'Rapor' görevinin bitiş tarihi geçti.",
                NotificationType.OVERDUE, GOREV_ID, "TASK");
    }

    // ---------------- davet yanıtları ----------------

    @Test
    @DisplayName("notifyTeamInvitationAccepted: takım sahibine kabul bildirimi kaydedilir")
    void davetKabulBildirimiSahibeGider() {
        // Hazırla
        User sahip = kullaniciOlustur(KULLANICI_ID);
        User davetli = kullaniciOlustur(HEDEF_ID);
        kaydetmeyiHazirla();

        // Çalıştır
        bildirimServisi.notifyTeamInvitationAccepted(sahip, davetli, takimOlustur());

        // Kontrol et
        Notification kaydedilen = tekKayit();
        bildirimiKontrolEt(kaydedilen, sahip, "Takım daveti kabul edildi",
                "Ad2 Soyad2 (@kullanici2), Alfa takımına katılma davetinizi kabul etti.",
                NotificationType.TEAM_INVITATION_ACCEPTED, TAKIM_ID, "TEAM");
        assertFalse(kaydedilen.isRead());
        verify(olayYayinlayici).publishEvent(any(NotificationEvent.class));
    }

    @Test
    @DisplayName("notifyTeamInvitationAccepted: sahip kendi daveti için bildirim almaz")
    void davetKabulBildirimiKendineGitmez() {
        // Hazırla
        User sahip = kullaniciOlustur(KULLANICI_ID);

        // Çalıştır
        bildirimServisi.notifyTeamInvitationAccepted(sahip, kullaniciOlustur(KULLANICI_ID), takimOlustur());

        // Kontrol et
        verifyNoInteractions(bildirimDeposu, olayYayinlayici);
    }

    @Test
    @DisplayName("notifyTeamInvitationRejected: takım sahibine red bildirimi kaydedilir")
    void davetRedBildirimiSahibeGider() {
        // Hazırla
        User sahip = kullaniciOlustur(KULLANICI_ID);
        User davetli = kullaniciOlustur(HEDEF_ID);
        kaydetmeyiHazirla();

        // Çalıştır
        bildirimServisi.notifyTeamInvitationRejected(sahip, davetli, takimOlustur());

        // Kontrol et
        Notification kaydedilen = tekKayit();
        bildirimiKontrolEt(kaydedilen, sahip, "Takım daveti reddedildi",
                "Ad2 Soyad2 (@kullanici2), Alfa takımına katılma davetinizi reddetti.",
                NotificationType.TEAM_INVITATION_REJECTED, TAKIM_ID, "TEAM");
        assertFalse(kaydedilen.isRead());
        verify(olayYayinlayici).publishEvent(any(NotificationEvent.class));
    }

    @Test
    @DisplayName("notifyTeamInvitationRejected: sahip kendi daveti için bildirim almaz")
    void davetRedBildirimiKendineGitmez() {
        // Hazırla
        User sahip = kullaniciOlustur(KULLANICI_ID);

        // Çalıştır
        bildirimServisi.notifyTeamInvitationRejected(sahip, kullaniciOlustur(KULLANICI_ID), takimOlustur());

        // Kontrol et
        verifyNoInteractions(bildirimDeposu, olayYayinlayici);
    }

    @Test
    @DisplayName("cleanupPendingInvitationNotification: yalnızca bekleyen davet bildirimi silinir")
    void bekleyenDavetBildirimiTemizlenir() {
        // Hazırla
        Long aliciId = HEDEF_ID;

        // Çalıştır
        bildirimServisi.cleanupPendingInvitationNotification(aliciId, TAKIM_ID);

        // Kontrol et
        verify(bildirimDeposu).deleteByRecipientAndTypeAndRelatedEntityId(
                aliciId, NotificationType.TEAM_INVITATION, TAKIM_ID);
    }

    // ---------------- listeleme ----------------

    @Test
    @DisplayName("getCurrentUserNotifications: sayfa bilgileri ve görev hedef yolları döner")
    void bildirimlerSayfaliDoner() {
        // Hazırla
        Notification gorev = bildirimOlustur(1L, NotificationType.TASK_ASSIGNED, GOREV_ID, "TASK");
        Notification ayniGorev = bildirimOlustur(2L, NotificationType.DUE_SOON, GOREV_ID, "TASK");
        Notification projesiz = bildirimOlustur(3L, NotificationType.OVERDUE, 21L, "TASK");
        Notification kimliksiz = bildirimOlustur(4L, NotificationType.OVERDUE, null, "TASK");
        Notification takim = bildirimOlustur(5L, NotificationType.TEAM_MEMBER_ADDED, TAKIM_ID, "TEAM");
        kullaniciVar();
        when(bildirimDeposu.findByRecipientIdOrderByCreatedAtDesc(KULLANICI_ID, PageRequest.of(1, 5)))
                .thenReturn(new PageImpl<>(
                        List.of(gorev, ayniGorev, projesiz, kimliksiz, takim), PageRequest.of(1, 5), 10));
        when(gorevDeposu.findProjectIdsByTaskIds(List.of(GOREV_ID, 21L)))
                .thenReturn(List.<Object[]>of(new Object[]{GOREV_ID, PROJE_ID}));

        // Çalıştır
        NotificationPageResponse sonuc = bildirimServisi.getCurrentUserNotifications(KULLANICI_ID, 1, 5);

        // Kontrol et
        assertEquals(1, sonuc.getPage());
        assertEquals(5, sonuc.getSize());
        assertEquals(10, sonuc.getTotalElements());
        assertEquals(2, sonuc.getTotalPages());
        assertTrue(sonuc.isLast());

        List<NotificationResponse> icerik = sonuc.getContent();
        assertEquals(5, icerik.size());
        NotificationResponse ilk = icerik.get(0);
        assertEquals(1L, ilk.getId());
        assertEquals("Baslik", ilk.getTitle());
        assertEquals("Mesaj", ilk.getMessage());
        assertEquals(NotificationType.TASK_ASSIGNED, ilk.getType());
        assertFalse(ilk.isRead());
        assertEquals(gorev.getCreatedAt(), ilk.getCreatedAt());
        assertEquals(GOREV_ID, ilk.getRelatedEntityId());
        assertEquals("TASK", ilk.getRelatedEntityType());
        assertEquals("/project/30", ilk.getTargetPath());
        assertEquals("/project/30", icerik.get(1).getTargetPath());
        assertNull(icerik.get(2).getTargetPath());
        assertNull(icerik.get(3).getTargetPath());
        assertEquals("/teams/10", icerik.get(4).getTargetPath());
    }

    @ParameterizedTest
    @CsvSource(value = {
            "TEAM_INVITATION,/teams/invitations",
            "TEAM_INVITATION_ACCEPTED,/teams/10",
            "TEAM_INVITATION_REJECTED,/teams/10",
            "TEAM_MEMBER_ADDED,/teams/10",
            "TEAM_MEMBER_REMOVED,/teams",
            "TEAM_PROJECT_CREATED,/project/10",
            "TEAM_TASK_CREATED,NULL",
            "TASK_ASSIGNED,NULL",
            "TASK_ASSIGNMENT_ACCEPTED,NULL",
            "TASK_ASSIGNMENT_REJECTED,NULL",
            "DUE_SOON,NULL",
            "OVERDUE,NULL"
    }, nullValues = "NULL")
    @DisplayName("getCurrentUserNotifications: her bildirim türü için hedef yol hesaplanır")
    void hedefYolTureGoreHesaplanir(NotificationType tur, String beklenenYol) {
        // Hazırla
        Notification bildirim = bildirimOlustur(BILDIRIM_ID, tur, TAKIM_ID, "TEAM");
        kullaniciVar();
        when(bildirimDeposu.findByRecipientIdOrderByCreatedAtDesc(KULLANICI_ID, PageRequest.of(0, 50)))
                .thenReturn(new PageImpl<>(List.of(bildirim)));

        // Çalıştır
        NotificationPageResponse sonuc = bildirimServisi.getCurrentUserNotifications(KULLANICI_ID, 0, 50);

        // Kontrol et
        assertEquals(beklenenYol, sonuc.getContent().get(0).getTargetPath());
        verifyNoInteractions(gorevDeposu);
    }

    @Test
    @DisplayName("getCurrentUserNotifications: bildirim yoksa boş sayfa döner")
    void bildirimYoksaBosSayfaDoner() {
        // Hazırla
        kullaniciVar();
        when(bildirimDeposu.findByRecipientIdOrderByCreatedAtDesc(KULLANICI_ID, PageRequest.of(0, 1)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 1), 0));

        // Çalıştır
        NotificationPageResponse sonuc = bildirimServisi.getCurrentUserNotifications(KULLANICI_ID, 0, 1);

        // Kontrol et
        assertTrue(sonuc.getContent().isEmpty());
        assertEquals(0, sonuc.getTotalElements());
        verifyNoInteractions(gorevDeposu);
    }

    @ParameterizedTest
    @CsvSource({
            "-1,10,Page must be zero or greater.",
            "0,0,Size must be between 1 and 50.",
            "0,51,Size must be between 1 and 50.",
            "2147483647,20,Page is too large."
    })
    @DisplayName("getCurrentUserNotifications: geçersiz sayfa isteği reddedilir")
    void gecersizSayfaIstegiReddedilir(int sayfa, int boyut, String hataMesaji) {
        // Hazırla
        kullaniciVar();

        // Çalıştır
        IllegalArgumentException hata = assertThrows(IllegalArgumentException.class,
                () -> bildirimServisi.getCurrentUserNotifications(KULLANICI_ID, sayfa, boyut));

        // Kontrol et
        assertEquals(hataMesaji, hata.getMessage());
        verifyNoInteractions(bildirimDeposu);
    }

    @Test
    @DisplayName("getCurrentUserNotifications: kullanıcı yoksa hata fırlatılır")
    void listelemeKullaniciYoksaHataVerir() {
        // Hazırla
        kullaniciYok();

        // Çalıştır
        ResourceNotFoundException hata = assertThrows(ResourceNotFoundException.class,
                () -> bildirimServisi.getCurrentUserNotifications(KULLANICI_ID, 0, 10));

        // Kontrol et
        assertEquals("Kullanıcı bulunamadı", hata.getMessage());
        verifyNoInteractions(bildirimDeposu);
    }

    // ---------------- okunmamış sayısı ----------------

    @Test
    @DisplayName("getUnreadCount: kullanıcının okunmamış bildirim sayısı döner")
    void okunmamisSayisiDoner() {
        // Hazırla
        kullaniciVar();
        when(bildirimDeposu.countByRecipientIdAndReadFalse(KULLANICI_ID)).thenReturn(7L);

        // Çalıştır
        long sonuc = bildirimServisi.getUnreadCount(KULLANICI_ID);

        // Kontrol et
        assertEquals(7L, sonuc);
    }

    @Test
    @DisplayName("getUnreadCount: kullanıcı yoksa hata fırlatılır")
    void okunmamisSayisiKullaniciYoksaHataVerir() {
        // Hazırla
        kullaniciYok();

        // Çalıştır
        assertThrows(ResourceNotFoundException.class, () -> bildirimServisi.getUnreadCount(KULLANICI_ID));

        // Kontrol et
        verifyNoInteractions(bildirimDeposu);
    }

    // ---------------- okundu işaretleme ----------------

    @Test
    @DisplayName("markAsRead: görev bildirimi okundu olur ve proje yolu döner")
    void gorevBildirimiOkunduIsaretlenir() {
        // Hazırla
        Notification bildirim = bildirimOlustur(BILDIRIM_ID, NotificationType.TASK_ASSIGNED, GOREV_ID, "TASK");
        bildirimBulunur(bildirim);
        when(gorevDeposu.findProjectIdsByTaskIds(List.of(GOREV_ID)))
                .thenReturn(List.<Object[]>of(new Object[]{GOREV_ID, PROJE_ID}));

        // Çalıştır
        NotificationResponse sonuc = bildirimServisi.markAsRead(BILDIRIM_ID, KULLANICI_ID);

        // Kontrol et
        assertTrue(bildirim.isRead());
        assertTrue(sonuc.isRead());
        assertEquals("/project/30", sonuc.getTargetPath());
        verify(bildirimDeposu).save(bildirim);
    }

    @Test
    @DisplayName("markAsRead: görevin projesi bulunamazsa hedef yol boş döner")
    void projesiOlmayanGorevBildirimindeYolBos() {
        // Hazırla
        Notification bildirim = bildirimOlustur(BILDIRIM_ID, NotificationType.OVERDUE, GOREV_ID, "TASK");
        bildirimBulunur(bildirim);
        when(gorevDeposu.findProjectIdsByTaskIds(List.of(GOREV_ID))).thenReturn(List.of());

        // Çalıştır
        NotificationResponse sonuc = bildirimServisi.markAsRead(BILDIRIM_ID, KULLANICI_ID);

        // Kontrol et
        assertNull(sonuc.getTargetPath());
    }

    @ParameterizedTest
    @CsvSource(value = {"TASK,NULL", "TEAM,10"}, nullValues = "NULL")
    @DisplayName("markAsRead: görev kimliği yoksa veya görev dışı bildirimde görev sorgusu yapılmaz")
    void gorevSorgusuGerekmeyenBildirim(String varlikTuru, Long varlikId) {
        // Hazırla
        Notification bildirim = bildirimOlustur(
                BILDIRIM_ID, NotificationType.TEAM_MEMBER_REMOVED, varlikId, varlikTuru);
        bildirimBulunur(bildirim);

        // Çalıştır
        NotificationResponse sonuc = bildirimServisi.markAsRead(BILDIRIM_ID, KULLANICI_ID);

        // Kontrol et
        assertTrue(sonuc.isRead());
        verifyNoInteractions(gorevDeposu);
    }

    @Test
    @DisplayName("markAsRead: başkasının bildirimi okundu işaretlenemez")
    void baskasininBildirimiOkunduIsaretlenemez() {
        // Hazırla
        kullaniciVar();
        when(bildirimDeposu.findByIdAndRecipientId(BILDIRIM_ID, KULLANICI_ID)).thenReturn(Optional.empty());

        // Çalıştır
        ResourceNotFoundException hata = assertThrows(ResourceNotFoundException.class,
                () -> bildirimServisi.markAsRead(BILDIRIM_ID, KULLANICI_ID));

        // Kontrol et
        assertEquals("Bildirim bulunamadı", hata.getMessage());
        verify(bildirimDeposu, never()).save(any());
    }

    @Test
    @DisplayName("markAsRead: kullanıcı yoksa hata fırlatılır")
    void okunduIsaretlemeKullaniciYoksaHataVerir() {
        // Hazırla
        kullaniciYok();

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> bildirimServisi.markAsRead(BILDIRIM_ID, KULLANICI_ID));

        // Kontrol et
        verifyNoInteractions(bildirimDeposu);
    }

    @Test
    @DisplayName("markAllAsRead: kullanıcının tüm bildirimleri okundu işaretlenir")
    void tumBildirimlerOkunduIsaretlenir() {
        // Hazırla
        kullaniciVar();

        // Çalıştır
        bildirimServisi.markAllAsRead(KULLANICI_ID);

        // Kontrol et
        verify(bildirimDeposu).markAllAsReadForRecipient(KULLANICI_ID);
    }

    @Test
    @DisplayName("markAllAsRead: kullanıcı yoksa hata fırlatılır")
    void tumunuOkumaKullaniciYoksaHataVerir() {
        // Hazırla
        kullaniciYok();

        // Çalıştır
        assertThrows(ResourceNotFoundException.class, () -> bildirimServisi.markAllAsRead(KULLANICI_ID));

        // Kontrol et
        verifyNoInteractions(bildirimDeposu);
    }

    // ---------------- temizleme ----------------

    @Test
    @DisplayName("clearAllNotifications: yalnızca mevcut kullanıcının bildirimleri silinir")
    void tumBildirimlerTemizlenir() {
        // Hazırla
        kullaniciVar();

        // Çalıştır
        bildirimServisi.clearAllNotifications(KULLANICI_ID);

        // Kontrol et
        verify(bildirimDeposu).deleteByRecipientId(KULLANICI_ID);
    }

    @Test
    @DisplayName("clearAllNotifications: kullanıcı yoksa hata fırlatılır")
    void temizlemeKullaniciYoksaHataVerir() {
        // Hazırla
        kullaniciYok();

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> bildirimServisi.clearAllNotifications(KULLANICI_ID));

        // Kontrol et
        verifyNoInteractions(bildirimDeposu);
    }

    // ---------------- yardımcılar ----------------

    private void kaydetmeyiHazirla() {
        when(bildirimDeposu.save(any(Notification.class))).thenAnswer(cagri -> cagri.getArgument(0));
    }

    private void kullaniciVar() {
        when(kullaniciDeposu.findById(KULLANICI_ID)).thenReturn(Optional.of(kullaniciOlustur(KULLANICI_ID)));
    }

    private void kullaniciYok() {
        when(kullaniciDeposu.findById(KULLANICI_ID)).thenReturn(Optional.empty());
    }

    private void bildirimBulunur(Notification bildirim) {
        kullaniciVar();
        when(bildirimDeposu.findByIdAndRecipientId(BILDIRIM_ID, KULLANICI_ID)).thenReturn(Optional.of(bildirim));
        when(bildirimDeposu.save(bildirim)).thenReturn(bildirim);
    }

    private List<Notification> kayitlar(int adet) {
        ArgumentCaptor<Notification> yakalayici = ArgumentCaptor.forClass(Notification.class);
        verify(bildirimDeposu, times(adet)).save(yakalayici.capture());
        return yakalayici.getAllValues();
    }

    private Notification tekKayit() {
        return kayitlar(1).get(0);
    }

    private void bildirimiKontrolEt(Notification bildirim, User alici, String baslik, String mesaj,
                                    NotificationType tur, Long varlikId, String varlikTuru) {
        assertSame(alici, bildirim.getRecipient());
        assertEquals(baslik, bildirim.getTitle());
        assertEquals(mesaj, bildirim.getMessage());
        assertEquals(tur, bildirim.getType());
        assertEquals(varlikId, bildirim.getRelatedEntityId());
        assertEquals(varlikTuru, bildirim.getRelatedEntityType());
    }

    private Notification bildirimOlustur(Long id, NotificationType tur, Long varlikId, String varlikTuru) {
        Notification bildirim = new Notification();
        bildirim.setId(id);
        bildirim.setTitle("Baslik");
        bildirim.setMessage("Mesaj");
        bildirim.setType(tur);
        bildirim.setRelatedEntityId(varlikId);
        bildirim.setRelatedEntityType(varlikTuru);
        bildirim.setCreatedAt(LocalDateTime.of(2026, 1, 1, 12, 0));
        return bildirim;
    }

    private User kullaniciOlustur(Long id) {
        return new User(id, "Ad" + id, "Soyad" + id, "kullanici" + id, "k" + id + "@ornek.com", "parola");
    }

    private Team takimOlustur() {
        Team takim = new Team();
        takim.setId(TAKIM_ID);
        takim.setName("Alfa");
        return takim;
    }

    private TeamMember uyeOlustur(Long kullaniciId, String rol) {
        TeamMember uye = new TeamMember();
        uye.setUser(kullaniciOlustur(kullaniciId));
        uye.setRole(rol);
        return uye;
    }
}
