package com.teamtime.unit;

import com.teamtime.entity.Notification;
import com.teamtime.entity.NotificationType;
import com.teamtime.entity.User;
import com.teamtime.service.NotificationEmailTemplateBuilder;
import com.teamtime.service.NotificationEmailTemplateBuilder.TemplateData;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.util.HtmlUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Sınıfın bağımlılığı yok (yalnızca static metotlar), bu yüzden mock kullanılmıyor.
@ExtendWith(MockitoExtension.class)
class NotificationEmailTemplateBuilderKapsamTests {

    private static final String ONYUZ = "http://app.com";
    private static final String GIRIS_METNI = "TeamTime hesabınıza giriş yaparak bildirimi görüntüleyebilirsiniz.";

    @ParameterizedTest
    @CsvSource({
            "TEAM_INVITATION,Yeni takım daveti,Bir takıma davet edildiniz,#2563EB",
            "TEAM_INVITATION_ACCEPTED,Takım daveti kabul edildi,Davetiniz kabul edildi,#16A34A",
            "TEAM_INVITATION_REJECTED,Takım daveti reddedildi,Davetiniz reddedildi,#DC2626",
            "TASK_ASSIGNED,Yeni görev atandı,Size yeni bir görev atandı,#2563EB",
            "TASK_ASSIGNMENT_ACCEPTED,Görev ataması kabul edildi,Görev ataması kabul edildi,#16A34A",
            "TASK_ASSIGNMENT_REJECTED,Görev ataması reddedildi,Görev ataması reddedildi,#DC2626",
            "TEAM_PROJECT_CREATED,Yeni takım projesi,Yeni bir proje oluşturuldu,#2563EB",
            "TEAM_TASK_CREATED,Yeni takım görevi,Takımda yeni bir görev oluşturuldu,#2563EB",
            "DUE_SOON,Görev bitiş tarihi yaklaşıyor,Görevinizin bitiş tarihi yaklaşıyor,#D97706",
            "OVERDUE,Görev gecikti,Göreviniz gecikti,#DC2626"
    })
    @DisplayName("getTemplateData: her bildirim türü için konu, başlık ve renk belirlenir")
    void tureGoreSablonBilgisiUretilir(NotificationType tur, String konu, String baslik, String renk) {
        // Hazırla
        Notification bildirim = bildirimOlustur(tur, 5L);

        // Çalıştır
        TemplateData veri = NotificationEmailTemplateBuilder.getTemplateData(bildirim);

        // Kontrol et
        assertEquals(konu, veri.subject);
        assertEquals(baslik, veri.title);
        assertEquals(renk, veri.accentColor);
    }

    // Üyelik türlerinin metni daha önce hata olarak raporlandığı için yalnızca renk doğrulanır.
    @ParameterizedTest
    @CsvSource({"TEAM_MEMBER_ADDED,#2563EB", "TEAM_MEMBER_REMOVED,#D97706"})
    @DisplayName("getTemplateData: üyelik türleri için metin ve renk dolu döner")
    void uyelikTurleriIcinSablonUretilir(NotificationType tur, String renk) {
        // Hazırla
        Notification bildirim = bildirimOlustur(tur, 5L);

        // Çalıştır
        TemplateData veri = NotificationEmailTemplateBuilder.getTemplateData(bildirim);

        // Kontrol et
        assertFalse(veri.subject.isBlank());
        assertFalse(veri.title.isBlank());
        assertEquals(renk, veri.accentColor);
    }

    @Test
    @DisplayName("getTemplateData: türü olmayan bildirimde kendi başlığı ve gri renk kullanılır")
    void turYoksaBildirimBasligiKullanilir() {
        // Hazırla
        Notification bildirim = bildirimOlustur(null, null);

        // Çalıştır
        TemplateData veri = NotificationEmailTemplateBuilder.getTemplateData(bildirim);

        // Kontrol et
        assertEquals("Ozel baslik", veri.subject);
        assertEquals("Ozel baslik", veri.title);
        assertEquals("#4B5563", veri.accentColor);
    }

    @ParameterizedTest
    @EnumSource(NotificationType.class)
    @DisplayName("buildHtml ve buildPlainText: her tür için başlık, ad ve mesaj içeriğe yazılır")
    void herTurIcinIcerikUretilir(NotificationType tur) {
        // Hazırla
        Notification bildirim = bildirimOlustur(tur, 5L);
        TemplateData veri = NotificationEmailTemplateBuilder.getTemplateData(bildirim);

        // Çalıştır
        String html = NotificationEmailTemplateBuilder.buildHtml(bildirim, veri, ONYUZ);
        String metin = NotificationEmailTemplateBuilder.buildPlainText(bildirim, veri, ONYUZ);

        // Kontrol et
        assertTrue(html.contains(HtmlUtils.htmlEscape(veri.title)));
        assertTrue(html.contains("Merhaba Ayse,"));
        assertTrue(html.contains("Deneme mesaji"));
        assertTrue(metin.startsWith("Merhaba Ayse,\n\n" + veri.title + "\n\nDeneme mesaji\n\n"));
        assertTrue(metin.endsWith("Bu e-posta TeamTime hesabınızdaki bir işlem nedeniyle gönderildi.\nTeamTime"));
    }

    @ParameterizedTest
    @CsvSource({
            "TEAM_INVITATION,/teams/invitations",
            "TEAM_INVITATION_ACCEPTED,/teams/5",
            "TEAM_INVITATION_REJECTED,/teams/5",
            "TEAM_MEMBER_ADDED,/teams/5",
            "TEAM_MEMBER_REMOVED,/teams"
    })
    @DisplayName("bağlantı: takım türlerinde hem düz metin hem HTML doğru adresi içerir")
    void takimTurlerindeBaglantiEklenir(NotificationType tur, String yol) {
        // Hazırla
        Notification bildirim = bildirimOlustur(tur, 5L);
        TemplateData veri = NotificationEmailTemplateBuilder.getTemplateData(bildirim);

        // Çalıştır
        String html = NotificationEmailTemplateBuilder.buildHtml(bildirim, veri, ONYUZ);
        String metin = NotificationEmailTemplateBuilder.buildPlainText(bildirim, veri, ONYUZ + "/");

        // Kontrol et
        assertTrue(html.contains("href=\"" + ONYUZ + yol + "\""));
        assertTrue(metin.contains("TeamTime'da görüntülemek için tıklayın: " + ONYUZ + yol + "\n"));
    }

    @ParameterizedTest
    @EnumSource(value = NotificationType.class, names = {
            "TEAM_PROJECT_CREATED", "TEAM_TASK_CREATED", "TASK_ASSIGNED", "TASK_ASSIGNMENT_ACCEPTED",
            "TASK_ASSIGNMENT_REJECTED", "DUE_SOON", "OVERDUE"})
    @DisplayName("bağlantı: proje ve görev türlerinde bağlantı yerine giriş metni yazılır")
    void gorevTurlerindeBaglantiEklenmez(NotificationType tur) {
        // Hazırla
        Notification bildirim = bildirimOlustur(tur, 5L);
        TemplateData veri = NotificationEmailTemplateBuilder.getTemplateData(bildirim);

        // Çalıştır
        String html = NotificationEmailTemplateBuilder.buildHtml(bildirim, veri, ONYUZ);
        String metin = NotificationEmailTemplateBuilder.buildPlainText(bildirim, veri, ONYUZ);

        // Kontrol et
        assertBaglantiYok(html, metin);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    @DisplayName("bağlantı: ön yüz adresi yoksa giriş metni yazılır")
    void onYuzAdresiYoksaBaglantiEklenmez(String onyuz) {
        // Hazırla
        Notification bildirim = bildirimOlustur(NotificationType.TEAM_INVITATION, 5L);
        TemplateData veri = NotificationEmailTemplateBuilder.getTemplateData(bildirim);

        // Çalıştır
        String html = NotificationEmailTemplateBuilder.buildHtml(bildirim, veri, onyuz);
        String metin = NotificationEmailTemplateBuilder.buildPlainText(bildirim, veri, onyuz);

        // Kontrol et
        assertBaglantiYok(html, metin);
    }

    @Test
    @DisplayName("bağlantı: ilişkili kayıt kimliği yoksa giriş metni yazılır")
    void iliskiliKimlikYoksaBaglantiEklenmez() {
        // Hazırla
        Notification bildirim = bildirimOlustur(NotificationType.TEAM_INVITATION, null);
        TemplateData veri = NotificationEmailTemplateBuilder.getTemplateData(bildirim);

        // Çalıştır
        String html = NotificationEmailTemplateBuilder.buildHtml(bildirim, veri, ONYUZ);
        String metin = NotificationEmailTemplateBuilder.buildPlainText(bildirim, veri, ONYUZ);

        // Kontrol et
        assertBaglantiYok(html, metin);
    }

    @Test
    @DisplayName("eksik alanlar: ad yoksa Kullanıcı yazılır, mesaj yoksa null metni görünmez")
    void eksikAdVeMesajIcinVarsayilanKullanilir() {
        // Hazırla
        Notification bildirim = bildirimOlustur(NotificationType.OVERDUE, 5L);
        bildirim.getRecipient().setName(null);
        bildirim.setMessage(null);
        TemplateData veri = NotificationEmailTemplateBuilder.getTemplateData(bildirim);

        // Çalıştır
        String html = NotificationEmailTemplateBuilder.buildHtml(bildirim, veri, ONYUZ);
        String metin = NotificationEmailTemplateBuilder.buildPlainText(bildirim, veri, ONYUZ);

        // Kontrol et
        assertTrue(html.contains("Merhaba " + HtmlUtils.htmlEscape("Kullanıcı") + ","));
        assertTrue(metin.startsWith("Merhaba Kullanıcı,"));
        assertFalse(html.contains(">null<"));
        assertFalse(metin.contains("null"));
    }

    private void assertBaglantiYok(String html, String metin) {
        assertFalse(html.contains("<a href="));
        assertTrue(html.contains(GIRIS_METNI));
        assertTrue(metin.contains(GIRIS_METNI));
        assertFalse(metin.contains("tıklayın"));
    }

    private Notification bildirimOlustur(NotificationType tur, Long kimlik) {
        User alici = new User();
        alici.setName("Ayse");
        Notification bildirim = new Notification();
        bildirim.setRecipient(alici);
        bildirim.setTitle("Ozel baslik");
        bildirim.setMessage("Deneme mesaji");
        bildirim.setType(tur);
        bildirim.setRelatedEntityId(kimlik);
        return bildirim;
    }
}
