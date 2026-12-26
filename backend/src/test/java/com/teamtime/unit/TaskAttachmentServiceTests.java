package com.teamtime.unit;

import com.teamtime.dto.TaskAttachmentResponse;
import com.teamtime.entity.Project;
import com.teamtime.entity.Task;
import com.teamtime.entity.TaskAttachment;
import com.teamtime.entity.Team;
import com.teamtime.entity.TeamMember;
import com.teamtime.entity.User;
import com.teamtime.exception.ResourceNotFoundException;
import com.teamtime.repository.TaskAttachmentRepository;
import com.teamtime.repository.TaskRepository;
import com.teamtime.repository.TeamMemberRepository;
import com.teamtime.service.TaskAttachmentService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.util.unit.DataSize;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TaskAttachmentServiceTests {

    private static final Long KULLANICI_ID = 1L;
    private static final Long DIGER_ID = 2L;
    private static final Long TAKIM_ID = 10L;
    private static final Long GOREV_ID = 20L;
    private static final Long EK_ID = 30L;
    private static final int SINIR = 1024 * 1024;
    private static final String TURKCE_LOCALE = "turkceLocale";
    private static final String PNG = "89504E470D0A1A0A00000000";
    private static final String PDF = "255044462D312E3400000000";
    private static final String JPEG = "FFD8FFE000104A4649460000";
    private static final String WEBP = "524946460000000057454250";

    @Mock
    private TaskRepository gorevDeposu;

    @Mock
    private TaskAttachmentRepository ekDeposu;

    @Mock
    private TeamMemberRepository uyeDeposu;

    @Spy
    private DataSize enBuyukBoyut = DataSize.ofBytes(SINIR);

    @InjectMocks
    private TaskAttachmentService ekServisi;

    @TempDir
    Path geciciDizin;

    private Path yuklemeDizini;
    private Locale eskiLocale;

    @BeforeEach
    void ayarla(TestInfo testBilgisi) {
        yuklemeDizini = geciciDizin.resolve("yuklemeler");
        ReflectionTestUtils.setField(ekServisi, "uploadDir", yuklemeDizini.toString());
        eskiLocale = Locale.getDefault();
        if (testBilgisi.getTags().contains(TURKCE_LOCALE)) {
            Locale.setDefault(new Locale("tr", "TR"));
        }
    }

    @AfterEach
    void localeGeriYukle() {
        Locale.setDefault(eskiLocale);
    }

    // ---------------- yükleme ----------------

    @ParameterizedTest
    @CsvSource({
            PNG + ",resim.png,image/png,.png",
            PDF + ",belge.pdf,application/pdf,.pdf",
            JPEG + ",foto.jpg,image/jpeg,.jpg",
            JPEG + ",foto.jpeg,image/jpeg,.jpeg",
            WEBP + ",resim.webp,image/webp,.webp",
            PNG + ",uzantisiz,image/png,.png",
            PDF + ",yanlis.png,application/pdf,.pdf",
            JPEG + ",yanlis.pdf,image/jpeg,.jpg",
            WEBP + ",yanlis.jpg,image/webp,.webp"
    })
    @DisplayName("uploadAttachment: desteklenen içerik diske yazılır ve içerik türüne uygun uzantı verilir")
    void desteklenenDosyaYuklenir(String onaltilik, String ad, String tur, String uzanti) throws IOException {
        // Hazırla
        kisiselGorevHazirla();
        kaydetmeyiHazirla();
        byte[] icerik = baytlar(onaltilik);

        // Çalıştır
        TaskAttachmentResponse yanit = ekServisi.uploadAttachment(GOREV_ID, dosya(ad, icerik), KULLANICI_ID);

        // Kontrol et
        assertEquals(GOREV_ID, yanit.getTaskId());
        assertEquals(ad, yanit.getFileName());
        assertEquals(tur, yanit.getContentType());
        assertEquals((long) icerik.length, yanit.getFileSize());
        assertNotNull(yanit.getCreatedAt());

        Path yazilan = tekDosya();
        assertTrue(yazilan.getFileName().toString().endsWith(uzanti));
        assertArrayEquals(icerik, Files.readAllBytes(yazilan));
    }

    @Test
    @DisplayName("uploadAttachment: dosya adı yoksa uzantı içerikten belirlenir")
    void dosyaAdiYoksaUzantiIceriktenBelirlenir() throws IOException {
        // Hazırla
        kisiselGorevHazirla();
        kaydetmeyiHazirla();
        MultipartFile dosya = mock(MultipartFile.class);
        when(dosya.getSize()).thenReturn(12L);
        when(dosya.getBytes()).thenReturn(baytlar(PNG));

        // Çalıştır
        ekServisi.uploadAttachment(GOREV_ID, dosya, KULLANICI_ID);

        // Kontrol et
        assertTrue(tekDosya().getFileName().toString().endsWith(".png"));
    }

    @ParameterizedTest
    @Tag(TURKCE_LOCALE)
    @CsvSource({
            PNG + ",RESIM.PNG,.png",
            PDF + ",BELGE.PDF,.pdf",
            JPEG + ",FOTO.JPEG,.jpeg",
            WEBP + ",RESIM.WEBP,.webp"
    })
    @DisplayName("uploadAttachment: Türkçe locale altında büyük harfli uzantı kabul edilir")
    void buyukHarfliUzantiKabulEdilir(String onaltilik, String ad, String uzanti) throws IOException {
        // Hazırla
        kisiselGorevHazirla();
        kaydetmeyiHazirla();

        // Çalıştır
        ekServisi.uploadAttachment(GOREV_ID, dosya(ad, baytlar(onaltilik)), KULLANICI_ID);

        // Kontrol et
        assertTrue(tekDosya().getFileName().toString().endsWith(uzanti));
    }

    @Test
    @DisplayName("uploadAttachment: görev yoksa hata fırlatılır")
    void olmayanGoreveYuklenemez() {
        // Hazırla
        when(gorevDeposu.findById(GOREV_ID)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(ResourceNotFoundException.class,
                () -> ekServisi.uploadAttachment(GOREV_ID, dosya("a.png", baytlar(PNG)), KULLANICI_ID));

        // Kontrol et
        verifyNoInteractions(ekDeposu);
    }

    @Test
    @DisplayName("uploadAttachment: 255 karakterden uzun dosya adı reddedilir ve kayıt yapılmaz")
    void uzunDosyaAdiReddedilir() {
        // Hazırla
        kisiselGorevHazirla();
        String ad = "a".repeat(252) + ".png";

        // Çalıştır
        assertThrows(IllegalArgumentException.class,
                () -> ekServisi.uploadAttachment(GOREV_ID, dosya(ad, baytlar(PNG)), KULLANICI_ID));

        // Kontrol et
        verify(ekDeposu, never()).save(any());
    }

    @Test
    @DisplayName("uploadAttachment: boş dosya reddedilir")
    void bosDosyaReddedilir() {
        // Hazırla
        kisiselGorevHazirla();

        // Çalıştır
        IllegalArgumentException hata = assertThrows(IllegalArgumentException.class,
                () -> ekServisi.uploadAttachment(GOREV_ID, dosya("a.png", new byte[0]), KULLANICI_ID));

        // Kontrol et
        assertEquals("Boş dosya yüklenemez", hata.getMessage());
        verifyNoInteractions(ekDeposu);
    }

    @Test
    @DisplayName("uploadAttachment: sınırı aşan dosya reddedilir")
    void sinirUstuDosyaReddedilir() {
        // Hazırla
        kisiselGorevHazirla();
        byte[] icerik = new byte[SINIR + 1];

        // Çalıştır
        IllegalArgumentException hata = assertThrows(IllegalArgumentException.class,
                () -> ekServisi.uploadAttachment(GOREV_ID, dosya("a.png", icerik), KULLANICI_ID));

        // Kontrol et
        assertEquals("Dosya en fazla 1 MB olabilir.", hata.getMessage());
        verifyNoInteractions(ekDeposu);
    }

    @Test
    @DisplayName("uploadAttachment: tam sınır boyutundaki dosya kabul edilir")
    void sinirBoyutundakiDosyaKabulEdilir() throws IOException {
        // Hazırla
        kisiselGorevHazirla();
        kaydetmeyiHazirla();
        byte[] icerik = new byte[SINIR];
        System.arraycopy(baytlar(PNG), 0, icerik, 0, 12);

        // Çalıştır
        TaskAttachmentResponse yanit = ekServisi.uploadAttachment(GOREV_ID, dosya("a.png", icerik), KULLANICI_ID);

        // Kontrol et
        assertEquals((long) SINIR, yanit.getFileSize());
    }

    static Stream<String> gecersizIcerikler() {
        return Stream.of(
                "895000",                   // 4 bayttan kısa
                "474946383961000000000000", // GIF
                "4D5A90000300000004000000", // exe
                "89004E47", "89500047", "89504E00",
                "25004446", "25500046", "25504400",
                "FF00FF00", "FFD80000",
                "5249464600000000",         // 12 bayttan kısa RIFF
                "520046460000000057454250", "524900460000000057454250", "524946000000000057454250",
                "524946460000000000454250", "524946460000000057004250",
                "524946460000000057450050", "524946460000000057454200");
    }

    @ParameterizedTest
    @MethodSource("gecersizIcerikler")
    @DisplayName("uploadAttachment: izin verilmeyen içerik reddedilir ve diske yazılmaz")
    void izinVerilmeyenIcerikReddedilir(String onaltilik) {
        // Hazırla
        kisiselGorevHazirla();

        // Çalıştır
        IllegalArgumentException hata = assertThrows(IllegalArgumentException.class,
                () -> ekServisi.uploadAttachment(GOREV_ID, dosya("a.png", baytlar(onaltilik)), KULLANICI_ID));

        // Kontrol et
        assertTrue(hata.getMessage().startsWith("Geçersiz dosya formatı"));
        assertFalse(Files.exists(yuklemeDizini));
        verifyNoInteractions(ekDeposu);
    }

    @Test
    @DisplayName("uploadAttachment: kişisel projede sahibi olmayan yükleyemez")
    void kisiselProjedeBaskasiYukleyemez() {
        // Hazırla
        kisiselGorevHazirla();

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> ekServisi.uploadAttachment(GOREV_ID, dosya("a.png", baytlar(PNG)), DIGER_ID));

        // Kontrol et
        verifyNoInteractions(ekDeposu);
    }

    @ParameterizedTest
    @ValueSource(strings = {"OWNER", "ADMIN", "MEMBER"})
    @DisplayName("uploadAttachment: takım üyesi yükleyebilir")
    void takimUyesiYukler(String rol) throws IOException {
        // Hazırla
        takimGoreviHazirla();
        uyelikHazirla(rol);
        kaydetmeyiHazirla();

        // Çalıştır
        TaskAttachmentResponse yanit = ekServisi.uploadAttachment(GOREV_ID, dosya("a.png", baytlar(PNG)), DIGER_ID);

        // Kontrol et
        assertEquals("a.png", yanit.getFileName());
    }

    @Test
    @DisplayName("uploadAttachment: takım üyesi olmayan yükleyemez")
    void uyeOlmayanYukleyemez() {
        // Hazırla
        takimGoreviHazirla();
        uyeDegilHazirla();

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> ekServisi.uploadAttachment(GOREV_ID, dosya("a.png", baytlar(PNG)), DIGER_ID));

        // Kontrol et
        verifyNoInteractions(ekDeposu);
    }

    // ---------------- listeleme ----------------

    @Test
    @DisplayName("getAttachments: proje sahibi ekleri listeler")
    void ekleriListeler() {
        // Hazırla
        Task gorev = kisiselGorevHazirla();
        when(ekDeposu.findByTaskId(GOREV_ID)).thenReturn(List.of(ekOlustur(gorev, geciciDizin.resolve("a.png"))));

        // Çalıştır
        List<TaskAttachmentResponse> yanitlar = ekServisi.getAttachments(GOREV_ID, KULLANICI_ID);

        // Kontrol et
        assertEquals(1, yanitlar.size());
        assertEquals(EK_ID, yanitlar.get(0).getId());
        assertEquals(GOREV_ID, yanitlar.get(0).getTaskId());
    }

    @Test
    @DisplayName("getAttachments: görev yoksa hata fırlatılır")
    void olmayanGorevinEkleriListelenemez() {
        // Hazırla
        when(gorevDeposu.findById(GOREV_ID)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(ResourceNotFoundException.class, () -> ekServisi.getAttachments(GOREV_ID, KULLANICI_ID));

        // Kontrol et
        verifyNoInteractions(ekDeposu);
    }

    @Test
    @DisplayName("getAttachments: kişisel projede başkası listeleyemez")
    void kisiselProjedeBaskasiListeleyemez() {
        // Hazırla
        kisiselGorevHazirla();

        // Çalıştır
        assertThrows(AccessDeniedException.class, () -> ekServisi.getAttachments(GOREV_ID, DIGER_ID));

        // Kontrol et
        verifyNoInteractions(ekDeposu);
    }

    @ParameterizedTest
    @ValueSource(strings = {"OWNER", "ADMIN", "MEMBER"})
    @DisplayName("getAttachments: takım üyesi listeleyebilir")
    void takimUyesiListeler(String rol) {
        // Hazırla
        takimGoreviHazirla();
        uyelikHazirla(rol);

        // Çalıştır
        List<TaskAttachmentResponse> yanitlar = ekServisi.getAttachments(GOREV_ID, DIGER_ID);

        // Kontrol et
        assertTrue(yanitlar.isEmpty());
        verify(ekDeposu).findByTaskId(GOREV_ID);
    }

    @Test
    @DisplayName("getAttachments: takım üyesi olmayan listeleyemez")
    void uyeOlmayanListeleyemez() {
        // Hazırla
        takimGoreviHazirla();
        uyeDegilHazirla();

        // Çalıştır
        assertThrows(AccessDeniedException.class, () -> ekServisi.getAttachments(GOREV_ID, DIGER_ID));

        // Kontrol et
        verifyNoInteractions(ekDeposu);
    }

    // ---------------- indirme ----------------

    @Test
    @DisplayName("getAttachmentForDownload: proje sahibi dosyayı alır")
    void sahipDosyayiIndirir() {
        // Hazırla
        TaskAttachment ek = ekHazirla(kisiselGorev(), geciciDizin.resolve("a.png"));

        // Çalıştır
        TaskAttachment sonuc = ekServisi.getAttachmentForDownload(EK_ID, KULLANICI_ID);

        // Kontrol et
        assertSame(ek, sonuc);
    }

    @Test
    @DisplayName("getAttachmentForDownload: ek yoksa hata fırlatılır")
    void olmayanEkIndirilemez() {
        // Hazırla
        when(ekDeposu.findById(EK_ID)).thenReturn(Optional.empty());

        // Çalıştır
        ResourceNotFoundException hata = assertThrows(ResourceNotFoundException.class,
                () -> ekServisi.getAttachmentForDownload(EK_ID, KULLANICI_ID));

        // Kontrol et
        assertEquals("Dosya bulunamadı", hata.getMessage());
    }

    @Test
    @DisplayName("getAttachmentForDownload: kişisel projede başkası indiremez")
    void kisiselProjedeBaskasiIndiremez() {
        // Hazırla
        ekHazirla(kisiselGorev(), geciciDizin.resolve("a.png"));

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> ekServisi.getAttachmentForDownload(EK_ID, DIGER_ID));

        // Kontrol et
        verifyNoInteractions(uyeDeposu);
    }

    @ParameterizedTest
    @ValueSource(strings = {"OWNER", "ADMIN", "MEMBER"})
    @DisplayName("getAttachmentForDownload: takım üyesi indirebilir")
    void takimUyesiIndirir(String rol) {
        // Hazırla
        TaskAttachment ek = ekHazirla(takimGorevi(), geciciDizin.resolve("a.png"));
        uyelikHazirla(rol);

        // Çalıştır
        TaskAttachment sonuc = ekServisi.getAttachmentForDownload(EK_ID, DIGER_ID);

        // Kontrol et
        assertSame(ek, sonuc);
    }

    @Test
    @DisplayName("getAttachmentForDownload: takım üyesi olmayan indiremez")
    void uyeOlmayanIndiremez() {
        // Hazırla
        ekHazirla(takimGorevi(), geciciDizin.resolve("a.png"));
        uyeDegilHazirla();

        // Çalıştır
        assertThrows(AccessDeniedException.class,
                () -> ekServisi.getAttachmentForDownload(EK_ID, DIGER_ID));

        // Kontrol et
        verify(ekDeposu).findById(EK_ID);
    }

    // ---------------- silme ----------------

    @Test
    @DisplayName("deleteAttachment: proje sahibi dosyayı ve kaydı siler")
    void sahipEkiSiler() throws IOException {
        // Hazırla
        Path yol = Files.write(geciciDizin.resolve("a.png"), baytlar(PNG));
        TaskAttachment ek = ekHazirla(kisiselGorev(), yol);

        // Çalıştır
        ekServisi.deleteAttachment(EK_ID, KULLANICI_ID);

        // Kontrol et
        assertFalse(Files.exists(yol));
        verify(ekDeposu).delete(ek);
    }

    @ParameterizedTest
    @ValueSource(strings = {"OWNER", "ADMIN"})
    @DisplayName("deleteAttachment: takım sahibi ve yöneticisi silebilir")
    void takimYoneticisiEkiSiler(String rol) throws IOException {
        // Hazırla
        Path yol = Files.write(geciciDizin.resolve("a.png"), baytlar(PNG));
        TaskAttachment ek = ekHazirla(takimGorevi(), yol);
        uyelikHazirla(rol);

        // Çalıştır
        ekServisi.deleteAttachment(EK_ID, DIGER_ID);

        // Kontrol et
        assertFalse(Files.exists(yol));
        verify(ekDeposu).delete(ek);
    }

    @Test
    @DisplayName("deleteAttachment: ek yoksa hata fırlatılır")
    void olmayanEkSilinemez() {
        // Hazırla
        when(ekDeposu.findById(EK_ID)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(ResourceNotFoundException.class, () -> ekServisi.deleteAttachment(EK_ID, KULLANICI_ID));

        // Kontrol et
        verify(ekDeposu, never()).delete(any(TaskAttachment.class));
    }

    @Test
    @DisplayName("deleteAttachment: kişisel projede başkası silemez")
    void kisiselProjedeBaskasiSilemez() throws IOException {
        // Hazırla
        Path yol = Files.write(geciciDizin.resolve("a.png"), baytlar(PNG));
        ekHazirla(kisiselGorev(), yol);

        // Çalıştır
        assertThrows(AccessDeniedException.class, () -> ekServisi.deleteAttachment(EK_ID, DIGER_ID));

        // Kontrol et
        assertTrue(Files.exists(yol));
        verify(ekDeposu, never()).delete(any(TaskAttachment.class));
    }

    @Test
    @DisplayName("deleteAttachment: takım üyesi olmayan silemez")
    void uyeOlmayanSilemez() throws IOException {
        // Hazırla
        Path yol = Files.write(geciciDizin.resolve("a.png"), baytlar(PNG));
        ekHazirla(takimGorevi(), yol);
        uyeDegilHazirla();

        // Çalıştır
        assertThrows(AccessDeniedException.class, () -> ekServisi.deleteAttachment(EK_ID, DIGER_ID));

        // Kontrol et
        assertTrue(Files.exists(yol));
        verify(ekDeposu, never()).delete(any(TaskAttachment.class));
    }

    @Test
    @DisplayName("deleteAttachment: dosya silinemese de kayıt silinir")
    void dosyaSilinemeseDeKayitSilinir() throws IOException {
        // Hazırla
        TaskAttachment ek = ekHazirla(kisiselGorev(), doluDizin());

        // Çalıştır
        assertDoesNotThrow(() -> ekServisi.deleteAttachment(EK_ID, KULLANICI_ID));

        // Kontrol et
        verify(ekDeposu).delete(ek);
    }

    @Test
    @DisplayName("deleteAttachmentsForTask: görevin tüm dosyaları ve kayıtları silinir")
    void gorevinTumEkleriSilinir() throws IOException {
        // Hazırla
        Path birinci = Files.write(geciciDizin.resolve("a.png"), baytlar(PNG));
        Path ikinci = Files.write(geciciDizin.resolve("b.pdf"), baytlar(PDF));
        List<TaskAttachment> ekler = List.of(
                ekOlustur(kisiselGorev(), birinci),
                ekOlustur(kisiselGorev(), doluDizin()),
                ekOlustur(kisiselGorev(), ikinci));
        when(ekDeposu.findByTaskId(GOREV_ID)).thenReturn(ekler);

        // Çalıştır
        ekServisi.deleteAttachmentsForTask(GOREV_ID);

        // Kontrol et
        assertFalse(Files.exists(birinci));
        assertFalse(Files.exists(ikinci));
        verify(ekDeposu).deleteAll(ekler);
    }

    // ---------------- yardımcılar ----------------

    private byte[] baytlar(String onaltilik) {
        return HexFormat.of().parseHex(onaltilik);
    }

    private MockMultipartFile dosya(String ad, byte[] icerik) {
        return new MockMultipartFile("file", ad, "application/octet-stream", icerik);
    }

    private Path doluDizin() throws IOException {
        Path dizin = Files.createDirectory(geciciDizin.resolve("dolu"));
        Files.createFile(dizin.resolve("icerik"));
        return dizin;
    }

    private Path tekDosya() throws IOException {
        try (Stream<Path> dosyalar = Files.list(yuklemeDizini)) {
            List<Path> liste = dosyalar.toList();
            assertEquals(1, liste.size());
            return liste.get(0);
        }
    }

    private void kaydetmeyiHazirla() {
        when(ekDeposu.save(any(TaskAttachment.class))).thenAnswer(cagri -> cagri.getArgument(0));
    }

    private Task kisiselGorev() {
        Project proje = new Project();
        proje.setUser(new User(KULLANICI_ID, "Ali", "Kaya", "alikaya", "ali@ornek.com", "parola"));
        return new Task(GOREV_ID, "Rapor", null, "YAPILACAK", proje);
    }

    private Task takimGorevi() {
        Task gorev = kisiselGorev();
        Team takim = new Team();
        takim.setId(TAKIM_ID);
        gorev.getProject().setTeam(takim);
        return gorev;
    }

    private Task kisiselGorevHazirla() {
        Task gorev = kisiselGorev();
        when(gorevDeposu.findById(GOREV_ID)).thenReturn(Optional.of(gorev));
        return gorev;
    }

    private void takimGoreviHazirla() {
        when(gorevDeposu.findById(GOREV_ID)).thenReturn(Optional.of(takimGorevi()));
    }

    private void uyelikHazirla(String rol) {
        TeamMember uye = new TeamMember();
        uye.setRole(rol);
        when(uyeDeposu.findByTeamIdAndUserId(TAKIM_ID, DIGER_ID)).thenReturn(Optional.of(uye));
    }

    private void uyeDegilHazirla() {
        when(uyeDeposu.findByTeamIdAndUserId(TAKIM_ID, DIGER_ID)).thenReturn(Optional.empty());
    }

    private TaskAttachment ekOlustur(Task gorev, Path yol) {
        TaskAttachment ek = new TaskAttachment();
        ek.setId(EK_ID);
        ek.setTask(gorev);
        ek.setFileName(yol.getFileName().toString());
        ek.setFilePath(yol.toString());
        ek.setContentType("image/png");
        ek.setFileSize(12L);
        return ek;
    }

    private TaskAttachment ekHazirla(Task gorev, Path yol) {
        TaskAttachment ek = ekOlustur(gorev, yol);
        when(ekDeposu.findById(EK_ID)).thenReturn(Optional.of(ek));
        return ek;
    }
}
