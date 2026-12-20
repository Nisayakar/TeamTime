package com.teamtime.unit;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.teamtime.entity.Notification;
import com.teamtime.entity.NotificationType;
import com.teamtime.entity.User;
import com.teamtime.event.NotificationEvent;
import com.teamtime.service.NotificationEmailService;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationEmailServiceTests {

    private static final String GONDERICI = "gonderici@ornek.com";
    private static final String ALICI = "alici@ornek.com";
    private static final String ONYUZ = "https://teamtime.ornek.com";

    @Mock
    private JavaMailSender postaGonderici;

    @InjectMocks
    private NotificationEmailService epostaServisi;

    private final Logger gunlukcu = (Logger) LoggerFactory.getLogger(NotificationEmailService.class);
    private final ListAppender<ILoggingEvent> gunlukKaydi = new ListAppender<>();

    @BeforeEach
    void ayarla() {
        ReflectionTestUtils.setField(epostaServisi, "senderEmail", GONDERICI);
        ReflectionTestUtils.setField(epostaServisi, "frontendUrl", ONYUZ);
        gunlukKaydi.start();
        gunlukcu.addAppender(gunlukKaydi);
    }

    @AfterEach
    void temizle() {
        gunlukcu.detachAppender(gunlukKaydi);
    }

    @Test
    @DisplayName("sendEmail: doğru alıcıya doğru konu ve içerikle mail gönderilir")
    void dogruAliciyaMailGonderilir() throws Exception {
        // Hazırla
        MimeMessage ileti = iletiHazirla();
        Notification bildirim = bildirimOlustur(NotificationType.TEAM_INVITATION);

        // Çalıştır
        epostaServisi.sendEmail(bildirim);

        // Kontrol et
        verify(postaGonderici).send(ileti);
        ileti.saveChanges();
        assertEquals(GONDERICI, ileti.getFrom()[0].toString());
        assertEquals(1, ileti.getRecipients(Message.RecipientType.TO).length);
        assertEquals(ALICI, ileti.getRecipients(Message.RecipientType.TO)[0].toString());
        assertEquals("TeamTime - Yeni takım daveti", ileti.getSubject());

        String duzMetin = icerikBul(ileti, "text/plain");
        assertTrue(duzMetin.contains("Merhaba Ayse"));
        assertTrue(duzMetin.contains("Deneme mesaji"));
        assertTrue(duzMetin.contains(ONYUZ + "/teams/invitations"));

        String html = icerikBul(ileti, "text/html");
        assertTrue(html.contains("Bir takıma davet edildiniz"));
        assertTrue(html.contains("Deneme mesaji"));
        assertTrue(html.contains("href=\"" + ONYUZ + "/teams/invitations\""));
    }

    @ParameterizedTest
    @CsvSource({
            "TEAM_INVITATION_ACCEPTED,Takım daveti kabul edildi",
            "TEAM_INVITATION_REJECTED,Takım daveti reddedildi",
            "TASK_ASSIGNED,Yeni görev atandı",
            "TASK_ASSIGNMENT_ACCEPTED,Görev ataması kabul edildi",
            "TASK_ASSIGNMENT_REJECTED,Görev ataması reddedildi",
            "TEAM_PROJECT_CREATED,Yeni takım projesi",
            "TEAM_TASK_CREATED,Yeni takım görevi",
            "DUE_SOON,Görev bitiş tarihi yaklaşıyor",
            "OVERDUE,Görev gecikti"
    })
    @DisplayName("sendEmail: konu bildirim türüne göre belirlenir")
    void konuTureGoreBelirlenir(NotificationType tur, String konu) throws Exception {
        // Hazırla
        MimeMessage ileti = iletiHazirla();

        // Çalıştır
        epostaServisi.sendEmail(bildirimOlustur(tur));

        // Kontrol et
        verify(postaGonderici).send(ileti);
        assertEquals("TeamTime - " + konu, ileti.getSubject());
    }

    // Üyelik türlerinin konu metni ayrıca raporlandığı için burada yalnızca gönderim doğrulanır.
    @ParameterizedTest
    @CsvSource({"TEAM_MEMBER_ADDED", "TEAM_MEMBER_REMOVED"})
    @DisplayName("sendEmail: üyelik bildirimleri için de mail gönderilir")
    void uyelikBildirimlerindeMailGonderilir(NotificationType tur) throws Exception {
        // Hazırla
        MimeMessage ileti = iletiHazirla();

        // Çalıştır
        epostaServisi.sendEmail(bildirimOlustur(tur));

        // Kontrol et
        verify(postaGonderici).send(ileti);
        assertEquals(ALICI, ileti.getRecipients(Message.RecipientType.TO)[0].toString());
    }

    @Test
    @DisplayName("handleNotificationEvent: olaydaki bildirim için mail gönderilir")
    void olayMailGonderir() throws Exception {
        // Hazırla
        MimeMessage ileti = iletiHazirla();
        NotificationEvent olay = new NotificationEvent(this, bildirimOlustur(NotificationType.TASK_ASSIGNED));

        // Çalıştır
        epostaServisi.handleNotificationEvent(olay);

        // Kontrol et
        verify(postaGonderici).send(ileti);
        assertEquals(ALICI, ileti.getRecipients(Message.RecipientType.TO)[0].toString());
    }

    @Test
    @DisplayName("sendEmail: türü olmayan bildirim için mail gönderilmez")
    void turYoksaMailGonderilmez() {
        // Hazırla
        Notification bildirim = bildirimOlustur(null);

        // Çalıştır
        epostaServisi.sendEmail(bildirim);

        // Kontrol et
        verifyNoInteractions(postaGonderici);
    }

    @Test
    @DisplayName("sendEmail: alıcısı olmayan bildirim için mail gönderilmez")
    void aliciYoksaMailGonderilmez() {
        // Hazırla
        Notification bildirim = bildirimOlustur(NotificationType.TASK_ASSIGNED);
        bildirim.setRecipient(null);

        // Çalıştır
        epostaServisi.sendEmail(bildirim);

        // Kontrol et
        verifyNoInteractions(postaGonderici);
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL", "''", "'   '"}, nullValues = "NULL")
    @DisplayName("sendEmail: alıcının e-postası boşsa mail gönderilmez")
    void aliciEpostasiBosIseMailGonderilmez(String eposta) {
        // Hazırla
        Notification bildirim = bildirimOlustur(NotificationType.TASK_ASSIGNED);
        bildirim.getRecipient().setEmail(eposta);

        // Çalıştır
        epostaServisi.sendEmail(bildirim);

        // Kontrol et
        verifyNoInteractions(postaGonderici);
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL", "''", "'   '"}, nullValues = "NULL")
    @DisplayName("sendEmail: gönderici ayarı eksikse uyarı loglanır ve mail atlanır")
    void gondericiAyariEksikseUyariLoglanir(String gonderici) {
        // Hazırla
        ReflectionTestUtils.setField(epostaServisi, "senderEmail", gonderici);

        // Çalıştır
        epostaServisi.sendEmail(bildirimOlustur(NotificationType.TASK_ASSIGNED));

        // Kontrol et
        verifyNoInteractions(postaGonderici);
        gunlukuKontrolEt(Level.WARN, "Mail sender is not configured");
    }

    @Test
    @DisplayName("sendEmail: gönderim hatası loglanır ve yutulur")
    void gonderimHatasiYutulur() {
        // Hazırla
        MimeMessage ileti = iletiHazirla();
        doThrow(new MailSendException("SMTP kapali")).when(postaGonderici).send(ileti);

        // Çalıştır
        assertDoesNotThrow(() -> epostaServisi.sendEmail(bildirimOlustur(NotificationType.TASK_ASSIGNED)));

        // Kontrol et
        gunlukuKontrolEt(Level.ERROR, "Failed to send notification email to " + ALICI);
    }

    @Test
    @DisplayName("sendEmail: beklenmeyen hata loglanır ve yutulur")
    void beklenmeyenHataYutulur() {
        // Hazırla
        iletiHazirla();
        ReflectionTestUtils.setField(epostaServisi, "senderEmail", "gecersiz@@adres");

        // Çalıştır
        assertDoesNotThrow(() -> epostaServisi.sendEmail(bildirimOlustur(NotificationType.TASK_ASSIGNED)));

        // Kontrol et
        verify(postaGonderici, never()).send(any(MimeMessage.class));
        gunlukuKontrolEt(Level.ERROR, "Unexpected error sending email");
    }

    private MimeMessage iletiHazirla() {
        MimeMessage ileti = new MimeMessage((Session) null);
        when(postaGonderici.createMimeMessage()).thenReturn(ileti);
        return ileti;
    }

    private void gunlukuKontrolEt(Level seviye, String parca) {
        assertTrue(gunlukKaydi.list.stream().anyMatch(kayit ->
                kayit.getLevel() == seviye && kayit.getFormattedMessage().contains(parca)));
    }

    private String icerikBul(Part parca, String tur) throws MessagingException, IOException {
        if (parca.isMimeType(tur)) {
            return (String) parca.getContent();
        }
        if (parca.getContent() instanceof Multipart coklu) {
            for (int i = 0; i < coklu.getCount(); i++) {
                String bulunan = icerikBul(coklu.getBodyPart(i), tur);
                if (bulunan != null) {
                    return bulunan;
                }
            }
        }
        return null;
    }

    private Notification bildirimOlustur(NotificationType tur) {
        Notification bildirim = new Notification();
        bildirim.setId(1L);
        bildirim.setRecipient(new User(2L, "Ayse", "Yilmaz", "ayse", ALICI, "parola"));
        bildirim.setTitle("Baslik");
        bildirim.setMessage("Deneme mesaji");
        bildirim.setType(tur);
        bildirim.setRelatedEntityId(10L);
        return bildirim;
    }
}
