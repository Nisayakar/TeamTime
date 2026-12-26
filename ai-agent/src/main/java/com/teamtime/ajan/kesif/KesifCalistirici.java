package com.teamtime.ajan.kesif;

import com.teamtime.ajan.Gizlilik;
import com.teamtime.ajan.llm.HttpTasima;
import com.teamtime.ajan.llm.LlmZinciri;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Calisan E2E ortamina karsi deterministik kontrolleri ve LLM senaryolarini yurutur. */
public final class KesifCalistirici {

    public record Hedef(String apiAdresi, String mailpitAdresi, String adminEposta, String adminSifresi) {
    }

    private final Hedef hedef;
    private final HttpTasima tasima;
    private final Gizlilik gizlilik;
    private final LlmZinciri llm;
    private final Duration postaBekleme;

    public KesifCalistirici(Hedef hedef, HttpTasima tasima, Gizlilik gizlilik, LlmZinciri llm) {
        this(hedef, tasima, gizlilik, llm, Duration.ofSeconds(20));
    }

    KesifCalistirici(Hedef hedef, HttpTasima tasima, Gizlilik gizlilik, LlmZinciri llm, Duration postaBekleme) {
        this.hedef = hedef;
        this.tasima = tasima;
        this.gizlilik = gizlilik;
        this.llm = llm;
        this.postaBekleme = postaBekleme;
    }

    public KesifSonucu calistir(Path kok) throws IOException {
        Istemci api = new Istemci(hedef.apiAdresi(), tasima, gizlilik);
        OrtamKurucu kurucu = new OrtamKurucu(api, hedef.mailpitAdresi(), tasima, postaBekleme);
        if (hedef.adminSifresi() == null || hedef.adminSifresi().isBlank()) {
            throw new IOException("E2E_ADMIN_PASSWORD tanimli degil (e2e/.env).");
        }
        UcKatalogu katalog = UcKatalogu.oku(kok);
        // Bozuk istisna dosyasi, test verisi olusturulmadan once bildirilir
        KabulEdilenRiskler riskler = KabulEdilenRiskler.oku(kok);
        List<String> notlar = new ArrayList<>();
        Kontroller.Defter defter = new Kontroller.Defter();
        Kontroller kontroller = new Kontroller(api, katalog, defter, kurucu, notlar);
        List<KesifSonucu.Senaryo> senaryolar = new ArrayList<>();
        try {
            // Admin girisi ayni zamanda hedefin E2E ortami oldugunun denetimidir; hicbir veri olusmadan yapilir
            Kullanici admin = kurucu.giris("admin", hedef.adminEposta(), hedef.adminSifresi(), "e2e_admin");
            Map<String, String> hesaplar = new HashMap<>();
            hesaplar.put(admin.eposta(), "admin");
            api.gozlemci((istek, yanit) -> kontroller.yanitiTara(istek, yanit, hesaplar));
            Kullanici a = hesap(kurucu, "A", hesaplar);
            Kullanici b = hesap(kurucu, "B", hesaplar);
            Kullanici c = hesap(kurucu, "C", hesaplar);
            Kullanici d = hesap(kurucu, "D", hesaplar);
            OrtamKurucu.Kaynaklar kaynakA = kurucu.kaynaklar(a, c, d);
            // Ekip uyesi e-postalari da taransin diye A'nin takimina bir uye eklenir
            api.gonder("POST", "/api/teams/" + kaynakA.takim() + "/members", a,
                    Istemci.Govde.json(Map.of("userId", d.id(), "role", "MEMBER")));
            api.gonder("GET", "/api/teams/" + kaynakA.takim() + "/members", d, null);
            api.gonder("GET", "/api/users/search?query=ajan_", b, null);
            api.gonder("GET", "/api/profile", a, null);

            kontroller.tokensiz();
            kontroller.adminDisi(b, c.id());
            kontroller.hesapAyirtEtme();
            // D, A'nin takiminin uyesi oldugu icin IDOR'da yalnizca B kullanilir
            kontroller.idor(kaynakA, b);

            // Senaryolar ve bozuk girdiler icin yeni kaynaklar: IDOR ihlali oncekileri silmis olabilir
            Kullanici e = hesap(kurucu, "A", hesaplar);
            Kullanici f = hesap(kurucu, "B", hesaplar);
            OrtamKurucu.Kaynaklar kaynakE = kurucu.kaynaklar(e, c, d);
            senaryolar.addAll(new SenaryoCalistirici(api, katalog).calistir(llm,
                    SenaryoCalistirici.yerTutucular(kaynakE, f), Map.of("A", e, "B", f, "admin", admin), notlar));

            Kullanici g = hesap(kurucu, "G", hesaplar);
            kontroller.bozukGirdi(kurucu.kaynaklar(g, c, d), admin);
        } catch (OrtamKurucu.KurulumHatasi h) {
            throw new IOException("Kesif hazirligi basarisiz: " + gizlilik.maskele(h.getMessage()));
        }
        notlar.addAll(llm.notlar());
        if (llm.kullanilan().isEmpty()) {
            notlar.add("LLM senaryolari calistirilmadi (LLM yok); deterministik kontroller etkilenmez.");
        }
        KabulEdilenRiskler.Ayrim ayrim = riskler.ayir(defter.kontroller(),
                List.copyOf(defter.uyarilar.values()));
        return new KesifSonucu(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")),
                hedef.apiAdresi(), notlar, ayrim.kontroller(), ayrim.uyarilar(), senaryolar,
                katalog.uclar().stream()
                        .filter(u -> katalog.erisim().erisim(u.yol()) == ErisimKurallari.Erisim.HERKES)
                        .map(u -> u.ad()).toList(),
                ayrim.kabulEdilen(), ayrim.kullanilmayan());
    }

    private static Kullanici hesap(OrtamKurucu kurucu, String etiket, Map<String, String> hesaplar) {
        Kullanici k = kurucu.kullanici(etiket);
        hesaplar.put(k.eposta(), etiket);
        return k;
    }
}
