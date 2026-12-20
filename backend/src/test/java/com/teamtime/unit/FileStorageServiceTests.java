package com.teamtime.unit;

import com.teamtime.service.FileStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// Servisin taklit edilecek bağımlılığı yok; yalnızca dizin yolu aldığı için elle kurulur.
@ExtendWith(MockitoExtension.class)
class FileStorageServiceTests {

    private static final String PNG = "89504E470D0A1A0A00000000";
    private static final String JPEG = "FFD8FFE000104A4649460000";
    private static final String WEBP = "524946460000000057454250";

    @TempDir
    Path geciciDizin;

    private Path depoDizini;
    private FileStorageService depoServisi;

    @BeforeEach
    void ayarla() {
        depoDizini = geciciDizin.resolve("profil");
        depoServisi = new FileStorageService(depoDizini.toString());
    }

    @Test
    @DisplayName("kurucu: depo dizini oluşturulur")
    void depoDiziniOlusturulur() {
        // Hazırla
        Path yeni = geciciDizin.resolve("a").resolve("b");

        // Çalıştır
        new FileStorageService(yeni.toString());

        // Kontrol et
        assertTrue(Files.isDirectory(yeni));
    }

    @Test
    @DisplayName("kurucu: dizin oluşturulamazsa hata fırlatılır")
    void dizinOlusturulamazsaHataVerir() throws IOException {
        // Hazırla
        Path dosya = Files.createFile(geciciDizin.resolve("dosya"));

        // Çalıştır
        RuntimeException hata = assertThrows(RuntimeException.class,
                () -> new FileStorageService(dosya.resolve("alt").toString()));

        // Kontrol et
        assertEquals("Could not create the directory where the uploaded files will be stored.", hata.getMessage());
    }

    @ParameterizedTest
    @CsvSource({PNG + ",.png", JPEG + ",.jpg", WEBP + ",.webp"})
    @DisplayName("storeProfileImage: resim kaydedilir, okunduğunda içerik aynıdır")
    void resimKaydedilirVeOkunur(String onaltilik, String uzanti) throws IOException {
        // Hazırla
        byte[] icerik = baytlar(onaltilik);

        // Çalıştır
        String ad = depoServisi.storeProfileImage(dosya("resim.bin", icerik));

        // Kontrol et
        assertTrue(ad.endsWith(uzanti));
        assertArrayEquals(icerik, Files.readAllBytes(depoDizini.resolve(ad)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"../../kacis.png", "..\\..\\kacis.png", "/etc/passwd", "C:\\Windows\\a.png", "bosluk ve ş.png"})
    @DisplayName("storeProfileImage: istemcinin dosya adı kullanılmaz, rastgele güvenli ad üretilir")
    void istemciDosyaAdiKullanilmaz(String kotuAd) {
        // Hazırla
        MultipartFile dosya = dosya(kotuAd, baytlar(PNG));

        // Çalıştır
        String ad = depoServisi.storeProfileImage(dosya);

        // Kontrol et
        assertTrue(ad.matches("[0-9a-f-]{36}\\.png"));
        assertTrue(Files.exists(depoDizini.resolve(ad)));
    }

    @Test
    @DisplayName("storeProfileImage: boş dosya reddedilir")
    void bosDosyaReddedilir() {
        // Hazırla
        MultipartFile dosya = dosya("a.png", new byte[0]);

        // Çalıştır
        IllegalArgumentException hata = assertThrows(IllegalArgumentException.class,
                () -> depoServisi.storeProfileImage(dosya));

        // Kontrol et
        assertEquals("Failed to store empty file.", hata.getMessage());
    }

    @Test
    @DisplayName("storeProfileImage: 12 bayttan kısa dosya reddedilir")
    void kisaDosyaReddedilir() {
        // Hazırla
        MultipartFile dosya = dosya("a.png", baytlar("89504E470D0A1A0A"));

        // Çalıştır
        IllegalArgumentException hata = assertThrows(IllegalArgumentException.class,
                () -> depoServisi.storeProfileImage(dosya));

        // Kontrol et
        assertEquals("Invalid file format.", hata.getMessage());
    }

    static Stream<String> desteklenmeyenIcerikler() {
        Stream<String> bozukPng = bozulmus(PNG, 0, 1, 2, 3, 4, 5, 6, 7);
        Stream<String> bozukJpeg = bozulmus(JPEG, 1, 2);
        Stream<String> bozukWebp = bozulmus(WEBP, 1, 2, 3, 8, 9, 10, 11);
        Stream<String> digerleri = Stream.of("255044462D312E3400000000", "474946383961000000000000");
        return Stream.of(bozukPng, bozukJpeg, bozukWebp, digerleri).flatMap(akis -> akis);
    }

    @ParameterizedTest
    @MethodSource("desteklenmeyenIcerikler")
    @DisplayName("storeProfileImage: desteklenmeyen içerik reddedilir ve dosya yazılmaz")
    void desteklenmeyenIcerikReddedilir(String onaltilik) throws IOException {
        // Hazırla
        MultipartFile dosya = dosya("a.png", baytlar(onaltilik));

        // Çalıştır
        assertThrows(IllegalArgumentException.class, () -> depoServisi.storeProfileImage(dosya));

        // Kontrol et
        try (Stream<Path> dosyalar = Files.list(depoDizini)) {
            assertEquals(0, dosyalar.count());
        }
    }

    @Test
    @DisplayName("storeProfileImage: okuma hatası RuntimeException olur")
    void okumaHatasiSarmalanir() throws IOException {
        // Hazırla
        MultipartFile dosya = mock(MultipartFile.class);
        when(dosya.getInputStream())
                .thenReturn(new ByteArrayInputStream(baytlar(PNG)))
                .thenThrow(new IOException("disk"));

        // Çalıştır
        RuntimeException hata = assertThrows(RuntimeException.class, () -> depoServisi.storeProfileImage(dosya));

        // Kontrol et
        assertEquals("Could not store file. Please try again!", hata.getMessage());
        assertInstanceOf(IOException.class, hata.getCause());
    }

    @Test
    @DisplayName("deleteProfileImage: kayıtlı resim silinir")
    void resimSilinir() {
        // Hazırla
        String ad = depoServisi.storeProfileImage(dosya("a.png", baytlar(PNG)));

        // Çalıştır
        depoServisi.deleteProfileImage(ad);

        // Kontrol et
        assertFalse(Files.exists(depoDizini.resolve(ad)));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"olmayan.png"})
    @DisplayName("deleteProfileImage: null, boş veya olmayan ad sorunsuz geçilir")
    void gecersizAdSorunsuzGecilir(String ad) {
        // Hazırla
        Path dizin = depoDizini;

        // Çalıştır
        assertDoesNotThrow(() -> depoServisi.deleteProfileImage(ad));

        // Kontrol et
        assertTrue(Files.isDirectory(dizin));
    }

    @ParameterizedTest
    @ValueSource(strings = {"../gizli.txt", "alt/../../gizli.txt", "MUTLAK"})
    @DisplayName("deleteProfileImage: depo dışındaki dosya silinemez (yol geçişi)")
    void yolGecisiIleDosyaSilinemez(String deneme) throws IOException {
        // Hazırla
        Path gizli = Files.createFile(geciciDizin.resolve("gizli.txt"));
        String ad = deneme.equals("MUTLAK") ? gizli.toAbsolutePath().toString() : deneme;

        // Çalıştır
        depoServisi.deleteProfileImage(ad);

        // Kontrol et
        assertTrue(Files.exists(gizli));
    }

    @Test
    @DisplayName("deleteProfileImage: silme hatası yutulur")
    void silmeHatasiYutulur() throws IOException {
        // Hazırla
        Path dolu = Files.createDirectory(depoDizini.resolve("dolu"));
        Files.createFile(dolu.resolve("icerik"));

        // Çalıştır
        assertDoesNotThrow(() -> depoServisi.deleteProfileImage("dolu"));

        // Kontrol et
        assertTrue(Files.exists(dolu));
    }

    private static Stream<String> bozulmus(String onaltilik, int... konumlar) {
        return Arrays.stream(konumlar)
                .mapToObj(i -> onaltilik.substring(0, i * 2) + "01" + onaltilik.substring(i * 2 + 2));
    }

    private byte[] baytlar(String onaltilik) {
        return HexFormat.of().parseHex(onaltilik);
    }

    private MockMultipartFile dosya(String ad, byte[] icerik) {
        return new MockMultipartFile("file", ad, "application/octet-stream", icerik);
    }
}
