package com.teamtime.integration;

import com.teamtime.testsupport.IntegrationTest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;

import com.teamtime.dto.LoginRequest;
import com.teamtime.dto.PasswordResetCodeRequest;
import com.teamtime.dto.ResetPasswordRequest;
import com.teamtime.dto.VerifyPasswordResetCodeRequest;
import com.teamtime.entity.PasswordResetRequest;
import com.teamtime.entity.User;
import com.teamtime.exception.VerificationCodeException;
import com.teamtime.repository.PasswordResetRequestRepository;
import com.teamtime.repository.UserRepository;
import com.teamtime.service.MailOutboxService;
import com.teamtime.service.UserService;
import com.teamtime.service.VerificationCodeGenerator;
import com.teamtime.testsupport.GidenKutusu;

@IntegrationTest
@SpringBootTest
@TestPropertySource(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        "jwt.secret=test-jwt-secret-with-at-least-32-characters",
        "verification.code.secret=test-secret",
        "spring.mail.username=noreply@teamtime.test"
})
class PasswordResetTests {

    @Autowired
    private UserService userService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordResetRequestRepository passwordResetRequestRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private MailOutboxService mailOutboxService;

    @MockitoBean
    private VerificationCodeGenerator verificationCodeGenerator;

    @MockitoBean
    private JavaMailSender javaMailSender;

    @BeforeEach
    void setUp() {
        passwordResetRequestRepository.deleteAll();
        userRepository.deleteAll();
        reset(verificationCodeGenerator, javaMailSender);
        when(verificationCodeGenerator.generateSixDigitCode()).thenReturn("123456");
        doNothing().when(javaMailSender).send(any(SimpleMailMessage.class));
        userRepository.save(new User(null, "Ayşe", "Demir", "ayse@example.com", passwordEncoder.encode("oldsecret")));
    }

    @Test
    void existingEmailRequestCreatesResetRecord() {
        userService.requestPasswordResetCode(new PasswordResetCodeRequest("AYSE@example.com"));

        assertThat(passwordResetRequestRepository.count()).isEqualTo(1);
        PasswordResetRequest resetRequest = passwordResetRequestRepository.findByEmail("ayse@example.com").orElseThrow();
        assertThat(resetRequest.isVerified()).isFalse();
    }

    @Test
    void unknownEmailReturnsNeutralSuccessAndCreatesNoRecord() {
        String response = userService.requestPasswordResetCode(new PasswordResetCodeRequest("unknown@example.com"));

        assertThat(response).contains("Eğer bu e-posta adresiyle kayıtlı bir hesap varsa");
        assertThat(passwordResetRequestRepository.count()).isZero();
    }

    @Test
    void rawCodeIsNotStored() {
        userService.requestPasswordResetCode(new PasswordResetCodeRequest("ayse@example.com"));

        PasswordResetRequest resetRequest = passwordResetRequestRepository.findByEmail("ayse@example.com").orElseThrow();

        assertThat(resetRequest.getVerificationCodeHash()).isNotEqualTo("123456");
        assertThat(resetRequest.getVerificationCodeHash()).hasSize(64);
    }

    @Test
    void leadingZeroCodeIsSupported() {
        when(verificationCodeGenerator.generateSixDigitCode()).thenReturn("004271");
        userService.requestPasswordResetCode(new PasswordResetCodeRequest("ayse@example.com"));

        userService.verifyPasswordResetCode(new VerifyPasswordResetCodeRequest("ayse@example.com", "004271"));

        PasswordResetRequest resetRequest = passwordResetRequestRepository.findByEmail("ayse@example.com").orElseThrow();
        assertThat(resetRequest.isVerified()).isTrue();
    }

    @Test
    void invalidCodeIncrementsAttempts() {
        userService.requestPasswordResetCode(new PasswordResetCodeRequest("ayse@example.com"));

        assertThatThrownBy(() -> userService.verifyPasswordResetCode(new VerifyPasswordResetCodeRequest("ayse@example.com", "000000")))
                .isInstanceOf(VerificationCodeException.class);

        PasswordResetRequest resetRequest = passwordResetRequestRepository.findByEmail("ayse@example.com").orElseThrow();
        assertThat(resetRequest.getFailedAttempts()).isEqualTo(1);
    }

    @Test
    void fifthFailedAttemptBlocksVerification() {
        userService.requestPasswordResetCode(new PasswordResetCodeRequest("ayse@example.com"));

        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> userService.verifyPasswordResetCode(new VerifyPasswordResetCodeRequest("ayse@example.com", "000000")))
                    .isInstanceOf(VerificationCodeException.class);
        }

        assertThatThrownBy(() -> userService.verifyPasswordResetCode(new VerifyPasswordResetCodeRequest("ayse@example.com", "123456")))
                // Kayıtsız e-postayla aynı hata (429 değil); doğru kod artık kabul edilmez
                .isInstanceOf(VerificationCodeException.class)
                .hasMessage("Doğrulama kodu geçersiz");
        assertThat(passwordResetRequestRepository.findByEmail("ayse@example.com").orElseThrow().isVerified()).isFalse();
    }

    @Test
    void expiredCodeIsRejected() {
        userService.requestPasswordResetCode(new PasswordResetCodeRequest("ayse@example.com"));
        PasswordResetRequest resetRequest = passwordResetRequestRepository.findByEmail("ayse@example.com").orElseThrow();
        resetRequest.setExpiresAt(Instant.now().minusSeconds(1));
        passwordResetRequestRepository.save(resetRequest);

        assertThatThrownBy(() -> userService.verifyPasswordResetCode(new VerifyPasswordResetCodeRequest("ayse@example.com", "123456")))
                .isInstanceOf(VerificationCodeException.class)
                .hasMessageContaining("süresi doldu");
    }

    @Test
    void resendCooldownIsEnforced() {
        userService.requestPasswordResetCode(new PasswordResetCodeRequest("ayse@example.com"));

        String first = passwordResetRequestRepository.findByEmail("ayse@example.com").orElseThrow()
                .getVerificationCodeHash();
        when(verificationCodeGenerator.generateSixDigitCode()).thenReturn("654321");

        String response = userService.resendPasswordResetCode(new PasswordResetCodeRequest("ayse@example.com"));

        // Kayıtsız e-postayla ayırt edilmesin diye 429 yerine nötr yanıt döner; yeni kod ve mail üretilmez
        assertThat(response).contains("Eğer bu e-posta adresiyle kayıtlı bir hesap varsa");
        assertThat(passwordResetRequestRepository.findByEmail("ayse@example.com").orElseThrow()
                .getVerificationCodeHash()).isEqualTo(first);
        GidenKutusu.bosalt(mailOutboxService);
        verify(javaMailSender, times(1)).send(any(SimpleMailMessage.class));
    }

    @Test
    void resendInvalidatesOldCode() {
        when(verificationCodeGenerator.generateSixDigitCode()).thenReturn("111111", "222222");
        userService.requestPasswordResetCode(new PasswordResetCodeRequest("ayse@example.com"));
        makeResendAvailable();

        userService.resendPasswordResetCode(new PasswordResetCodeRequest("ayse@example.com"));

        assertThatThrownBy(() -> userService.verifyPasswordResetCode(new VerifyPasswordResetCodeRequest("ayse@example.com", "111111")))
                .isInstanceOf(VerificationCodeException.class);
        userService.verifyPasswordResetCode(new VerifyPasswordResetCodeRequest("ayse@example.com", "222222"));
        assertThat(passwordResetRequestRepository.findByEmail("ayse@example.com").orElseThrow().isVerified()).isTrue();
    }

    @Test
    void verifiedRequestResetsPasswordWithBCrypt() {
        userService.requestPasswordResetCode(new PasswordResetCodeRequest("ayse@example.com"));
        userService.verifyPasswordResetCode(new VerifyPasswordResetCodeRequest("ayse@example.com", "123456"));

        userService.resetPassword(new ResetPasswordRequest("ayse@example.com", "newsecret", "newsecret", "123456"));

        User user = userRepository.findByEmailIgnoreCase("ayse@example.com").orElseThrow();
        assertThat(user.getPassword()).isNotEqualTo("newsecret");
        assertThat(passwordEncoder.matches("newsecret", user.getPassword())).isTrue();
    }

    @Test
    void resetWithoutVerificationIsRejected() {
        userService.requestPasswordResetCode(new PasswordResetCodeRequest("ayse@example.com"));

        assertThatThrownBy(() -> userService.resetPassword(new ResetPasswordRequest("ayse@example.com", "newsecret", "newsecret", "123456")))
                .isInstanceOf(VerificationCodeException.class);
    }

    @Test
    void resetRecordIsRemovedAfterSuccess() {
        userService.requestPasswordResetCode(new PasswordResetCodeRequest("ayse@example.com"));
        userService.verifyPasswordResetCode(new VerifyPasswordResetCodeRequest("ayse@example.com", "123456"));

        userService.resetPassword(new ResetPasswordRequest("ayse@example.com", "newsecret", "newsecret", "123456"));

        assertThat(passwordResetRequestRepository.count()).isZero();
    }

    @Test
    void loginWorksWithNewPasswordAndFailsWithOldPassword() {
        userService.requestPasswordResetCode(new PasswordResetCodeRequest("ayse@example.com"));
        userService.verifyPasswordResetCode(new VerifyPasswordResetCodeRequest("ayse@example.com", "123456"));
        userService.resetPassword(new ResetPasswordRequest("ayse@example.com", "newsecret", "newsecret", "123456"));

        assertThat(userService.login(new LoginRequest("ayse@example.com", "newsecret")).getToken()).isNotBlank();
        assertThatThrownBy(() -> userService.login(new LoginRequest("ayse@example.com", "oldsecret")))
                .hasMessageContaining("Email veya şifre hatalı");
    }

    private void makeResendAvailable() {
        PasswordResetRequest resetRequest = passwordResetRequestRepository.findByEmail("ayse@example.com").orElseThrow();
        resetRequest.setResendAvailableAt(Instant.now().minusSeconds(1));
        passwordResetRequestRepository.save(resetRequest);
    }
}
