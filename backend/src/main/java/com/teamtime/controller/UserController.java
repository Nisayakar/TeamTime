package com.teamtime.controller;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.teamtime.config.AsgariYanitSuresi;
import com.teamtime.dto.LoginRequest;
import com.teamtime.dto.LoginResponse;
import com.teamtime.dto.EmailChangeCodeRequest;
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
import com.teamtime.security.AuthCookie;
import com.teamtime.service.UserService;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.DeleteMapping;

import jakarta.validation.Valid;
import java.util.List;

import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api") //Bu sınıftaki bütün adreslerin başına /api ekler.
@CrossOrigin(origins = "http://localhost:5173")
public class UserController {
    private final UserService userService;

    private final AsgariYanitSuresi asgariYanitSuresi;

    private final AuthCookie authCookie;

    public UserController(UserService userService, AsgariYanitSuresi asgariYanitSuresi, AuthCookie authCookie){
        this.authCookie=authCookie;
        this.userService=userService;
        this.asgariYanitSuresi=asgariYanitSuresi;
    }


    @PostMapping("/register")
    public ResponseEntity<String> register(@Valid @RequestBody RegisterRequest request) {
        
        return ResponseEntity.ok(userService.register(request));
    }

    @PostMapping("/auth/register/request-code")
    public ResponseEntity<String> requestRegistrationCode(@Valid @RequestBody RegisterCodeRequest request) {
        return ResponseEntity.ok(userService.requestRegistrationCode(request));
    }

    @PostMapping("/auth/register/verify")
    public ResponseEntity<String> verifyRegistration(@Valid @RequestBody VerifyRegistrationRequest request) {
        return ResponseEntity.ok(userService.verifyRegistration(request));
    }

    @PostMapping("/auth/register/resend-code")
    public ResponseEntity<String> resendRegistrationCode(@Valid @RequestBody ResendRegistrationCodeRequest request) {
        return ResponseEntity.ok(userService.resendRegistrationCode(request));
    }

    @PostMapping("/auth/password/request-code")
    public ResponseEntity<String> requestPasswordResetCode(@Valid @RequestBody PasswordResetCodeRequest request) {
        return ResponseEntity.ok(asgariYanitSuresi.tamamla(() -> userService.requestPasswordResetCode(request)));
    }

    @PostMapping("/auth/password/verify-code")
    public ResponseEntity<String> verifyPasswordResetCode(@Valid @RequestBody VerifyPasswordResetCodeRequest request) {
        return ResponseEntity.ok(userService.verifyPasswordResetCode(request));
    }

    @PostMapping("/auth/password/reset")
    public ResponseEntity<String> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        return ResponseEntity.ok(userService.resetPassword(request));
    }

    @PostMapping("/auth/password/resend-code")
    public ResponseEntity<String> resendPasswordResetCode(@Valid @RequestBody PasswordResetCodeRequest request) {
        return ResponseEntity.ok(asgariYanitSuresi.tamamla(() -> userService.resendPasswordResetCode(request)));
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        LoginResponse response = userService.login(request);

        // Token yalnızca HttpOnly çerezle gider; gövdeye yazılmaz (LoginResponse.getToken @JsonIgnore)
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, authCookie.create(response.getToken()))
                .body(response);
    }

    /** Oturum çerezini siler. Kimliği doğrulanmamış çağrıda da 204 döner. */
    @PostMapping("/logout")
    public ResponseEntity<Void> logout() {
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, authCookie.clear())
                .build();
    }

    @GetMapping("/profile")
    public ResponseEntity<ProfileResponse> getProfile(Authentication authentication) {
        Long userId = (Long) authentication.getPrincipal();

        return ResponseEntity.ok(userService.getProfile(userId));
    }

    @GetMapping("/users/search")
    public ResponseEntity<List<UserSearchResponse>> searchUsers(@RequestParam String query) {
        return ResponseEntity.ok(userService.searchUsers(query));
    }

    @PutMapping("/profile")
    public ResponseEntity<ProfileResponse> updateProfile(
            Authentication authentication,
            @Valid @RequestBody UpdateProfileRequest request
    ) {
        Long userId = (Long) authentication.getPrincipal();

        return ResponseEntity.ok(userService.updateProfile(userId, request));
    }

    @PostMapping("/profile/email/request-code")
    public ResponseEntity<String> requestEmailChangeCode(
            Authentication authentication,
            @Valid @RequestBody EmailChangeCodeRequest request
    ) {
        Long userId = (Long) authentication.getPrincipal();

        return ResponseEntity.ok(userService.requestEmailChangeCode(userId, request));
    }

    @PostMapping("/profile/email/resend-code")
    public ResponseEntity<String> resendEmailChangeCode(
            Authentication authentication,
            @Valid @RequestBody EmailChangeCodeRequest request
    ) {
        Long userId = (Long) authentication.getPrincipal();

        return ResponseEntity.ok(userService.resendEmailChangeCode(userId, request));
    }

    @PostMapping("/profile/email/verify")
    public ResponseEntity<ProfileResponse> verifyEmailChange(
            Authentication authentication,
            @Valid @RequestBody VerifyEmailChangeRequest request
    ) {
        Long userId = (Long) authentication.getPrincipal();

        return ResponseEntity.ok(userService.verifyEmailChange(userId, request));
    }

    @PutMapping("/profile/password")
    public ResponseEntity<String> updatePassword(
            Authentication authentication,
            @Valid @RequestBody UpdatePasswordRequest request
    ) {
        Long userId = (Long) authentication.getPrincipal();

        return ResponseEntity.ok(userService.updatePassword(userId, request));
    }

    @PostMapping("/profile/avatar")
    public ResponseEntity<ProfileResponse> uploadAvatar(
            Authentication authentication,
            @RequestParam("file") MultipartFile file
    ) {
        Long userId = (Long) authentication.getPrincipal();
        return ResponseEntity.ok(userService.uploadAvatar(userId, file));
    }

    @DeleteMapping("/profile/avatar")
    public ResponseEntity<ProfileResponse> removeAvatar(
            Authentication authentication
    ) {
        Long userId = (Long) authentication.getPrincipal();
        return ResponseEntity.ok(userService.removeAvatar(userId));
    }

    @DeleteMapping("/profile")
    public ResponseEntity<Void> deleteProfile(Authentication authentication) {
        Long userId = (Long) authentication.getPrincipal();

        userService.deleteProfile(userId);

        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, authCookie.clear())
                .build();
    }

    @GetMapping("/users/username-availability")
    public ResponseEntity<java.util.Map<String, Boolean>> checkUsernameAvailability(
            @RequestParam String username,
            Authentication authentication
    ) {
        Long userId = null;
        if (authentication != null && authentication.getPrincipal() instanceof Long) {
            userId = (Long) authentication.getPrincipal();
        }
        
        boolean isAvailable = userService.isUsernameAvailable(username, userId);
        return ResponseEntity.ok(java.util.Map.of("available", isAvailable));
    }
    
    
}
