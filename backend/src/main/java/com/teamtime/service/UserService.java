package com.teamtime.service;

import org.springframework.stereotype.Service;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import com.teamtime.dto.RegisterCodeRequest;
import com.teamtime.dto.RegisterRequest;
import com.teamtime.dto.EmailChangeCodeRequest;
import com.teamtime.dto.PasswordResetCodeRequest;
import com.teamtime.dto.ResendRegistrationCodeRequest;
import com.teamtime.dto.ResetPasswordRequest;
import com.teamtime.dto.VerifyEmailChangeRequest;
import com.teamtime.dto.VerifyRegistrationRequest;
import com.teamtime.dto.VerifyPasswordResetCodeRequest;
import com.teamtime.entity.EmailChangeRequest;
import com.teamtime.entity.PendingRegistration;
import com.teamtime.entity.PasswordResetRequest;
import com.teamtime.entity.Project;
import com.teamtime.entity.Task;
import com.teamtime.entity.SystemRole;
import com.teamtime.entity.Team;
import com.teamtime.entity.TeamMember;
import com.teamtime.entity.TeamRole;
import com.teamtime.entity.User;
import com.teamtime.exception.AccountBlockedException;
import com.teamtime.exception.ResendCooldownException;
import com.teamtime.exception.TooManyVerificationAttemptsException;
import com.teamtime.exception.VerificationCodeException;
import com.teamtime.repository.PendingRegistrationRepository;
import com.teamtime.repository.PasswordResetRequestRepository;
import com.teamtime.repository.EmailChangeRequestRepository;
import com.teamtime.repository.ProjectRepository;
import com.teamtime.repository.TaskRepository;
import com.teamtime.repository.TeamMemberRepository;
import com.teamtime.repository.NotificationRepository;
import com.teamtime.repository.TeamRepository;
import com.teamtime.repository.UserRepository;
import com.teamtime.repository.TaskAssignmentHistoryRepository;
import com.teamtime.repository.TaskCommentRepository;
import com.teamtime.repository.TeamInvitationRepository;
import com.teamtime.security.JwtService;
import com.teamtime.dto.LoginRequest;
import com.teamtime.dto.LoginResponse;
import com.teamtime.dto.ProfileResponse;
import com.teamtime.dto.UpdatePasswordRequest;
import com.teamtime.dto.UpdateProfileRequest;
import com.teamtime.dto.UserSearchResponse;
import com.teamtime.exception.DuplicateEmailException;
import com.teamtime.exception.DuplicateUsernameException;
import com.teamtime.exception.InvalidCredentialsException;
import com.teamtime.exception.ResourceNotFoundException;
import com.teamtime.exception.ConflictException;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Service
public class UserService {

    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final int MIN_SEARCH_LENGTH = 2;
    private static final int CODE_EXPIRATION_MINUTES = 10;
    private static final int RESEND_COOLDOWN_SECONDS = 60;
    private static final int LOCK_MINUTES = 15;
    /**
     * Rastgele bir değerin BCrypt özeti (parola değildir). Kayıtsız e-postayla girişte de aynı maliyetli
     * karşılaştırma yapılsın diye kullanılır; maliyeti PasswordEncoder ile aynı (10) kalmalıdır.
     */
    static final String DUMMY_PASSWORD_HASH = "$2a$10$xmB95oQoDXGo4yolBtAuKewJaEhuRuHsypCjGj3OEO/o3jMvinyr.";

    private final UserRepository userRepository;
    private final PendingRegistrationRepository pendingRegistrationRepository;
    private final PasswordResetRequestRepository passwordResetRequestRepository;
    private final EmailChangeRequestRepository emailChangeRequestRepository;
    private final JwtService jwtService;
    private final PasswordEncoder passwordEncoder;
    private final VerificationCodeGenerator verificationCodeGenerator;
    private final VerificationCodeHashService verificationCodeHashService;
    private final EmailVerificationMailService emailVerificationMailService;
    private final NotificationRepository notificationRepository;
    private final TaskRepository taskRepository;
    private final ProjectRepository projectRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final TeamRepository teamRepository;
    private final FileStorageService fileStorageService;
    private final TaskCommentRepository taskCommentRepository;
    private final TaskAssignmentHistoryRepository taskAssignmentHistoryRepository;
    private final TeamInvitationRepository teamInvitationRepository;
    private final TaskAttachmentService taskAttachmentService;
    private final MailOutboxService mailOutboxService;
    private final LoginAttemptLimiter loginAttemptLimiter;

    public UserService(
            UserRepository userRepository,
            PendingRegistrationRepository pendingRegistrationRepository,
            PasswordResetRequestRepository passwordResetRequestRepository,
            EmailChangeRequestRepository emailChangeRequestRepository,
            JwtService jwtService,
            PasswordEncoder passwordEncoder,
            VerificationCodeGenerator verificationCodeGenerator,
            VerificationCodeHashService verificationCodeHashService,
            EmailVerificationMailService emailVerificationMailService,
            NotificationRepository notificationRepository,
            TaskRepository taskRepository,
            ProjectRepository projectRepository,
            TeamMemberRepository teamMemberRepository,
            TeamRepository teamRepository,
            FileStorageService fileStorageService,
            TaskCommentRepository taskCommentRepository,
            TaskAssignmentHistoryRepository taskAssignmentHistoryRepository,
            TeamInvitationRepository teamInvitationRepository,
            TaskAttachmentService taskAttachmentService,
            MailOutboxService mailOutboxService,
            LoginAttemptLimiter loginAttemptLimiter
    ) {
        this.userRepository = userRepository;
        this.pendingRegistrationRepository = pendingRegistrationRepository;
        this.passwordResetRequestRepository = passwordResetRequestRepository;
        this.emailChangeRequestRepository = emailChangeRequestRepository;
        this.jwtService = jwtService;
        this.passwordEncoder = passwordEncoder;
        this.verificationCodeGenerator = verificationCodeGenerator;
        this.verificationCodeHashService = verificationCodeHashService;
        this.emailVerificationMailService = emailVerificationMailService;
        this.notificationRepository = notificationRepository;
        this.taskRepository = taskRepository;
        this.projectRepository = projectRepository;
        this.teamMemberRepository = teamMemberRepository;
        this.teamRepository = teamRepository;
        this.fileStorageService = fileStorageService;
        this.taskCommentRepository = taskCommentRepository;
        this.taskAssignmentHistoryRepository = taskAssignmentHistoryRepository;
        this.teamInvitationRepository = teamInvitationRepository;
        this.taskAttachmentService = taskAttachmentService;
        this.mailOutboxService = mailOutboxService;
        this.loginAttemptLimiter = loginAttemptLimiter;
    }

    @Transactional
    public String register(RegisterRequest request) {
        RegisterCodeRequest codeRequest = new RegisterCodeRequest(
                request.getName(),
                request.getSurname(),
                request.getUsername(),
                request.getEmail(),
                request.getPassword());

        requestRegistrationCode(codeRequest);

        return "Doğrulama kodu e-posta adresinize gönderildi";
    }

    @Transactional
    public String requestRegistrationCode(RegisterCodeRequest request) {
        String email = normalizeEmail(request.getEmail());
        String username = request.getUsername().trim().toLowerCase(Locale.ROOT);

        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new DuplicateEmailException("Bu email adresi ile kayıtlı bir kullanıcı zaten var");
        }

        PendingRegistration existingPending = pendingRegistrationRepository.findByEmail(email).orElse(null);
        if (existingPending != null) {
            requireNotLocked(existingPending.getFailedAttempts(), existingPending.getLockedUntil());
            requireCooldownPassed(existingPending.getResendAvailableAt());
        }

        if (userRepository.existsByUsernameIgnoreCase(username) || pendingRegistrationRepository.existsByUsernameIgnoreCase(username)) {
            // Check if there is an expired pending registration blocking it
            if (existingPending != null && existingPending.getUsername().equalsIgnoreCase(username) && existingPending.getExpiresAt().isBefore(Instant.now())) {
                // It's the same user trying again, let it pass
            } else {
                throw new DuplicateUsernameException("Bu kullanıcı adı zaten kullanılıyor.");
            }
        }

        String code = verificationCodeGenerator.generateSixDigitCode();
        PendingRegistration pendingRegistration = existingPending != null ? existingPending : new PendingRegistration();

        pendingRegistration.setFirstName(request.getFirstName().trim());
        pendingRegistration.setLastName(request.getLastName().trim());
        pendingRegistration.setUsername(username);
        pendingRegistration.setEmail(email);
        pendingRegistration.setEncodedPassword(passwordEncoder.encode(request.getPassword()));
        updateVerificationCode(pendingRegistration, code);

        pendingRegistrationRepository.save(pendingRegistration);
        emailVerificationMailService.sendVerificationCode(email, code);

        return "Doğrulama kodu e-posta adresinize gönderildi";
    }

    @Transactional(noRollbackFor = VerificationCodeException.class)
    public String verifyRegistration(VerifyRegistrationRequest request) {
        String email = normalizeEmail(request.getEmail());

        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new DuplicateEmailException("Bu email adresi ile kayıtlı bir kullanıcı zaten var");
        }

        PendingRegistration pendingRegistration = pendingRegistrationRepository
                .findByEmail(email)
                .orElseThrow(() -> new VerificationCodeException("Doğrulama kodu geçersiz"));

        Instant now = Instant.now();

        if (pendingRegistration.getFailedAttempts() >= MAX_FAILED_ATTEMPTS) {
            throw new TooManyVerificationAttemptsException("Çok fazla hatalı doğrulama denemesi yapıldı");
        }

        if (pendingRegistration.getExpiresAt().isBefore(now)) {
            throw new VerificationCodeException("Doğrulama kodunun süresi doldu");
        }

        if (!verificationCodeHashService.matches(email, request.getCode(), pendingRegistration.getVerificationCodeHash())) {
            pendingRegistration.setFailedAttempts(pendingRegistration.getFailedAttempts() + 1);
            if (pendingRegistration.getFailedAttempts() >= MAX_FAILED_ATTEMPTS) {
                pendingRegistration.setLockedUntil(lockDeadline());
            }
            pendingRegistrationRepository.save(pendingRegistration);
            throw new VerificationCodeException("Doğrulama kodu geçersiz");
        }

        User user = new User();
        user.setName(pendingRegistration.getFirstName());
        user.setSurname(pendingRegistration.getLastName());
        user.setUsername(pendingRegistration.getUsername());
        user.setEmail(email);
        user.setPassword(pendingRegistration.getEncodedPassword());

        try {
            userRepository.save(user);
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            throw new DuplicateUsernameException("Bu kullanıcı adı zaten kullanılıyor.");
        }
        pendingRegistrationRepository.delete(pendingRegistration);

        return "Kullanıcı Başarıyla Kaydedildi";
    }

    @Transactional
    public String resendRegistrationCode(ResendRegistrationCodeRequest request) {
        String email = normalizeEmail(request.getEmail());

        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new DuplicateEmailException("Bu email adresi ile kayıtlı bir kullanıcı zaten var");
        }

        PendingRegistration pendingRegistration = pendingRegistrationRepository
                .findByEmail(email)
                .orElseThrow(() -> new VerificationCodeException("Doğrulama kaydı bulunamadı"));

        requireNotLocked(pendingRegistration.getFailedAttempts(), pendingRegistration.getLockedUntil());
        requireCooldownPassed(pendingRegistration.getResendAvailableAt());

        String code = verificationCodeGenerator.generateSixDigitCode();
        updateVerificationCode(pendingRegistration, code);

        pendingRegistrationRepository.save(pendingRegistration);
        emailVerificationMailService.sendVerificationCode(email, code);

        return "Doğrulama kodu e-posta adresinize gönderildi";
    }

    @Transactional
    public String requestPasswordResetCode(PasswordResetCodeRequest request) {
        sendPasswordResetCodeIfAllowed(normalizeEmail(request.getEmail()));
        return neutralPasswordResetMessage();
    }

    /**
     * Yanıt her durumda aynıdır: hesabın olup olmadığı bekleme süresi, kilit ya da posta hatası üzerinden
     * anlaşılamaz. Mail giden kutusuna yazılır. Kayıtsız e-posta için kayıt tutulmaz ve mail gönderilmez; kayıtlı hesapta bekleme süresi
     * ve kilit sessizce uygulanır.
     */
    private void sendPasswordResetCodeIfAllowed(String email) {
        if (userRepository.findByEmailIgnoreCase(email).isEmpty()) {
            return;
        }

        PasswordResetRequest resetRequest = passwordResetRequestRepository
                .findByEmail(email)
                .orElse(null);
        if (resetRequest == null) {
            resetRequest = new PasswordResetRequest();
        } else if (isLocked(resetRequest.getFailedAttempts(), resetRequest.getLockedUntil())
                || resetRequest.getResendAvailableAt().isAfter(Instant.now())) {
            return;
        }

        String code = verificationCodeGenerator.generateSixDigitCode();

        resetRequest.setEmail(email);
        updatePasswordResetCode(resetRequest, code);

        passwordResetRequestRepository.save(resetRequest);
        // Mail istek sırasında gönderilmez: SMTP süresi kayıtlı hesabı ele verirdi
        mailOutboxService.enqueuePasswordResetCode(email, code, resetRequest.getExpiresAt());
    }

    @Transactional(noRollbackFor = VerificationCodeException.class)
    public String verifyPasswordResetCode(VerifyPasswordResetCodeRequest request) {
        String email = normalizeEmail(request.getEmail());
        PasswordResetRequest resetRequest = requireResetCode(email, request.getCode());

        if (resetRequest.getExpiresAt().isBefore(Instant.now())) {
            throw new VerificationCodeException("Doğrulama kodunun süresi doldu");
        }

        resetRequest.setVerified(true);
        passwordResetRequestRepository.save(resetRequest);

        return "Doğrulama kodu onaylandı";
    }

    @Transactional(noRollbackFor = VerificationCodeException.class)
    public String resetPassword(ResetPasswordRequest request) {
        if (!request.getNewPassword().equals(request.getConfirmPassword())) {
            throw new IllegalArgumentException("Şifreler uyuşmuyor");
        }

        String email = normalizeEmail(request.getEmail());
        PasswordResetRequest resetRequest = requireResetCode(email, request.getCode());

        if (!resetRequest.isVerified()) {
            throw new VerificationCodeException("Şifre sıfırlama kodu doğrulanmalı");
        }

        if (resetRequest.getExpiresAt().isBefore(Instant.now())) {
            throw new VerificationCodeException("Doğrulama kodunun süresi doldu");
        }

        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new VerificationCodeException("Şifre sıfırlama isteği geçersiz"));

        user.setPassword(passwordEncoder.encode(request.getNewPassword()));
        userRepository.save(user);
        passwordResetRequestRepository.delete(resetRequest);
        // E-postaya erişim kanıtlandı: kullanıcı yeni şifresiyle kilidi beklemeden girebilsin
        loginAttemptLimiter.reset(email);

        return "Şifreniz başarıyla güncellendi";
    }

    /**
     * Kayıtsız e-posta, yanlış kod ve deneme sınırı aynı yanıtı verir (400, "Doğrulama kodu geçersiz"):
     * 429 dönmek hesabın varlığını belli ederdi. Sınır dolunca kod artık karşılaştırılmaz.
     */
    private PasswordResetRequest requireResetCode(String email, String code) {
        PasswordResetRequest resetRequest = findPasswordResetRequest(email);

        if (resetRequest.getFailedAttempts() >= MAX_FAILED_ATTEMPTS) {
            throw new VerificationCodeException("Doğrulama kodu geçersiz");
        }

        if (!verificationCodeHashService.matches(email, code, resetRequest.getVerificationCodeHash())) {
            resetRequest.setFailedAttempts(resetRequest.getFailedAttempts() + 1);
            if (resetRequest.getFailedAttempts() >= MAX_FAILED_ATTEMPTS) {
                resetRequest.setLockedUntil(lockDeadline());
            }
            passwordResetRequestRepository.save(resetRequest);
            throw new VerificationCodeException("Doğrulama kodu geçersiz");
        }

        return resetRequest;
    }

    @Transactional
    public String resendPasswordResetCode(PasswordResetCodeRequest request) {
        sendPasswordResetCodeIfAllowed(normalizeEmail(request.getEmail()));
        return neutralPasswordResetMessage();
    }

    public LoginResponse login(LoginRequest request) {

        String email = request.getEmail().trim();
        // Hesap aranmadan önce: kilit kayıtlı ve kayıtsız adreste aynı davranır, kilitliyken şifreye bakılmaz
        loginAttemptLimiter.registerAttempt(email);

        Optional<User> user = userRepository.findByEmailIgnoreCase(email);

        // Kayıtsız e-postada da karşılaştırma yapılır: yanıt süresi hesabın varlığını belli etmesin
        String passwordHash = user.map(User::getPassword).orElse(DUMMY_PASSWORD_HASH);
        boolean passwordMatches = passwordEncoder.matches(request.getPassword(), passwordHash);
        if (user.isEmpty() || !passwordMatches) {
            throw new InvalidCredentialsException("Email veya şifre hatalı");
        }

        User loggedUser = user.get();
        loginAttemptLimiter.reset(email);

        // Şifre doğrulandıktan sonra kontrol edilir: engel durumu şifreyi bilmeyen birine sızmasın.
        if (loggedUser.isBlocked()) {
            throw new AccountBlockedException();
        }

        String token = jwtService.generateToken(loggedUser);

        String profileImageUrl = null;
        if (loggedUser.getProfileImagePath() != null && !loggedUser.getProfileImagePath().isEmpty()) {
            profileImageUrl = "/api/media/profile-images/" + loggedUser.getProfileImagePath();
        }

        return new LoginResponse(
                loggedUser.getId(),
                loggedUser.getName(),
                loggedUser.getSurname(),
                loggedUser.getEmail(),
                token,
                profileImageUrl,
                loggedUser.getSystemRole());
    }

    public ProfileResponse getProfile(Long userId) {
        User user = findUserById(userId);

        return toProfileResponse(user);
    }

    @Transactional
    public ProfileResponse updateProfile(Long userId, UpdateProfileRequest request) {
        User user = findUserById(userId);

        if (request.getEmail() != null && !request.getEmail().isBlank()) {
            String requestedEmail = normalizeEmail(request.getEmail());

            if (!user.getEmail().equalsIgnoreCase(requestedEmail)) {
                throw new IllegalArgumentException("E-posta adresi doğrulama kodu ile değiştirilmelidir");
            }
        }

        user.setName(request.getName().trim());
        user.setSurname(request.getSurname().trim());
        
        if (request.getUsername() != null && !request.getUsername().isBlank()) {
            String newUsername = request.getUsername().trim().toLowerCase(Locale.ROOT);
            if (!newUsername.matches("^[a-z0-9_.]+$") || newUsername.length() < 3 || newUsername.length() > 30) {
                throw new IllegalArgumentException("Geçersiz kullanıcı adı formatı");
            }
            if (!user.getUsername().equalsIgnoreCase(newUsername)) {
                if (userRepository.existsByUsernameIgnoreCase(newUsername)) {
                    throw new DuplicateUsernameException("Bu kullanıcı adı zaten kullanılıyor.");
                }
                user.setUsername(newUsername);
            }
        }

        User updatedUser;
        try {
            updatedUser = userRepository.save(user);
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            throw new DuplicateUsernameException("Bu kullanıcı adı zaten kullanılıyor.");
        }

        return toProfileResponse(updatedUser);
    }

    public boolean isUsernameAvailable(String username, Long currentUserId) {
        if (username == null || username.isBlank()) {
            return false;
        }
        String normalized = username.trim().toLowerCase(Locale.ROOT);
        if (!normalized.matches("^[a-z0-9_.]+$") || normalized.length() < 3 || normalized.length() > 30) {
            return false;
        }

        if (currentUserId != null) {
            Optional<User> currentUser = userRepository.findById(currentUserId);
            if (currentUser.isPresent() && currentUser.get().getUsername().equalsIgnoreCase(normalized)) {
                return true;
            }
        }

        return !userRepository.existsByUsernameIgnoreCase(normalized) && 
               !pendingRegistrationRepository.existsByUsernameIgnoreCase(normalized);
    }

    @Transactional
    public String requestEmailChangeCode(Long userId, EmailChangeCodeRequest request) {
        User user = findUserById(userId);
        String newEmail = validateNewEmail(user, request.getEmail());

        EmailChangeRequest emailChangeRequest = emailChangeRequestRepository
                .findByUserIdAndNewEmailIgnoreCase(userId, newEmail)
                .orElseGet(EmailChangeRequest::new);

        requireNotLocked(emailChangeRequest.getFailedAttempts(), emailChangeRequest.getLockedUntil());
        if (emailChangeRequest.getId() != null) {
            requireCooldownPassed(emailChangeRequest.getResendAvailableAt());
        }

        String code = verificationCodeGenerator.generateSixDigitCode();
        emailChangeRequest.setUser(user);
        emailChangeRequest.setNewEmail(newEmail);
        updateEmailChangeCode(emailChangeRequest, newEmail, code);

        emailChangeRequestRepository.save(emailChangeRequest);
        emailVerificationMailService.sendEmailChangeCode(newEmail, code);

        return "Doğrulama kodu yeni e-posta adresinize gönderildi";
    }

    @Transactional
    public String resendEmailChangeCode(Long userId, EmailChangeCodeRequest request) {
        User user = findUserById(userId);
        String newEmail = validateNewEmail(user, request.getEmail());
        EmailChangeRequest emailChangeRequest = findEmailChangeRequest(userId, newEmail);
        requireNotLocked(emailChangeRequest.getFailedAttempts(), emailChangeRequest.getLockedUntil());
        requireCooldownPassed(emailChangeRequest.getResendAvailableAt());

        String code = verificationCodeGenerator.generateSixDigitCode();
        updateEmailChangeCode(emailChangeRequest, newEmail, code);

        emailChangeRequestRepository.save(emailChangeRequest);
        emailVerificationMailService.sendEmailChangeCode(newEmail, code);

        return "Doğrulama kodu yeni e-posta adresinize gönderildi";
    }

    @Transactional(noRollbackFor = VerificationCodeException.class)
    public ProfileResponse verifyEmailChange(Long userId, VerifyEmailChangeRequest request) {
        User user = findUserById(userId);
        String newEmail = validateNewEmail(user, request.getEmail());
        EmailChangeRequest emailChangeRequest = findEmailChangeRequest(userId, newEmail);
        Instant now = Instant.now();

        if (emailChangeRequest.getFailedAttempts() >= MAX_FAILED_ATTEMPTS) {
            throw new TooManyVerificationAttemptsException("Çok fazla hatalı doğrulama denemesi yapıldı");
        }

        if (emailChangeRequest.getExpiresAt().isBefore(now)) {
            throw new VerificationCodeException("Doğrulama kodunun süresi doldu");
        }

        if (!verificationCodeHashService.matches(newEmail, request.getCode(), emailChangeRequest.getVerificationCodeHash())) {
            emailChangeRequest.setFailedAttempts(emailChangeRequest.getFailedAttempts() + 1);
            if (emailChangeRequest.getFailedAttempts() >= MAX_FAILED_ATTEMPTS) {
                emailChangeRequest.setLockedUntil(lockDeadline());
            }
            emailChangeRequestRepository.save(emailChangeRequest);
            throw new VerificationCodeException("Doğrulama kodu geçersiz");
        }

        user.setEmail(newEmail);
        User updatedUser = userRepository.save(user);
        emailChangeRequestRepository.delete(emailChangeRequest);

        return toProfileResponse(updatedUser);
    }

    public String updatePassword(Long userId, UpdatePasswordRequest request) {
        User user = findUserById(userId);

        if (!passwordEncoder.matches(request.getOldPassword(), user.getPassword())) {
            throw new IllegalArgumentException("Eski şifre hatalı");
        }

        user.setPassword(passwordEncoder.encode(request.getNewPassword()));
        userRepository.save(user);

        return "Şifre başarıyla güncellendi";
    }

    @Transactional
    public void deleteProfile(Long userId) {
        User user = findUserById(userId);

        // Sistemde en az bir yönetici kalmalı: son yönetici kendi hesabını silemez
        if (user.getSystemRole() == SystemRole.ADMIN
                && userRepository.countBySystemRole(SystemRole.ADMIN) <= 1) {
            throw new ConflictException("Sistemdeki son yönetici hesabını silemez. Önce başka bir kullanıcıyı yönetici yapın.");
        }

        String email = normalizeEmail(user.getEmail());

        notificationRepository.deleteByRecipientId(userId);
        passwordResetRequestRepository.deleteByEmail(email);
        mailOutboxService.discard(email);
        pendingRegistrationRepository.deleteByEmail(email);
        emailChangeRequestRepository.deleteByUserId(userId);

        deleteUserReferences(userId);

        handleOwnedTeamsBeforeAccountDeletion(user);
        transferRemainingTeamProjectsCreatedBy(user);
        deleteNonOwnerMemberships(userId);
        deletePersonalProjects(userId);

        String profileImagePath = user.getProfileImagePath();
        userRepository.delete(user);

        if (profileImagePath != null) {
            fileStorageService.deleteProfileImage(profileImagePath);
        }
    }

    private void deleteUserReferences(Long userId) {
        taskCommentRepository.deleteByAuthorId(userId);
        teamInvitationRepository.deleteByInviterOrInvitee(userId);
        taskRepository.unassignAllFromUser(userId);
        taskAssignmentHistoryRepository.clearAssignedBy(userId);
        taskAssignmentHistoryRepository.clearAssignedTo(userId);
    }

    private void handleOwnedTeamsBeforeAccountDeletion(User user) {
        List<TeamMember> ownerMemberships = teamMemberRepository
                .findByUserIdAndRoleIn(user.getId(), List.of(TeamRole.OWNER.name()));

        for (TeamMember ownerMembership : ownerMemberships) {
            Team team = ownerMembership.getTeam();
            List<TeamMember> otherMembers = teamMemberRepository
                    .findByTeamIdAndUserIdNotOrderByJoinedDateAsc(team.getId(), user.getId());
            Optional<TeamMember> nextOwner = chooseNextOwner(otherMembers);

            if (nextOwner.isPresent()) {
                TeamMember promotedMember = nextOwner.get();
                promotedMember.setRole(TeamRole.OWNER.name());
                teamMemberRepository.save(promotedMember);
                transferTeamProjectsCreatedBy(team.getId(), user.getId(), promotedMember.getUser());
                teamMemberRepository.delete(ownerMembership);
            } else if (projectRepository.existsByTeam_Id(team.getId())) {
                throw new ConflictException("Sahibi olduğunuz ve projelere bağlı takımlar bulunduğu için hesabınız silinemiyor. Önce takım projelerini silin veya takım sahipliğini başka bir üyeye devredin.");
            } else {
                teamMemberRepository.delete(ownerMembership);
                teamInvitationRepository.deleteByTeamId(team.getId());
                teamRepository.delete(team);
            }
        }
    }

    private Optional<TeamMember> chooseNextOwner(List<TeamMember> members) {
        Optional<TeamMember> admin = members.stream()
                .filter(member -> TeamRole.from(member.getRole()) == TeamRole.ADMIN)
                .findFirst();

        if (admin.isPresent()) {
            return admin;
        }

        return members.stream()
                .filter(member -> TeamRole.from(member.getRole()) == TeamRole.MEMBER)
                .findFirst();
    }

    private void transferRemainingTeamProjectsCreatedBy(User user) {
        List<Project> teamProjects = projectRepository.findByUserIdAndTeamIsNotNull(user.getId());

        for (Project project : teamProjects) {
            User owner = findTeamOwner(project.getTeam().getId())
                    .orElseThrow(() -> new ConflictException("Takım projeleri için geçerli bir takım sahibi bulunamadı."));
            project.setUser(owner);
            projectRepository.save(project);
        }
    }

    private void transferTeamProjectsCreatedBy(Long teamId, Long userId, User nextOwner) {
        for (Project project : projectRepository.findByTeam_IdAndUserId(teamId, userId)) {
            project.setUser(nextOwner);
            projectRepository.save(project);
        }
    }

    private Optional<User> findTeamOwner(Long teamId) {
        return teamMemberRepository.findByTeamId(teamId)
                .stream()
                .filter(member -> TeamRole.from(member.getRole()) == TeamRole.OWNER)
                .map(TeamMember::getUser)
                .findFirst();
    }

    private void deleteNonOwnerMemberships(Long userId) {
        teamMemberRepository
                .findByUserIdAndRoleIn(userId, List.of(TeamRole.ADMIN.name(), TeamRole.MEMBER.name()))
                .forEach(teamMemberRepository::delete);
    }

    private void deletePersonalProjects(Long userId) {
        List<Project> personalProjects = projectRepository.findByUserIdAndTeamIsNull(userId);

        for (Project project : personalProjects) {
            for (Task task : taskRepository.findByProjectId(project.getId())) {
                taskAttachmentService.deleteAttachmentsForTask(task.getId());
            }
            taskRepository.deleteByProjectId(project.getId());
            projectRepository.delete(project);
        }
    }

    public List<UserSearchResponse> searchUsers(String query) {
        if (query == null || query.replaceAll("[@\\s]+", "").length() < MIN_SEARCH_LENGTH) {
            return List.of();
        }

        final String searchTerm = query.strip().toLowerCase(Locale.ROOT).replaceFirst("^[@\\s]+", "");
        // Sorgudaki % ve _ joker sayılmaz; aksi halde "%%" herkesi listelerdi
        String pattern = searchTerm.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");

        List<User> foundUsers = userRepository.searchUsers(pattern, searchTerm,
                org.springframework.data.domain.PageRequest.of(0, 20));

        return foundUsers.stream()
                .sorted((u1, u2) -> {
                    boolean exactUser1 = u1.getUsername().equalsIgnoreCase(searchTerm);
                    boolean exactUser2 = u2.getUsername().equalsIgnoreCase(searchTerm);
                    if (exactUser1 && !exactUser2) return -1;
                    if (!exactUser1 && exactUser2) return 1;

                    boolean exactEmail1 = u1.getEmail() != null && u1.getEmail().equalsIgnoreCase(searchTerm);
                    boolean exactEmail2 = u2.getEmail() != null && u2.getEmail().equalsIgnoreCase(searchTerm);
                    if (exactEmail1 && !exactEmail2) return -1;
                    if (!exactEmail1 && exactEmail2) return 1;

                    boolean prefixUser1 = u1.getUsername().toLowerCase(Locale.ROOT).startsWith(searchTerm);
                    boolean prefixUser2 = u2.getUsername().toLowerCase(Locale.ROOT).startsWith(searchTerm);
                    if (prefixUser1 && !prefixUser2) return -1;
                    if (!prefixUser1 && prefixUser2) return 1;

                    return u1.getName().compareToIgnoreCase(u2.getName());
                })
                .limit(10)
                .map(user -> new UserSearchResponse(
                        user.getId(),
                        user.getName(),
                        user.getSurname(),
                        user.getUsername(),
                        user.getProfileImagePath()))
                .toList();
    }

    private User findUserById(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Kullanıcı bulunamadı"));
    }

    private ProfileResponse toProfileResponse(User user) {
        String profileImageUrl = null;
        if (user.getProfileImagePath() != null && !user.getProfileImagePath().isEmpty()) {
            profileImageUrl = "/api/media/profile-images/" + user.getProfileImagePath();
        }
        
        return new ProfileResponse(
                user.getId(),
                user.getName(),
                user.getSurname(),
                user.getUsername(),
                user.getEmail(),
                profileImageUrl,
                user.getSystemRole());
    }

    private void updateVerificationCode(PendingRegistration pendingRegistration, String code) {
        Instant now = Instant.now();
        pendingRegistration.setVerificationCodeHash(verificationCodeHashService.hash(pendingRegistration.getEmail(), code));
        pendingRegistration.setExpiresAt(now.plus(CODE_EXPIRATION_MINUTES, ChronoUnit.MINUTES));
        // Sayaç yalnızca kilit süresi dolduktan sonra sıfırlanır (kilit çağırandan önce kontrol edilir).
        if (pendingRegistration.getFailedAttempts() >= MAX_FAILED_ATTEMPTS) {
            pendingRegistration.setFailedAttempts(0);
            pendingRegistration.setLockedUntil(null);
        }
        pendingRegistration.setResendAvailableAt(now.plus(RESEND_COOLDOWN_SECONDS, ChronoUnit.SECONDS));
    }

    private void updatePasswordResetCode(PasswordResetRequest resetRequest, String code) {
        Instant now = Instant.now();
        resetRequest.setVerificationCodeHash(verificationCodeHashService.hash(resetRequest.getEmail(), code));
        resetRequest.setExpiresAt(now.plus(CODE_EXPIRATION_MINUTES, ChronoUnit.MINUTES));
        // Sayaç yalnızca kilit süresi dolduktan sonra sıfırlanır (kilit çağırandan önce kontrol edilir).
        if (resetRequest.getFailedAttempts() >= MAX_FAILED_ATTEMPTS) {
            resetRequest.setFailedAttempts(0);
            resetRequest.setLockedUntil(null);
        }
        resetRequest.setResendAvailableAt(now.plus(RESEND_COOLDOWN_SECONDS, ChronoUnit.SECONDS));
        resetRequest.setVerified(false);
    }

    private void updateEmailChangeCode(EmailChangeRequest emailChangeRequest, String newEmail, String code) {
        Instant now = Instant.now();
        emailChangeRequest.setVerificationCodeHash(verificationCodeHashService.hash(newEmail, code));
        emailChangeRequest.setExpiresAt(now.plus(CODE_EXPIRATION_MINUTES, ChronoUnit.MINUTES));
        // Sayaç yalnızca kilit süresi dolduktan sonra sıfırlanır (kilit çağırandan önce kontrol edilir).
        if (emailChangeRequest.getFailedAttempts() >= MAX_FAILED_ATTEMPTS) {
            emailChangeRequest.setFailedAttempts(0);
            emailChangeRequest.setLockedUntil(null);
        }
        emailChangeRequest.setResendAvailableAt(now.plus(RESEND_COOLDOWN_SECONDS, ChronoUnit.SECONDS));
    }

    private void requireNotLocked(int failedAttempts, Instant lockedUntil) {
        if (isLocked(failedAttempts, lockedUntil)) {
            throw new TooManyVerificationAttemptsException("Çok fazla hatalı doğrulama denemesi yapıldı");
        }
    }

    private boolean isLocked(int failedAttempts, Instant lockedUntil) {
        return failedAttempts >= MAX_FAILED_ATTEMPTS && lockedUntil != null && lockedUntil.isAfter(Instant.now());
    }

    private void requireCooldownPassed(Instant resendAvailableAt) {
        if (resendAvailableAt.isAfter(Instant.now())) {
            throw new ResendCooldownException("Yeni doğrulama kodu istemek için lütfen bekleyin");
        }
    }

    private Instant lockDeadline() {
        return Instant.now().plus(LOCK_MINUTES, ChronoUnit.MINUTES);
    }

    private EmailChangeRequest findEmailChangeRequest(Long userId, String newEmail) {
        return emailChangeRequestRepository
                .findByUserIdAndNewEmailIgnoreCase(userId, newEmail)
                .orElseThrow(() -> new VerificationCodeException("Doğrulama kodu geçersiz"));
    }

    private String validateNewEmail(User user, String email) {
        String newEmail = normalizeEmail(email);

        if (user.getEmail().equalsIgnoreCase(newEmail)) {
            throw new IllegalArgumentException("Mevcut e-posta adresinizden farklı bir e-posta girin");
        }

        if (userRepository.existsByEmailIgnoreCase(newEmail)) {
            throw new DuplicateEmailException("Bu email adresi ile kayıtlı bir kullanıcı zaten var");
        }

        return newEmail;
    }

    private PasswordResetRequest findPasswordResetRequest(String email) {
        return passwordResetRequestRepository
                .findByEmail(email)
                .orElseThrow(() -> new VerificationCodeException("Doğrulama kodu geçersiz"));
    }

    private String neutralPasswordResetMessage() {
        return "Eğer bu e-posta adresiyle kayıtlı bir hesap varsa şifre sıfırlama kodu gönderildi";
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    @Transactional
    public ProfileResponse uploadAvatar(Long userId, MultipartFile file) {
        User user = findUserById(userId);
        String newFileName = fileStorageService.storeProfileImage(file);
        String oldFileName = user.getProfileImagePath();

        user.setProfileImagePath(newFileName);
        userRepository.save(user);

        if (oldFileName != null && !oldFileName.isEmpty()) {
            fileStorageService.deleteProfileImage(oldFileName);
        }

        return toProfileResponse(user);
    }

    @Transactional
    public ProfileResponse removeAvatar(Long userId) {
        User user = findUserById(userId);
        String oldFileName = user.getProfileImagePath();

        if (oldFileName != null && !oldFileName.isEmpty()) {
            user.setProfileImagePath(null);
            userRepository.save(user);
            fileStorageService.deleteProfileImage(oldFileName);
        }

        return toProfileResponse(user);
    }
}
