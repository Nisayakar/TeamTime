package com.teamtime.e2e.testler;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.teamtime.e2e.destek.Benzersiz;
import com.teamtime.e2e.destek.HazirKullanici;
import com.teamtime.e2e.destek.TemelE2eTesti;
import com.teamtime.e2e.sayfalar.GorevDetayPenceresi;
import com.teamtime.e2e.sayfalar.GorevlerimSayfasi;
import com.teamtime.e2e.sayfalar.ProjeDetaySayfasi;

/** Görev modülü: oluşturma, durum değiştirme, yorum, atama, Görevlerim ve rol bazlı yetkiler. */
class GorevTests extends TemelE2eTesti {

    @Test
    @DisplayName("Kullanıcı kişisel projesinde görev oluşturur ve görev listede Bekliyor durumunda görünür")
    void kullaniciGorevOlusturur() {
        // Hazırla
        HazirKullanici sahip = hesapHazirlayici.hazirKullaniciOlustur();
        long projeId = api.projeOlustur(sahip, Benzersiz.ad("E2E Gorev Projesi"), "Gorev denemesi", null);
        String gorevAdi = Benzersiz.ad("E2E Gorev");
        oturumAc(sahip);
        ProjeDetaySayfasi proje = new ProjeDetaySayfasi(surucu).ac(projeId).gorunmesiniBekle();
        proje.gorevFormunuBekle();

        // Çalıştır
        proje.gorevEkle(gorevAdi, "Gorev aciklamasi");
        String bildirim = proje.bildirimBekle("Görev başarıyla oluşturuldu.");
        proje.gorevGorunmesiniBekle(gorevAdi);

        // Kontrol et
        assertAll(
                () -> assertTrue(bildirim.contains("Görev başarıyla oluşturuldu.")),
                () -> assertTrue(proje.gorevGorunuyorMu(gorevAdi)),
                () -> assertEquals("Bekliyor", proje.gorevDurumu(gorevAdi)));
    }

    @Test
    @DisplayName("Kullanıcı görevin durumunu Tamamlandı olarak değiştirir")
    void kullaniciGorevDurumunuDegistirir() {
        // Hazırla
        HazirKullanici sahip = hesapHazirlayici.hazirKullaniciOlustur();
        long projeId = api.projeOlustur(sahip, Benzersiz.ad("E2E Durum Projesi"), "Durum denemesi", null);
        String gorevAdi = Benzersiz.ad("E2E Durum Gorevi");
        api.gorevOlustur(sahip, projeId, gorevAdi);
        oturumAc(sahip);
        ProjeDetaySayfasi proje = new ProjeDetaySayfasi(surucu).ac(projeId).gorunmesiniBekle();
        proje.gorevGorunmesiniBekle(gorevAdi);
        String ilkDurum = proje.gorevDurumu(gorevAdi);

        // Çalıştır
        proje.gorevDurumunuDegistir(gorevAdi, "Tamamlandı");
        String bildirim = proje.bildirimBekle("Görev başarıyla güncellendi.");
        proje.gorevDurumunuBekle(gorevAdi, "Tamamlandı");

        // Kontrol et
        assertAll(
                () -> assertEquals("Bekliyor", ilkDurum),
                () -> assertTrue(bildirim.contains("Görev başarıyla güncellendi.")),
                () -> assertEquals("Tamamlandı", proje.gorevDurumu(gorevAdi)));
    }

    @Test
    @DisplayName("Kullanıcı görev detayında yorum ekler ve yorum yazarıyla görünür")
    void kullaniciGoreveYorumEkler() {
        // Hazırla
        HazirKullanici sahip = hesapHazirlayici.hazirKullaniciOlustur();
        long projeId = api.projeOlustur(sahip, Benzersiz.ad("E2E Yorum Projesi"), "Yorum denemesi", null);
        String gorevAdi = Benzersiz.ad("E2E Yorum Gorevi");
        String yorum = Benzersiz.ad("Bu bir deneme yorumudur");
        api.gorevOlustur(sahip, projeId, gorevAdi);
        oturumAc(sahip);
        ProjeDetaySayfasi proje = new ProjeDetaySayfasi(surucu).ac(projeId).gorunmesiniBekle();
        proje.gorevGorunmesiniBekle(gorevAdi);
        GorevDetayPenceresi detay = proje.detayAc(gorevAdi);

        // Çalıştır
        detay.yorumEkle(yorum);
        detay.yorumGorunmesiniBekle(yorum);

        // Kontrol et
        assertAll(
                () -> assertTrue(detay.yorumGorunuyorMu(yorum)),
                () -> assertTrue(detay.yorumYazari(yorum).contains(sahip.bilgi().ad()),
                        "Yorum, yazarın adıyla görünmeli: " + detay.yorumYazari(yorum)));
    }

    @Test
    @DisplayName("Kullanıcı görevi siler, görev listeden kalkar ve silindi bildirimi görünür")
    void kullaniciGorevSiler() {
        // Hazırla
        HazirKullanici sahip = hesapHazirlayici.hazirKullaniciOlustur();
        long projeId = api.projeOlustur(sahip, Benzersiz.ad("E2E Silme Projesi"), "Silme denemesi", null);
        String silinecek = Benzersiz.ad("E2E Silinecek Gorev");
        String kalacak = Benzersiz.ad("E2E Kalacak Gorev");
        api.gorevOlustur(sahip, projeId, silinecek);
        api.gorevOlustur(sahip, projeId, kalacak);
        oturumAc(sahip);
        ProjeDetaySayfasi proje = new ProjeDetaySayfasi(surucu).ac(projeId).gorunmesiniBekle();
        proje.gorevGorunmesiniBekle(silinecek);
        proje.gorevGorunmesiniBekle(kalacak);

        // Çalıştır
        proje.gorevSil(silinecek);
        proje.gorevinKaybolmasiniBekle(silinecek);
        boolean bildirimGorundu = proje.bildirimGorunduMu("Görev silindi", 5);

        // Kontrol et
        assertAll(
                () -> assertFalse(proje.gorevGorunuyorMu(silinecek)),
                () -> assertTrue(proje.gorevGorunuyorMu(kalacak), "Diğer görev listede kalmalı"),
                () -> assertTrue(bildirimGorundu, "Silme sonrası 'Görev silindi' bildirimi görünmeli"));
    }

    @Test
    @DisplayName("Takım sahibi görevi bir üyeye atar ve atama kabul bekliyor durumunda görünür")
    void takimSahibiGorevOlusturupUyeyeAtar() {
        // Hazırla
        HazirKullanici sahip = hesapHazirlayici.hazirKullaniciOlustur();
        HazirKullanici uye = hesapHazirlayici.hazirKullaniciOlustur();
        long takimId = api.takimOlustur(sahip, Benzersiz.ad("E2E Atama Takimi"), "Atama denemesi");
        api.uyeEkle(sahip, takimId, uye, "MEMBER");
        long projeId = api.projeOlustur(sahip, Benzersiz.ad("E2E Atama Projesi"), "Atama denemesi", takimId);
        String gorevAdi = Benzersiz.ad("E2E Atanan Gorev");
        oturumAc(sahip);
        ProjeDetaySayfasi proje = new ProjeDetaySayfasi(surucu).ac(projeId).gorunmesiniBekle();
        proje.gorevFormunuBekle();

        // Çalıştır
        proje.gorevEkleVeAta(gorevAdi, "Atama aciklamasi", uye.kullaniciAdi());
        proje.bildirimBekle("Görev başarıyla oluşturuldu.");
        proje.gorevGorunmesiniBekle(gorevAdi);

        // Kontrol et
        assertAll(
                () -> assertTrue(proje.atananMetni(gorevAdi).contains(uye.adSoyad()),
                        "Atanan kişi görevde görünmeli: " + proje.atananMetni(gorevAdi)),
                () -> assertEquals("Atama Bekliyor", proje.atamaDurumu(gorevAdi)));
    }

    @Test
    @DisplayName("Atanan üye görevi Görevlerim sayfasında görür ve atamayı kabul eder")
    void atananUyeGorevlerimdeGorurVeKabulEder() {
        // Hazırla
        HazirKullanici sahip = hesapHazirlayici.hazirKullaniciOlustur();
        HazirKullanici uye = hesapHazirlayici.hazirKullaniciOlustur();
        String projeAdi = Benzersiz.ad("E2E Gorevlerim Projesi");
        String gorevAdi = Benzersiz.ad("E2E Gorevlerim Gorevi");
        long takimId = api.takimOlustur(sahip, Benzersiz.ad("E2E Gorevlerim Takimi"), "Gorevlerim denemesi");
        api.uyeEkle(sahip, takimId, uye, "MEMBER");
        long projeId = api.projeOlustur(sahip, projeAdi, "Gorevlerim denemesi", takimId);
        long gorevId = api.gorevOlustur(sahip, projeId, gorevAdi);
        api.gorevAta(sahip, gorevId, uye);
        oturumAc(uye);
        GorevlerimSayfasi gorevlerim = new GorevlerimSayfasi(surucu).ac();
        gorevlerim.gorevGorunmesiniBekle(gorevAdi);
        String atananProje = gorevlerim.projeAdi(gorevAdi);
        boolean kabulDugmesiVardi = gorevlerim.atamaYanitiDugmesiVarMi(gorevAdi, "Kabul Et");

        // Çalıştır
        gorevlerim.atamayiKabulEt(gorevAdi);
        gorevlerim.atamaDurumunuBekle(gorevAdi, "Kabul Edildi");

        oturumAc(sahip);
        ProjeDetaySayfasi proje = new ProjeDetaySayfasi(surucu).ac(projeId).gorunmesiniBekle();
        proje.gorevGorunmesiniBekle(gorevAdi);
        proje.gorevinAtamaDurumunuBekle(gorevAdi, "Kabul Edildi");

        // Kontrol et
        assertAll(
                () -> assertEquals(projeAdi, atananProje),
                () -> assertTrue(kabulDugmesiVardi, "Bekleyen atama için Kabul Et düğmesi görünmeli"),
                () -> assertFalse(gorevlerim.atamaYanitiDugmesiVarMi(gorevAdi, "Kabul Et"),
                        "Kabul edilen atama için düğme kalkmalı"),
                () -> assertEquals("Kabul Edildi", proje.atamaDurumu(gorevAdi)));
    }

    @Test
    @DisplayName("Üye rolündeki kullanıcı görev oluşturamaz, düzenleyemez ve silemez ama yorum yapabilir")
    void uyeRolundekiKullaniciGoreviYonetemezAmaYorumYapar() {
        // Hazırla
        HazirKullanici sahip = hesapHazirlayici.hazirKullaniciOlustur();
        HazirKullanici uye = hesapHazirlayici.hazirKullaniciOlustur();
        long takimId = api.takimOlustur(sahip, Benzersiz.ad("E2E Gorev Yetki Takimi"), "Yetki denemesi");
        api.uyeEkle(sahip, takimId, uye, "MEMBER");
        long projeId = api.projeOlustur(sahip, Benzersiz.ad("E2E Gorev Yetki Projesi"), "Yetki denemesi", takimId);
        String gorevAdi = Benzersiz.ad("E2E Yetki Gorevi");
        String yorum = Benzersiz.ad("Uye yorumu");
        api.gorevOlustur(sahip, projeId, gorevAdi);
        oturumAc(uye);
        ProjeDetaySayfasi proje = new ProjeDetaySayfasi(surucu).ac(projeId).gorunmesiniBekle();
        proje.gorevGorunmesiniBekle(gorevAdi);
        proje.yuklenmeninBitmesiniBekle();

        // Çalıştır
        boolean formVar = proje.gorevFormuGorunuyorMu();
        boolean goruntulemeModu = proje.goruntulemeModuGorunuyorMu();
        boolean duzenleVar = proje.gorevDugmesiVarMi(gorevAdi, "Düzenle");
        boolean silVar = proje.gorevDugmesiVarMi(gorevAdi, "Sil");
        GorevDetayPenceresi detay = proje.detayAc(gorevAdi);
        detay.yorumEkle(yorum);
        detay.yorumGorunmesiniBekle(yorum);

        // Kontrol et
        assertAll(
                () -> assertFalse(formVar, "Üye görev formunu görmemeli"),
                () -> assertTrue(goruntulemeModu, "Üye görüntüleme modunda olmalı"),
                () -> assertFalse(duzenleVar, "Üye görevi düzenleyememeli"),
                () -> assertFalse(silVar, "Üye görevi silememeli"),
                () -> assertTrue(detay.yorumGorunuyorMu(yorum), "Üye görevlere yorum yapabilmeli"));
    }

    @Test
    @DisplayName("Yönetici rolündeki kullanıcı görev oluşturup üyeye atayabilir")
    void yoneticiGorevOlusturupUyeyeAtayabilir() {
        // Hazırla
        HazirKullanici sahip = hesapHazirlayici.hazirKullaniciOlustur();
        HazirKullanici yonetici = hesapHazirlayici.hazirKullaniciOlustur();
        HazirKullanici uye = hesapHazirlayici.hazirKullaniciOlustur();
        long takimId = api.takimOlustur(sahip, Benzersiz.ad("E2E Yonetici Gorev Takimi"), "Yonetici denemesi");
        api.uyeEkle(sahip, takimId, yonetici, "ADMIN");
        api.uyeEkle(sahip, takimId, uye, "MEMBER");
        long projeId = api.projeOlustur(sahip, Benzersiz.ad("E2E Yonetici Gorev Projesi"), "Yonetici denemesi", takimId);
        String gorevAdi = Benzersiz.ad("E2E Yonetici Gorevi");
        oturumAc(yonetici);
        ProjeDetaySayfasi proje = new ProjeDetaySayfasi(surucu).ac(projeId).gorunmesiniBekle();
        proje.gorevFormunuBekle();

        // Çalıştır
        proje.gorevEkleVeAta(gorevAdi, "Yonetici gorevi", uye.kullaniciAdi());
        proje.bildirimBekle("Görev başarıyla oluşturuldu.");
        proje.gorevGorunmesiniBekle(gorevAdi);

        // Kontrol et
        assertAll(
                () -> assertTrue(proje.gorevGorunuyorMu(gorevAdi)),
                () -> assertTrue(proje.atananMetni(gorevAdi).contains(uye.adSoyad())),
                () -> assertTrue(proje.gorevDugmesiVarMi(gorevAdi, "Düzenle"), "Yönetici görevi düzenleyebilmeli"),
                () -> assertTrue(proje.gorevDugmesiVarMi(gorevAdi, "Sil"), "Yönetici görevi silebilmeli"));
    }
}
