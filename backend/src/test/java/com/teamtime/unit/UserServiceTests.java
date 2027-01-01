package com.teamtime.unit;

import com.teamtime.dto.EmailChangeCodeRequest;
import com.teamtime.dto.LoginRequest;
import com.teamtime.entity.SystemRole;
import com.teamtime.exception.AccountBlockedException;
import com.teamtime.dto.LoginResponse;
import com.teamtime.dto.PasswordResetCodeRequest;
import com.teamtime.dto.ProfileResponse;
import com.teamtime.dto.RegisterCodeRequest;
import com.teamtime.dto.RegisterRequest;
import com.teamtime.dto.ResendRegistrationCodeRequest;
import com.teamtime.dto.ResetPasswordRequest;
import com.teamtime.dto.UpdatePasswordRequest;
import com.teamtime.dto.UpdateProfileRequest;
import com.teamtime.dto.UserSearchResponse;
import com.teamtime.dto.VerifyEmailChangeRequest;
import com.teamtime.dto.VerifyPasswordResetCodeRequest;
import com.teamtime.dto.VerifyRegistrationRequest;
import com.teamtime.entity.EmailChangeRequest;
import com.teamtime.entity.PasswordResetRequest;
import com.teamtime.entity.PendingRegistration;
import com.teamtime.entity.Project;
import com.teamtime.entity.Task;
import com.teamtime.entity.Team;
import com.teamtime.entity.TeamMember;
import com.teamtime.entity.User;
import com.teamtime.exception.ConflictException;
import com.teamtime.exception.DuplicateEmailException;
import com.teamtime.exception.DuplicateUsernameException;
import com.teamtime.exception.EmailDeliveryException;
import com.teamtime.exception.InvalidCredentialsException;
import com.teamtime.exception.ResendCooldownException;
import com.teamtime.exception.ResourceNotFoundException;
import com.teamtime.exception.TooManyVerificationAttemptsException;
import com.teamtime.exception.VerificationCodeException;
import com.teamtime.repository.EmailChangeRequestRepository;
import com.teamtime.repository.NotificationRepository;
import com.teamtime.repository.PasswordResetRequestRepository;
import com.teamtime.repository.PendingRegistrationRepository;
import com.teamtime.repository.ProjectRepository;
import com.teamtime.repository.TaskAssignmentHistoryRepository;
import com.teamtime.repository.TaskCommentRepository;
import com.teamtime.repository.TaskRepository;
import com.teamtime.repository.TeamInvitationRepository;
import com.teamtime.repository.TeamMemberRepository;
import com.teamtime.repository.TeamRepository;
import com.teamtime.repository.UserRepository;
import com.teamtime.security.JwtService;
import com.teamtime.service.EmailVerificationMailService;
import com.teamtime.service.LoginAttemptLimiter;
import com.teamtime.service.MailOutboxService;
import com.teamtime.service.FileStorageService;
import com.teamtime.service.TaskAttachmentService;
import com.teamtime.service.UserService;
import com.teamtime.service.VerificationCodeGenerator;
import com.teamtime.service.VerificationCodeHashService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.ArrayList;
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
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTests {

    private static final Long KULLANICI_ID = 1L;
    private static final Long DIGER_ID = 2L;
    private static final Long TAKIM_ID = 10L;
    private static final Long PROJE_ID = 30L;
    private static final String EPOSTA = "ali@ornek.com";
    private static final String YENI_EPOSTA = "yeni@ornek.com";
    private static final String KOD = "123456";
    private static final String OZET = "kod-ozeti";
    private static final String TURKCE_LOCALE = "turkceLocale";

    @Mock
    private UserRepository kullaniciDeposu;

    @Mock
    private PendingRegistrationRepository bekleyenKayitDeposu;

    @Mock
    private TaskCommentRepository yorumDeposu;

    @Mock
    private TaskAssignmentHistoryRepository gecmisDeposu;

    @Mock
    private TeamInvitationRepository davetDeposu;

    @Mock
    private TaskAttachmentService ekServisi;

    @Mock
    private PasswordResetRequestRepository sifirlamaDeposu;

    @Mock
    private EmailChangeRequestRepository epostaDegisimDeposu;

    @Mock
    private JwtService jwtServisi;

    @Mock
    private PasswordEncoder sifreleyici;

    @Mock
    private VerificationCodeGenerator kodUretici;

    @Mock
    private VerificationCodeHashService kodOzetleyici;

    @Mock
    private EmailVerificationMailService postaServisi;

    @Mock
    private NotificationRepository bildirimDeposu;

    @Mock
    private TaskRepository gorevDeposu;

    @Mock
    private ProjectRepository projeDeposu;

    @Mock
    private TeamMemberRepository uyeDeposu;

    @Mock
    private TeamRepository takimDeposu;

    @Mock
    private FileStorageService dosyaServisi;

    @Mock
    private MailOutboxService gidenKutusu;

    @Mock
    private LoginAttemptLimiter girisSiniri;

    @InjectMocks
    private UserService kullaniciServisi;

    private Locale eskiLocale;

    @BeforeEach
    void localeAyarla(TestInfo testBilgisi) {
        eskiLocale = Locale.getDefault();
        if (testBilgisi.getTags().contains(TURKCE_LOCALE)) {
            Locale.setDefault(Locale.of("tr", "TR"));
        }
    }

    @AfterEach
    void localeGeriYukle() {
        Locale.setDefault(eskiLocale);
    }

    // ---------------- kayıt: kod isteme ----------------

    @Test
    @DisplayName("requestRegistrationCode: bilgiler normalize edilir, kod ve şifre özetlenerek saklanır, mail gönderilir")
    void kayitKoduUretilirVeOzetlenerekSaklanir() {
        // Hazırla
        kodUretimiHazirla();
        when(sifreleyici.encode("parola123")).thenReturn("sifreli");
        Instant once = Instant.now();

        // Çalıştır
        String sonuc = kullaniciServisi.requestRegistrationCode(
                new RegisterCodeRequest(" Ali ", " Kaya ", " AliKaya ", " Ali@Ornek.com ", "parola123"));

        // Kontrol et
        assertEquals("Doğrulama kodu e-posta adresinize gönderildi", sonuc);
        PendingRegistration kayit = kaydedilenBekleyenKayit();
        assertEquals("Ali", kayit.getFirstName());
        assertEquals("Kaya", kayit.getLastName());
        assertEquals("alikaya", kayit.getUsername());
        assertEquals(EPOSTA, kayit.getEmail());
        assertEquals("sifreli", kayit.getEncodedPassword());
        assertEquals(OZET, kayit.getVerificationCodeHash());
        assertEquals(0, kayit.getFailedAttempts());
        sureleriKontrolEt(once, kayit.getExpiresAt(), kayit.getResendAvailableAt());
        verify(postaServisi).sendVerificationCode(EPOSTA, KOD);
        verify(kullaniciDeposu, never()).save(any());
    }

    @Test
    @DisplayName("requestRegistrationCode: aynı e-postanın bekleyen kaydı güncellenir, deneme sayacı korunur")
    void mevcutBekleyenKayitGuncellenir() {
        // Hazırla
        kodUretimiHazirla();
        PendingRegistration mevcut = bekleyenKayit();
        mevcut.setFailedAttempts(3);
        when(bekleyenKayitDeposu.findByEmail(EPOSTA)).thenReturn(Optional.of(mevcut));

        // Çalıştır
        kullaniciServisi.requestRegistrationCode(kayitIstegi("yeniad"));

        // Kontrol et
        assertSame(mevcut, kaydedilenBekleyenKayit());
        assertEquals("yeniad", mevcut.getUsername());
        assertEquals(3, mevcut.getFailedAttempts());
    }

    @Test
    @DisplayName("requestRegistrationCode: süresi dolmuş kendi bekleyen kaydındaki kullanıcı adı yeniden kullanılabilir")
    void suresiDolmusKendiKaydiEngelOlmaz() {
        // Hazırla
        kodUretimiHazirla();
        PendingRegistration mevcut = bekleyenKayit();
        mevcut.setExpiresAt(Instant.now().minusSeconds(1));
        when(bekleyenKayitDeposu.existsByUsernameIgnoreCase("alikaya")).thenReturn(true);
        when(bekleyenKayitDeposu.findByEmail(EPOSTA)).thenReturn(Optional.of(mevcut));

        // Çalıştır
        kullaniciServisi.requestRegistrationCode(kayitIstegi("alikaya"));

        // Kontrol et
        verify(bekleyenKayitDeposu).save(mevcut);
        verify(postaServisi).sendVerificationCode(EPOSTA, KOD);
    }

    @Test
    @DisplayName("requestRegistrationCode: kayıtlı e-posta ile tekrar kayıt olunamaz")
    void kayitliEpostaIleKodIstenemez() {
        // Hazırla
        when(kullaniciDeposu.existsByEmailIgnoreCase(EPOSTA)).thenReturn(true);

        // Çalıştır
        assertThrows(DuplicateEmailException.class,
                () -> kullaniciServisi.requestRegistrationCode(kayitIstegi("alikaya")));

        // Kontrol et
        verifyNoInteractions(bekleyenKayitDeposu, postaServisi, kodUretici);
    }

    @Test
    @DisplayName("requestRegistrationCode: başka kullanıcının kullanıcı adı alınamaz")
    void kayitliKullaniciAdiAlinamaz() {
        // Hazırla
        when(kullaniciDeposu.existsByUsernameIgnoreCase("alikaya")).thenReturn(true);

        // Çalıştır
        assertThrows(DuplicateUsernameException.class,
                () -> kullaniciServisi.requestRegistrationCode(kayitIstegi("alikaya")));

        // Kontrol et
        verifyNoInteractions(gidenKutusu, postaServisi, kodUretici);
    }

    @ParameterizedTest
    @CsvSource({"baskasi,-60", "alikaya,600"})
    @DisplayName("requestRegistrationCode: bekleyen kayıttaki ad farklıysa veya süresi dolmadıysa reddedilir")
    void bekleyenKayittakiKullaniciAdiAlinamaz(String bekleyenAd, long saniye) {
        // Hazırla
        PendingRegistration mevcut = bekleyenKayit();
        mevcut.setUsername(bekleyenAd);
        mevcut.setExpiresAt(Instant.now().plusSeconds(saniye));
        when(bekleyenKayitDeposu.existsByUsernameIgnoreCase("alikaya")).thenReturn(true);
        when(bekleyenKayitDeposu.findByEmail(EPOSTA)).thenReturn(Optional.of(mevcut));

        // Çalıştır
        assertThrows(DuplicateUsernameException.class,
                () -> kullaniciServisi.requestRegistrationCode(kayitIstegi("alikaya")));

        // Kontrol et
        verify(bekleyenKayitDeposu, never()).save(any());
        verifyNoInteractions(postaServisi);
    }

    @Test
    @Tag(TURKCE_LOCALE)
    @DisplayName("requestRegistrationCode: Türkçe locale altında büyük I noktalı i'ye çevrilir")
    void turkceLocaleAltindaKayitNormalizeEdilir() {
        // Hazırla
        kodUretimiHazirla();

        // Çalıştır
        kullaniciServisi.requestRegistrationCode(
                new RegisterCodeRequest("Ilgin", "Kaya", "ILGIN", "ILGIN@ORNEK.COM", "parola123"));

        // Kontrol et
        PendingRegistration kayit = kaydedilenBekleyenKayit();
        assertEquals("ilgin", kayit.getUsername());
        assertEquals("ilgin@ornek.com", kayit.getEmail());
    }

    @Test
    @DisplayName("register: kayıt isteği kod gönderme akışına aktarılır")
    void registerKodGonderir() {
        // Hazırla
        kodUretimiHazirla();

        // Çalıştır
        String sonuc = kullaniciServisi.register(
                new RegisterRequest("Ali", "Kaya", "alikaya", EPOSTA, "parola123"));

        // Kontrol et
        assertEquals("Doğrulama kodu e-posta adresinize gönderildi", sonuc);
        assertEquals("alikaya", kaydedilenBekleyenKayit().getUsername());
        verify(postaServisi).sendVerificationCode(EPOSTA, KOD);
    }

    // ---------------- kayıt: doğrulama ----------------

    @Test
    @DisplayName("verifyRegistration: doğru kodla kullanıcı oluşur ve bekleyen kayıt silinir")
    void dogruKodlaKullaniciOlusur() {
        // Hazırla
        PendingRegistration kayit = bekleyenKayitHazirla();
        when(kodOzetleyici.matches(EPOSTA, KOD, OZET)).thenReturn(true);

        // Çalıştır
        String sonuc = kullaniciServisi.verifyRegistration(new VerifyRegistrationRequest(" ALI@ornek.com ", KOD));

        // Kontrol et
        assertEquals("Kullanıcı Başarıyla Kaydedildi", sonuc);
        ArgumentCaptor<User> yakalayici = ArgumentCaptor.forClass(User.class);
        verify(kullaniciDeposu).save(yakalayici.capture());
        User kullanici = yakalayici.getValue();
        assertEquals("Ali", kullanici.getName());
        assertEquals("Kaya", kullanici.getSurname());
        assertEquals("alikaya", kullanici.getUsername());
        assertEquals(EPOSTA, kullanici.getEmail());
        assertEquals("sifreli", kullanici.getPassword());
        verify(bekleyenKayitDeposu).delete(kayit);
    }

    @Test
    @DisplayName("verifyRegistration: e-posta zaten kayıtlıysa hata verir")
    void kayitliEpostaDogrulanamaz() {
        // Hazırla
        when(kullaniciDeposu.existsByEmailIgnoreCase(EPOSTA)).thenReturn(true);

        // Çalıştır
        assertThrows(DuplicateEmailException.class,
                () -> kullaniciServisi.verifyRegistration(new VerifyRegistrationRequest(EPOSTA, KOD)));

        // Kontrol et
        verifyNoInteractions(bekleyenKayitDeposu);
    }

    @Test
    @DisplayName("verifyRegistration: bekleyen kayıt yoksa kod geçersizdir")
    void bekleyenKayitYoksaKodGecersiz() {
        // Hazırla
        when(bekleyenKayitDeposu.findByEmail(EPOSTA)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(VerificationCodeException.class,
                () -> kullaniciServisi.verifyRegistration(new VerifyRegistrationRequest(EPOSTA, KOD)));

        // Kontrol et
        verify(kullaniciDeposu, never()).save(any());
    }

    @Test
    @DisplayName("verifyRegistration: beş hatalı denemeden sonra reddedilir")
    void cokFazlaDenemeSonrasiKayitReddedilir() {
        // Hazırla
        bekleyenKayitHazirla().setFailedAttempts(5);

        // Çalıştır
        assertThrows(TooManyVerificationAttemptsException.class,
                () -> kullaniciServisi.verifyRegistration(new VerifyRegistrationRequest(EPOSTA, KOD)));

        // Kontrol et
        verifyNoInteractions(kodOzetleyici);
        verify(kullaniciDeposu, never()).save(any());
    }

    @Test
    @DisplayName("verifyRegistration: süresi dolmuş kod reddedilir")
    void suresiDolmusKayitKoduReddedilir() {
        // Hazırla
        bekleyenKayitHazirla().setExpiresAt(Instant.now().minusSeconds(1));

        // Çalıştır
        VerificationCodeException hata = assertThrows(VerificationCodeException.class,
                () -> kullaniciServisi.verifyRegistration(new VerifyRegistrationRequest(EPOSTA, KOD)));

        // Kontrol et
        assertEquals("Doğrulama kodunun süresi doldu", hata.getMessage());
        verify(kullaniciDeposu, never()).save(any());
    }

    @Test
    @DisplayName("verifyRegistration: yanlış kod deneme sayacını artırır")
    void yanlisKayitKoduSayaciArtirir() {
        // Hazırla
        PendingRegistration kayit = bekleyenKayitHazirla();
        kayit.setFailedAttempts(4);
        when(kodOzetleyici.matches(EPOSTA, "000000", OZET)).thenReturn(false);

        // Çalıştır
        assertThrows(VerificationCodeException.class,
                () -> kullaniciServisi.verifyRegistration(new VerifyRegistrationRequest(EPOSTA, "000000")));

        // Kontrol et
        assertEquals(5, kayit.getFailedAttempts());
        verify(bekleyenKayitDeposu).save(kayit);
        verify(kullaniciDeposu, never()).save(any());
    }

    @Test
    @DisplayName("verifyRegistration: veritabanı çakışması kullanıcı adı hatasına çevrilir")
    void kayitCakismasiKullaniciAdiHatasiOlur() {
        // Hazırla
        bekleyenKayitHazirla();
        when(kodOzetleyici.matches(EPOSTA, KOD, OZET)).thenReturn(true);
        doThrow(new DataIntegrityViolationException("cakisma")).when(kullaniciDeposu).save(any(User.class));

        // Çalıştır
        assertThrows(DuplicateUsernameException.class,
                () -> kullaniciServisi.verifyRegistration(new VerifyRegistrationRequest(EPOSTA, KOD)));

        // Kontrol et
        verify(bekleyenKayitDeposu, never()).delete(any(PendingRegistration.class));
    }

    // ---------------- kayıt: yeniden gönderme ----------------

    @Test
    @DisplayName("resendRegistrationCode: bekleme süresi dolduysa yeni kod gönderilir")
    void kayitKoduYenidenGonderilir() {
        // Hazırla
        PendingRegistration kayit = bekleyenKayitHazirla();
        kayit.setFailedAttempts(3);
        yeniKodHazirla(EPOSTA);

        // Çalıştır
        kullaniciServisi.resendRegistrationCode(new ResendRegistrationCodeRequest(EPOSTA));

        // Kontrol et
        assertEquals(OZET, kayit.getVerificationCodeHash());
        assertEquals(3, kayit.getFailedAttempts());
        verify(bekleyenKayitDeposu).save(kayit);
        verify(postaServisi).sendVerificationCode(EPOSTA, KOD);
    }

    @Test
    @DisplayName("resendRegistrationCode: e-posta zaten kayıtlıysa hata verir")
    void kayitliEpostayaKodYenidenGonderilmez() {
        // Hazırla
        when(kullaniciDeposu.existsByEmailIgnoreCase(EPOSTA)).thenReturn(true);

        // Çalıştır
        assertThrows(DuplicateEmailException.class,
                () -> kullaniciServisi.resendRegistrationCode(new ResendRegistrationCodeRequest(EPOSTA)));

        // Kontrol et
        verifyNoInteractions(postaServisi);
    }

    @Test
    @DisplayName("resendRegistrationCode: bekleyen kayıt yoksa hata verir")
    void kayitYoksaKodYenidenGonderilmez() {
        // Hazırla
        when(bekleyenKayitDeposu.findByEmail(EPOSTA)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(VerificationCodeException.class,
                () -> kullaniciServisi.resendRegistrationCode(new ResendRegistrationCodeRequest(EPOSTA)));

        // Kontrol et
        verifyNoInteractions(postaServisi);
    }

    @Test
    @DisplayName("resendRegistrationCode: bekleme süresi dolmadan yeni kod istenemez")
    void kayitBeklemeSuresiUygulanir() {
        // Hazırla
        bekleyenKayitHazirla().setResendAvailableAt(Instant.now().plusSeconds(30));

        // Çalıştır
        assertThrows(ResendCooldownException.class,
                () -> kullaniciServisi.resendRegistrationCode(new ResendRegistrationCodeRequest(EPOSTA)));

        // Kontrol et
        verifyNoInteractions(gidenKutusu, postaServisi, kodUretici);
    }

    // ---------------- giriş ----------------

    @ParameterizedTest
    @CsvSource(value = {"NULL,NULL", "'',NULL", "a.png,/api/media/profile-images/a.png"}, nullValues = "NULL")
    @DisplayName("login: doğru bilgilerle token ve profil resmi adresi döner")
    void dogruBilgilerleGirisYapilir(String resim, String adres) {
        // Hazırla
        User kullanici = kullaniciOlustur(KULLANICI_ID);
        kullanici.setProfileImagePath(resim);
        when(kullaniciDeposu.findByEmailIgnoreCase(EPOSTA)).thenReturn(Optional.of(kullanici));
        when(sifreleyici.matches("parola123", "sifreli")).thenReturn(true);
        when(jwtServisi.generateToken(kullanici)).thenReturn("belirtec");

        // Çalıştır
        LoginResponse yanit = kullaniciServisi.login(new LoginRequest("  " + EPOSTA + " ", "parola123"));

        // Kontrol et
        assertEquals("belirtec", yanit.getToken());
        assertEquals(KULLANICI_ID, yanit.getId());
        assertEquals(EPOSTA, yanit.getEmail());
        assertEquals(adres, yanit.getProfileImageUrl());
    }

    @Test
    @DisplayName("login: olmayan kullanıcı için token üretilmez")
    void olmayanKullaniciGirisYapamaz() {
        // Hazırla
        when(kullaniciDeposu.findByEmailIgnoreCase(EPOSTA)).thenReturn(Optional.empty());

        // Çalıştır
        InvalidCredentialsException hata = assertThrows(InvalidCredentialsException.class,
                () -> kullaniciServisi.login(new LoginRequest(EPOSTA, "parola123")));

        // Kontrol et
        assertEquals("Email veya şifre hatalı", hata.getMessage());
        verifyNoInteractions(jwtServisi);
        // Yanıt süresi hesabı ele vermesin: kayıtsız e-postada da bir BCrypt karşılaştırması yapılır
        verify(sifreleyici).matches(eq("parola123"), argThat(ozet -> ozet.startsWith("$2a$10$") && ozet.length() == 60));
    }

    @Test
    @DisplayName("login: yanlış şifre aynı hata mesajını verir")
    void yanlisSifreIleGirisYapilamaz() {
        // Hazırla
        when(kullaniciDeposu.findByEmailIgnoreCase(EPOSTA))
                .thenReturn(Optional.of(kullaniciOlustur(KULLANICI_ID)));
        when(sifreleyici.matches("yanlis", "sifreli")).thenReturn(false);

        // Çalıştır
        InvalidCredentialsException hata = assertThrows(InvalidCredentialsException.class,
                () -> kullaniciServisi.login(new LoginRequest(EPOSTA, "yanlis")));

        // Kontrol et
        assertEquals("Email veya şifre hatalı", hata.getMessage());
        verifyNoInteractions(jwtServisi);
    }

    @Test
    @DisplayName("login: yanıt kullanıcının sistem rolünü içerir")
    void girisYanitiSistemRolunuIcerir() {
        // Hazırla
        User yonetici = kullaniciOlustur(KULLANICI_ID);
        yonetici.setSystemRole(SystemRole.ADMIN);
        when(kullaniciDeposu.findByEmailIgnoreCase(EPOSTA)).thenReturn(Optional.of(yonetici));
        when(sifreleyici.matches("parola123", "sifreli")).thenReturn(true);
        when(jwtServisi.generateToken(yonetici)).thenReturn("belirtec");

        // Çalıştır
        LoginResponse yanit = kullaniciServisi.login(new LoginRequest(EPOSTA, "parola123"));

        // Kontrol et
        assertEquals(SystemRole.ADMIN, yanit.getSystemRole());
    }

    @Test
    @DisplayName("login: rolü boş kayıt USER sayılır")
    void rolsuzKullaniciUserOlarakGirisYapar() {
        // Hazırla
        User kullanici = kullaniciOlustur(KULLANICI_ID);
        kullanici.setSystemRole(null);
        when(kullaniciDeposu.findByEmailIgnoreCase(EPOSTA)).thenReturn(Optional.of(kullanici));
        when(sifreleyici.matches("parola123", "sifreli")).thenReturn(true);
        when(jwtServisi.generateToken(kullanici)).thenReturn("belirtec");

        // Çalıştır
        LoginResponse yanit = kullaniciServisi.login(new LoginRequest(EPOSTA, "parola123"));

        // Kontrol et
        assertEquals(SystemRole.USER, yanit.getSystemRole());
    }

    @Test
    @DisplayName("login: engelli kullanıcıya anlaşılır hata verilir ve token üretilmez")
    void engelliKullaniciGirisYapamaz() {
        // Hazırla
        User engelli = kullaniciOlustur(KULLANICI_ID);
        engelli.setBlocked(true);
        when(kullaniciDeposu.findByEmailIgnoreCase(EPOSTA)).thenReturn(Optional.of(engelli));
        when(sifreleyici.matches("parola123", "sifreli")).thenReturn(true);

        // Çalıştır
        AccountBlockedException hata = assertThrows(AccountBlockedException.class,
                () -> kullaniciServisi.login(new LoginRequest(EPOSTA, "parola123")));

        // Kontrol et
        assertEquals(AccountBlockedException.MESSAGE, hata.getMessage());
        verifyNoInteractions(jwtServisi);
    }

    @Test
    @DisplayName("login: engelli kullanıcıda yanlış şifre engel durumunu açık etmez")
    void engelliKullaniciYanlisSifreyleSadeceGecersizBilgiAlir() {
        // Hazırla
        User engelli = kullaniciOlustur(KULLANICI_ID);
        engelli.setBlocked(true);
        when(kullaniciDeposu.findByEmailIgnoreCase(EPOSTA)).thenReturn(Optional.of(engelli));
        when(sifreleyici.matches("yanlis", "sifreli")).thenReturn(false);

        // Çalıştır
        InvalidCredentialsException hata = assertThrows(InvalidCredentialsException.class,
                () -> kullaniciServisi.login(new LoginRequest(EPOSTA, "yanlis")));

        // Kontrol et
        assertEquals("Email veya şifre hatalı", hata.getMessage());
        verifyNoInteractions(jwtServisi);
    }

    @Test
    @DisplayName("login: kilitli adreste hesap aranmaz ve şifre karşılaştırılmaz")
    void kilitliAdresteSifreyeBakilmaz() {
        String girilen = java.util.UUID.randomUUID().toString();
        // Hazırla
        doThrow(new TooManyVerificationAttemptsException("kilitli")).when(girisSiniri).registerAttempt(EPOSTA);

        // Çalıştır
        assertThrows(TooManyVerificationAttemptsException.class,
                () -> kullaniciServisi.login(new LoginRequest(" " + EPOSTA + " ", girilen)));

        // Kontrol et
        verifyNoInteractions(kullaniciDeposu, sifreleyici, jwtServisi);
        verify(girisSiniri, never()).reset(any());
    }

    @Test
    @DisplayName("login: yanlış şifre denemesi sayılır, sayaç sıfırlanmaz")
    void yanlisSifreSayaciSifirlamaz() {
        // Hazırla
        when(kullaniciDeposu.findByEmailIgnoreCase(EPOSTA))
                .thenReturn(Optional.of(kullaniciOlustur(KULLANICI_ID)));

        // Çalıştır
        assertThrows(InvalidCredentialsException.class,
                () -> kullaniciServisi.login(new LoginRequest(EPOSTA, "yanlis")));

        // Kontrol et
        verify(girisSiniri).registerAttempt(EPOSTA);
        verify(girisSiniri, never()).reset(any());
    }

    @Test
    @DisplayName("login: doğru şifre sayacı sıfırlar (engelli kullanıcıda da)")
    void dogruSifreSayaciSifirlar() {
        String girilen = java.util.UUID.randomUUID().toString();
        // Hazırla
        User engelli = kullaniciOlustur(KULLANICI_ID);
        engelli.setBlocked(true);
        when(kullaniciDeposu.findByEmailIgnoreCase(EPOSTA)).thenReturn(Optional.of(engelli));
        when(sifreleyici.matches(girilen, "sifreli")).thenReturn(true);

        // Çalıştır
        assertThrows(AccountBlockedException.class,
                () -> kullaniciServisi.login(new LoginRequest(EPOSTA, girilen)));

        // Kontrol et
        verify(girisSiniri).reset(EPOSTA);
    }

    // ---------------- şifre sıfırlama: kod isteme ----------------

    @Test
    @DisplayName("requestPasswordResetCode: kayıtlı kullanıcıya özetlenmiş kod saklanır ve mail gönderilir")
    void sifirlamaKoduUretilir() {
        // Hazırla
        kullaniciEpostaIleBulunur();
        yeniKodHazirla(EPOSTA);
        Instant once = Instant.now();

        // Çalıştır
        String sonuc = kullaniciServisi.requestPasswordResetCode(new PasswordResetCodeRequest(" ALI@Ornek.com"));

        // Kontrol et
        assertEquals(tarafsizMesaj(), sonuc);
        ArgumentCaptor<PasswordResetRequest> yakalayici = ArgumentCaptor.forClass(PasswordResetRequest.class);
        verify(sifirlamaDeposu).save(yakalayici.capture());
        PasswordResetRequest istek = yakalayici.getValue();
        assertEquals(EPOSTA, istek.getEmail());
        assertEquals(OZET, istek.getVerificationCodeHash());
        assertFalse(istek.isVerified());
        sureleriKontrolEt(once, istek.getExpiresAt(), istek.getResendAvailableAt());
        verify(gidenKutusu).enqueuePasswordResetCode(eq(EPOSTA), eq(KOD), any(Instant.class));
    }

    @Test
    @DisplayName("requestPasswordResetCode: mevcut istek güncellenir ve doğrulanmış durumu sıfırlanır")
    void mevcutSifirlamaIstegiSifirlanir() {
        // Hazırla
        kullaniciEpostaIleBulunur();
        yeniKodHazirla(EPOSTA);
        PasswordResetRequest istek = sifirlamaIstegiHazirla();
        istek.setVerified(true);
        istek.setFailedAttempts(4);

        // Çalıştır
        kullaniciServisi.requestPasswordResetCode(new PasswordResetCodeRequest(EPOSTA));

        // Kontrol et
        assertFalse(istek.isVerified());
        assertEquals(4, istek.getFailedAttempts());
        verify(sifirlamaDeposu).save(istek);
    }

    @Test
    @DisplayName("requestPasswordResetCode: kayıtsız e-posta için aynı mesaj döner, mail gönderilmez")
    void kayitsizEpostayaKodGonderilmez() {
        // Hazırla
        when(kullaniciDeposu.findByEmailIgnoreCase(EPOSTA)).thenReturn(Optional.empty());

        // Çalıştır
        String sonuc = kullaniciServisi.requestPasswordResetCode(new PasswordResetCodeRequest(EPOSTA));

        // Kontrol et
        assertEquals(tarafsizMesaj(), sonuc);
        verifyNoInteractions(sifirlamaDeposu, gidenKutusu, postaServisi, kodUretici);
    }

    @Test
    @DisplayName("requestPasswordResetCode: mail istek sırasında gönderilmez, kodun süresiyle giden kutusuna yazılır")
    void sifirlamaMailiGidenKutusunaYazilir() {
        // Hazırla
        kullaniciEpostaIleBulunur();
        yeniKodHazirla(EPOSTA);
        PasswordResetRequest istek = sifirlamaIstegiHazirla();

        // Çalıştır
        kullaniciServisi.requestPasswordResetCode(new PasswordResetCodeRequest(EPOSTA));

        // Kontrol et
        verify(gidenKutusu).enqueuePasswordResetCode(EPOSTA, KOD, istek.getExpiresAt());
        verifyNoInteractions(postaServisi);
    }

    // ---------------- şifre sıfırlama: kod doğrulama ----------------

    @Test
    @DisplayName("verifyPasswordResetCode: doğru kod isteği doğrulanmış yapar")
    void sifirlamaKoduDogrulanir() {
        // Hazırla
        PasswordResetRequest istek = sifirlamaIstegiHazirla();
        when(kodOzetleyici.matches(EPOSTA, KOD, OZET)).thenReturn(true);

        // Çalıştır
        String sonuc = kullaniciServisi.verifyPasswordResetCode(new VerifyPasswordResetCodeRequest(EPOSTA, KOD));

        // Kontrol et
        assertEquals("Doğrulama kodu onaylandı", sonuc);
        assertTrue(istek.isVerified());
        verify(sifirlamaDeposu).save(istek);
    }

    @Test
    @DisplayName("verifyPasswordResetCode: istek yoksa kod geçersizdir")
    void sifirlamaIstegiYoksaKodGecersiz() {
        // Hazırla
        when(sifirlamaDeposu.findByEmail(EPOSTA)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(VerificationCodeException.class, () -> kullaniciServisi.verifyPasswordResetCode(
                new VerifyPasswordResetCodeRequest(EPOSTA, KOD)));

        // Kontrol et
        verifyNoInteractions(kodOzetleyici);
    }

    @Test
    @DisplayName("verifyPasswordResetCode: beş hatalı denemeden sonra reddedilir")
    void sifirlamaDenemeSiniriUygulanir() {
        // Hazırla
        sifirlamaIstegiHazirla().setFailedAttempts(5);

        // Çalıştır
        assertThrows(VerificationCodeException.class, () -> kullaniciServisi.verifyPasswordResetCode(
                new VerifyPasswordResetCodeRequest(EPOSTA, KOD)));

        // Kontrol et
        verifyNoInteractions(kodOzetleyici);
    }

    @Test
    @DisplayName("verifyPasswordResetCode: süresi dolmuş kod reddedilir")
    void suresiDolmusSifirlamaKoduReddedilir() {
        // Hazırla
        sifirlamaIstegiHazirla().setExpiresAt(Instant.now().minusSeconds(1));
        when(kodOzetleyici.matches(EPOSTA, KOD, OZET)).thenReturn(true);

        // Çalıştır
        assertThrows(VerificationCodeException.class, () -> kullaniciServisi.verifyPasswordResetCode(
                new VerifyPasswordResetCodeRequest(EPOSTA, KOD)));

        // Kontrol et
        verify(sifirlamaDeposu, never()).save(any());
    }

    @Test
    @DisplayName("verifyPasswordResetCode: yanlış kod deneme sayacını artırır")
    void yanlisSifirlamaKoduSayaciArtirir() {
        // Hazırla
        PasswordResetRequest istek = sifirlamaIstegiHazirla();
        when(kodOzetleyici.matches(EPOSTA, "000000", OZET)).thenReturn(false);

        // Çalıştır
        assertThrows(VerificationCodeException.class, () -> kullaniciServisi.verifyPasswordResetCode(
                new VerifyPasswordResetCodeRequest(EPOSTA, "000000")));

        // Kontrol et
        assertEquals(1, istek.getFailedAttempts());
        assertFalse(istek.isVerified());
        verify(sifirlamaDeposu).save(istek);
    }

    // ---------------- şifre sıfırlama: yeni şifre ----------------

    @Test
    @DisplayName("resetPassword: doğrulanmış istekle şifre özetlenerek güncellenir ve istek silinir")
    void yeniSifreBelirlenir() {
        // Hazırla
        PasswordResetRequest istek = sifirlamaIstegiHazirla();
        istek.setVerified(true);
        User kullanici = kullaniciEpostaIleBulunur();
        when(kodOzetleyici.matches(EPOSTA, KOD, OZET)).thenReturn(true);
        when(sifreleyici.encode("yeniParola")).thenReturn("yeniSifreli");

        // Çalıştır
        String sonuc = kullaniciServisi.resetPassword(sifreIstegi("yeniParola", "yeniParola"));

        // Kontrol et
        assertEquals("Şifreniz başarıyla güncellendi", sonuc);
        assertEquals("yeniSifreli", kullanici.getPassword());
        verify(kullaniciDeposu).save(kullanici);
        verify(sifirlamaDeposu).delete(istek);
        verify(girisSiniri).reset(EPOSTA);
    }

    @Test
    @DisplayName("resetPassword: şifreler uyuşmuyorsa hata verir")
    void uyusmayanSifrelerReddedilir() {
        // Hazırla
        ResetPasswordRequest istek = sifreIstegi("yeniParola", "baskaParola");

        // Çalıştır
        assertThrows(IllegalArgumentException.class, () -> kullaniciServisi.resetPassword(istek));

        // Kontrol et
        verifyNoInteractions(sifirlamaDeposu, kullaniciDeposu, sifreleyici);
        verify(girisSiniri, never()).reset(any());
    }

    @Test
    @DisplayName("resetPassword: sıfırlama isteği yoksa hata verir")
    void istekYoksaSifreSifirlanmaz() {
        // Hazırla
        when(sifirlamaDeposu.findByEmail(EPOSTA)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(VerificationCodeException.class,
                () -> kullaniciServisi.resetPassword(sifreIstegi("yeniParola", "yeniParola")));

        // Kontrol et
        verifyNoInteractions(sifreleyici);
        verify(girisSiniri, never()).reset(any());
    }

    @Test
    @DisplayName("resetPassword: kod doğrulanmadan şifre değiştirilemez")
    void dogrulanmamisIstekleSifreDegismez() {
        // Hazırla
        sifirlamaIstegiHazirla();

        // Çalıştır
        assertThrows(VerificationCodeException.class,
                () -> kullaniciServisi.resetPassword(sifreIstegi("yeniParola", "yeniParola")));

        // Kontrol et
        verifyNoInteractions(sifreleyici);
        verify(girisSiniri, never()).reset(any());
    }

    @Test
    @DisplayName("resetPassword: süresi dolmuş istekle şifre değiştirilemez")
    void suresiDolmusIstekleSifreDegismez() {
        // Hazırla
        PasswordResetRequest istek = sifirlamaIstegiHazirla();
        istek.setVerified(true);
        istek.setExpiresAt(Instant.now().minusSeconds(1));

        // Çalıştır
        assertThrows(VerificationCodeException.class,
                () -> kullaniciServisi.resetPassword(sifreIstegi("yeniParola", "yeniParola")));

        // Kontrol et
        verifyNoInteractions(sifreleyici);
        verify(girisSiniri, never()).reset(any());
    }

    @Test
    @DisplayName("resetPassword: kullanıcı artık yoksa hata verir")
    void kullaniciYoksaSifreSifirlanmaz() {
        // Hazırla
        sifirlamaIstegiHazirla().setVerified(true);
        when(kodOzetleyici.matches(EPOSTA, KOD, OZET)).thenReturn(true);
        when(kullaniciDeposu.findByEmailIgnoreCase(EPOSTA)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(VerificationCodeException.class,
                () -> kullaniciServisi.resetPassword(sifreIstegi("yeniParola", "yeniParola")));

        // Kontrol et
        verify(kullaniciDeposu, never()).save(any());
        verify(girisSiniri, never()).reset(any());
    }

    // ---------------- şifre sıfırlama: yeniden gönderme ----------------

    @Test
    @DisplayName("resendPasswordResetCode: bekleme süresi dolduysa yeni kod gönderilir")
    void sifirlamaKoduYenidenGonderilir() {
        // Hazırla
        kullaniciEpostaIleBulunur();
        PasswordResetRequest istek = sifirlamaIstegiHazirla();
        yeniKodHazirla(EPOSTA);

        // Çalıştır
        String sonuc = kullaniciServisi.resendPasswordResetCode(new PasswordResetCodeRequest(EPOSTA));

        // Kontrol et
        assertEquals(tarafsizMesaj(), sonuc);
        verify(sifirlamaDeposu).save(istek);
        verify(gidenKutusu).enqueuePasswordResetCode(eq(EPOSTA), eq(KOD), any(Instant.class));
    }

    @Test
    @DisplayName("resendPasswordResetCode: kayıtsız e-posta için aynı mesaj döner")
    void kayitsizEpostayaKodYenidenGonderilmez() {
        // Hazırla
        when(kullaniciDeposu.findByEmailIgnoreCase(EPOSTA)).thenReturn(Optional.empty());

        // Çalıştır
        String sonuc = kullaniciServisi.resendPasswordResetCode(new PasswordResetCodeRequest(EPOSTA));

        // Kontrol et
        assertEquals(tarafsizMesaj(), sonuc);
        verifyNoInteractions(sifirlamaDeposu, gidenKutusu, postaServisi);
    }

    @Test
    @DisplayName("resendPasswordResetCode: önceki istek yoksa yeni istek oluşturulur")
    void istekYoksaYeniSifirlamaIstegiOlusur() {
        // Hazırla
        kullaniciEpostaIleBulunur();
        when(sifirlamaDeposu.findByEmail(EPOSTA)).thenReturn(Optional.empty());
        yeniKodHazirla(EPOSTA);

        // Çalıştır
        kullaniciServisi.resendPasswordResetCode(new PasswordResetCodeRequest(EPOSTA));

        // Kontrol et
        verify(sifirlamaDeposu).save(any(PasswordResetRequest.class));
        verify(gidenKutusu).enqueuePasswordResetCode(eq(EPOSTA), eq(KOD), any(Instant.class));
    }

    @Test
    @DisplayName("resendPasswordResetCode: bekleme süresi dolmadan yeni kod istenemez")
    void sifirlamaBeklemeSuresiUygulanir() {
        // Hazırla
        kullaniciEpostaIleBulunur();
        sifirlamaIstegiHazirla().setResendAvailableAt(Instant.now().plusSeconds(30));

        // Çalıştır
        String sonuc = kullaniciServisi.resendPasswordResetCode(new PasswordResetCodeRequest(EPOSTA));

        // Kontrol et
        assertEquals(tarafsizMesaj(), sonuc);
        verifyNoInteractions(gidenKutusu, postaServisi, kodUretici);
    }

    // ---------------- profil ----------------

    @ParameterizedTest
    @CsvSource(value = {"NULL,NULL", "'',NULL", "a.png,/api/media/profile-images/a.png"}, nullValues = "NULL")
    @DisplayName("getProfile: profil bilgileri döner")
    void profilDoner(String resim, String adres) {
        // Hazırla
        User kullanici = kullaniciHazirla();
        kullanici.setProfileImagePath(resim);

        // Çalıştır
        ProfileResponse yanit = kullaniciServisi.getProfile(KULLANICI_ID);

        // Kontrol et
        assertEquals("alikaya", yanit.getUsername());
        assertEquals(EPOSTA, yanit.getEmail());
        assertEquals(adres, yanit.getProfileImageUrl());
    }

    @Test
    @DisplayName("getProfile: kullanıcı yoksa hata verir")
    void olmayanKullanicininProfiliYok() {
        // Hazırla
        when(kullaniciDeposu.findById(KULLANICI_ID)).thenReturn(Optional.empty());

        // Çalıştır
        ResourceNotFoundException hata = assertThrows(ResourceNotFoundException.class,
                () -> kullaniciServisi.getProfile(KULLANICI_ID));

        // Kontrol et
        assertEquals("Kullanıcı bulunamadı", hata.getMessage());
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL", "'  '", "ALI@Ornek.com"}, nullValues = "NULL")
    @DisplayName("updateProfile: ad, soyad ve kullanıcı adı güncellenir; aynı veya boş e-posta kabul edilir")
    void profilGuncellenir(String eposta) {
        // Hazırla
        User kullanici = kullaniciHazirla();
        when(kullaniciDeposu.save(kullanici)).thenReturn(kullanici);

        // Çalıştır
        ProfileResponse yanit = kullaniciServisi.updateProfile(KULLANICI_ID,
                new UpdateProfileRequest(" Veli ", " Can ", " Veli.Can_1 ", eposta));

        // Kontrol et
        assertEquals("Veli", yanit.getName());
        assertEquals("Can", yanit.getSurname());
        assertEquals("veli.can_1", yanit.getUsername());
        assertEquals(EPOSTA, yanit.getEmail());
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL", "'  '", "ALIKAYA"}, nullValues = "NULL")
    @DisplayName("updateProfile: kullanıcı adı boş veya aynıysa değişmez ve çakışma sorulmaz")
    void kullaniciAdiDegismez(String ad) {
        // Hazırla
        User kullanici = kullaniciHazirla();
        when(kullaniciDeposu.save(kullanici)).thenReturn(kullanici);

        // Çalıştır
        ProfileResponse yanit = kullaniciServisi.updateProfile(KULLANICI_ID,
                new UpdateProfileRequest("Ali", "Kaya", ad, null));

        // Kontrol et
        assertEquals("alikaya", yanit.getUsername());
        verify(kullaniciDeposu, never()).existsByUsernameIgnoreCase(any());
    }

    @Test
    @DisplayName("updateProfile: e-posta doğrulama kodu olmadan değiştirilemez")
    void profildenEpostaDegistirilemez() {
        // Hazırla
        kullaniciHazirla();

        // Çalıştır
        assertThrows(IllegalArgumentException.class, () -> kullaniciServisi.updateProfile(KULLANICI_ID,
                new UpdateProfileRequest("Ali", "Kaya", "alikaya", YENI_EPOSTA)));

        // Kontrol et
        verify(kullaniciDeposu, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ab", "bosluk var", "şule", "abcdefghijklmnopqrstuvwxyzabcde"})
    @DisplayName("updateProfile: geçersiz kullanıcı adı reddedilir")
    void gecersizKullaniciAdiReddedilir(String ad) {
        // Hazırla
        kullaniciHazirla();

        // Çalıştır
        IllegalArgumentException hata = assertThrows(IllegalArgumentException.class,
                () -> kullaniciServisi.updateProfile(KULLANICI_ID,
                        new UpdateProfileRequest("Ali", "Kaya", ad, null)));

        // Kontrol et
        assertEquals("Geçersiz kullanıcı adı formatı", hata.getMessage());
        verify(kullaniciDeposu, never()).save(any());
    }

    @Test
    @DisplayName("updateProfile: başkasının kullanıcı adı alınamaz")
    void profildeDoluKullaniciAdiReddedilir() {
        // Hazırla
        kullaniciHazirla();
        when(kullaniciDeposu.existsByUsernameIgnoreCase("veli")).thenReturn(true);

        // Çalıştır
        assertThrows(DuplicateUsernameException.class, () -> kullaniciServisi.updateProfile(KULLANICI_ID,
                new UpdateProfileRequest("Ali", "Kaya", "veli", null)));

        // Kontrol et
        verify(kullaniciDeposu, never()).save(any());
    }

    @Test
    @DisplayName("updateProfile: veritabanı çakışması kullanıcı adı hatasına çevrilir")
    void profilCakismasiKullaniciAdiHatasiOlur() {
        // Hazırla
        User kullanici = kullaniciHazirla();
        when(kullaniciDeposu.save(kullanici)).thenThrow(new DataIntegrityViolationException("cakisma"));

        // Çalıştır
        DuplicateUsernameException hata = assertThrows(DuplicateUsernameException.class,
                () -> kullaniciServisi.updateProfile(KULLANICI_ID,
                        new UpdateProfileRequest("Ali", "Kaya", "veli", null)));

        // Kontrol et
        assertEquals("Bu kullanıcı adı zaten kullanılıyor.", hata.getMessage());
    }

    @Test
    @Tag(TURKCE_LOCALE)
    @DisplayName("updateProfile: Türkçe locale altında büyük harfli kullanıcı adı ve e-posta kabul edilir")
    void turkceLocaleAltindaProfilGuncellenir() {
        // Hazırla
        User kullanici = kullaniciHazirla();
        kullanici.setEmail("ilgin@ornek.com");
        when(kullaniciDeposu.save(kullanici)).thenReturn(kullanici);

        // Çalıştır
        ProfileResponse yanit = kullaniciServisi.updateProfile(KULLANICI_ID,
                new UpdateProfileRequest("Ali", "Kaya", "ILGIN", "ILGIN@ORNEK.COM"));

        // Kontrol et
        assertEquals("ilgin", yanit.getUsername());
    }

    // ---------------- kullanıcı adı uygunluğu ----------------

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "ab", "bosluk var", "abcdefghijklmnopqrstuvwxyzabcde"})
    @DisplayName("isUsernameAvailable: boş veya geçersiz ad uygun değildir")
    void gecersizAdUygunDegil(String ad) {
        // Hazırla
        Long kimlik = KULLANICI_ID;

        // Çalıştır
        boolean sonuc = kullaniciServisi.isUsernameAvailable(ad, kimlik);

        // Kontrol et
        assertFalse(sonuc);
        verifyNoInteractions(kullaniciDeposu, bekleyenKayitDeposu);
    }

    @Test
    @DisplayName("isUsernameAvailable: kullanıcının kendi adı uygundur")
    void kendiAdiUygun() {
        // Hazırla
        kullaniciHazirla();

        // Çalıştır
        boolean sonuc = kullaniciServisi.isUsernameAvailable(" AliKaya ", KULLANICI_ID);

        // Kontrol et
        assertTrue(sonuc);
        verifyNoInteractions(bekleyenKayitDeposu);
    }

    @ParameterizedTest
    @CsvSource({"false,false,true", "true,false,false", "false,true,false"})
    @DisplayName("isUsernameAvailable: kayıtlı veya bekleyen kullanıcı adı uygun değildir")
    void uygunlukDepolaraGoreBelirlenir(boolean kayitli, boolean bekleyen, boolean beklenen) {
        // Hazırla
        when(kullaniciDeposu.existsByUsernameIgnoreCase("veli")).thenReturn(kayitli);
        if (!kayitli) {
            when(bekleyenKayitDeposu.existsByUsernameIgnoreCase("veli")).thenReturn(bekleyen);
        }

        // Çalıştır
        boolean sonuc = kullaniciServisi.isUsernameAvailable("veli", null);

        // Kontrol et
        assertEquals(beklenen, sonuc);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("isUsernameAvailable: farklı adı olan veya bulunamayan kullanıcı için depo sorgulanır")
    void digerKullaniciIcinDepoSorgulanir(boolean kullaniciVar) {
        // Hazırla
        when(kullaniciDeposu.findById(KULLANICI_ID)).thenReturn(
                kullaniciVar ? Optional.of(kullaniciOlustur(KULLANICI_ID)) : Optional.empty());

        // Çalıştır
        boolean sonuc = kullaniciServisi.isUsernameAvailable("veli", KULLANICI_ID);

        // Kontrol et
        assertTrue(sonuc);
        verify(kullaniciDeposu).existsByUsernameIgnoreCase("veli");
    }

    @Test
    @Tag(TURKCE_LOCALE)
    @DisplayName("isUsernameAvailable: Türkçe locale altında büyük I içeren ad geçerlidir")
    void turkceLocaleAltindaUygunlukKontrolu() {
        // Hazırla
        String ad = "ILGIN";

        // Çalıştır
        boolean sonuc = kullaniciServisi.isUsernameAvailable(ad, null);

        // Kontrol et
        assertTrue(sonuc);
        verify(kullaniciDeposu).existsByUsernameIgnoreCase("ilgin");
    }

    // ---------------- kullanıcı arama ----------------

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    @DisplayName("searchUsers: boş sorgu boş liste döner")
    void bosSorguBosListeDoner(String sorgu) {
        // Hazırla
        String aranan = sorgu;

        // Çalıştır
        List<UserSearchResponse> sonuc = kullaniciServisi.searchUsers(aranan);

        // Kontrol et
        assertTrue(sonuc.isEmpty());
        verifyNoInteractions(kullaniciDeposu);
    }

    @ParameterizedTest
    @CsvSource(value = {
            // sorgu, üstteki (ad, kullanıcı adı, e-posta), alttaki (ad, kullanıcı adı, e-posta)
            "ali, Zeki,ali,NULL, Ayse,alican,NULL",
            "ali@ornek.com, Zeki,u1,ali@ornek.com, Ayse,u2,ali@ornek.com.tr",
            "ali@ornek.com, Zeki,u1,ali@ornek.com, Ayse,u2,NULL",
            "ali, Zeki,alican,NULL, Ayse,veli_ali,NULL",
            "ali, ayse,u1,NULL, Zeki,u2,NULL"
    }, nullValues = "NULL")
    @DisplayName("searchUsers: sonuçlar eşleşme önceliğine, sonra ada göre sıralanır")
    void aramaSonuclariSiralanir(String sorgu,
                                 String ustAd, String ustKullanici, String ustEposta,
                                 String altAd, String altKullanici, String altEposta) {
        // Hazırla
        User ust = arananKullanici(1L, ustAd, ustKullanici, ustEposta);
        User alt = arananKullanici(2L, altAd, altKullanici, altEposta);
        when(kullaniciDeposu.searchUsers(sorgu, sorgu, PageRequest.of(0, 20)))
                .thenReturn(List.of(ust, alt))
                .thenReturn(List.of(alt, ust));

        // Çalıştır
        List<UserSearchResponse> duz = kullaniciServisi.searchUsers(sorgu);
        List<UserSearchResponse> ters = kullaniciServisi.searchUsers(sorgu);

        // Kontrol et
        assertEquals(List.of(1L, 2L), duz.stream().map(UserSearchResponse::getId).toList());
        assertEquals(List.of(1L, 2L), ters.stream().map(UserSearchResponse::getId).toList());
    }

    @Test
    @DisplayName("searchUsers: baştaki @ atılır ve en fazla on sonuç döner")
    void aramaOnSonucaSinirlanir() {
        // Hazırla
        List<User> bulunanlar = new ArrayList<>();
        for (long i = 1; i <= 12; i++) {
            bulunanlar.add(arananKullanici(i, "Ad" + (char) ('a' + i), "ali" + i, null));
        }
        when(kullaniciDeposu.searchUsers("ali", "ali", PageRequest.of(0, 20))).thenReturn(bulunanlar);

        // Çalıştır
        List<UserSearchResponse> sonuc = kullaniciServisi.searchUsers(" @ALI ");

        // Kontrol et
        assertEquals(10, sonuc.size());
    }

    @Test
    @Tag(TURKCE_LOCALE)
    @DisplayName("searchUsers: Türkçe locale altında büyük I içeren sorgu küçük harfe doğru çevrilir")
    void turkceLocaleAltindaArama() {
        // Hazırla
        when(kullaniciDeposu.searchUsers("ilgin", "ilgin", PageRequest.of(0, 20)))
                .thenReturn(List.of(arananKullanici(1L, "Ilgin", "ilgin", "ilgin@ornek.com")));

        // Çalıştır
        List<UserSearchResponse> sonuc = kullaniciServisi.searchUsers("ILGIN");

        // Kontrol et
        assertEquals(1, sonuc.size());
    }

    // ---------------- şifre değiştirme ----------------

    @Test
    @DisplayName("updatePassword: eski şifre doğruysa yeni şifre özetlenerek kaydedilir")
    void sifreDegistirilir() {
        // Hazırla
        User kullanici = kullaniciHazirla();
        when(sifreleyici.matches("eski", "sifreli")).thenReturn(true);
        when(sifreleyici.encode("yeniParola")).thenReturn("yeniSifreli");

        // Çalıştır
        String sonuc = kullaniciServisi.updatePassword(KULLANICI_ID, new UpdatePasswordRequest("eski", "yeniParola"));

        // Kontrol et
        assertEquals("Şifre başarıyla güncellendi", sonuc);
        assertEquals("yeniSifreli", kullanici.getPassword());
        verify(kullaniciDeposu).save(kullanici);
    }

    @Test
    @DisplayName("updatePassword: eski şifre yanlışsa hata verir")
    void yanlisEskiSifreReddedilir() {
        // Hazırla
        kullaniciHazirla();
        when(sifreleyici.matches("yanlis", "sifreli")).thenReturn(false);

        // Çalıştır
        IllegalArgumentException hata = assertThrows(IllegalArgumentException.class,
                () -> kullaniciServisi.updatePassword(KULLANICI_ID,
                        new UpdatePasswordRequest("yanlis", "yeniParola")));

        // Kontrol et
        assertEquals("Eski şifre hatalı", hata.getMessage());
        verify(kullaniciDeposu, never()).save(any());
    }

    // ---------------- profil resmi ----------------

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"eski.png"})
    @DisplayName("uploadAvatar: yeni resim kaydedilir, varsa eski resim silinir")
    void profilResmiYuklenir(String eski) {
        // Hazırla
        User kullanici = kullaniciHazirla();
        kullanici.setProfileImagePath(eski);
        MultipartFile dosya = org.mockito.Mockito.mock(MultipartFile.class);
        when(dosyaServisi.storeProfileImage(dosya)).thenReturn("yeni.png");

        // Çalıştır
        ProfileResponse yanit = kullaniciServisi.uploadAvatar(KULLANICI_ID, dosya);

        // Kontrol et
        assertEquals("/api/media/profile-images/yeni.png", yanit.getProfileImageUrl());
        verify(kullaniciDeposu).save(kullanici);
        if (eski != null && !eski.isEmpty()) {
            verify(dosyaServisi).deleteProfileImage(eski);
        } else {
            verify(dosyaServisi, never()).deleteProfileImage(any());
        }
    }

    @Test
    @DisplayName("removeAvatar: resim yolu temizlenir ve dosya silinir")
    void profilResmiSilinir() {
        // Hazırla
        User kullanici = kullaniciHazirla();
        kullanici.setProfileImagePath("eski.png");

        // Çalıştır
        ProfileResponse yanit = kullaniciServisi.removeAvatar(KULLANICI_ID);

        // Kontrol et
        assertNull(yanit.getProfileImageUrl());
        assertNull(kullanici.getProfileImagePath());
        verify(kullaniciDeposu).save(kullanici);
        verify(dosyaServisi).deleteProfileImage("eski.png");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @DisplayName("removeAvatar: resim yoksa hiçbir şey silinmez")
    void resimYoksaSilmeYapilmaz(String eski) {
        // Hazırla
        kullaniciHazirla().setProfileImagePath(eski);

        // Çalıştır
        ProfileResponse yanit = kullaniciServisi.removeAvatar(KULLANICI_ID);

        // Kontrol et
        assertNull(yanit.getProfileImageUrl());
        verify(kullaniciDeposu, never()).save(any());
        verifyNoInteractions(dosyaServisi);
    }

    // ---------------- e-posta değiştirme: kod isteme ----------------

    @Test
    @DisplayName("requestEmailChangeCode: yeni adrese kod gönderilir ve özetlenerek saklanır")
    void epostaDegisimKoduUretilir() {
        // Hazırla
        User kullanici = kullaniciHazirla();
        yeniKodHazirla(YENI_EPOSTA);
        Instant once = Instant.now();

        // Çalıştır
        kullaniciServisi.requestEmailChangeCode(KULLANICI_ID, new EmailChangeCodeRequest(" YENI@Ornek.com "));

        // Kontrol et
        ArgumentCaptor<EmailChangeRequest> yakalayici = ArgumentCaptor.forClass(EmailChangeRequest.class);
        verify(epostaDegisimDeposu).save(yakalayici.capture());
        EmailChangeRequest istek = yakalayici.getValue();
        assertSame(kullanici, istek.getUser());
        assertEquals(YENI_EPOSTA, istek.getNewEmail());
        assertEquals(OZET, istek.getVerificationCodeHash());
        sureleriKontrolEt(once, istek.getExpiresAt(), istek.getResendAvailableAt());
        assertEquals(EPOSTA, kullanici.getEmail());
        verify(postaServisi).sendEmailChangeCode(YENI_EPOSTA, KOD);
    }

    @Test
    @DisplayName("requestEmailChangeCode: bekleme süresi dolmuş mevcut istek yenilenir")
    void mevcutEpostaIstegiYenilenir() {
        // Hazırla
        kullaniciHazirla();
        EmailChangeRequest istek = epostaIstegiHazirla();
        ReflectionTestUtils.setField(istek, "id", 5L);
        yeniKodHazirla(YENI_EPOSTA);

        // Çalıştır
        kullaniciServisi.requestEmailChangeCode(KULLANICI_ID, new EmailChangeCodeRequest(YENI_EPOSTA));

        // Kontrol et
        verify(epostaDegisimDeposu).save(istek);
    }

    @Test
    @DisplayName("requestEmailChangeCode: bekleme süresi dolmadan yeni kod istenemez")
    void epostaKoduBeklemeSuresiUygulanir() {
        // Hazırla
        kullaniciHazirla();
        EmailChangeRequest istek = epostaIstegiHazirla();
        ReflectionTestUtils.setField(istek, "id", 5L);
        istek.setResendAvailableAt(Instant.now().plusSeconds(30));

        // Çalıştır
        assertThrows(ResendCooldownException.class, () -> kullaniciServisi.requestEmailChangeCode(
                KULLANICI_ID, new EmailChangeCodeRequest(YENI_EPOSTA)));

        // Kontrol et
        verifyNoInteractions(gidenKutusu, postaServisi, kodUretici);
    }

    @Test
    @DisplayName("requestEmailChangeCode: mevcut e-posta yeni adres olamaz")
    void ayniEpostaReddedilir() {
        // Hazırla
        kullaniciHazirla();

        // Çalıştır
        assertThrows(IllegalArgumentException.class, () -> kullaniciServisi.requestEmailChangeCode(
                KULLANICI_ID, new EmailChangeCodeRequest("ALI@ornek.com")));

        // Kontrol et
        verifyNoInteractions(epostaDegisimDeposu, postaServisi);
    }

    @Test
    @DisplayName("requestEmailChangeCode: başka hesaba ait e-posta reddedilir")
    void kullanilanEpostaReddedilir() {
        // Hazırla
        kullaniciHazirla();
        when(kullaniciDeposu.existsByEmailIgnoreCase(YENI_EPOSTA)).thenReturn(true);

        // Çalıştır
        assertThrows(DuplicateEmailException.class, () -> kullaniciServisi.requestEmailChangeCode(
                KULLANICI_ID, new EmailChangeCodeRequest(YENI_EPOSTA)));

        // Kontrol et
        verifyNoInteractions(epostaDegisimDeposu, postaServisi);
    }

    // ---------------- e-posta değiştirme: yeniden gönderme ----------------

    @Test
    @DisplayName("resendEmailChangeCode: bekleme süresi dolduysa yeni kod gönderilir")
    void epostaKoduYenidenGonderilir() {
        // Hazırla
        kullaniciHazirla();
        EmailChangeRequest istek = epostaIstegiHazirla();
        yeniKodHazirla(YENI_EPOSTA);

        // Çalıştır
        kullaniciServisi.resendEmailChangeCode(KULLANICI_ID, new EmailChangeCodeRequest(YENI_EPOSTA));

        // Kontrol et
        verify(epostaDegisimDeposu).save(istek);
        verify(postaServisi).sendEmailChangeCode(YENI_EPOSTA, KOD);
    }

    @Test
    @DisplayName("resendEmailChangeCode: istek yoksa hata verir")
    void epostaIstegiYoksaKodYenidenGonderilmez() {
        // Hazırla
        kullaniciHazirla();
        when(epostaDegisimDeposu.findByUserIdAndNewEmailIgnoreCase(KULLANICI_ID, YENI_EPOSTA))
                .thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(VerificationCodeException.class, () -> kullaniciServisi.resendEmailChangeCode(
                KULLANICI_ID, new EmailChangeCodeRequest(YENI_EPOSTA)));

        // Kontrol et
        verifyNoInteractions(postaServisi);
    }

    @Test
    @DisplayName("resendEmailChangeCode: bekleme süresi dolmadan yeni kod istenemez")
    void epostaYenidenGondermeBeklemeSuresi() {
        // Hazırla
        kullaniciHazirla();
        epostaIstegiHazirla().setResendAvailableAt(Instant.now().plusSeconds(30));

        // Çalıştır
        assertThrows(ResendCooldownException.class, () -> kullaniciServisi.resendEmailChangeCode(
                KULLANICI_ID, new EmailChangeCodeRequest(YENI_EPOSTA)));

        // Kontrol et
        verifyNoInteractions(postaServisi);
    }

    // ---------------- e-posta değiştirme: doğrulama ----------------

    @Test
    @DisplayName("verifyEmailChange: doğru kodla e-posta güncellenir ve istek silinir")
    void epostaDegistirilir() {
        // Hazırla
        User kullanici = kullaniciHazirla();
        EmailChangeRequest istek = epostaIstegiHazirla();
        when(kodOzetleyici.matches(YENI_EPOSTA, KOD, OZET)).thenReturn(true);
        when(kullaniciDeposu.save(kullanici)).thenReturn(kullanici);

        // Çalıştır
        ProfileResponse yanit = kullaniciServisi.verifyEmailChange(
                KULLANICI_ID, new VerifyEmailChangeRequest(YENI_EPOSTA, KOD));

        // Kontrol et
        assertEquals(YENI_EPOSTA, yanit.getEmail());
        verify(epostaDegisimDeposu).delete(istek);
    }

    @Test
    @DisplayName("verifyEmailChange: istek yoksa kod geçersizdir")
    void epostaIstegiYoksaKodGecersiz() {
        // Hazırla
        kullaniciHazirla();
        when(epostaDegisimDeposu.findByUserIdAndNewEmailIgnoreCase(KULLANICI_ID, YENI_EPOSTA))
                .thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(VerificationCodeException.class, () -> kullaniciServisi.verifyEmailChange(
                KULLANICI_ID, new VerifyEmailChangeRequest(YENI_EPOSTA, KOD)));

        // Kontrol et
        verify(kullaniciDeposu, never()).save(any());
    }

    @Test
    @DisplayName("verifyEmailChange: beş hatalı denemeden sonra reddedilir")
    void epostaDenemeSiniriUygulanir() {
        // Hazırla
        kullaniciHazirla();
        epostaIstegiHazirla().setFailedAttempts(5);

        // Çalıştır
        assertThrows(TooManyVerificationAttemptsException.class, () -> kullaniciServisi.verifyEmailChange(
                KULLANICI_ID, new VerifyEmailChangeRequest(YENI_EPOSTA, KOD)));

        // Kontrol et
        verifyNoInteractions(kodOzetleyici);
    }

    @Test
    @DisplayName("verifyEmailChange: süresi dolmuş kod reddedilir")
    void suresiDolmusEpostaKoduReddedilir() {
        // Hazırla
        kullaniciHazirla();
        epostaIstegiHazirla().setExpiresAt(Instant.now().minusSeconds(1));

        // Çalıştır
        assertThrows(VerificationCodeException.class, () -> kullaniciServisi.verifyEmailChange(
                KULLANICI_ID, new VerifyEmailChangeRequest(YENI_EPOSTA, KOD)));

        // Kontrol et
        verify(kullaniciDeposu, never()).save(any());
    }

    @Test
    @DisplayName("verifyEmailChange: yanlış kod sayacı artırır, e-posta değişmez")
    void yanlisEpostaKoduSayaciArtirir() {
        // Hazırla
        User kullanici = kullaniciHazirla();
        EmailChangeRequest istek = epostaIstegiHazirla();
        when(kodOzetleyici.matches(YENI_EPOSTA, "000000", OZET)).thenReturn(false);

        // Çalıştır
        assertThrows(VerificationCodeException.class, () -> kullaniciServisi.verifyEmailChange(
                KULLANICI_ID, new VerifyEmailChangeRequest(YENI_EPOSTA, "000000")));

        // Kontrol et
        assertEquals(1, istek.getFailedAttempts());
        assertEquals(EPOSTA, kullanici.getEmail());
        verify(epostaDegisimDeposu).save(istek);
    }

    // ---------------- kod güvenliği: bekleme süresi, kilit, kodlu sıfırlama ----------------

    @Test
    @DisplayName("resetPassword: yanlış kodla şifre değişmez ve deneme sayacı artar")
    void yanlisKodlaSifreDegismez() {
        // Hazırla
        PasswordResetRequest istek = sifirlamaIstegiHazirla();
        istek.setVerified(true);
        istek.setFailedAttempts(4);
        when(kodOzetleyici.matches(EPOSTA, KOD, OZET)).thenReturn(false);
        Instant once = Instant.now();

        // Çalıştır
        assertThrows(VerificationCodeException.class,
                () -> kullaniciServisi.resetPassword(sifreIstegi("yeniParola", "yeniParola")));

        // Kontrol et
        assertEquals(5, istek.getFailedAttempts());
        assertFalse(istek.getLockedUntil().isBefore(once.plusSeconds(900)));
        verify(kullaniciDeposu, never()).save(any());
        verify(sifirlamaDeposu).save(istek);
        verifyNoInteractions(sifreleyici);
        verify(girisSiniri, never()).reset(any());
    }

    @Test
    @DisplayName("resetPassword: deneme sınırı dolmuşsa kod hiç kontrol edilmez")
    void kilitliIstekleSifreDegismez() {
        // Hazırla
        PasswordResetRequest istek = sifirlamaIstegiHazirla();
        istek.setVerified(true);
        istek.setFailedAttempts(5);

        // Çalıştır
        assertThrows(VerificationCodeException.class,
                () -> kullaniciServisi.resetPassword(sifreIstegi("yeniParola", "yeniParola")));

        // Kontrol et
        verifyNoInteractions(kodOzetleyici, sifreleyici);
        verify(girisSiniri, never()).reset(any());
    }

    @Test
    @DisplayName("requestPasswordResetCode: bekleme süresi dolmadan yeni kod üretilmez")
    void sifirlamaIsteginceBeklemeSuresiUygulanir() {
        // Hazırla
        kullaniciEpostaIleBulunur();
        sifirlamaIstegiHazirla().setResendAvailableAt(Instant.now().plusSeconds(30));

        // Çalıştır
        String sonuc = kullaniciServisi.requestPasswordResetCode(new PasswordResetCodeRequest(EPOSTA));

        // Kontrol et
        assertEquals(tarafsizMesaj(), sonuc);
        verifyNoInteractions(kodUretici, postaServisi);
    }

    @Test
    @DisplayName("requestRegistrationCode: kullanıcı adı değişse de bekleme süresi uygulanır")
    void farkliKullaniciAdiBeklemeSuresiniAsamaz() {
        // Hazırla
        bekleyenKayitHazirla().setResendAvailableAt(Instant.now().plusSeconds(30));

        // Çalıştır
        assertThrows(ResendCooldownException.class,
                () -> kullaniciServisi.requestRegistrationCode(kayitIstegi("yeniad")));

        // Kontrol et
        verifyNoInteractions(kodUretici, postaServisi);
    }

    @Test
    @DisplayName("Kilit süresince sıfırlama, kayıt ve e-posta değiştirme için yeni kod verilmez")
    void kilitSuresinceYeniKodVerilmez() {
        // Hazırla
        kullaniciEpostaIleBulunur();
        kullaniciHazirla();
        when(kullaniciDeposu.existsByEmailIgnoreCase(any())).thenReturn(false);
        Instant kilit = Instant.now().plusSeconds(600);
        PasswordResetRequest sifirlama = sifirlamaIstegiHazirla();
        sifirlama.setFailedAttempts(5);
        sifirlama.setLockedUntil(kilit);
        PendingRegistration kayit = bekleyenKayitHazirla();
        kayit.setFailedAttempts(5);
        kayit.setLockedUntil(kilit);
        EmailChangeRequest degisim = epostaIstegiHazirla();
        degisim.setFailedAttempts(5);
        degisim.setLockedUntil(kilit);

        // Çalıştır
        // Sıfırlama isteği kilidi belli etmez: nötr yanıt döner, kod üretilmez (aşağıda doğrulanır)
        assertEquals(tarafsizMesaj(),
                kullaniciServisi.requestPasswordResetCode(new PasswordResetCodeRequest(EPOSTA)));
        assertThrows(TooManyVerificationAttemptsException.class,
                () -> kullaniciServisi.requestRegistrationCode(kayitIstegi("yeniad")));
        assertThrows(TooManyVerificationAttemptsException.class,
                () -> kullaniciServisi.resendRegistrationCode(new ResendRegistrationCodeRequest(EPOSTA)));
        assertThrows(TooManyVerificationAttemptsException.class,
                () -> kullaniciServisi.requestEmailChangeCode(KULLANICI_ID, new EmailChangeCodeRequest(YENI_EPOSTA)));
        assertThrows(TooManyVerificationAttemptsException.class,
                () -> kullaniciServisi.resendEmailChangeCode(KULLANICI_ID, new EmailChangeCodeRequest(YENI_EPOSTA)));

        // Kontrol et
        verifyNoInteractions(kodUretici, postaServisi);
    }

    @Test
    @DisplayName("requestPasswordResetCode: kilit süresi dolunca yeni kod verilir ve sayaç sıfırlanır")
    void kilitBitinceSayacSifirlanir() {
        // Hazırla
        kullaniciEpostaIleBulunur();
        PasswordResetRequest istek = sifirlamaIstegiHazirla();
        istek.setFailedAttempts(5);
        istek.setLockedUntil(Instant.now().minusSeconds(1));
        yeniKodHazirla(EPOSTA);

        // Çalıştır
        kullaniciServisi.requestPasswordResetCode(new PasswordResetCodeRequest(EPOSTA));

        // Kontrol et
        assertEquals(0, istek.getFailedAttempts());
        assertNull(istek.getLockedUntil());
        verify(gidenKutusu).enqueuePasswordResetCode(eq(EPOSTA), eq(KOD), any(Instant.class));
    }

    // ---------------- hesap silme ----------------

    @Test
    @DisplayName("deleteProfile: bağlı kayıtlar sırayla silinir, kullanıcı en son silinir")
    void hesapBagliKayitlariylaSirayaGoreSilinir() {
        // Hazırla
        User kullanici = kullaniciHazirla();
        TeamMember adminUyelik = uyelik(3L, takim(11L), "MEMBER");
        Project kisisel = proje(PROJE_ID, null);
        when(uyeDeposu.findByUserIdAndRoleIn(KULLANICI_ID, List.of("OWNER"))).thenReturn(List.of());
        when(uyeDeposu.findByUserIdAndRoleIn(KULLANICI_ID, List.of("ADMIN", "MEMBER")))
                .thenReturn(List.of(adminUyelik));
        when(projeDeposu.findByUserIdAndTeamIsNull(KULLANICI_ID)).thenReturn(List.of(kisisel));

        // Çalıştır
        kullaniciServisi.deleteProfile(KULLANICI_ID);

        // Kontrol et
        InOrder sira = inOrder(bildirimDeposu, sifirlamaDeposu, bekleyenKayitDeposu, epostaDegisimDeposu,
                uyeDeposu, gorevDeposu, projeDeposu, kullaniciDeposu);
        sira.verify(bildirimDeposu).deleteByRecipientId(KULLANICI_ID);
        sira.verify(sifirlamaDeposu).deleteByEmail(EPOSTA);
        verify(gidenKutusu).discard(EPOSTA);
        sira.verify(bekleyenKayitDeposu).deleteByEmail(EPOSTA);
        sira.verify(epostaDegisimDeposu).deleteByUserId(KULLANICI_ID);
        sira.verify(uyeDeposu).delete(adminUyelik);
        sira.verify(gorevDeposu).deleteByProjectId(PROJE_ID);
        sira.verify(projeDeposu).delete(kisisel);
        sira.verify(kullaniciDeposu).delete(kullanici);
        verifyNoInteractions(takimDeposu);
    }

    @Test
    @DisplayName("deleteProfile: sistemdeki son yönetici hesabını silemez, hiçbir kayıt silinmez")
    void sonYoneticiHesabiniSilemez() {
        // Hazırla
        User yonetici = kullaniciHazirla();
        yonetici.setSystemRole(SystemRole.ADMIN);
        when(kullaniciDeposu.countBySystemRole(SystemRole.ADMIN)).thenReturn(1L);

        // Çalıştır
        ConflictException hata = assertThrows(ConflictException.class,
                () -> kullaniciServisi.deleteProfile(KULLANICI_ID));

        // Kontrol et
        assertTrue(hata.getMessage().contains("son yönetici"));
        verify(kullaniciDeposu, never()).delete(any());
        verifyNoInteractions(bildirimDeposu, uyeDeposu, projeDeposu);
    }

    @Test
    @DisplayName("deleteProfile: başka yönetici varken yönetici hesabını silebilir")
    void baskaYoneticiVarkenYoneticiHesabiniSiler() {
        // Hazırla
        User yonetici = kullaniciHazirla();
        yonetici.setSystemRole(SystemRole.ADMIN);
        when(kullaniciDeposu.countBySystemRole(SystemRole.ADMIN)).thenReturn(2L);
        when(uyeDeposu.findByUserIdAndRoleIn(KULLANICI_ID, List.of("OWNER"))).thenReturn(List.of());
        when(uyeDeposu.findByUserIdAndRoleIn(KULLANICI_ID, List.of("ADMIN", "MEMBER"))).thenReturn(List.of());
        when(projeDeposu.findByUserIdAndTeamIsNull(KULLANICI_ID)).thenReturn(List.of());

        // Çalıştır
        kullaniciServisi.deleteProfile(KULLANICI_ID);

        // Kontrol et
        verify(kullaniciDeposu).delete(yonetici);
    }

    @ParameterizedTest
    @CsvSource({"MEMBER,ADMIN,1", "ADMIN,MEMBER,0", "MEMBER,MEMBER,0", "OWNER,MEMBER,1"})
    @DisplayName("deleteProfile: sahiplik önce yöneticiye, yoksa ilk üyeye devredilir ve projeler aktarılır")
    void takimSahipligiDevredilir(String ilkRol, String ikinciRol, int secilen) {
        // Hazırla
        User kullanici = kullaniciHazirla();
        Team takim = takim(TAKIM_ID);
        TeamMember sahiplik = uyelik(KULLANICI_ID, takim, "OWNER");
        List<TeamMember> digerleri = List.of(uyelik(2L, takim, ilkRol), uyelik(3L, takim, ikinciRol));
        Project takimProjesi = proje(PROJE_ID, takim);
        sahiplikHazirla(sahiplik, digerleri);
        when(projeDeposu.findByTeam_IdAndUserId(TAKIM_ID, KULLANICI_ID)).thenReturn(List.of(takimProjesi));

        // Çalıştır
        kullaniciServisi.deleteProfile(KULLANICI_ID);

        // Kontrol et
        TeamMember yeniSahip = digerleri.get(secilen);
        assertEquals("OWNER", yeniSahip.getRole());
        assertSame(yeniSahip.getUser(), takimProjesi.getUser());
        InOrder sira = inOrder(uyeDeposu, projeDeposu, kullaniciDeposu);
        sira.verify(uyeDeposu).save(yeniSahip);
        sira.verify(projeDeposu).save(takimProjesi);
        sira.verify(uyeDeposu).delete(sahiplik);
        sira.verify(kullaniciDeposu).delete(kullanici);
        verifyNoInteractions(takimDeposu);
    }

    @Test
    @DisplayName("deleteProfile: devredilecek üye ve proje yoksa takım silinir")
    void sahipsizKalanBosTakimSilinir() {
        // Hazırla
        kullaniciHazirla();
        Team takim = takim(TAKIM_ID);
        TeamMember sahiplik = uyelik(KULLANICI_ID, takim, "OWNER");
        sahiplikHazirla(sahiplik, List.of());
        when(projeDeposu.existsByTeam_Id(TAKIM_ID)).thenReturn(false);

        // Çalıştır
        kullaniciServisi.deleteProfile(KULLANICI_ID);

        // Kontrol et
        InOrder sira = inOrder(uyeDeposu, takimDeposu);
        sira.verify(uyeDeposu).delete(sahiplik);
        sira.verify(takimDeposu).delete(takim);
    }

    @Test
    @DisplayName("deleteProfile: devredilecek üye yok ama proje varsa hesap silinmez")
    void projeliSahipsizTakimHesapSilmeyiEngeller() {
        // Hazırla
        kullaniciHazirla();
        Team takim = takim(TAKIM_ID);
        sahiplikHazirla(uyelik(KULLANICI_ID, takim, "OWNER"), List.of());
        when(projeDeposu.existsByTeam_Id(TAKIM_ID)).thenReturn(true);

        // Çalıştır
        assertThrows(ConflictException.class, () -> kullaniciServisi.deleteProfile(KULLANICI_ID));

        // Kontrol et
        verify(kullaniciDeposu, never()).delete(any(User.class));
        verifyNoInteractions(takimDeposu);
    }

    @Test
    @DisplayName("deleteProfile: kullanıcının açtığı takım projeleri takım sahibine aktarılır")
    void takimProjeleriSahibeAktarilir() {
        // Hazırla
        User kullanici = kullaniciHazirla();
        Team takim = takim(TAKIM_ID);
        Project takimProjesi = proje(PROJE_ID, takim);
        TeamMember uye = uyelik(3L, takim, "MEMBER");
        TeamMember sahip = uyelik(DIGER_ID, takim, "OWNER");
        when(projeDeposu.findByUserIdAndTeamIsNotNull(KULLANICI_ID)).thenReturn(List.of(takimProjesi));
        when(uyeDeposu.findByTeamId(TAKIM_ID)).thenReturn(List.of(uye, sahip));

        // Çalıştır
        kullaniciServisi.deleteProfile(KULLANICI_ID);

        // Kontrol et
        assertSame(sahip.getUser(), takimProjesi.getUser());
        verify(projeDeposu).save(takimProjesi);
        verify(kullaniciDeposu).delete(kullanici);
    }

    @Test
    @DisplayName("deleteProfile: takım projesi için sahip bulunamazsa hesap silinmez")
    void sahipsizTakimProjesiHesapSilmeyiEngeller() {
        // Hazırla
        kullaniciHazirla();
        when(projeDeposu.findByUserIdAndTeamIsNotNull(KULLANICI_ID))
                .thenReturn(List.of(proje(PROJE_ID, takim(TAKIM_ID))));
        when(uyeDeposu.findByTeamId(TAKIM_ID)).thenReturn(List.of());

        // Çalıştır
        assertThrows(ConflictException.class, () -> kullaniciServisi.deleteProfile(KULLANICI_ID));

        // Kontrol et
        verify(kullaniciDeposu, never()).delete(any(User.class));
    }

    @Test
    @DisplayName("deleteProfile: kullanıcı yoksa hiçbir kayıt silinmez")
    void olmayanHesapSilinemez() {
        // Hazırla
        when(kullaniciDeposu.findById(KULLANICI_ID)).thenReturn(Optional.empty());

        // Çalıştır
        assertThrows(ResourceNotFoundException.class, () -> kullaniciServisi.deleteProfile(KULLANICI_ID));

        // Kontrol et
        verifyNoInteractions(bildirimDeposu, uyeDeposu, projeDeposu, gorevDeposu);
    }

    // ---------------- yardımcılar ----------------

    @Test
    @DisplayName("deleteProfile: yorum, davet, atama ve geçmiş referansları kullanıcıdan önce temizlenir")
    void kullaniciReferanslariSilmedenOnceTemizlenir() {
        // Hazırla
        User kullanici = kullaniciHazirla();

        // Çalıştır
        kullaniciServisi.deleteProfile(KULLANICI_ID);

        // Kontrol et
        InOrder sira = inOrder(yorumDeposu, davetDeposu, gorevDeposu, gecmisDeposu, kullaniciDeposu);
        sira.verify(yorumDeposu).deleteByAuthorId(KULLANICI_ID);
        sira.verify(davetDeposu).deleteByInviterOrInvitee(KULLANICI_ID);
        sira.verify(gorevDeposu).unassignAllFromUser(KULLANICI_ID);
        sira.verify(gecmisDeposu).clearAssignedBy(KULLANICI_ID);
        sira.verify(gecmisDeposu).clearAssignedTo(KULLANICI_ID);
        sira.verify(kullaniciDeposu).delete(kullanici);
    }

    @Test
    @DisplayName("deleteProfile: silinecek takımın davetleri takımdan önce silinir")
    void silinecekTakiminDavetleriOnceSilinir() {
        // Hazırla
        kullaniciHazirla();
        Team takim = takim(TAKIM_ID);
        sahiplikHazirla(uyelik(KULLANICI_ID, takim, "OWNER"), List.of());

        // Çalıştır
        kullaniciServisi.deleteProfile(KULLANICI_ID);

        // Kontrol et
        InOrder sira = inOrder(davetDeposu, takimDeposu);
        sira.verify(davetDeposu).deleteByTeamId(TAKIM_ID);
        sira.verify(takimDeposu).delete(takim);
    }

    @Test
    @DisplayName("deleteProfile: kişisel görevlerin ekleri görevler silinmeden önce silinir")
    void kisiselGorevEkleriGorevlerdenOnceSilinir() {
        // Hazırla
        kullaniciHazirla();
        Task ilkGorev = new Task();
        ilkGorev.setId(100L);
        Task ikinciGorev = new Task();
        ikinciGorev.setId(101L);
        when(projeDeposu.findByUserIdAndTeamIsNull(KULLANICI_ID)).thenReturn(List.of(proje(PROJE_ID, null)));
        when(gorevDeposu.findByProjectId(PROJE_ID)).thenReturn(List.of(ilkGorev, ikinciGorev));

        // Çalıştır
        kullaniciServisi.deleteProfile(KULLANICI_ID);

        // Kontrol et
        InOrder sira = inOrder(ekServisi, gorevDeposu);
        sira.verify(ekServisi).deleteAttachmentsForTask(100L);
        sira.verify(ekServisi).deleteAttachmentsForTask(101L);
        sira.verify(gorevDeposu).deleteByProjectId(PROJE_ID);
    }

    @Test
    @DisplayName("deleteProfile: profil resmi diskten silinir")
    void hesapSilinirkenProfilResmiSilinir() {
        // Hazırla
        User kullanici = kullaniciHazirla();
        kullanici.setProfileImagePath("resim.png");

        // Çalıştır
        kullaniciServisi.deleteProfile(KULLANICI_ID);

        // Kontrol et
        InOrder sira = inOrder(kullaniciDeposu, dosyaServisi);
        sira.verify(kullaniciDeposu).delete(kullanici);
        sira.verify(dosyaServisi).deleteProfileImage("resim.png");
    }

    private User kullaniciOlustur(Long id) {
        return new User(id, "Ali", "Kaya", "alikaya", EPOSTA, "sifreli");
    }

    private User kullaniciHazirla() {
        User kullanici = kullaniciOlustur(KULLANICI_ID);
        when(kullaniciDeposu.findById(KULLANICI_ID)).thenReturn(Optional.of(kullanici));
        return kullanici;
    }

    private User kullaniciEpostaIleBulunur() {
        User kullanici = kullaniciOlustur(KULLANICI_ID);
        when(kullaniciDeposu.findByEmailIgnoreCase(EPOSTA)).thenReturn(Optional.of(kullanici));
        return kullanici;
    }

    private User arananKullanici(Long id, String ad, String kullaniciAdi, String eposta) {
        return new User(id, ad, "Soyad", kullaniciAdi, eposta, "sifreli");
    }

    private void kodUretimiHazirla() {
        when(kodUretici.generateSixDigitCode()).thenReturn(KOD);
        when(kodOzetleyici.hash(any(), any())).thenReturn(OZET);
    }

    private void yeniKodHazirla(String eposta) {
        when(kodUretici.generateSixDigitCode()).thenReturn(KOD);
        when(kodOzetleyici.hash(eposta, KOD)).thenReturn(OZET);
    }

    private RegisterCodeRequest kayitIstegi(String kullaniciAdi) {
        return new RegisterCodeRequest("Ali", "Kaya", kullaniciAdi, EPOSTA, "parola123");
    }

    private PendingRegistration bekleyenKayit() {
        PendingRegistration kayit = new PendingRegistration();
        kayit.setFirstName("Ali");
        kayit.setLastName("Kaya");
        kayit.setUsername("alikaya");
        kayit.setEmail(EPOSTA);
        kayit.setEncodedPassword("sifreli");
        kayit.setVerificationCodeHash(OZET);
        kayit.setExpiresAt(Instant.now().plusSeconds(600));
        kayit.setResendAvailableAt(Instant.now().minusSeconds(1));
        return kayit;
    }

    private PendingRegistration bekleyenKayitHazirla() {
        PendingRegistration kayit = bekleyenKayit();
        when(bekleyenKayitDeposu.findByEmail(EPOSTA)).thenReturn(Optional.of(kayit));
        return kayit;
    }

    private PendingRegistration kaydedilenBekleyenKayit() {
        ArgumentCaptor<PendingRegistration> yakalayici = ArgumentCaptor.forClass(PendingRegistration.class);
        verify(bekleyenKayitDeposu).save(yakalayici.capture());
        return yakalayici.getValue();
    }

    private PasswordResetRequest sifirlamaIstegiHazirla() {
        PasswordResetRequest istek = new PasswordResetRequest();
        istek.setEmail(EPOSTA);
        istek.setVerificationCodeHash(OZET);
        istek.setExpiresAt(Instant.now().plusSeconds(600));
        istek.setResendAvailableAt(Instant.now().minusSeconds(1));
        when(sifirlamaDeposu.findByEmail(EPOSTA)).thenReturn(Optional.of(istek));
        return istek;
    }

    private EmailChangeRequest epostaIstegiHazirla() {
        EmailChangeRequest istek = new EmailChangeRequest();
        istek.setNewEmail(YENI_EPOSTA);
        istek.setVerificationCodeHash(OZET);
        istek.setExpiresAt(Instant.now().plusSeconds(600));
        istek.setResendAvailableAt(Instant.now().minusSeconds(1));
        when(epostaDegisimDeposu.findByUserIdAndNewEmailIgnoreCase(KULLANICI_ID, YENI_EPOSTA))
                .thenReturn(Optional.of(istek));
        return istek;
    }

    private ResetPasswordRequest sifreIstegi(String sifre, String tekrar) {
        return new ResetPasswordRequest(EPOSTA, sifre, tekrar, KOD);
    }

    private String tarafsizMesaj() {
        return "Eğer bu e-posta adresiyle kayıtlı bir hesap varsa şifre sıfırlama kodu gönderildi";
    }

    private void sureleriKontrolEt(Instant once, Instant bitis, Instant yenidenGonderim) {
        assertFalse(bitis.isBefore(once.plusSeconds(600)));
        assertFalse(bitis.isAfter(Instant.now().plusSeconds(600)));
        assertFalse(yenidenGonderim.isBefore(once.plusSeconds(60)));
        assertFalse(yenidenGonderim.isAfter(Instant.now().plusSeconds(60)));
    }

    private Team takim(Long id) {
        Team takim = new Team();
        takim.setId(id);
        return takim;
    }

    private TeamMember uyelik(Long kullaniciId, Team takim, String rol) {
        return new TeamMember(kullaniciId + 100, kullaniciOlustur(kullaniciId), takim, rol, null);
    }

    private Project proje(Long id, Team takim) {
        Project proje = new Project();
        proje.setId(id);
        proje.setTeam(takim);
        return proje;
    }

    private void sahiplikHazirla(TeamMember sahiplik, List<TeamMember> digerleri) {
        when(uyeDeposu.findByUserIdAndRoleIn(KULLANICI_ID, List.of("OWNER"))).thenReturn(List.of(sahiplik));
        when(uyeDeposu.findByTeamIdAndUserIdNotOrderByJoinedDateAsc(TAKIM_ID, KULLANICI_ID)).thenReturn(digerleri);
    }
}
