package com.teamtime.ajan.kesif;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class KabulEdilenRisklerTests {

    @TempDir
    Path kok;

    @Test
    void eslesenBulguAyrilirEslesmeyenKalirEskiSatirBildirilir() throws IOException {
        yaz("# aciklama", "GET /a | 5 | bilincli", "GET /eski | 5 | artik yok");
        var kontrol = new KesifSonucu.Kontrol(5, "ad", 1, List.of(bulgu("GET /a"), bulgu("GET /b")));
        // Ayni uc noktanin baska kontroldeki bulgusu istisnaya girmez
        var baska = new KesifSonucu.Kontrol(3, "ad", 0, List.of(bulgu("GET /a")));

        var ayrim = KabulEdilenRiskler.oku(kok).ayir(List.of(baska, kontrol), List.of());

        assertEquals(List.of(bulgu("GET /a")), ayrim.kontroller().get(0).kalan());
        assertEquals(List.of(bulgu("GET /b")), ayrim.kontroller().get(1).kalan());
        assertEquals(List.of(new KesifSonucu.KabulEdilen(5, "GET /a", "bilincli", "200")), ayrim.kabulEdilen());
        assertEquals(List.of("GET /eski | 5"), ayrim.kullanilmayan());
    }

    @Test
    void kontrolAltiYalnizcaUyariyiKabulEderHassasAlanIhlaliniEtmez() throws IOException {
        yaz("GET /a | 6 | ayni takim");
        var hassas = new KesifSonucu.Kontrol(6, "ad", 0, List.of(bulgu("GET /a")));

        var ayrim = KabulEdilenRiskler.oku(kok).ayir(List.of(hassas), List.of(bulgu("GET /a"), bulgu("GET /b")));

        assertEquals(List.of(bulgu("GET /a")), ayrim.kontroller().get(0).kalan());
        assertEquals(List.of(bulgu("GET /b")), ayrim.uyarilar());
        assertEquals(List.of(new KesifSonucu.KabulEdilen(6, "GET /a", "ayni takim", "200")), ayrim.kabulEdilen());
    }

    @Test
    void gerekcesizSatirReddedilir() throws IOException {
        yaz("GET /a | 5 |");

        assertThrows(IOException.class, () -> KabulEdilenRiskler.oku(kok));
    }

    private void yaz(String... satirlar) throws IOException {
        Path dosya = kok.resolve(KabulEdilenRiskler.YOL);
        Files.createDirectories(dosya.getParent());
        Files.write(dosya, List.of(satirlar));
    }

    private static KesifSonucu.Bulgu bulgu(String uc) {
        return new KesifSonucu.Bulgu(uc, uc, "ayni", "200");
    }
}
