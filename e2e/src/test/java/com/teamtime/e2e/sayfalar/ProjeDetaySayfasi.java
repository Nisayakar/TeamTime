package com.teamtime.e2e.sayfalar;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;

/** Proje detayı ve görevleri (/project/:id). */
public class ProjeDetaySayfasi extends TemelSayfa {

    private static final By BASLIK = By.cssSelector("main h1");
    private static final By GOREV_BASLIGI = By.xpath("//label[normalize-space()='Görev başlığı']/following-sibling::input[1]");
    private static final By ACIKLAMA = By.xpath("//label[normalize-space()='Açıklama']/following-sibling::textarea[1]");
    private static final By DURUM = By.xpath("//label[normalize-space()='Durum' and not(@for)]/following-sibling::select[1]");
    private static final By ATANAN = By.id("task-assignee");
    private static final By GOREV_EKLE = By.xpath("//button[normalize-space()='Görev Ekle']");
    private static final By GUNCELLE = By.xpath("//button[normalize-space()='Güncelle']");
    private static final By GORUNTULEME_MODU = By.xpath("//h2[normalize-space()='Görüntüleme Modu']");

    public ProjeDetaySayfasi(WebDriver surucu) {
        super(surucu);
    }

    public ProjeDetaySayfasi ac(long projeId) {
        surucu.get(adres("/project/" + projeId));
        return this;
    }

    public ProjeDetaySayfasi gorunmesiniBekle() {
        bekle.until(d -> !d.findElements(BASLIK).isEmpty() && !"Proje Detayları".equals(d.findElement(BASLIK).getText().trim()));
        return this;
    }

    public String projeAdi() {
        return gorunen(BASLIK).getText().trim();
    }

    public boolean gorevFormuGorunuyorMu() {
        return gorunuyorMu(GOREV_BASLIGI);
    }

    public boolean goruntulemeModuGorunuyorMu() {
        return gorunuyorMu(GORUNTULEME_MODU);
    }

    public void gorevFormunuBekle() {
        gorunen(GOREV_BASLIGI);
    }

    public ProjeDetaySayfasi gorevEkle(String baslik, String aciklama) {
        yaz(GOREV_BASLIGI, baslik);
        yaz(ACIKLAMA, aciklama);
        tikla(GOREV_EKLE);
        return this;
    }

    /** Takım projesinde görev oluştururken atanacak üyeyi (ad, soyad veya kullanıcı adıyla arayarak) seçer. */
    public ProjeDetaySayfasi gorevEkleVeAta(String baslik, String aciklama, String atananKullaniciAdi) {
        yaz(GOREV_BASLIGI, baslik);
        yaz(ACIKLAMA, aciklama);
        yaz(ATANAN, atananKullaniciAdi);
        tikla(By.xpath("//div[contains(@class,'autocomplete-list')]//button[contains(normalize-space(), '@" + atananKullaniciAdi + "')]"));
        tikla(GOREV_EKLE);
        return this;
    }

    private static String kart(String baslik) {
        return "//div[contains(concat(' ', normalize-space(@class), ' '), ' task-card ')][.//h3[normalize-space()="
                + alintila(baslik) + "]]";
    }

    public boolean gorevGorunuyorMu(String baslik) {
        return !surucu.findElements(By.xpath(kart(baslik))).isEmpty();
    }

    public void gorevGorunmesiniBekle(String baslik) {
        gorunen(By.xpath(kart(baslik)));
    }

    public void gorevinKaybolmasiniBekle(String baslik) {
        bekle.until(d -> d.findElements(By.xpath(kart(baslik))).isEmpty());
    }

    /** Kartın üstündeki durum rozeti: "Bekliyor", "Devam Ediyor" veya "Tamamlandı". */
    public String gorevDurumu(String baslik) {
        return gorunen(By.xpath(kart(baslik) + "//div[contains(@class,'task-card-upper')]/span[1]")).getText().trim();
    }

    public void gorevDurumunuBekle(String baslik, String durum) {
        bekle.until(d -> {
            var rozetler = d.findElements(By.xpath(kart(baslik) + "//div[contains(@class,'task-card-upper')]/span[1]"));
            return !rozetler.isEmpty() && durum.equals(rozetler.get(0).getText().trim());
        });
    }

    public String atananMetni(String baslik) {
        return gorunen(By.xpath(kart(baslik) + "//span[contains(@class,'meta-assignee')]")).getText().trim();
    }

    public String atamaDurumu(String baslik) {
        return gorunen(By.xpath(kart(baslik) + "//div[contains(@class,'task-assignee-info')]/span[2]")).getText().trim();
    }

    public void gorevinAtamaDurumunuBekle(String baslik, String durum) {
        bekle.until(d -> {
            var rozetler = d.findElements(By.xpath(kart(baslik) + "//div[contains(@class,'task-assignee-info')]/span[2]"));
            return !rozetler.isEmpty() && durum.equals(rozetler.get(0).getText().trim());
        });
    }

    public boolean gorevDugmesiVarMi(String baslik, String dugme) {
        return gorunuyorMu(By.xpath(kart(baslik) + "//button[normalize-space()='" + dugme + "']"));
    }

    /** Görevin "Düzenle" düğmesiyle formu doldurur ve durumunu değiştirip günceller. */
    public ProjeDetaySayfasi gorevDurumunuDegistir(String baslik, String yeniDurum) {
        tikla(By.xpath(kart(baslik) + "//button[normalize-space()='Düzenle']"));
        gorunen(By.xpath("//h2[normalize-space()='Görevi Güncelle']"));
        secimYap(DURUM, yeniDurum);
        tikla(GUNCELLE);
        return this;
    }

    public ProjeDetaySayfasi gorevSil(String baslik) {
        tikla(By.xpath(kart(baslik) + "//button[normalize-space()='Sil']"));
        onayPenceresiniOnayla();
        return this;
    }

    public GorevDetayPenceresi detayAc(String baslik) {
        tikla(By.xpath(kart(baslik) + "//button[normalize-space()='Detay']"));
        return new GorevDetayPenceresi(surucu).gorunmesiniBekle(baslik);
    }

    public void gorevinAtamasiniKabulEt(String baslik) {
        tikla(By.xpath(kart(baslik) + "//button[normalize-space()='Kabul Et']"));
    }
}
